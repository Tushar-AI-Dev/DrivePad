using System.Text.Json.Serialization;
using DrivePad.Protocol;

namespace DrivePad.Core.Models;

[JsonConverter(typeof(JsonStringEnumConverter))]
public enum HidTargetAxis
{
    [JsonPropertyName("x")]
    X,
    [JsonPropertyName("y")]
    Y,
    [JsonPropertyName("z")]
    Z,
    [JsonPropertyName("rx")]
    Rx,
    [JsonPropertyName("ry")]
    Ry,
    [JsonPropertyName("rz")]
    Rz,
    [JsonPropertyName("slider")]
    Slider,
    [JsonPropertyName("dial")]
    Dial
}

public static class HidTargetAxisExtensions
{
    public static string DisplayName(this HidTargetAxis axis) => axis.ToString().ToUpperInvariant();
}

public sealed class AxisMappingRule
{
    public DrivePadAxis Source { get; set; }
    public HidTargetAxis TargetHidAxis { get; set; }
    public bool Inverted { get; set; }
    public float DeadZone { get; set; } = 0.02f;
    public float Sensitivity { get; set; } = 1.0f;

    public AxisMappingRule() { }

    public AxisMappingRule(
        DrivePadAxis source,
        HidTargetAxis targetHidAxis,
        bool inverted = false,
        float deadZone = 0.02f,
        float sensitivity = 1.0f)
    {
        Source = source;
        TargetHidAxis = targetHidAxis;
        Inverted = inverted;
        DeadZone = deadZone;
        Sensitivity = sensitivity;
    }
}

public sealed class ButtonMappingRule
{
    public DrivePadButton Source { get; set; }
    public int HidButtonIndex { get; set; } // 1..32
    public ushort? VirtualKeyCode { get; set; }
    public string KeyLabel { get; set; } = string.Empty;

    public ButtonMappingRule() { }

    public ButtonMappingRule(
        DrivePadButton source,
        int hidButtonIndex,
        ushort? virtualKeyCode = null,
        string keyLabel = "")
    {
        Source = source;
        HidButtonIndex = hidButtonIndex;
        VirtualKeyCode = virtualKeyCode;
        KeyLabel = keyLabel;
    }
}

public sealed class ControllerMappingProfile
{
    public string Id { get; set; } = string.Empty;
    public string Name { get; set; } = string.Empty;
    public string Description { get; set; } = string.Empty;
    public List<AxisMappingRule> AxisRules { get; set; } = new();
    public List<ButtonMappingRule> ButtonRules { get; set; } = new();

    // Win32 SendInput keyboard & mouse bridge options (Win32 Virtual-Key codes)
    public ushort SteerLeftKeyCode { get; set; } = 0x41;   // A
    public ushort SteerRightKeyCode { get; set; } = 0x44;  // D
    public ushort ThrottleKeyCode { get; set; } = 0x57;    // W
    public ushort BrakeKeyCode { get; set; } = 0x53;       // S
    public bool MouseSteeringEnabled { get; set; } = false;
    public float MouseSteeringSensitivity { get; set; } = 10.0f;
    public int MouseHalfLockPixels { get; set; } = 180;
    public bool RightStickMouseLookEnabled { get; set; } = true;
    public float RightStickMouseSensitivity { get; set; } = 10.0f;
    public float RightStickDeadZone { get; set; } = 0.012f;
    public bool TriggersAsMouseClicks { get; set; } = true;
    public bool AnalogPwmSteering { get; set; } = false;
    public bool ForwardExtraButtonsAsKeyboard { get; set; } = true;
    public bool DesktopMouseMode { get; set; } = false;

    public static ControllerMappingProfile CreateEts2Default() => new()
    {
        Id = "ets2_default",
        Name = "ETS2 Truck Simulator",
        Description = "Maps continuous steering, throttle, brake pedals, and truck cockpit controls.",
        AxisRules = new List<AxisMappingRule>
        {
            new(DrivePadAxis.Steering, HidTargetAxis.X),
            new(DrivePadAxis.LeftStickY, HidTargetAxis.Y),
            new(DrivePadAxis.RightStickX, HidTargetAxis.Rx),
            new(DrivePadAxis.RightStickY, HidTargetAxis.Ry),
            new(DrivePadAxis.Accelerator, HidTargetAxis.Rz),
            new(DrivePadAxis.Brake, HidTargetAxis.Z),
            new(DrivePadAxis.LeftTrigger, HidTargetAxis.Slider),
            new(DrivePadAxis.RightTrigger, HidTargetAxis.Dial)
        },
        ButtonRules = CreateDefaultButtonRules()
    };

