import Foundation

public enum PacketDecodeError: Error, Sendable, Equatable {
    case invalidLength(Int)
    case invalidMagic(UInt8, UInt8)
    case unsupportedVersion(UInt8)
    case checksumMismatch(expected: UInt32, actual: UInt32)
}

/// Decoded real-time 48-byte UDP input frame.
public struct DrivePadInputPacket: Sendable, Equatable {
    public var flags: PacketFlags
    public var sessionId: UInt32
    public var sequence: UInt32
    public var timestampMicros: UInt64
    public var buttons: UInt32
    public var dpadHat: UInt8
    public var leftStickX: Float
    public var leftStickY: Float
    public var rightStickX: Float
    public var rightStickY: Float
    public var steering: Float
    public var accelerator: Float
    public var brake: Float
    public var leftTrigger: Float
    public var rightTrigger: Float

    public init(
        flags: PacketFlags = [],
        sessionId: UInt32 = 0,
        sequence: UInt32 = 0,
        timestampMicros: UInt64 = 0,
        buttons: UInt32 = 0,
        dpadHat: UInt8 = DrivePadProtocolConstants.dpadCentered,
        leftStickX: Float = 0,
        leftStickY: Float = 0,
        rightStickX: Float = 0,
        rightStickY: Float = 0,
        steering: Float = 0,
        accelerator: Float = 0,
        brake: Float = 0,
        leftTrigger: Float = 0,
        rightTrigger: Float = 0
    ) {
        self.flags = flags
        self.sessionId = sessionId
        self.sequence = sequence
        self.timestampMicros = timestampMicros
        self.buttons = buttons
        self.dpadHat = dpadHat
        self.leftStickX = leftStickX
        self.leftStickY = leftStickY
        self.rightStickX = rightStickX
        self.rightStickY = rightStickY
        self.steering = steering
        self.accelerator = accelerator
        self.brake = brake
        self.leftTrigger = leftTrigger
        self.rightTrigger = rightTrigger
    }

    public static let neutral = DrivePadInputPacket(flags: [.neutralReset])

    public func isPressed(_ button: DrivePadButton) -> Bool {
        (buttons & button.bitMask) != 0
    }

    public func axisValue(_ axis: DrivePadAxis) -> Float {
        switch axis {
        case .steering: return steering
        case .leftStickX: return leftStickX
        case .leftStickY: return leftStickY
        case .rightStickX: return rightStickX
        case .rightStickY: return rightStickY
        case .accelerator: return accelerator
        case .brake: return brake
        case .leftTrigger: return leftTrigger
        case .rightTrigger: return rightTrigger
        }
    }
}

/// Fast binary codec matching protocol/PROTOCOL.md bit-for-bit.
public enum DrivePadPacketCodec {
    private static let crcTable: [UInt32] = {
        (0..<256).map { index -> UInt32 in
            var c = UInt32(index)
            for _ in 0..<8 {
                if (c & 1) != 0 {
                    c = 0xEDB88320 ^ (c >> 1)
                } else {
                    c >>= 1
                }
            }
            return c
        }
    }()

    public static func crc32(_ bytes: UnsafeRawBufferPointer, count: Int) -> UInt32 {
        var crc: UInt32 = 0xFFFF_FFFF
        for i in 0..<count {
            let b = bytes[i]
            let idx = Int((crc ^ UInt32(b)) & 0xFF)
            crc = crcTable[idx] ^ (crc >> 8)
        }
        return crc ^ 0xFFFF_FFFF
    }

    @inline(__always)
    public static func quantizeSigned(_ value: Float) -> Int16 {
        let clamped = max(-1.0, min(1.0, value))
        return Int16((clamped * 32767.0).rounded())
    }

    @inline(__always)
    public static func dequantizeSigned(_ raw: Int16) -> Float {
        if raw == -32768 { return -1.0 }
        return max(-1.0, min(1.0, Float(raw) / 32767.0))
    }

    @inline(__always)
    public static func quantizeUnsigned(_ value: Float) -> UInt16 {
        let clamped = max(0.0, min(1.0, value))
        return UInt16((clamped * 65535.0).rounded())
    }

    @inline(__always)
    public static func dequantizeUnsigned(_ raw: UInt16) -> Float {
        max(0.0, min(1.0, Float(raw) / 65535.0))
    }

    public static func encode(_ packet: DrivePadInputPacket) -> Data {
        var data = Data(count: DrivePadProtocolConstants.packetSize)
        data.withUnsafeMutableBytes { raw in
            guard let ptr = raw.baseAddress?.assumingMemoryBound(to: UInt8.self) else { return }
            ptr[0] = DrivePadProtocolConstants.magicByte0
            ptr[1] = DrivePadProtocolConstants.magicByte1
            ptr[2] = DrivePadProtocolConstants.protocolVersion
            ptr[3] = packet.flags.rawValue

            writeUInt32LE(packet.sessionId, to: ptr, offset: 4)
            writeUInt32LE(packet.sequence, to: ptr, offset: 8)
            writeUInt64LE(packet.timestampMicros, to: ptr, offset: 12)
            writeUInt32LE(packet.buttons, to: ptr, offset: 20)
            ptr[24] = packet.dpadHat
            ptr[25] = 0

            writeInt16LE(quantizeSigned(packet.leftStickX), to: ptr, offset: 26)
            writeInt16LE(quantizeSigned(packet.leftStickY), to: ptr, offset: 28)
            writeInt16LE(quantizeSigned(packet.rightStickX), to: ptr, offset: 30)
            writeInt16LE(quantizeSigned(packet.rightStickY), to: ptr, offset: 32)
            writeInt16LE(quantizeSigned(packet.steering), to: ptr, offset: 34)

            writeUInt16LE(quantizeUnsigned(packet.accelerator), to: ptr, offset: 36)
            writeUInt16LE(quantizeUnsigned(packet.brake), to: ptr, offset: 38)
            writeUInt16LE(quantizeUnsigned(packet.leftTrigger), to: ptr, offset: 40)
            writeUInt16LE(quantizeUnsigned(packet.rightTrigger), to: ptr, offset: 42)

            let computedCrc = crc32(UnsafeRawBufferPointer(raw), count: 44)
            writeUInt32LE(computedCrc, to: ptr, offset: 44)
        }
        return data
    }

