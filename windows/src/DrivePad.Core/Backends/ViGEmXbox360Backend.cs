using DrivePad.Core.Models;
using DrivePad.Protocol;
using Nefarius.ViGEm.Client;
using Nefarius.ViGEm.Client.Exceptions;
using Nefarius.ViGEm.Client.Targets;
using Nefarius.ViGEm.Client.Targets.Xbox360;

namespace DrivePad.Core.Backends;

/// <summary>
/// Kernel-level Virtual Xbox 360 Controller backend powered by Nefarius ViGEmBus.
/// Provides native analog steering, triggers, dual thumbsticks, D-pad, and buttons
/// recognized directly by ETS2, Steam, Assetto Corsa, Forza, and all XInput/DirectInput games.
/// </summary>
public sealed class ViGEmXbox360Backend : IControllerBackend
{
    public string Id => "vigem_xbox360";
    public string DisplayName => "ViGEm Virtual Xbox 360 Gamepad";
    public string Summary => "Native kernel-level Virtual Xbox 360 Controller (XInput + DirectInput) with full 16-bit analog steering & pedals.";
    public BackendCapability Capabilities { get; } = new(
        SupportsAnalogAxes: true,
        ExposesSystemGamepad: true,
        DriverRequirement: "Nefarius ViGEmBus Driver (free open-source)");

    private readonly object _gate = new();
    private BackendStatus _status = new BackendStatus.Disconnected();
    private ViGEmClient? _client;
    private IXbox360Controller? _controller;
    private readonly HashSet<ushort> _heldExtraKeys = new();
    private float _mouseAccumX;
    private float _mouseAccumY;
    private bool _desktopLeftMouseDown;
    private bool _desktopRightMouseDown;

    public static bool IsDriverAvailable()
    {
        if (!OperatingSystem.IsWindows()) return false;
        try
        {
            using var client = new ViGEmClient();
            return true;
        }
        catch
        {
            return false;
        }
    }

    public Task ConnectAsync()
    {
        lock (_gate)
        {
            CleanupHandles();
            _status = new BackendStatus.Initializing();

            try
            {
                var client = new ViGEmClient();
                var controller = client.CreateXbox360Controller();
                controller.AutoSubmitReport = false;
                controller.Connect();

                _client = client;
                _controller = controller;
                ResetToNeutralLocked();
                _status = new BackendStatus.Active("Virtual Xbox 360 Controller connected via ViGEmBus");
            }
            catch (VigemBusNotFoundException)
            {
                CleanupHandles();
                _status = new BackendStatus.Unavailable(
                    "ViGEmBus kernel driver is not installed on this Windows PC.",
                    "Install ViGEmBus (run Scripts\\install_vigembus.ps1 or 'winget install Nefarius.ViGEmBus'), then click Reconnect Backend — or use Win32 Keyboard & Mouse Bridge immediately.");
            }
            catch (Exception ex)
            {
                CleanupHandles();
                _status = new BackendStatus.Unavailable(
                    $"Could not initialize ViGEm Virtual Xbox 360 controller: {ex.Message}",
                    "Verify the 'Nefarius Virtual GamePad Emulation Bus' service is running or use Win32 Keyboard & Mouse Bridge.");
            }
        }
        return Task.CompletedTask;
    }

    public Task DisconnectAsync()
    {
        List<ushort> keysToRelease;
        bool relLeft;
        bool relRight;
        lock (_gate)
        {
            keysToRelease = _heldExtraKeys.ToList();
            _heldExtraKeys.Clear();
            relLeft = _desktopLeftMouseDown;
            relRight = _desktopRightMouseDown;
            _desktopLeftMouseDown = false;
            _desktopRightMouseDown = false;
            _mouseAccumX = 0f;
            _mouseAccumY = 0f;
            ResetToNeutralLocked();
            CleanupHandles();
            _status = new BackendStatus.Disconnected();
        }

        if (OperatingSystem.IsWindows())
        {
            if (keysToRelease.Count > 0)
            {
                Win32SendInputNative.SendKeys(keysToRelease, Array.Empty<ushort>());
            }
            if (relLeft) Win32SendInputNative.SendMouseButton(isLeft: true, down: false);
            if (relRight) Win32SendInputNative.SendMouseButton(isLeft: false, down: false);
        }
        return Task.CompletedTask;
    }

