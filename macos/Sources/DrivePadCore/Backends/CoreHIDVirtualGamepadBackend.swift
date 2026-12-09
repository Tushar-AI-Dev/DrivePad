import Foundation
import CoreHID
import os
import DrivePadProtocol

/// Virtual USB HID Gamepad backend using Apple's CoreHID `HIDVirtualDevice` (macOS 15+).
/// Requires the Apple-restricted entitlement `com.apple.developer.hid.virtual.device`.
/// Never fakes readiness: if macOS denies creation, reports `.unavailable` with remediation steps.
public final class CoreHIDVirtualGamepadBackend: ControllerBackend, @unchecked Sendable {
    public let id = "corehid_virtual_gamepad"
    public let displayName = "CoreHID Virtual Gamepad"
    public let summary = "Kernel-level virtual HID Gamepad exposed to macOS, GCController, SDL, and GameHub."
    public let capabilities = BackendCapability(
        supportsAnalogAxes: true,
        exposesSystemGamepad: true,
        requiresEntitlement: "com.apple.developer.hid.virtual.device",
        requiresAccessibility: false
    )

    private let lock = OSAllocatedUnfairLock(initialState: InternalState())
    private var virtualDevice: HIDVirtualDevice?
    private var delegateHandler: VirtualDeviceDelegateImpl?

    private struct InternalState {
        var status: BackendStatus = .disconnected
        var currentState: ControllerState = .neutral
        var currentMapping: ControllerMappingProfile = .ets2Default
        var latestReport: Data = HIDGamepadDescriptor.buildReport(state: .neutral, mapping: .ets2Default)
    }

    public init() {}

    public func connect() async {
        lock.withLock { $0.status = .initializing }

        let properties = HIDVirtualDevice.Properties(
            descriptor: HIDGamepadDescriptor.descriptorData,
            vendorID: 0x045E,          // Standard gamepad-compatible VID/PID metadata for broad SDL/GameHub recognition
            productID: 0x02FD,
            transport: .usb,
            product: "DrivePad Virtual Gamepad",
            manufacturer: "DrivePad",
            modelNumber: "DP-V1",
            versionNumber: 1,
            serialNumber: "DRIVEPAD-0001"
        )

        guard let device = HIDVirtualDevice(properties: properties) else {
            lock.withLock {
                $0.status = .unavailable(
                    reason: "macOS denied virtual HID device creation (missing signed com.apple.developer.hid.virtual.device entitlement).",
                    remediation: "Sign DrivePad Companion.app with an Apple Developer provisioning profile granted com.apple.developer.hid.virtual.device, or use CGEvent Bridge for keyboard/mouse testing."
                )
            }
            return
        }

        let delegate = VirtualDeviceDelegateImpl { [weak self] in
            self?.lock.withLock { $0.latestReport } ?? Data(count: HIDGamepadDescriptor.reportLength)
        }

        self.virtualDevice = device
        self.delegateHandler = delegate
        await device.activate(delegate: delegate)

        lock.withLock {
            $0.status = .active(detail: "CoreHID virtual gamepad active (VID 0x045E / PID 0x02FD)")
        }

        let initialReport = lock.withLock { $0.latestReport }
        try? await device.dispatchInputReport(data: initialReport, timestamp: .now)
    }

    public func disconnect() async {
        if let device = virtualDevice {
            let neutralReport = HIDGamepadDescriptor.buildReport(state: .neutral, mapping: .ets2Default)
            try? await device.dispatchInputReport(data: neutralReport, timestamp: .now)
        }
        virtualDevice = nil
        delegateHandler = nil
        lock.withLock {
            $0.currentState = .neutral
            $0.latestReport = HIDGamepadDescriptor.buildReport(state: .neutral, mapping: .ets2Default)
            $0.status = .disconnected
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
        let report = HIDGamepadDescriptor.buildReport(state: state, mapping: mapping)
        let isReady = lock.withLock { s -> Bool in
            s.currentState = state
            s.currentMapping = mapping
            s.latestReport = report
            return s.status.isReady
        }
        guard isReady, let device = virtualDevice else { return }

        Task {
            do {
                try await device.dispatchInputReport(data: report, timestamp: .now)
            } catch {
                lock.withLock {
                    $0.status = .error("Report dispatch failed: \(error.localizedDescription)")
                }
            }
        }
    }

    public func getStatus() -> BackendStatus {
        lock.withLock { $0.status }
    }
}

private final class VirtualDeviceDelegateImpl: HIDVirtualDeviceDelegate {
    private let reportProvider: @Sendable () -> Data

    init(reportProvider: @escaping @Sendable () -> Data) {
        self.reportProvider = reportProvider
    }

    func hidVirtualDevice(
        _ device: HIDVirtualDevice,
        receivedSetReportRequestOfType type: HIDReportType,
        id: HIDReportID?,
        data: Data
    ) async throws {
        // Output/feature reports (e.g. rumble) can be inspected here in future iterations.
    }

    func hidVirtualDevice(
        _ device: HIDVirtualDevice,
        receivedGetReportRequestOfType type: HIDReportType,
        id: HIDReportID?,
        maxSize: Int
    ) async throws -> Data {
        let data = reportProvider()
        return Data(data.prefix(maxSize))
    }
}
