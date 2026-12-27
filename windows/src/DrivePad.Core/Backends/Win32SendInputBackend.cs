using System.Runtime.InteropServices;
using DrivePad.Core.Models;
using DrivePad.Protocol;

namespace DrivePad.Core.Backends;

/// <summary>
/// Shared Win32 SendInput helper using hardware scan codes so DirectX / ETS2 / raw-input games
/// reliably register keyboard and relative mouse movements on Windows 10/11.
/// </summary>
internal static class Win32SendInputNative
{
    internal const uint InputMouse = 0;
    internal const uint InputKeyboard = 1;

    internal const uint KeyEventFExtendedKey = 0x0001;
    internal const uint KeyEventFKeyUp = 0x0002;
    internal const uint KeyEventFScanCode = 0x0008;

    internal const uint MouseEventFMove = 0x0001;
    internal const uint MouseEventFLeftDown = 0x0002;
    internal const uint MouseEventFLeftUp = 0x0004;
    internal const uint MouseEventFRightDown = 0x0008;
    internal const uint MouseEventFRightUp = 0x0010;

    internal const uint MapVkToVsc = 0;

    [StructLayout(LayoutKind.Sequential)]
    internal struct INPUT
    {
        public uint Type;
        public InputUnion Union;
    }

    [StructLayout(LayoutKind.Explicit)]
    internal struct InputUnion
    {
        [FieldOffset(0)] public MOUSEINPUT Mouse;
        [FieldOffset(0)] public KEYBDINPUT Keyboard;
        [FieldOffset(0)] public HARDWAREINPUT Hardware;
    }

    [StructLayout(LayoutKind.Sequential)]
    internal struct MOUSEINPUT
    {
        public int Dx;
        public int Dy;
        public uint MouseData;
        public uint DwFlags;
        public uint Time;
        public IntPtr DwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    internal struct KEYBDINPUT
    {
        public ushort WVk;
        public ushort WScan;
        public uint DwFlags;
        public uint Time;
        public IntPtr DwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    internal struct HARDWAREINPUT
    {
        public uint UMsg;
        public ushort WParamL;
        public ushort WParamH;
    }

    [DllImport("user32.dll", SetLastError = true)]
    internal static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

    [DllImport("user32.dll")]
    internal static extern uint MapVirtualKeyW(uint uCode, uint uMapType);

    internal static bool IsExtendedVirtualKey(ushort vk) => vk switch
    {
        0x21 or 0x22 or 0x23 or 0x24 or // PageUp, PageDown, End, Home
        0x25 or 0x26 or 0x27 or 0x28 or // Arrow keys
        0x2D or 0x2E or                 // Insert, Delete
        0xA3 or 0xA5 or                 // RControl, RMenu
        0x5B or 0x5C or 0x5D            // LWin, RWin, Apps
            => true,
        _ => false
    };

    internal static void SendKeys(IReadOnlyList<ushort> keysToRelease, IReadOnlyList<ushort> keysToPress)
    {
        int total = keysToRelease.Count + keysToPress.Count;
        if (total == 0) return;

        var inputs = new INPUT[total];
        int idx = 0;

        foreach (ushort vk in keysToRelease)
        {
            inputs[idx++] = CreateKeyboardInput(vk, keyDown: false);
        }
        foreach (ushort vk in keysToPress)
        {
            inputs[idx++] = CreateKeyboardInput(vk, keyDown: true);
        }

        SendInput((uint)inputs.Length, inputs, Marshal.SizeOf<INPUT>());
    }

    internal static void SendMouseButton(bool isLeft, bool down)
    {
        uint flags = (isLeft, down) switch
        {
            (true, true) => MouseEventFLeftDown,
            (true, false) => MouseEventFLeftUp,
            (false, true) => MouseEventFRightDown,
            (false, false) => MouseEventFRightUp
        };

        var inputs = new INPUT[]
        {
            new()
            {
                Type = InputMouse,
                Union = new InputUnion
                {
                    Mouse = new MOUSEINPUT { DwFlags = flags }
                }
            }
        };
        SendInput(1, inputs, Marshal.SizeOf<INPUT>());
    }

    internal static void SendRelativeMouseMove(int dx, int dy)
    {
        if (dx == 0 && dy == 0) return;
        var inputs = new INPUT[]
        {
            new()
            {
                Type = InputMouse,
                Union = new InputUnion
                {
                    Mouse = new MOUSEINPUT
                    {
                        Dx = dx,
                        Dy = dy,
                        DwFlags = MouseEventFMove
                    }
                }
            }
        };
        SendInput(1, inputs, Marshal.SizeOf<INPUT>());
    }

    private static INPUT CreateKeyboardInput(ushort vk, bool keyDown)
    {
        ushort scan = (ushort)MapVirtualKeyW(vk, MapVkToVsc);
        uint flags = scan != 0 ? KeyEventFScanCode : 0u;
        if (IsExtendedVirtualKey(vk))
        {
            flags |= KeyEventFExtendedKey;
        }
        if (!keyDown)
        {
            flags |= KeyEventFKeyUp;
        }

        return new INPUT
        {
            Type = InputKeyboard,
            Union = new InputUnion
            {
                Keyboard = new KEYBDINPUT
                {
                    WVk = scan != 0 ? (ushort)0 : vk,
                    WScan = scan,
                    DwFlags = flags
                }
            }
        };
    }
}

/// <summary>
/// Zero-driver Windows keyboard &amp; mouse bridge using Win32 SendInput.
/// Works out-of-the-box on any Windows 10/11 PC without installing ViGEmBus.
/// </summary>
public sealed class Win32SendInputBackend : IControllerBackend
{
    public string Id => "win32_sendinput";
    public string DisplayName => "Win32 Keyboard & Mouse Bridge";
    public string Summary => "Zero-driver Windows SendInput bridge — translates steering, pedals, sticks, and buttons to scan-code keys and mouse deltas.";
    public BackendCapability Capabilities { get; } = new(
        SupportsAnalogAxes: false,
        ExposesSystemGamepad: false,
        DriverRequirement: null);