    public void UpdateState(ControllerState state, ControllerMappingProfile mapping)
    {
        List<ushort>? keysToPress = null;
        List<ushort>? keysToRelease = null;
        int mouseDx = 0;
        int mouseDy = 0;
        bool? leftMouseChange = null;
        bool? rightMouseChange = null;

        lock (_gate)
        {
            if (_controller is null || !_status.IsReady)
            {
                return;
            }

            if (state.IsNeutralized)
            {
                ResetToNeutralLocked();
                _mouseAccumX = 0f;
                _mouseAccumY = 0f;
                if (_heldExtraKeys.Count > 0)
                {
                    keysToRelease = _heldExtraKeys.ToList();
                    _heldExtraKeys.Clear();
                }
                if (_desktopLeftMouseDown) { _desktopLeftMouseDown = false; leftMouseChange = false; }
                if (_desktopRightMouseDown) { _desktopRightMouseDown = false; rightMouseChange = false; }
            }
            else
            {
                ApplyAxes(_controller, state, mapping);
                ApplyButtons(_controller, state, mapping);
                _controller.SubmitReport();

                bool touchpadActive = state.Flags.HasFlag(PacketFlags.TouchpadActive);
                bool useDesktopMouse = touchpadActive || (mapping.DesktopMouseMode && mapping.RightStickMouseLookEnabled);
                if (useDesktopMouse)
                {
                    float dz = touchpadActive ? Math.Min(mapping.RightStickDeadZone, 0.008f) : Math.Clamp(mapping.RightStickDeadZone, 0f, 0.25f);
                    float sens = touchpadActive ? Math.Max(mapping.RightStickMouseSensitivity, 15.0f) : Math.Clamp(mapping.RightStickMouseSensitivity, 1.0f, 25.0f);
                    _mouseAccumX += Win32SendInputBackend.ComputePrecisionMouseDelta(state.RightStickX, dz, sens);
                    _mouseAccumY += Win32SendInputBackend.ComputePrecisionMouseDelta(state.RightStickY, dz, sens);
                    mouseDx = (int)MathF.Truncate(_mouseAccumX);
                    mouseDy = (int)MathF.Truncate(_mouseAccumY);
                    _mouseAccumX -= mouseDx;
                    _mouseAccumY -= mouseDy;

                    if (touchpadActive || mapping.TriggersAsMouseClicks)
                    {
                        bool wantLeft = state.RightTrigger > 0.35f;
                        bool wantRight = state.LeftTrigger > 0.35f;
                        if (wantLeft != _desktopLeftMouseDown)
                        {
                            _desktopLeftMouseDown = wantLeft;
                            leftMouseChange = wantLeft;
                        }
                        if (wantRight != _desktopRightMouseDown)
                        {
                            _desktopRightMouseDown = wantRight;
                            rightMouseChange = wantRight;
                        }
                    }
                }
                else
                {
                    _mouseAccumX = 0f;
                    _mouseAccumY = 0f;
                    if (_desktopLeftMouseDown) { _desktopLeftMouseDown = false; leftMouseChange = false; }
                    if (_desktopRightMouseDown) { _desktopRightMouseDown = false; rightMouseChange = false; }
                }

                if (mapping.ForwardExtraButtonsAsKeyboard)
                {
                    var desiredExtra = new HashSet<ushort>();
                    foreach (ButtonMappingRule rule in mapping.ButtonRules)
                    {
                        if ((int)rule.Source >= (int)DrivePadButton.EngineStartStop &&
                            state.IsPressed(rule.Source) &&
                            rule.VirtualKeyCode is ushort vk)
                        {
                            desiredExtra.Add(vk);
                        }
                    }

                    keysToPress = desiredExtra.Where(k => !_heldExtraKeys.Contains(k)).ToList();
                    keysToRelease = _heldExtraKeys.Where(k => !desiredExtra.Contains(k)).ToList();
                    _heldExtraKeys.Clear();
                    foreach (ushort k in desiredExtra) _heldExtraKeys.Add(k);
                }
                else if (_heldExtraKeys.Count > 0)
                {
                    keysToRelease = _heldExtraKeys.ToList();
                    _heldExtraKeys.Clear();
                }
            }
        }

        if (OperatingSystem.IsWindows())
        {
            if ((keysToPress is { Count: > 0 }) || (keysToRelease is { Count: > 0 }))
            {
                Win32SendInputNative.SendKeys(
                    keysToRelease ?? (IReadOnlyList<ushort>)Array.Empty<ushort>(),
                    keysToPress ?? (IReadOnlyList<ushort>)Array.Empty<ushort>());
            }
            if (leftMouseChange.HasValue) Win32SendInputNative.SendMouseButton(isLeft: true, down: leftMouseChange.Value);
            if (rightMouseChange.HasValue) Win32SendInputNative.SendMouseButton(isLeft: false, down: rightMouseChange.Value);
            if (mouseDx != 0 || mouseDy != 0) Win32SendInputNative.SendRelativeMouseMove(mouseDx, mouseDy);
        }
    }

    public BackendStatus GetStatus()
    {
        lock (_gate) { return _status; }
    }