    public static func decode(_ data: Data) throws -> DrivePadInputPacket {
        guard data.count == DrivePadProtocolConstants.packetSize else {
            throw PacketDecodeError.invalidLength(data.count)
        }
        return try data.withUnsafeBytes { raw in
            guard let ptr = raw.baseAddress?.assumingMemoryBound(to: UInt8.self) else {
                throw PacketDecodeError.invalidLength(0)
            }
            guard ptr[0] == DrivePadProtocolConstants.magicByte0,
                  ptr[1] == DrivePadProtocolConstants.magicByte1 else {
                throw PacketDecodeError.invalidMagic(ptr[0], ptr[1])
            }
            let version = ptr[2]
            guard version == DrivePadProtocolConstants.protocolVersion else {
                throw PacketDecodeError.unsupportedVersion(version)
            }
            let expectedCrc = readUInt32LE(from: ptr, offset: 44)
            let actualCrc = crc32(raw, count: 44)
            guard expectedCrc == actualCrc else {
                throw PacketDecodeError.checksumMismatch(expected: expectedCrc, actual: actualCrc)
            }

            return DrivePadInputPacket(
                flags: PacketFlags(rawValue: ptr[3]),
                sessionId: readUInt32LE(from: ptr, offset: 4),
                sequence: readUInt32LE(from: ptr, offset: 8),
                timestampMicros: readUInt64LE(from: ptr, offset: 12),
                buttons: readUInt32LE(from: ptr, offset: 20),
                dpadHat: ptr[24],
                leftStickX: dequantizeSigned(readInt16LE(from: ptr, offset: 26)),
                leftStickY: dequantizeSigned(readInt16LE(from: ptr, offset: 28)),
                rightStickX: dequantizeSigned(readInt16LE(from: ptr, offset: 30)),
                rightStickY: dequantizeSigned(readInt16LE(from: ptr, offset: 32)),
                steering: dequantizeSigned(readInt16LE(from: ptr, offset: 34)),
                accelerator: dequantizeUnsigned(readUInt16LE(from: ptr, offset: 36)),
                brake: dequantizeUnsigned(readUInt16LE(from: ptr, offset: 38)),
                leftTrigger: dequantizeUnsigned(readUInt16LE(from: ptr, offset: 40)),
                rightTrigger: dequantizeUnsigned(readUInt16LE(from: ptr, offset: 42))
            )
        }
    }

    @inline(__always)
    private static func writeUInt16LE(_ v: UInt16, to ptr: UnsafeMutablePointer<UInt8>, offset: Int) {
        ptr[offset] = UInt8(v & 0xFF)
        ptr[offset + 1] = UInt8((v >> 8) & 0xFF)
    }

    @inline(__always)
    private static func writeInt16LE(_ v: Int16, to ptr: UnsafeMutablePointer<UInt8>, offset: Int) {
        writeUInt16LE(UInt16(bitPattern: v), to: ptr, offset: offset)
    }

    @inline(__always)
    private static func writeUInt32LE(_ v: UInt32, to ptr: UnsafeMutablePointer<UInt8>, offset: Int) {
        ptr[offset] = UInt8(v & 0xFF)
        ptr[offset + 1] = UInt8((v >> 8) & 0xFF)
        ptr[offset + 2] = UInt8((v >> 16) & 0xFF)
        ptr[offset + 3] = UInt8((v >> 24) & 0xFF)
    }

    @inline(__always)
    private static func writeUInt64LE(_ v: UInt64, to ptr: UnsafeMutablePointer<UInt8>, offset: Int) {
        for i in 0..<8 {
            ptr[offset + i] = UInt8((v >> (i * 8)) & 0xFF)
        }
    }

    @inline(__always)
    private static func readUInt16LE(from ptr: UnsafePointer<UInt8>, offset: Int) -> UInt16 {
        UInt16(ptr[offset]) | (UInt16(ptr[offset + 1]) << 8)
    }

    @inline(__always)
    private static func readInt16LE(from ptr: UnsafePointer<UInt8>, offset: Int) -> Int16 {
        Int16(bitPattern: readUInt16LE(from: ptr, offset: offset))
    }

    @inline(__always)
    private static func readUInt32LE(from ptr: UnsafePointer<UInt8>, offset: Int) -> UInt32 {
        UInt32(ptr[offset])
            | (UInt32(ptr[offset + 1]) << 8)
            | (UInt32(ptr[offset + 2]) << 16)
            | (UInt32(ptr[offset + 3]) << 24)
    }

    @inline(__always)
    private static func readUInt64LE(from ptr: UnsafePointer<UInt8>, offset: Int) -> UInt64 {
        var result: UInt64 = 0
        for i in 0..<8 {
            result |= UInt64(ptr[offset + i]) << (i * 8)
        }
        return result
    }
}
