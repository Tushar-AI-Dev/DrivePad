import Foundation
import Network
import os
import DrivePadProtocol

/// Receives 48-byte UDP input packets on a dedicated high-priority queue, validates CRC & sequence,
/// tracks packet rate/jitter/loss, and emits validated `ControllerState` frames.
public final class UDPInputReceiver: @unchecked Sendable {
    public typealias StateHandler = @Sendable (ControllerState, NetworkDiagnostics) -> Void

    private let queue = DispatchQueue(label: "com.drivepad.udp-receiver", qos: .userInteractive)
    private let lock = OSAllocatedUnfairLock(initialState: InternalState())
    private var listener: NWListener?
    private var watchdogTimer: DispatchSourceTimer?

    private struct InternalState {
        var port: UInt16 = DrivePadProtocolConstants.defaultUdpPort
        var expectedSessionId: UInt32? = nil
        var staleTimeoutMs: Int = 350
        var neutralizeOnDisconnect: Bool = true
        var hasReceivedFirstPacket: Bool = false
        var lastSequence: UInt32 = 0
        var diagnostics = NetworkDiagnostics()
        var currentState: ControllerState = .neutral
        var rateWindowStart: ContinuousClock.Instant = .now
        var rateWindowCount: UInt64 = 0
        var lastInterArrivalMs: Double? = nil
        var lastArrivalInstant: ContinuousClock.Instant? = nil
        var stateHandler: StateHandler?
    }

    public init() {}

    public func setStateHandler(_ handler: @escaping StateHandler) {
        lock.withLock { $0.stateHandler = handler }
    }

    public func setExpectedSessionId(_ sessionId: UInt32?) {
        lock.withLock {
            $0.expectedSessionId = sessionId
            $0.hasReceivedFirstPacket = false
        }
    }

    public func updateWatchdogSettings(staleTimeoutMs: Int, neutralizeOnDisconnect: Bool) {
        lock.withLock {
            $0.staleTimeoutMs = max(100, staleTimeoutMs)
            $0.neutralizeOnDisconnect = neutralizeOnDisconnect
        }
    }

    public func start(port: UInt16) throws {
        stop()

        let params = NWParameters.udp
        params.allowLocalEndpointReuse = true
        guard let nwPort = NWEndpoint.Port(rawValue: port) else {
            throw NSError(domain: "DrivePadUDP", code: 1, userInfo: [NSLocalizedDescriptionKey: "Invalid UDP port \(port)"])
        }

        let newListener = try NWListener(using: params, on: nwPort)
        lock.withLock {
            $0.port = port
            $0.hasReceivedFirstPacket = false
            $0.rateWindowStart = .now
            $0.rateWindowCount = 0
        }

        newListener.newConnectionHandler = { [weak self] connection in
            self?.handleConnection(connection)
        }
        newListener.start(queue: queue)
        self.listener = newListener
        startWatchdog()
    }

    public func stop() {
        watchdogTimer?.cancel()
        watchdogTimer = nil
        listener?.cancel()
        listener = nil
        forceNeutralize(reasonStale: false)
    }