    private readonly object _gate = new();
    private BackendStatus _status = new BackendStatus.Disconnected();
    private ControllerState _currentState = ControllerState.Neutral;
    private ControllerMappingProfile _currentMapping = ControllerMappingProfile.CreateEts2Default();
    private readonly HashSet<ushort> _heldKeys = new();
    private bool _leftMouseDown;
    private bool _rightMouseDown;
    private int _pwmPhase;
    private int _emittedMouseSteerPixels;
    private float _mouseLookAccumX;
    private float _mouseLookAccumY;

    private CancellationTokenSource? _tickCts;
    private Task? _tickTask;

    public Task ConnectAsync()
    {
        lock (_gate)
        {
            _heldKeys.Clear();
            _leftMouseDown = false;
            _rightMouseDown = false;
            _pwmPhase = 0;
            _emittedMouseSteerPixels = 0;
            _mouseLookAccumX = 0f;
            _mouseLookAccumY = 0f;
            _status = new BackendStatus.Active("Win32 SendInput Keyboard & Mouse Bridge active (no extra driver required)");
        }

        StartTickLoop();
        return Task.CompletedTask;
    }

    public Task DisconnectAsync()
    {
        try { _tickCts?.Cancel(); } catch { }
        _tickCts?.Dispose();
        _tickCts = null;
        _tickTask = null;

        ReleaseAllInputs();

        lock (_gate)
        {
            _currentState = ControllerState.Neutral;
            _emittedMouseSteerPixels = 0;
            _status = new BackendStatus.Disconnected();
        }
        return Task.CompletedTask;
    }

    public void RecenterMouseSteeringTracker()
    {
        lock (_gate) { _emittedMouseSteerPixels = 0; }
    }

    public void UpdateState(ControllerState state, ControllerMappingProfile mapping)
    {
        lock (_gate)
        {
            _currentState = state;
            _currentMapping = mapping;
        }

        if (!mapping.MouseSteeringEnabled)
        {
            ProcessFrameTick(advancePwm: false, emitMouse: false);
        }
    }

    public BackendStatus GetStatus()
    {
        lock (_gate) { return _status; }
    }

    private void StartTickLoop()
    {
        try { _tickCts?.Cancel(); } catch { }
        _tickCts?.Dispose();
        var cts = new CancellationTokenSource();
        _tickCts = cts;
        _tickTask = Task.Run(async () =>
        {
            using var timer = new PeriodicTimer(TimeSpan.FromMilliseconds(10));
            try
            {
                while (await timer.WaitForNextTickAsync(cts.Token).ConfigureAwait(false))
                {
                    ProcessFrameTick(advancePwm: true, emitMouse: true);
                }
            }
            catch (OperationCanceledException)
            {
                // Expected
            }
        }, cts.Token);
    }

