import Foundation
import os
import DrivePadProtocol

/// Non-intrusive diagnostic backend that receives and validates all controller packets
/// without injecting virtual HID or keyboard events into macOS.
public final class MonitorOnlyBackend: ControllerBackend, @unchecked Sendable {
    public let id = "monitor_only"
    public let displayName = "Monitor Only (No OS Injection)"
    public let summary = "Validates packets and feeds the live Input Monitor without emitting OS controller events."
    public let capabilities = BackendCapability(
        supportsAnalogAxes: true,
        exposesSystemGamepad: false,
        requiresEntitlement: nil,
        requiresAccessibility: false
    )

    private let lock = OSAllocatedUnfairLock(initialState: BackendStatus.disconnected)

    public init() {}

    public func connect() async {
        lock.withLock { $0 = .active(detail: "Monitoring live packets (OS event injection disabled)") }
    }

    public func disconnect() async {
        lock.withLock { $0 = .disconnected }
    }

    public func setButton(_ button: DrivePadButton, pressed: Bool) {}
    public func setAxis(_ axis: DrivePadAxis, value: Float) {}
    public func updateState(_ state: ControllerState, mapping: ControllerMappingProfile) {}

    public func getStatus() -> BackendStatus {
        lock.withLock { $0 }
    }
}