    public static ControllerMappingProfile CreateForzaRacing() => new()
    {
        Id = "forza_default",
        Name = "Forza Horizon / Motorsport",
        Description = "Tuned for Forza racing: smooth progressive steering, analog triggers, handbrake, shift +/-, clutch, rewind, photo & telemetry.",
        AnalogPwmSteering = true,
        TriggersAsMouseClicks = false,
        ForwardExtraButtonsAsKeyboard = true,
        RightStickMouseLookEnabled = true,
        RightStickMouseSensitivity = 9.0f,
        RightStickDeadZone = 0.012f,
        AxisRules = new List<AxisMappingRule>
        {
            new(DrivePadAxis.Steering, HidTargetAxis.X, deadZone: 0.01f, sensitivity: 1.05f),
            new(DrivePadAxis.LeftStickY, HidTargetAxis.Y),
            new(DrivePadAxis.RightStickX, HidTargetAxis.Rx),
            new(DrivePadAxis.RightStickY, HidTargetAxis.Ry),
            new(DrivePadAxis.Accelerator, HidTargetAxis.Rz, deadZone: 0.01f, sensitivity: 1.05f),
            new(DrivePadAxis.Brake, HidTargetAxis.Z, deadZone: 0.01f, sensitivity: 1.05f),
            new(DrivePadAxis.LeftTrigger, HidTargetAxis.Slider),
            new(DrivePadAxis.RightTrigger, HidTargetAxis.Dial)
        },
        ButtonRules = CreateForzaButtonRules()
    };

    public static ControllerMappingProfile CreateTouchpadMouse() => new()
    {
        Id = "touchpad_mouse",
        Name = "Laptop Touchpad & Mouse",
        Description = "Controls the Windows cursor directly from DrivePad Touchpad with tap/right-click & arrow keys (works even while ViGEmBus is active).",
        DesktopMouseMode = true,
        RightStickMouseLookEnabled = true,
        RightStickMouseSensitivity = 15.0f,
        RightStickDeadZone = 0.008f,
        TriggersAsMouseClicks = true,
        AnalogPwmSteering = false,
        MouseSteeringEnabled = false,
        ForwardExtraButtonsAsKeyboard = false,
        AxisRules = new List<AxisMappingRule>
        {
            new(DrivePadAxis.RightStickX, HidTargetAxis.Rx, deadZone: 0.008f, sensitivity: 1.0f),
            new(DrivePadAxis.RightStickY, HidTargetAxis.Ry, deadZone: 0.008f, sensitivity: 1.0f),
            new(DrivePadAxis.LeftTrigger, HidTargetAxis.Z),
            new(DrivePadAxis.RightTrigger, HidTargetAxis.Rz)
        },
        ButtonRules = CreateDefaultButtonRules()
    };

    public static ControllerMappingProfile CreateStandardGamepad() => new()
    {
        Id = "standard_gamepad",
        Name = "Standard Universal Gamepad",
        Description = "Standard dual-stick Xbox/PlayStation compatible axis & button layout.",
        AxisRules = new List<AxisMappingRule>
        {
            new(DrivePadAxis.LeftStickX, HidTargetAxis.X),
            new(DrivePadAxis.LeftStickY, HidTargetAxis.Y),
            new(DrivePadAxis.RightStickX, HidTargetAxis.Rx),
            new(DrivePadAxis.RightStickY, HidTargetAxis.Ry),
            new(DrivePadAxis.LeftTrigger, HidTargetAxis.Z),
            new(DrivePadAxis.RightTrigger, HidTargetAxis.Rz)
        },
        ButtonRules = CreateDefaultButtonRules()
    };