    /// Directly injects raw UDP packet bytes (used by loopback integration tests and diagnostics).
    public func ingestPacketData(_ data: Data) {
        let now = ContinuousClock.Instant.now
        let nowDate = Date()

        do {
            let packet = try DrivePadPacketCodec.decode(data)
            let result: (ControllerState, NetworkDiagnostics, StateHandler?)? = lock.withLock { state in
                if let expected = state.expectedSessionId, packet.sessionId != 0, packet.sessionId != expected {
                    state.diagnostics.invalidPackets += 1
                    return nil
                }

                if state.hasReceivedFirstPacket {
                    let delta = Int32(bitPattern: packet.sequence &- state.lastSequence)
                    if delta <= 0 {
                        state.diagnostics.packetsDroppedOutOfOrder += 1
                        return nil
                    }
                    if delta > 1 {
                        state.diagnostics.packetsLost += UInt64(delta - 1)
                    }
                } else {
                    state.hasReceivedFirstPacket = true
                }

                state.lastSequence = packet.sequence
                state.diagnostics.packetsReceived += 1
                state.diagnostics.lastSequence = packet.sequence
                state.diagnostics.lastPacketReceivedAt = nowDate
                state.diagnostics.lastPacketHex = data.prefix(24).map { String(format: "%02X", $0) }.joined(separator: " ")

                // Packet rate & inter-arrival jitter calculation
                state.rateWindowCount += 1
                let elapsed = state.rateWindowStart.duration(to: now)
                let elapsedSec = Double(elapsed.components.seconds) + Double(elapsed.components.attoseconds) / 1e18
                if elapsedSec >= 0.5 {
                    state.diagnostics.packetRateHz = Double(state.rateWindowCount) / elapsedSec
                    state.rateWindowStart = now
                    state.rateWindowCount = 0
                }

                if let prevArrival = state.lastArrivalInstant {
                    let inter = prevArrival.duration(to: now)
                    let interMs = Double(inter.components.seconds) * 1000.0 + Double(inter.components.attoseconds) / 1e15
                    if let prevInterMs = state.lastInterArrivalMs {
                        let diff = abs(interMs - prevInterMs)
                        state.diagnostics.jitterMs = state.diagnostics.jitterMs * 0.85 + diff * 0.15
                    }
                    state.lastInterArrivalMs = interMs
                }
                state.lastArrivalInstant = now

                let nextState = ControllerState(packet: packet)
                state.currentState = nextState
                return (nextState, state.diagnostics, state.stateHandler)
            }

            if let (nextState, diag, handler) = result {
                handler?(nextState, diag)
            }
        } catch PacketDecodeError.checksumMismatch {
            lock.withLock { $0.diagnostics.crcErrors += 1 }
        } catch {
            lock.withLock { $0.diagnostics.invalidPackets += 1 }
        }
    }

    public func snapshot() -> (ControllerState, NetworkDiagnostics) {
        lock.withLock { ($0.currentState, $0.diagnostics) }
    }

    public func updateEstimatedLatency(rttMs: Double) {
        lock.withLock {
            $0.diagnostics.estimatedLatencyMs = rttMs / 2.0
        }
    }

    public func forceNeutralize(reasonStale: Bool) {
        let emitted: (ControllerState, NetworkDiagnostics, StateHandler?)? = lock.withLock { state in
            if reasonStale {
                state.diagnostics.staleTimeouts += 1
            }
            guard !state.currentState.isNeutralized else { return nil }
            state.currentState = .neutral
            return (.neutral, state.diagnostics, state.stateHandler)
        }
        if let (s, d, handler) = emitted {
            handler?(s, d)
        }
    }

    private func handleConnection(_ connection: NWConnection) {
        connection.start(queue: queue)
        receiveLoop(on: connection)
    }

    private func receiveLoop(on connection: NWConnection) {
        connection.receiveMessage { [weak self] content, _, _, error in
            if let data = content, !data.isEmpty {
                self?.ingestPacketData(data)
            }
            if error == nil {
                self?.receiveLoop(on: connection)
            } else {
                connection.cancel()
            }
        }
    }

    private func startWatchdog() {
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + .milliseconds(100), repeating: .milliseconds(50))
        timer.setEventHandler { [weak self] in
            guard let self else { return }
            let now = ContinuousClock.Instant.now
            let shouldNeutralize = self.lock.withLock { state -> Bool in
                guard state.neutralizeOnDisconnect,
                      !state.currentState.isNeutralized,
                      let lastArrival = state.lastArrivalInstant else {
                    return false
                }
                let elapsed = lastArrival.duration(to: now)
                let elapsedMs = Double(elapsed.components.seconds) * 1000.0 + Double(elapsed.components.attoseconds) / 1e15
                return elapsedMs >= Double(state.staleTimeoutMs)
            }
            if shouldNeutralize {
                self.forceNeutralize(reasonStale: true)
            }
        }
        timer.resume()
        self.watchdogTimer = timer
    }
}
