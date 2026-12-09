using DrivePad.Protocol;

namespace DrivePad.Core.Models;

/// <summary>
/// Live snapshot of the latest validated controller state on Windows.
/// </summary>
public sealed record ControllerState(
    uint Buttons = 0,
    byte DpadHat = DrivePadProtocolConstants.DpadCentered,
    float LeftStickX = 0f,
    float LeftStickY = 0f,
    float RightStickX = 0f,
    float RightStickY = 0f,
    float Steering = 0f,
    float Accelerator = 0f,
    float Brake = 0f,
    float LeftTrigger = 0f,
    float RightTrigger = 0f,
    PacketFlags Flags = PacketFlags.NeutralReset,
    uint Sequence = 0,
    ulong TimestampMicros = 0,
    bool IsNeutralized = true)
{
    public static ControllerState Neutral { get; } = new();

    public static ControllerState FromPacket(in DrivePadInputPacket packet) => new(
        Buttons: packet.Buttons,
        DpadHat: packet.DpadHat,
        LeftStickX: packet.LeftStickX,
        LeftStickY: packet.LeftStickY,
        RightStickX: packet.RightStickX,
        RightStickY: packet.RightStickY,
        Steering: packet.Steering,
        Accelerator: packet.Accelerator,
        Brake: packet.Brake,
        LeftTrigger: packet.LeftTrigger,
        RightTrigger: packet.RightTrigger,
        Flags: packet.Flags,
        Sequence: packet.Sequence,
        TimestampMicros: packet.TimestampMicros,
        IsNeutralized: packet.Flags.HasFlag(PacketFlags.NeutralReset)
    );

    public bool IsPressed(DrivePadButton button) => (Buttons & button.BitMask()) != 0;

    public IReadOnlyList<DrivePadButton> ActiveButtons =>
        Enum.GetValues<DrivePadButton>().Where(IsPressed).ToList();

    public float AxisValue(DrivePadAxis axis) => axis switch
    {
        DrivePadAxis.Steering => Steering,
        DrivePadAxis.LeftStickX => LeftStickX,
        DrivePadAxis.LeftStickY => LeftStickY,
        DrivePadAxis.RightStickX => RightStickX,
        DrivePadAxis.RightStickY => RightStickY,
        DrivePadAxis.Accelerator => Accelerator,
        DrivePadAxis.Brake => Brake,
        DrivePadAxis.LeftTrigger => LeftTrigger,
        DrivePadAxis.RightTrigger => RightTrigger,
        _ => 0f
    };
}