    internal static void ApplyAxes(IXbox360Controller controller, ControllerState state, ControllerMappingProfile mapping)
    {
        short lx = 0, ly = 0, rx = 0, ry = 0;
        byte lt = 0, rt = 0;

        foreach (AxisMappingRule rule in mapping.AxisRules)
        {
            float val = state.AxisValue(rule.Source);
            if (MathF.Abs(val) < rule.DeadZone)
            {
                val = 0f;
            }

            if (rule.Source.IsSigned())
            {
                val = Math.Clamp(val * rule.Sensitivity, -1.0f, 1.0f);
                if (rule.Inverted) val = -val;
                // Note: Xbox Y axes are +Up / -Down, while DrivePad stick Y is -Up / +Down.
                if (rule.Source is DrivePadAxis.LeftStickY or DrivePadAxis.RightStickY)
                {
                    val = -val;
                }
                short quantized = (short)MathF.Round(val * 32767.0f, MidpointRounding.AwayFromZero);

                switch (rule.TargetHidAxis)
                {
                    case HidTargetAxis.X: lx = quantized; break;
                    case HidTargetAxis.Y: ly = quantized; break;
                    case HidTargetAxis.Rx: rx = quantized; break;
                    case HidTargetAxis.Ry: ry = quantized; break;
                }
            }
            else
            {
                val = Math.Clamp(val * rule.Sensitivity, 0.0f, 1.0f);
                if (rule.Inverted) val = 1.0f - val;
                byte triggerByte = (byte)MathF.Round(val * 255.0f, MidpointRounding.AwayFromZero);

                switch (rule.TargetHidAxis)
                {
                    case HidTargetAxis.Z: lt = triggerByte; break;
                    case HidTargetAxis.Rz: rt = triggerByte; break;
                    case HidTargetAxis.Slider when lt == 0: lt = triggerByte; break;
                    case HidTargetAxis.Dial when rt == 0: rt = triggerByte; break;
                }
            }
        }

        // Fallback so standard Xbox/PlayStation layouts on Android still drive LeftStickX and LT/RT
        // even when ETS2 mapping is active and steering/pedals are idle.
        if (lx == 0 && MathF.Abs(state.LeftStickX) > 0.02f)
        {
            lx = (short)MathF.Round(Math.Clamp(state.LeftStickX, -1.0f, 1.0f) * 32767.0f, MidpointRounding.AwayFromZero);
        }
        if (lt == 0 && state.LeftTrigger > 0.02f)
        {
            lt = (byte)MathF.Round(Math.Clamp(state.LeftTrigger, 0.0f, 1.0f) * 255.0f, MidpointRounding.AwayFromZero);
        }
        if (rt == 0 && state.RightTrigger > 0.02f)
        {
            rt = (byte)MathF.Round(Math.Clamp(state.RightTrigger, 0.0f, 1.0f) * 255.0f, MidpointRounding.AwayFromZero);
        }

        controller.SetAxisValue(Xbox360Axis.LeftThumbX, lx);
        controller.SetAxisValue(Xbox360Axis.LeftThumbY, ly);
        controller.SetAxisValue(Xbox360Axis.RightThumbX, rx);
        controller.SetAxisValue(Xbox360Axis.RightThumbY, ry);
        controller.SetSliderValue(Xbox360Slider.LeftTrigger, lt);
        controller.SetSliderValue(Xbox360Slider.RightTrigger, rt);
    }

    internal static void ApplyButtons(IXbox360Controller controller, ControllerState state, ControllerMappingProfile mapping)
    {
        controller.SetButtonState(Xbox360Button.A, state.IsPressed(DrivePadButton.A));
        controller.SetButtonState(Xbox360Button.B, state.IsPressed(DrivePadButton.B));
        controller.SetButtonState(Xbox360Button.X, state.IsPressed(DrivePadButton.X));
        controller.SetButtonState(Xbox360Button.Y, state.IsPressed(DrivePadButton.Y));
        controller.SetButtonState(Xbox360Button.LeftShoulder, state.IsPressed(DrivePadButton.Lb));
        controller.SetButtonState(Xbox360Button.RightShoulder, state.IsPressed(DrivePadButton.Rb));
        controller.SetButtonState(Xbox360Button.Back, state.IsPressed(DrivePadButton.Back));
        controller.SetButtonState(Xbox360Button.Start, state.IsPressed(DrivePadButton.Start));
        controller.SetButtonState(Xbox360Button.Guide, state.IsPressed(DrivePadButton.Guide));
        controller.SetButtonState(Xbox360Button.LeftThumb, state.IsPressed(DrivePadButton.L3));
        controller.SetButtonState(Xbox360Button.RightThumb, state.IsPressed(DrivePadButton.R3));

        bool up = state.DpadHat is 0 or 1 or 7;
        bool right = state.DpadHat is 1 or 2 or 3;
        bool down = state.DpadHat is 3 or 4 or 5;
        bool left = state.DpadHat is 5 or 6 or 7;

        controller.SetButtonState(Xbox360Button.Up, up);
        controller.SetButtonState(Xbox360Button.Right, right);
        controller.SetButtonState(Xbox360Button.Down, down);
        controller.SetButtonState(Xbox360Button.Left, left);
    }

    private void ResetToNeutralLocked()
    {
        if (_controller is null) return;
        try
        {
            _controller.ResetReport();
            _controller.SubmitReport();
        }
        catch
        {
            // Ignore errors on teardown
        }
    }

    private void CleanupHandles()
    {
        try { _controller?.Disconnect(); } catch { }
        try { _client?.Dispose(); } catch { }
        _controller = null;
        _client = null;
    }

    public void Dispose()
    {
        DisconnectAsync().GetAwaiter().GetResult();
    }
}
