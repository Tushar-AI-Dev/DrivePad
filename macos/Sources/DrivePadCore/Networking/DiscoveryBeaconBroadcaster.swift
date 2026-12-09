import Foundation
import Darwin
import DrivePadProtocol

/// Broadcasts lightweight JSON discovery beacons over UDP so Android devices on the same Wi-Fi LAN
/// discover the macOS Companion even if mDNS/Bonjour multicast is restricted.
public final class DiscoveryBeaconBroadcaster: @unchecked Sendable {
    private let queue = DispatchQueue(label: "com.drivepad.discovery-beacon", qos: .utility)
    private var timer: DispatchSourceTimer?
    private var socketFD: Int32 = -1
    private let hostId: String

    public init(hostId: String = UUID().uuidString) {
        self.hostId = hostId
    }

    public func start(
        discoveryPort: UInt16,
        tcpPort: UInt16,
        udpPort: UInt16,
        requiresPin: Bool
    ) {
        stop()
        queue.async { [weak self] in
            self?.setupAndRun(
                discoveryPort: discoveryPort,
                tcpPort: tcpPort,
                udpPort: udpPort,
                requiresPin: requiresPin
            )
        }
    }

    public func stop() {
        queue.async { [weak self] in
            self?.timer?.cancel()
            self?.timer = nil
            if let fd = self?.socketFD, fd >= 0 {
                close(fd)
                self?.socketFD = -1
            }
        }
    }

    private func setupAndRun(
        discoveryPort: UInt16,
        tcpPort: UInt16,
        udpPort: UInt16,
        requiresPin: Bool
    ) {
        let fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        guard fd >= 0 else { return }
        var broadcastEnable: Int32 = 1
        setsockopt(fd, SOL_SOCKET, SO_BROADCAST, &broadcastEnable, socklen_t(MemoryLayout<Int32>.size))
        self.socketFD = fd

        let hostName = Host.current().localizedName ?? "MacBook"
        let beacon = DiscoveryBeacon(
            hostId: hostId,
            hostName: hostName,
            tcpPort: tcpPort,
            udpPort: udpPort,
            requiresPin: requiresPin
        )
        guard let payload = try? JSONEncoder().encode(beacon) else { return }

        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: .milliseconds(1500))
        timer.setEventHandler { [weak self] in
            self?.sendBroadcast(fd: fd, port: discoveryPort, payload: payload)
        }
        timer.resume()
        self.timer = timer
    }

    private func sendBroadcast(fd: Int32, port: UInt16, payload: Data) {
        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = port.bigEndian
        addr.sin_addr = in_addr(s_addr: INADDR_BROADCAST)

        payload.withUnsafeBytes { raw in
            guard let base = raw.baseAddress else { return }
            withUnsafePointer(to: &addr) { ptr in
                ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPtr in
                    _ = sendto(fd, base, payload.count, 0, sockPtr, socklen_t(MemoryLayout<sockaddr_in>.size))
                }
            }
        }
    }
}
