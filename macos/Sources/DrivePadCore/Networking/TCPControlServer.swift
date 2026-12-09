import Foundation
import Network
import os
import DrivePadProtocol

public enum ControlServerEvent: Sendable {
    case devicePaired(ConnectedAndroidDevice)
    case deviceLayoutUpdated(deviceId: String, layout: LayoutSyncPayload)
    case devicePingMeasured(deviceId: String, rttMs: Double)
    case deviceDisconnected(deviceId: String, reason: String)
    case pairingRejected(deviceName: String, reason: String)
}

/// Reliable TCP server handling pairing, PIN verification, RTT ping/pong, and layout sync.
public final class TCPControlServer: @unchecked Sendable {
    public typealias EventHandler = @Sendable (ControlServerEvent) -> Void

    private let queue = DispatchQueue(label: "com.drivepad.tcp-control", qos: .utility)
    private let lock = OSAllocatedUnfairLock(initialState: State())
    private var listener: NWListener?

    private struct PeerSession {
        let connection: NWConnection
        var buffer: Data = Data()
        var deviceId: String?
        var sessionId: UInt32?
    }

    private struct State {
        var tcpPort: UInt16 = DrivePadProtocolConstants.defaultTcpPort
        var udpPort: UInt16 = DrivePadProtocolConstants.defaultUdpPort
        var requirePin: Bool = true
        var pairingPin: String = "482910"
        var hostName: String = Host.current().localizedName ?? "Mac Companion"
        var peers: [ObjectIdentifier: PeerSession] = [:]
        var eventHandler: EventHandler?
    }

    public init() {}

    public func setEventHandler(_ handler: @escaping EventHandler) {
        lock.withLock { $0.eventHandler = handler }
    }

    public func updateConfiguration(udpPort: UInt16, requirePin: Bool, pairingPin: String) {
        lock.withLock {
            $0.udpPort = udpPort
            $0.requirePin = requirePin
            $0.pairingPin = pairingPin
        }
    }

    public func start(port: UInt16, advertiseBonjour: Bool) throws {
        stop()

        let params = NWParameters.tcp
        params.allowLocalEndpointReuse = true
        guard let nwPort = NWEndpoint.Port(rawValue: port) else {
            throw NSError(domain: "DrivePadTCP", code: 1, userInfo: [NSLocalizedDescriptionKey: "Invalid TCP port \(port)"])
        }

        let newListener = try NWListener(using: params, on: nwPort)
        if advertiseBonjour {
            let hostName = lock.withLock { $0.hostName }
            newListener.service = NWListener.Service(
                name: hostName,
                type: DrivePadProtocolConstants.bonjourServiceType
            )
        }

        lock.withLock { $0.tcpPort = port }

        newListener.newConnectionHandler = { [weak self] conn in
            self?.accept(conn)
        }
        newListener.start(queue: queue)
        self.listener = newListener
    }

    public func stop() {
        let connections = lock.withLock { state -> [NWConnection] in
            let conns = state.peers.values.map(\.connection)
            state.peers.removeAll()
            return conns
        }
        connections.forEach { $0.cancel() }
        listener?.cancel()
        listener = nil
    }

    public func disconnectDevice(deviceId: String) {
        let conn = lock.withLock { state -> NWConnection? in
            for (key, peer) in state.peers where peer.deviceId == deviceId {
                state.peers.removeValue(forKey: key)
                return peer.connection
            }
            return nil
        }
        if let conn {
            send(.disconnect(DisconnectPayload(reason: "host_disconnected")), on: conn)
            conn.cancel()
        }
    }

    private func accept(_ connection: NWConnection) {
        let key = ObjectIdentifier(connection)
        lock.withLock {
            $0.peers[key] = PeerSession(connection: connection)
        }
        connection.stateUpdateHandler = { [weak self] newState in
            switch newState {
            case .failed, .cancelled:
                self?.removePeer(key: key, reason: "connection_closed")
            default:
                break
            }
        }
        connection.start(queue: queue)
        receiveLoop(for: connection, key: key)
    }

    private func removePeer(key: ObjectIdentifier, reason: String) {
        let removed = lock.withLock { state -> (String?, EventHandler?) in
            let peer = state.peers.removeValue(forKey: key)
            return (peer?.deviceId, state.eventHandler)
        }
        if let deviceId = removed.0 {
            removed.1?(.deviceDisconnected(deviceId: deviceId, reason: reason))
        }
    }