    private void ProcessFrameTick(bool advancePwm, bool emitMouse)
    {
        bool isReady;
        List<ushort> toPress;
        List<ushort> toRelease;
        int dxInt = 0;
        int dyInt = 0;
        bool? leftMouseChange = null;
        bool? rightMouseChange = null;

        lock (_gate)
        {
            isReady = _status.IsReady;
            if (!isReady)
            {
                return;
            }

            if (advancePwm)
            {
                _pwmPhase = (_pwmPhase + 1) % 10;
            }

            ControllerState state = _currentState;
            ControllerMappingProfile mapping = _currentMapping;
            var desiredKeys = new HashSet<ushort>();
            bool wantLeftMouse = false;
            bool wantRightMouse = false;

            if (!state.IsNeutralized)
            {
                foreach (ButtonMappingRule rule in mapping.ButtonRules)
                {
                    if (state.IsPressed(rule.Source) && rule.VirtualKeyCode is ushort vk)
                    {
                        desiredKeys.Add(vk);
                    }
                }

                // D-Pad Hat -> Arrow keys (VK_LEFT=0x25, VK_UP=0x26, VK_RIGHT=0x27, VK_DOWN=0x28)
                switch (state.DpadHat)
                {
                    case 0: desiredKeys.Add(0x26); break;
                    case 1: desiredKeys.Add(0x26); desiredKeys.Add(0x27); break;
                    case 2: desiredKeys.Add(0x27); break;
                    case 3: desiredKeys.Add(0x28); desiredKeys.Add(0x27); break;
                    case 4: desiredKeys.Add(0x28); break;
                    case 5: desiredKeys.Add(0x28); desiredKeys.Add(0x25); break;
                    case 6: desiredKeys.Add(0x25); break;
                    case 7: desiredKeys.Add(0x26); desiredKeys.Add(0x25); break;
                }

                // Left Stick -> WASD
                if (state.LeftStickX < -0.25f) desiredKeys.Add(mapping.SteerLeftKeyCode);
                if (state.LeftStickX > 0.25f) desiredKeys.Add(mapping.SteerRightKeyCode);
                if (state.LeftStickY < -0.25f) desiredKeys.Add(mapping.ThrottleKeyCode);
                if (state.LeftStickY > 0.25f) desiredKeys.Add(mapping.BrakeKeyCode);

                // Pedals -> Throttle / Brake
                if (state.Accelerator > 0.12f) desiredKeys.Add(mapping.ThrottleKeyCode);
                if (state.Brake > 0.12f) desiredKeys.Add(mapping.BrakeKeyCode);

                // Steering -> Pixel-tracked Mouse Steering or A/D keys
                float steerRuleSens = 1.0f;
                foreach (AxisMappingRule rule in mapping.AxisRules)
                {
                    if (rule.Source == DrivePadAxis.Steering) { steerRuleSens = rule.Sensitivity; break; }
                }
                float effectiveSteer = Math.Clamp(state.Steering * Math.Clamp(steerRuleSens, 0.2f, 2.5f), -1.0f, 1.0f);

                if (mapping.MouseSteeringEnabled)
                {
                    if (emitMouse)
                    {
                        double halfLockPixels = Math.Clamp(mapping.MouseHalfLockPixels, 50, 600);
                        int targetPixels = (int)Math.Round(effectiveSteer * halfLockPixels, MidpointRounding.AwayFromZero);
                        int diff = targetPixels - _emittedMouseSteerPixels;
                        if (diff != 0)
                        {
                            int step = Math.Clamp(diff, -12, 12);
                            _emittedMouseSteerPixels += step;
                            dxInt += step;
                        }
                    }
                }
                else
                {
                    _emittedMouseSteerPixels = 0;
                    if (MathF.Abs(effectiveSteer) > 0.10f)
                    {
                        int activeSteps = mapping.AnalogPwmSteering
                            ? Math.Clamp((int)MathF.Round(MathF.Abs(effectiveSteer) * 10.0f), 1, 10)
                            : 10;
                        if (_pwmPhase < activeSteps)
                        {
                            desiredKeys.Add(effectiveSteer < 0 ? mapping.SteerLeftKeyCode : mapping.SteerRightKeyCode);
                        }
                    }
                }

                // Right Stick -> Smooth Sub-Pixel Precision Mouse Look & Laptop Touchpad
                bool touchpadActive = state.Flags.HasFlag(PacketFlags.TouchpadActive);
                if (emitMouse && (touchpadActive || mapping.RightStickMouseLookEnabled))
                {
                    float dz = touchpadActive ? Math.Min(mapping.RightStickDeadZone, 0.008f) : Math.Clamp(mapping.RightStickDeadZone, 0f, 0.30f);
                    float sens = touchpadActive ? Math.Max(mapping.RightStickMouseSensitivity, 15.0f) : Math.Clamp(mapping.RightStickMouseSensitivity, 1.0f, 25.0f);
                    _mouseLookAccumX += ComputePrecisionMouseDelta(state.RightStickX, dz, sens);
                    _mouseLookAccumY += ComputePrecisionMouseDelta(state.RightStickY, dz, sens);

                    int moveX = (int)MathF.Truncate(_mouseLookAccumX);
                    int moveY = (int)MathF.Truncate(_mouseLookAccumY);
                    _mouseLookAccumX -= moveX;
                    _mouseLookAccumY -= moveY;
                    dxInt += moveX;
                    dyInt += moveY;
                }

                // Triggers -> Right/Left Mouse Clicks
                if (touchpadActive || mapping.TriggersAsMouseClicks)
                {
                    wantRightMouse = state.LeftTrigger > 0.35f;
                    wantLeftMouse = state.RightTrigger > 0.35f;
                }
            }
            else if (emitMouse && mapping.MouseSteeringEnabled && _emittedMouseSteerPixels != 0)
            {
                int diff = -_emittedMouseSteerPixels;
                int step = Math.Clamp(diff, -12, 12);
                _emittedMouseSteerPixels += step;
                dxInt += step;
            }
            else
            {
                _mouseLookAccumX = 0f;
                _mouseLookAccumY = 0f;
            }

            toPress = desiredKeys.Where(k => !_heldKeys.Contains(k)).ToList();
            toRelease = _heldKeys.Where(k => !desiredKeys.Contains(k)).ToList();
            _heldKeys.Clear();
            foreach (ushort k in desiredKeys) _heldKeys.Add(k);

            if (wantLeftMouse != _leftMouseDown)
            {
                _leftMouseDown = wantLeftMouse;
                leftMouseChange = wantLeftMouse;
            }
            if (wantRightMouse != _rightMouseDown)
            {
                _rightMouseDown = wantRightMouse;
                rightMouseChange = wantRightMouse;
            }
        }

        if (OperatingSystem.IsWindows())
        {
            Win32SendInputNative.SendKeys(toRelease, toPress);
            if (leftMouseChange.HasValue) Win32SendInputNative.SendMouseButton(isLeft: true, down: leftMouseChange.Value);
            if (rightMouseChange.HasValue) Win32SendInputNative.SendMouseButton(isLeft: false, down: rightMouseChange.Value);
            if (dxInt != 0 || dyInt != 0) Win32SendInputNative.SendRelativeMouseMove(dxInt, dyInt);
        }
    }

