import Foundation
import Darwin
import os
import DrivePadProtocol

/// Modular backend that forwards validated 48-byte DrivePad UDP frames to 127.0.0.1:47805
/// where the official SCS Input SDK plugin (`drivepad_ets2.dll`) inside ETS2's `bin/win_x64/plugins/`
/// exposes a generic bindable device ("DrivePad Virtual Wheel") with exact -1.0..+1.0 steering.
public final class ETS2PluginRelayBackend: ControllerBackend, @unchecked Sendable {
    public let id = "ets2_plugin_relay"
    public let displayName = "ETS2 SCS Plugin Relay (drivepad_ets2.dll)"
    public let summary = "Sends exact float steering, pedals, and 32 buttons over localhost UDP 47805 to drivepad_ets2.dll inside ETS2 (no Apple entitlement needed)."
    public let capabilities = BackendCapability(
        supportsAnalogAxes: true,
        exposesSystemGamepad: false,
        requiresEntitlement: nil,
        requiresAccessibility: false
    )

    public static let pluginUdpPort: UInt16 = 47805

    private let lock = OSAllocatedUnfairLock(initialState: InternalState())

    private struct InternalState {
        var status: BackendStatus = .disconnected
        var socketFD: Int32 = -1
        var targetAddr = sockaddr_in()
        var currentState: ControllerState = .neutral
        var currentMapping: ControllerMappingProfile = .ets2Default
        var localSeq: UInt32 = 1
        var packetsForwarded: UInt64 = 0
    }

    public init() {}

    public func connect() async {
        let fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        guard fd >= 0 else {
            lock.withLock {
                $0.status = .error("Failed to create UDP relay socket")
            }
            return
        }

        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = Self.pluginUdpPort.bigEndian
        inet_pton(AF_INET, "127.0.0.1", &addr.sin_addr)
        let targetAddr = addr

        lock.withLock { s in
            if s.socketFD >= 0 {
                close(s.socketFD)
            }
            s.socketFD = fd
            s.targetAddr = targetAddr
            s.packetsForwarded = 0
            s.status = .active(detail: "Relaying analog steering & pedals to 127.0.0.1:\(Self.pluginUdpPort) (drivepad_ets2.dll)")
        }
    }

    public func disconnect() async {
        sendNeutralFrame()
        lock.withLock { s in
            if s.socketFD >= 0 {
                close(s.socketFD)
                s.socketFD = -1
            }
            s.currentState = .neutral
            s.status = .disconnected
        }
    }

    public func setButton(_ button: DrivePadButton, pressed: Bool) {
        let (state, mapping) = lock.withLock { s -> (ControllerState, ControllerMappingProfile) in
            if pressed {
                s.currentState.buttons |= button.bitMask
            } else {
                s.currentState.buttons &= ~button.bitMask
            }
            return (s.currentState, s.currentMapping)
        }
        updateState(state, mapping: mapping)
    }

    public func setAxis(_ axis: DrivePadAxis, value: Float) {
        let (state, mapping) = lock.withLock { s -> (ControllerState, ControllerMappingProfile) in
            switch axis {
            case .steering: s.currentState.steering = value
            case .leftStickX: s.currentState.leftStickX = value
            case .leftStickY: s.currentState.leftStickY = value
            case .rightStickX: s.currentState.rightStickX = value
            case .rightStickY: s.currentState.rightStickY = value
            case .accelerator: s.currentState.accelerator = value
            case .brake: s.currentState.brake = value
            case .leftTrigger: s.currentState.leftTrigger = value
            case .rightTrigger: s.currentState.rightTrigger = value
            }
            return (s.currentState, s.currentMapping)
        }
        updateState(state, mapping: mapping)
    }

    public func updateState(_ state: ControllerState, mapping: ControllerMappingProfile) {
        let packetInfo = lock.withLock { s -> (Int32, sockaddr_in, DrivePadInputPacket)? in
            s.currentState = state
            s.currentMapping = mapping
            guard s.status.isReady, s.socketFD >= 0 else { return nil }

            let seq = s.localSeq
            s.localSeq &+= 1
            s.packetsForwarded &+= 1

            let pkt = DrivePadInputPacket(
                flags: state.isNeutralized ? [.neutralReset] : state.flags,
                sessionId: 0,
                sequence: seq,
                timestampMicros: state.timestampMicros,
                buttons: state.buttons,
                dpadHat: state.dpadHat,
                leftStickX: state.leftStickX,
                leftStickY: state.leftStickY,
                rightStickX: state.rightStickX,
                rightStickY: state.rightStickY,
                steering: state.steering,
                accelerator: state.accelerator,
                brake: state.brake,
                leftTrigger: state.leftTrigger,
                rightTrigger: state.rightTrigger
            )
            return (s.socketFD, s.targetAddr, pkt)
        }

        guard let (fd, addr, pkt) = packetInfo else { return }
        let bytes = DrivePadPacketCodec.encode(pkt)
        sendPacket(bytes, fd: fd, addr: addr)
    }

    public func getStatus() -> BackendStatus {
        lock.withLock { $0.status }
    }

    private func sendNeutralFrame() {
        let info = lock.withLock { s -> (Int32, sockaddr_in, UInt32)? in
            guard s.socketFD >= 0 else { return nil }
            let seq = s.localSeq
            s.localSeq &+= 1
            return (s.socketFD, s.targetAddr, seq)
        }
        guard let (fd, addr, seq) = info else { return }
        let neutral = DrivePadInputPacket(flags: [.neutralReset], sequence: seq)
        sendPacket(DrivePadPacketCodec.encode(neutral), fd: fd, addr: addr)
    }

    private func sendPacket(_ data: Data, fd: Int32, addr: sockaddr_in) {
        var target = addr
        data.withUnsafeBytes { raw in
            guard let base = raw.baseAddress else { return }
            withUnsafePointer(to: &target) { ptr in
                ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPtr in
                    _ = sendto(fd, base, data.count, 0, sockPtr, socklen_t(MemoryLayout<sockaddr_in>.size))
                }
            }
        }
    }
}