    public static List<ButtonMappingRule> CreateDefaultButtonRules() => new()
    {
        new(DrivePadButton.A, 1, 0x0D, "Enter"),
        new(DrivePadButton.B, 2, 0x1B, "Escape"),
        new(DrivePadButton.X, 3, 0x45, "E"),
        new(DrivePadButton.Y, 4, 0x20, "Space"),
        new(DrivePadButton.Lb, 5, 0xA0, "LShift (Gear-)"),
        new(DrivePadButton.Rb, 6, 0xA2, "LCtrl (Gear+)"),
        new(DrivePadButton.Back, 7, 0x4D, "M (Map)"),
        new(DrivePadButton.Start, 8, 0x1B, "Esc"),
        new(DrivePadButton.Guide, 9, 0x31, "1"),
        new(DrivePadButton.L3, 10, null, "None"),
        new(DrivePadButton.R3, 11, null, "None"),
        new(DrivePadButton.EngineStartStop, 12, 0x45, "E (Engine)"),
        new(DrivePadButton.IndicatorLeft, 13, 0xDB, "[ (Left Blinker)"),
        new(DrivePadButton.IndicatorRight, 14, 0xDD, "] (Right Blinker)"),
        new(DrivePadButton.HazardLights, 15, 0x46, "F (Hazard)"),
        new(DrivePadButton.Headlights, 16, 0x4C, "L (Lights)"),
        new(DrivePadButton.Horn, 17, 0x48, "H (Horn)"),
        new(DrivePadButton.Wipers, 18, 0x50, "P (Wipers)"),
        new(DrivePadButton.CruiseControl, 19, 0x43, "C (Cruise)"),
        new(DrivePadButton.CameraCycle, 20, 0x31, "1 (Camera)"),
        new(DrivePadButton.ParkingBrake, 21, 0x20, "Space (Park)"),
        new(DrivePadButton.Handbrake, 22, 0x42, "B (Brake)"),
        new(DrivePadButton.EngineBrake, 23, 0x42, "B (Eng Brake)"),
        new(DrivePadButton.RetarderUp, 24, 0xDE, "' (Retarder+)"),
        new(DrivePadButton.RetarderDown, 25, 0xBA, "; (Retarder-)"),
        new(DrivePadButton.LookLeft, 26, 0x34, "4 (Look L)"),
        new(DrivePadButton.LookRight, 27, 0x36, "6 (Look R)"),
        new(DrivePadButton.DashboardNav, 28, 0x49, "I (Dashboard)"),
        new(DrivePadButton.VehicleReset, 29, 0x72, "F3 (Reset)"),
        new(DrivePadButton.Custom1, 30, 0x54, "T (Trailer)"),
        new(DrivePadButton.Custom2, 31, 0x4F, "O (Beacon)"),
        new(DrivePadButton.Custom3, 32, 0x56, "V (Diff Lock)")
    };

    public static List<ButtonMappingRule> CreateForzaButtonRules() => new()
    {
        new(DrivePadButton.A, 1, 0x20, "Space (Handbrake)"),
        new(DrivePadButton.B, 2, 0x45, "E (Shift +)"),
        new(DrivePadButton.X, 3, 0x51, "Q (Shift -)"),
        new(DrivePadButton.Y, 4, 0x52, "R (Rewind)"),
        new(DrivePadButton.Lb, 5, 0xA0, "LShift (Clutch)"),
        new(DrivePadButton.Rb, 6, 0x43, "C (Camera)"),
        new(DrivePadButton.Back, 7, 0x4D, "M (Map)"),
        new(DrivePadButton.Start, 8, 0x1B, "Esc (Pause)"),
        new(DrivePadButton.Guide, 9, 0x09, "Tab"),
        new(DrivePadButton.L3, 10, null, "None"),
        new(DrivePadButton.R3, 11, 0x48, "H (Horn)"),
        new(DrivePadButton.EngineStartStop, 12, 0x45, "E"),
        new(DrivePadButton.IndicatorLeft, 13, 0xDB, "["),
        new(DrivePadButton.IndicatorRight, 14, 0xDD, "]"),
        new(DrivePadButton.HazardLights, 15, 0x46, "F"),
        new(DrivePadButton.Headlights, 16, 0x4C, "L (Lights)"),
        new(DrivePadButton.Horn, 17, 0x48, "H (Horn)"),
        new(DrivePadButton.Wipers, 18, 0x50, "P"),
        new(DrivePadButton.CruiseControl, 19, 0x43, "C"),
        new(DrivePadButton.CameraCycle, 20, 0x43, "C (Camera)"),
        new(DrivePadButton.ParkingBrake, 21, 0x20, "Space"),
        new(DrivePadButton.Handbrake, 22, 0x20, "Space (Handbrake)"),
        new(DrivePadButton.EngineBrake, 23, 0x51, "Q"),
        new(DrivePadButton.RetarderUp, 24, 0x45, "E"),
        new(DrivePadButton.RetarderDown, 25, 0x51, "Q"),
        new(DrivePadButton.LookLeft, 26, 0x25, "Left Arrow"),
        new(DrivePadButton.LookRight, 27, 0x27, "Right Arrow"),
        new(DrivePadButton.DashboardNav, 28, 0x54, "T (Telemetry)"),
        new(DrivePadButton.VehicleReset, 29, 0x52, "R (Rewind)"),
        new(DrivePadButton.Custom1, 30, 0x46, "F (Look Back)"),
        new(DrivePadButton.Custom2, 31, 0x50, "P (Photo Mode)"),
        new(DrivePadButton.Custom3, 32, null, "Custom 3")
    };
}