    private func receiveLoop(for connection: NWConnection, key: ObjectIdentifier) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, isComplete, error in
            guard let self else { return }
            if let data, !data.isEmpty {
                self.processReceivedData(data, key: key, connection: connection)
            }
            if isComplete || error != nil {
                connection.cancel()
                self.removePeer(key: key, reason: error?.localizedDescription ?? "eof")
            } else {
                self.receiveLoop(for: connection, key: key)
            }
        }
    }

    private func processReceivedData(_ data: Data, key: ObjectIdentifier, connection: NWConnection) {
        let messages: [ControlMessage] = lock.withLock { state in
            guard var peer = state.peers[key] else { return [] }
            peer.buffer.append(data)
            let decoded = (try? ControlFrameCodec.decodeFrames(from: &peer.buffer)) ?? []
            state.peers[key] = peer
            return decoded
        }

        for msg in messages {
            handleMessage(msg, key: key, connection: connection)
        }
    }

    private func handleMessage(_ message: ControlMessage, key: ObjectIdentifier, connection: NWConnection) {
        switch message {
        case .pairRequest(let req):
            let config = lock.withLock { ($0.requirePin, $0.pairingPin, $0.udpPort, $0.hostName, $0.eventHandler) }
            if config.0 && req.pin != config.1 {
                let resp = PairResponsePayload(
                    accepted: false,
                    sessionId: 0,
                    udpPort: config.2,
                    hostName: config.3,
                    reason: "Invalid pairing PIN"
                )
                send(.pairResponse(resp), on: connection)
                config.4?(.pairingRejected(deviceName: req.deviceName, reason: "Invalid PIN"))
                return
            }

            let sessionId = UInt32.random(in: 1...UInt32.max)
            let remoteAddr = extractRemoteHost(from: connection)
            let device = ConnectedAndroidDevice(
                deviceId: req.deviceId,
                deviceName: req.deviceName,
                deviceModel: req.deviceModel,
                osVersion: req.osVersion,
                remoteAddress: remoteAddr,
                sessionId: sessionId
            )

            lock.withLock { state in
                if var peer = state.peers[key] {
                    peer.deviceId = req.deviceId
                    peer.sessionId = sessionId
                    state.peers[key] = peer
                }
            }

            let resp = PairResponsePayload(
                accepted: true,
                sessionId: sessionId,
                udpPort: config.2,
                hostName: config.3,
                reason: nil
            )
            send(.pairResponse(resp), on: connection)
            config.4?(.devicePaired(device))

        case .ping(let ping):
            let nowMicros = UInt64(DispatchTime.now().uptimeNanoseconds / 1_000)
            let pong = PongPayload(clientTimeMicros: ping.clientTimeMicros, serverTimeMicros: nowMicros)
            send(.pong(pong), on: connection)

        case .pong(let pong):
            let nowMicros = UInt64(DispatchTime.now().uptimeNanoseconds / 1_000)
            let rttMs = Double(nowMicros &- pong.clientTimeMicros) / 1000.0
            let info = lock.withLock { ($0.peers[key]?.deviceId, $0.eventHandler) }
            if let deviceId = info.0 {
                info.1?(.devicePingMeasured(deviceId: deviceId, rttMs: max(0, rttMs)))
            }

        case .layoutSync(let payload):
            let info = lock.withLock { ($0.peers[key]?.deviceId, $0.eventHandler) }
            if let deviceId = info.0 {
                info.1?(.deviceLayoutUpdated(deviceId: deviceId, layout: payload))
            }

        case .disconnect(let payload):
            removePeer(key: key, reason: payload.reason)
            connection.cancel()

        case .pairResponse:
            break
        }
    }

    private func send(_ message: ControlMessage, on connection: NWConnection) {
        guard let data = try? ControlFrameCodec.encode(message) else { return }
        connection.send(content: data, completion: .contentProcessed { _ in })
    }

    private func extractRemoteHost(from connection: NWConnection) -> String {
        if case let .hostPort(host, _) = connection.endpoint {
            return "\(host)"
        }
        return "Wi-Fi Peer"
    }
}
