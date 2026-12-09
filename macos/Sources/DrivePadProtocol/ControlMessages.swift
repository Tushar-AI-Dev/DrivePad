import Foundation

/// UDP broadcast beacon sent by macOS Companion so Android devices discover it without hardcoded IPs.
public struct DiscoveryBeacon: Codable, Sendable, Equatable {
    public var protocolName: String
    public var version: Int
    public var hostId: String
    public var hostName: String
    public var tcpPort: UInt16
    public var udpPort: UInt16
    public var requiresPin: Bool

    enum CodingKeys: String, CodingKey {
        case protocolName = "protocol"
        case version
        case hostId
        case hostName
        case tcpPort
        case udpPort
        case requiresPin
    }

    public init(
        protocolName: String = "drivepad",
        version: Int = 1,
        hostId: String,
        hostName: String,
        tcpPort: UInt16,
        udpPort: UInt16,
        requiresPin: Bool
    ) {
        self.protocolName = protocolName
        self.version = version
        self.hostId = hostId
        self.hostName = hostName
        self.tcpPort = tcpPort
        self.udpPort = udpPort
        self.requiresPin = requiresPin
    }
}

/// Reliable TCP control messages framed with a 4-byte big-endian UInt32 length header.
public enum ControlMessage: Codable, Sendable, Equatable {
    case pairRequest(PairRequestPayload)
    case pairResponse(PairResponsePayload)
    case ping(PingPayload)
    case pong(PongPayload)
    case layoutSync(LayoutSyncPayload)
    case disconnect(DisconnectPayload)

    private enum TypeKey: String, CodingKey {
        case type
    }

    private enum MessageType: String, Codable {
        case pairRequest = "pair_request"
        case pairResponse = "pair_response"
        case ping
        case pong
        case layoutSync = "layout_sync"
        case disconnect
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: TypeKey.self)
        let type = try container.decode(MessageType.self, forKey: .type)
        let single = try decoder.singleValueContainer()
        switch type {
        case .pairRequest:
            self = .pairRequest(try single.decode(PairRequestPayload.self))
        case .pairResponse:
            self = .pairResponse(try single.decode(PairResponsePayload.self))
        case .ping:
            self = .ping(try single.decode(PingPayload.self))
        case .pong:
            self = .pong(try single.decode(PongPayload.self))
        case .layoutSync:
            self = .layoutSync(try single.decode(LayoutSyncPayload.self))
        case .disconnect:
            self = .disconnect(try single.decode(DisconnectPayload.self))
        }
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .pairRequest(let payload):
            let typed = TypedEnvelope(type: .pairRequest, payload: payload)
            try container.encode(typed)
        case .pairResponse(let payload):
            try container.encode(TypedEnvelope(type: .pairResponse, payload: payload))
        case .ping(let payload):
            try container.encode(TypedEnvelope(type: .ping, payload: payload))
        case .pong(let payload):
            try container.encode(TypedEnvelope(type: .pong, payload: payload))
        case .layoutSync(let payload):
            try container.encode(TypedEnvelope(type: .layoutSync, payload: payload))
        case .disconnect(let payload):
            try container.encode(TypedEnvelope(type: .disconnect, payload: payload))
        }
    }

    private struct TypedEnvelope<Payload: Codable>: Encodable {
        let type: MessageType
        let payload: Payload

        func encode(to encoder: Encoder) throws {
            try payload.encode(to: encoder)
            var container = encoder.container(keyedBy: TypeKey.self)
            try container.encode(type, forKey: .type)
        }
    }
}

public struct PairRequestPayload: Codable, Sendable, Equatable {
    public var deviceId: String
    public var deviceName: String
    public var deviceModel: String
    public var osVersion: String
    public var pin: String?

    public init(deviceId: String, deviceName: String, deviceModel: String, osVersion: String, pin: String? = nil) {
        self.deviceId = deviceId
        self.deviceName = deviceName
        self.deviceModel = deviceModel
        self.osVersion = osVersion
        self.pin = pin
    }
}

public struct PairResponsePayload: Codable, Sendable, Equatable {
    public var accepted: Bool
    public var sessionId: UInt32
    public var udpPort: UInt16
    public var hostName: String
    public var reason: String?

    public init(accepted: Bool, sessionId: UInt32, udpPort: UInt16, hostName: String, reason: String? = nil) {
        self.accepted = accepted
        self.sessionId = sessionId
        self.udpPort = udpPort
        self.hostName = hostName
        self.reason = reason
    }
}

public struct PingPayload: Codable, Sendable, Equatable {
    public var clientTimeMicros: UInt64

    public init(clientTimeMicros: UInt64) {
        self.clientTimeMicros = clientTimeMicros
    }
}

public struct PongPayload: Codable, Sendable, Equatable {
    public var clientTimeMicros: UInt64
    public var serverTimeMicros: UInt64

    public init(clientTimeMicros: UInt64, serverTimeMicros: UInt64) {
        self.clientTimeMicros = clientTimeMicros
        self.serverTimeMicros = serverTimeMicros
    }
}

public struct LayoutSyncPayload: Codable, Sendable, Equatable {
    public var layoutId: String
    public var layoutName: String
    public var presetId: String

    public init(layoutId: String, layoutName: String, presetId: String) {
        self.layoutId = layoutId
        self.layoutName = layoutName
        self.presetId = presetId
    }
}

public struct DisconnectPayload: Codable, Sendable, Equatable {
    public var reason: String

    public init(reason: String) {
        self.reason = reason
    }
}

public enum ControlFrameCodec {
    public static let maxPayloadBytes = 1_048_576

    public static func encode(_ message: ControlMessage) throws -> Data {
        let jsonData = try JSONEncoder().encode(message)
        var frame = Data(capacity: 4 + jsonData.count)
        var lengthBE = UInt32(jsonData.count).bigEndian
        withUnsafeBytes(of: &lengthBE) { frame.append(contentsOf: $0) }
        frame.append(jsonData)
        return frame
    }

    public static func decodeFrames(from buffer: inout Data) throws -> [ControlMessage] {
        var messages: [ControlMessage] = []
        let decoder = JSONDecoder()
        while buffer.count >= 4 {
            let length = buffer.withUnsafeBytes { raw -> UInt32 in
                let b0 = UInt32(raw[0]) << 24
                let b1 = UInt32(raw[1]) << 16
                let b2 = UInt32(raw[2]) << 8
                let b3 = UInt32(raw[3])
                return b0 | b1 | b2 | b3
            }
            guard length <= maxPayloadBytes else {
                buffer.removeAll()
                throw NSError(domain: "DrivePadControl", code: 1, userInfo: [NSLocalizedDescriptionKey: "Frame exceeds max payload size"])
            }
            let totalNeeded = 4 + Int(length)
            guard buffer.count >= totalNeeded else { break }
            let jsonSlice = buffer.subdata(in: 4..<totalNeeded)
            buffer.removeSubrange(0..<totalNeeded)
            let msg = try decoder.decode(ControlMessage.self, from: jsonSlice)
            messages.append(msg)
        }
        return messages
    }
}