    internal static float ComputePrecisionMouseDelta(float axis, float deadZone, float maxPixelsPerTick)
    {
        float mag = MathF.Abs(axis);
        if (mag <= deadZone) return 0f;
        float rescaled = Math.Clamp((mag - deadZone) / Math.Max(0.05f, 1.0f - deadZone), 0f, 1f);
        float curved = 0.62f * rescaled + 0.38f * (rescaled * rescaled);
        return MathF.CopySign(curved * maxPixelsPerTick, axis);
    }

    private void ReleaseAllInputs()
    {
        List<ushort> keys;
        bool relLeft;
        bool relRight;
        lock (_gate)
        {
            keys = _heldKeys.ToList();
            _heldKeys.Clear();
            relLeft = _leftMouseDown;
            relRight = _rightMouseDown;
            _leftMouseDown = false;
            _rightMouseDown = false;
        }

        if (OperatingSystem.IsWindows())
        {
            Win32SendInputNative.SendKeys(keys, Array.Empty<ushort>());
            if (relLeft) Win32SendInputNative.SendMouseButton(isLeft: true, down: false);
            if (relRight) Win32SendInputNative.SendMouseButton(isLeft: false, down: false);
        }
    }

    public void Dispose()
    {
        DisconnectAsync().GetAwaiter().GetResult();
    }
}
