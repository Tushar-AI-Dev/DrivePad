using System.Buffers.Binary;

namespace DrivePad.Protocol;

public enum PacketDecodeFailureReason
{
    InvalidLength,
    InvalidMagic,
    UnsupportedVersion,
    ChecksumMismatch
}

public sealed class PacketDecodeException : Exception
{
    public PacketDecodeFailureReason Reason { get; }
    public uint? ExpectedCrc { get; }
    public uint? ActualCrc { get; }

    public PacketDecodeException(PacketDecodeFailureReason reason, string message, uint? expectedCrc = null, uint? actualCrc = null)
        : base(message)
    {
        Reason = reason;
        ExpectedCrc = expectedCrc;
        ActualCrc = actualCrc;
    }
}

/// <summary>
/// Decoded real-time 48-byte UDP input frame.
/// </summary>
public readonly record struct DrivePadInputPacket(
    PacketFlags Flags = PacketFlags.None,
    uint SessionId = 0,
    uint Sequence = 0,
    ulong TimestampMicros = 0,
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
    float RightTrigger = 0f)
{
    public static DrivePadInputPacket Neutral => new(Flags: PacketFlags.NeutralReset);

    public bool IsPressed(DrivePadButton button) => (Buttons & button.BitMask()) != 0;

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

/// <summary>
/// Fast binary codec matching protocol/PROTOCOL.md bit-for-bit.
/// </summary>
public static class DrivePadPacketCodec
{
    private static readonly uint[] CrcTable = BuildCrcTable();

    private static uint[] BuildCrcTable()
    {
        var table = new uint[256];
        for (uint i = 0; i < 256; i++)
        {
            uint c = i;
            for (int bit = 0; bit < 8; bit++)
            {
                c = (c & 1) != 0 ? (0xEDB88320u ^ (c >> 1)) : (c >> 1);
            }
            table[i] = c;
        }
        return table;
    }

    public static uint ComputeCrc32(ReadOnlySpan<byte> data)
    {
        uint crc = 0xFFFF_FFFFu;
        for (int i = 0; i < data.Length; i++)
        {
            byte b = data[i];
            uint idx = (crc ^ b) & 0xFFu;
            crc = CrcTable[idx] ^ (crc >> 8);
        }
        return crc ^ 0xFFFF_FFFFu;
    }

    public static short QuantizeSigned(float value)
    {
        float clamped = Math.Clamp(value, -1.0f, 1.0f);
        return (short)MathF.Round(clamped * 32767.0f, MidpointRounding.AwayFromZero);
    }

    public static float DequantizeSigned(short raw)
    {
        if (raw == short.MinValue) return -1.0f;
        return Math.Clamp(raw / 32767.0f, -1.0f, 1.0f);
    }

    public static ushort QuantizeUnsigned(float value)
    {
        float clamped = Math.Clamp(value, 0.0f, 1.0f);
        return (ushort)MathF.Round(clamped * 65535.0f, MidpointRounding.AwayFromZero);
    }

    public static float DequantizeUnsigned(ushort raw)
    {
        return Math.Clamp(raw / 65535.0f, 0.0f, 1.0f);
    }

    public static byte[] Encode(in DrivePadInputPacket packet)
    {
        var buffer = new byte[DrivePadProtocolConstants.PacketSize];
        EncodeInto(packet, buffer);
        return buffer;
    }

    public static void EncodeInto(in DrivePadInputPacket packet, Span<byte> destination)
    {
        if (destination.Length < DrivePadProtocolConstants.PacketSize)
        {
            throw new ArgumentException($"Destination buffer must be at least {DrivePadProtocolConstants.PacketSize} bytes.", nameof(destination));
        }

        destination[0] = DrivePadProtocolConstants.MagicByte0;
        destination[1] = DrivePadProtocolConstants.MagicByte1;
        destination[2] = DrivePadProtocolConstants.ProtocolVersion;
        destination[3] = (byte)packet.Flags;

        BinaryPrimitives.WriteUInt32LittleEndian(destination.Slice(4, 4), packet.SessionId);
        BinaryPrimitives.WriteUInt32LittleEndian(destination.Slice(8, 4), packet.Sequence);
        BinaryPrimitives.WriteUInt64LittleEndian(destination.Slice(12, 8), packet.TimestampMicros);
        BinaryPrimitives.WriteUInt32LittleEndian(destination.Slice(20, 4), packet.Buttons);
        destination[24] = packet.DpadHat;
        destination[25] = 0;

        BinaryPrimitives.WriteInt16LittleEndian(destination.Slice(26, 2), QuantizeSigned(packet.LeftStickX));
        BinaryPrimitives.WriteInt16LittleEndian(destination.Slice(28, 2), QuantizeSigned(packet.LeftStickY));
        BinaryPrimitives.WriteInt16LittleEndian(destination.Slice(30, 2), QuantizeSigned(packet.RightStickX));
        BinaryPrimitives.WriteInt16LittleEndian(destination.Slice(32, 2), QuantizeSigned(packet.RightStickY));
        BinaryPrimitives.WriteInt16LittleEndian(destination.Slice(34, 2), QuantizeSigned(packet.Steering));

        BinaryPrimitives.WriteUInt16LittleEndian(destination.Slice(36, 2), QuantizeUnsigned(packet.Accelerator));
        BinaryPrimitives.WriteUInt16LittleEndian(destination.Slice(38, 2), QuantizeUnsigned(packet.Brake));
        BinaryPrimitives.WriteUInt16LittleEndian(destination.Slice(40, 2), QuantizeUnsigned(packet.LeftTrigger));
        BinaryPrimitives.WriteUInt16LittleEndian(destination.Slice(42, 2), QuantizeUnsigned(packet.RightTrigger));

        uint crc = ComputeCrc32(destination[..44]);
        BinaryPrimitives.WriteUInt32LittleEndian(destination.Slice(44, 4), crc);
    }

    public static DrivePadInputPacket Decode(ReadOnlySpan<byte> data)
    {
        if (data.Length != DrivePadProtocolConstants.PacketSize)
        {
            throw new PacketDecodeException(
                PacketDecodeFailureReason.InvalidLength,
                $"Invalid packet length: {data.Length}");
        }

        if (data[0] != DrivePadProtocolConstants.MagicByte0 || data[1] != DrivePadProtocolConstants.MagicByte1)
        {
            throw new PacketDecodeException(
                PacketDecodeFailureReason.InvalidMagic,
                $"Invalid magic bytes: 0x{data[0]:X2} 0x{data[1]:X2}");
        }

        byte version = data[2];
        if (version != DrivePadProtocolConstants.ProtocolVersion)
        {
            throw new PacketDecodeException(
                PacketDecodeFailureReason.UnsupportedVersion,
                $"Unsupported protocol version: {version}");
        }

        uint expectedCrc = BinaryPrimitives.ReadUInt32LittleEndian(data.Slice(44, 4));
        uint actualCrc = ComputeCrc32(data[..44]);
        if (expectedCrc != actualCrc)
        {
            throw new PacketDecodeException(
                PacketDecodeFailureReason.ChecksumMismatch,
                $"CRC-32 mismatch: expected=0x{expectedCrc:X8} actual=0x{actualCrc:X8}",
                expectedCrc,
                actualCrc);
        }

        return new DrivePadInputPacket(
            Flags: (PacketFlags)data[3],
            SessionId: BinaryPrimitives.ReadUInt32LittleEndian(data.Slice(4, 4)),
            Sequence: BinaryPrimitives.ReadUInt32LittleEndian(data.Slice(8, 4)),
            TimestampMicros: BinaryPrimitives.ReadUInt64LittleEndian(data.Slice(12, 8)),
            Buttons: BinaryPrimitives.ReadUInt32LittleEndian(data.Slice(20, 4)),
            DpadHat: data[24],
            LeftStickX: DequantizeSigned(BinaryPrimitives.ReadInt16LittleEndian(data.Slice(26, 2))),
            LeftStickY: DequantizeSigned(BinaryPrimitives.ReadInt16LittleEndian(data.Slice(28, 2))),
            RightStickX: DequantizeSigned(BinaryPrimitives.ReadInt16LittleEndian(data.Slice(30, 2))),
            RightStickY: DequantizeSigned(BinaryPrimitives.ReadInt16LittleEndian(data.Slice(32, 2))),
            Steering: DequantizeSigned(BinaryPrimitives.ReadInt16LittleEndian(data.Slice(34, 2))),
            Accelerator: DequantizeUnsigned(BinaryPrimitives.ReadUInt16LittleEndian(data.Slice(36, 2))),
            Brake: DequantizeUnsigned(BinaryPrimitives.ReadUInt16LittleEndian(data.Slice(38, 2))),
            LeftTrigger: DequantizeUnsigned(BinaryPrimitives.ReadUInt16LittleEndian(data.Slice(40, 2))),
            RightTrigger: DequantizeUnsigned(BinaryPrimitives.ReadUInt16LittleEndian(data.Slice(42, 2)))
        );
    }
}
