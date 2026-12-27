using System.Text.Json.Serialization;

namespace DrivePad.Protocol;

/// <summary>
/// Constants and button bitmask definitions shared across Android, macOS, and Windows.
/// </summary>
public static class DrivePadProtocolConstants
{
    public const byte MagicByte0 = 0x44; // 'D'
    public const byte MagicByte1 = 0x50; // 'P'
    public const byte ProtocolVersion = 1;
    public const int PacketSize = 48;
    public const ushort DefaultUdpPort = 47800;
    public const ushort DefaultDiscoveryPort = 47801;
    public const ushort DefaultTcpPort = 47802;
    public const string BonjourServiceType = "_drivepad._tcp";
    public const byte DpadCentered = 0x0F;
}

[Flags]
public enum PacketFlags : byte
{
    None = 0,
    NeutralReset = 1 << 0,
    SteeringActive = 1 << 1,
    GyroActive = 1 << 2,
    Heartbeat = 1 << 3,
    TouchpadActive = 1 << 4
}

/// <summary>
/// Logical digital button identifiers matching bit indices 0..31 in the 48-byte packet.
/// </summary>
public enum DrivePadButton : int
{
    A = 0,
    B = 1,
    X = 2,
    Y = 3,
    Lb = 4,
    Rb = 5,
    Back = 6,
    Start = 7,
    Guide = 8,
    L3 = 9,
    R3 = 10,
    EngineStartStop = 11,
    IndicatorLeft = 12,
    IndicatorRight = 13,
    HazardLights = 14,
    Headlights = 15,
    Horn = 16,
    Wipers = 17,
    CruiseControl = 18,
    CameraCycle = 19,
    ParkingBrake = 20,
    Handbrake = 21,
    EngineBrake = 22,
    RetarderUp = 23,
    RetarderDown = 24,
    LookLeft = 25,
    LookRight = 26,
    DashboardNav = 27,
    VehicleReset = 28,
    Custom1 = 29,
    Custom2 = 30,
    Custom3 = 31
}

public static class DrivePadButtonExtensions
{
    public static uint BitMask(this DrivePadButton button) => 1u << (int)button;

    public static string DisplayName(this DrivePadButton button) => button switch
    {
        DrivePadButton.A => "A / Cross",
        DrivePadButton.B => "B / Circle",
        DrivePadButton.X => "X / Square",
        DrivePadButton.Y => "Y / Triangle",
        DrivePadButton.Lb => "LB / Gear Down",
        DrivePadButton.Rb => "RB / Gear Up",
        DrivePadButton.Back => "Back / View",
        DrivePadButton.Start => "Start / Menu",
        DrivePadButton.Guide => "Guide",
        DrivePadButton.L3 => "L3",
        DrivePadButton.R3 => "R3",
        DrivePadButton.EngineStartStop => "Engine Start/Stop",
        DrivePadButton.IndicatorLeft => "Left Indicator",
        DrivePadButton.IndicatorRight => "Right Indicator",
        DrivePadButton.HazardLights => "Hazard Lights",
        DrivePadButton.Headlights => "Headlights",
        DrivePadButton.Horn => "Horn",
        DrivePadButton.Wipers => "Wipers",
        DrivePadButton.CruiseControl => "Cruise Control",
        DrivePadButton.CameraCycle => "Camera",
        DrivePadButton.ParkingBrake => "Parking Brake",
        DrivePadButton.Handbrake => "Handbrake",
        DrivePadButton.EngineBrake => "Engine Brake",
        DrivePadButton.RetarderUp => "Retarder +",
        DrivePadButton.RetarderDown => "Retarder -",
        DrivePadButton.LookLeft => "Look Left",
        DrivePadButton.LookRight => "Look Right",
        DrivePadButton.DashboardNav => "Dashboard Nav",
        DrivePadButton.VehicleReset => "Vehicle Reset",
        DrivePadButton.Custom1 => "Custom 1",
        DrivePadButton.Custom2 => "Custom 2",
        DrivePadButton.Custom3 => "Custom 3",
        _ => button.ToString()
    };
}

[JsonConverter(typeof(JsonStringEnumConverter))]
public enum DrivePadAxis
{
    [JsonPropertyName("steering")]
    Steering,
    [JsonPropertyName("leftStickX")]
    LeftStickX,
    [JsonPropertyName("leftStickY")]
    LeftStickY,
    [JsonPropertyName("rightStickX")]
    RightStickX,
    [JsonPropertyName("rightStickY")]
    RightStickY,
    [JsonPropertyName("accelerator")]
    Accelerator,
    [JsonPropertyName("brake")]
    Brake,
    [JsonPropertyName("leftTrigger")]
    LeftTrigger,
    [JsonPropertyName("rightTrigger")]
    RightTrigger
}

public static class DrivePadAxisExtensions
{
    public static string DisplayName(this DrivePadAxis axis) => axis switch
    {
        DrivePadAxis.Steering => "Steering Wheel",
        DrivePadAxis.LeftStickX => "Left Stick X",
        DrivePadAxis.LeftStickY => "Left Stick Y",
        DrivePadAxis.RightStickX => "Right Stick X",
        DrivePadAxis.RightStickY => "Right Stick Y",
        DrivePadAxis.Accelerator => "Accelerator Pedal",
        DrivePadAxis.Brake => "Brake Pedal",
        DrivePadAxis.LeftTrigger => "Left Trigger (LT)",
        DrivePadAxis.RightTrigger => "Right Trigger (RT)",
        _ => axis.ToString()
    };

    public static bool IsSigned(this DrivePadAxis axis) => axis switch
    {
        DrivePadAxis.Steering or DrivePadAxis.LeftStickX or DrivePadAxis.LeftStickY
            or DrivePadAxis.RightStickX or DrivePadAxis.RightStickY => true,
        _ => false
    };
}
