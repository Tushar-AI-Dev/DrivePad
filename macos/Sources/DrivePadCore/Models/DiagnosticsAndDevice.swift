import Foundation

public struct NetworkDiagnostics: Sendable, Equatable {
    public var packetsReceived: UInt64 = 0
    public var packetsDroppedOutOfOrder: UInt64 = 0
    public var packetsLost: UInt64 = 0
    public var crcErrors: UInt64 = 0
    public var invalidPackets: UInt64 = 0
    public var staleTimeouts: UInt64 = 0
    public var packetRateHz: Double = 0
    public var estimatedLatencyMs: Double = 0
    public var jitterMs: Double = 0
    public var lastSequence: UInt32 = 0
    public var lastPacketReceivedAt: Date?
    public var lastPacketHex: String = ""

    public init() {}

    public var packetLossPercentage: Double {
        let totalExpected = packetsReceived + packetsLost
        guard totalExpected > 0 else { return 0 }
        return (Double(packetsLost) / Double(totalExpected)) * 100.0
    }
}

public struct ConnectedAndroidDevice: Identifiable, Codable, Sendable, Equatable {
    public var id: String { deviceId }
    public let deviceId: String
    public var deviceName: String
    public var deviceModel: String
    public var osVersion: String
    public var remoteAddress: String
    public var sessionId: UInt32
    public var activeLayoutName: String
    public var activePresetId: String
    public var connectedAt: Date
    public var lastSeenAt: Date
    public var isOnline: Bool
    public var rttMs: Double?

    public init(
        deviceId: String,
        deviceName: String,
        deviceModel: String,
        osVersion: String,
        remoteAddress: String,
        sessionId: UInt32,
        activeLayoutName: String = "ETS2 Truck Simulator",
        activePresetId: String = "ets2",
        connectedAt: Date = Date(),
        lastSeenAt: Date = Date(),
        isOnline: Bool = true,
        rttMs: Double? = nil
    ) {
        self.deviceId = deviceId
        self.deviceName = deviceName
        self.deviceModel = deviceModel
        self.osVersion = osVersion
        self.remoteAddress = remoteAddress
        self.sessionId = sessionId
        self.activeLayoutName = activeLayoutName
        self.activePresetId = activePresetId
        self.connectedAt = connectedAt
        self.lastSeenAt = lastSeenAt
        self.isOnline = isOnline
        self.rttMs = rttMs
    }
}

public struct CompanionServerSettings: Codable, Sendable, Equatable {
    public var udpPort: UInt16 = 47800
    public var discoveryPort: UInt16 = 47801
    public var tcpPort: UInt16 = 47802
    public var enableBonjour: Bool = true
    public var enableUdpBroadcastBeacon: Bool = true
    public var requirePairingPin: Bool = true
    public var pairingPin: String = "482910"
    public var staleInputTimeoutMs: Int = 350
    public var neutralizeOnDisconnect: Bool = true
    public var selectedBackendId: String = "cgevent_bridge"
    public var selectedMappingProfileId: String = "ets2_default"
    public var snoozedUpdateVersion: String? = nil
    public var snoozedUpdateUntilEpoch: Double? = nil

    public init() {}

    enum CodingKeys: String, CodingKey {
        case udpPort, discoveryPort, tcpPort
        case enableBonjour, enableUdpBroadcastBeacon, requirePairingPin, pairingPin
        case staleInputTimeoutMs, neutralizeOnDisconnect
        case selectedBackendId, selectedMappingProfileId
        case snoozedUpdateVersion, snoozedUpdateUntilEpoch
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        udpPort = try c.decodeIfPresent(UInt16.self, forKey: .udpPort) ?? 47800
        discoveryPort = try c.decodeIfPresent(UInt16.self, forKey: .discoveryPort) ?? 47801
        tcpPort = try c.decodeIfPresent(UInt16.self, forKey: .tcpPort) ?? 47802
        enableBonjour = try c.decodeIfPresent(Bool.self, forKey: .enableBonjour) ?? true
        enableUdpBroadcastBeacon = try c.decodeIfPresent(Bool.self, forKey: .enableUdpBroadcastBeacon) ?? true
        requirePairingPin = try c.decodeIfPresent(Bool.self, forKey: .requirePairingPin) ?? true
        pairingPin = try c.decodeIfPresent(String.self, forKey: .pairingPin) ?? "482910"
        staleInputTimeoutMs = try c.decodeIfPresent(Int.self, forKey: .staleInputTimeoutMs) ?? 350
        neutralizeOnDisconnect = try c.decodeIfPresent(Bool.self, forKey: .neutralizeOnDisconnect) ?? true
        selectedBackendId = try c.decodeIfPresent(String.self, forKey: .selectedBackendId) ?? "cgevent_bridge"
        selectedMappingProfileId = try c.decodeIfPresent(String.self, forKey: .selectedMappingProfileId) ?? "ets2_default"
        snoozedUpdateVersion = try c.decodeIfPresent(String.self, forKey: .snoozedUpdateVersion)
        snoozedUpdateUntilEpoch = try c.decodeIfPresent(Double.self, forKey: .snoozedUpdateUntilEpoch)
    }
}
