import Foundation
import GameController
import IOKit.hid

public struct DetectedSystemController: Identifiable, Sendable, Equatable {
    public let id: String
    public let name: String
    public let source: String
    public let vendorId: Int?
    public let productId: Int?
    public let transport: String

    public init(
        id: String,
        name: String,
        source: String,
        vendorId: Int? = nil,
        productId: Int? = nil,
        transport: String = "Unknown"
    ) {
        self.id = id
        self.name = name
        self.source = source
        self.vendorId = vendorId
        self.productId = productId
        self.transport = transport
    }
}

/// Probes macOS `GameController.framework` and `IOHIDManager` to verify whether any physical
/// or virtual game controller is actually visible to macOS and Wine/GameHub.
public enum GameControllerSystemProbe {
    public static func enumerateDetectedControllers() -> [DetectedSystemController] {
        var results: [DetectedSystemController] = []

        for (index, gc) in GCController.controllers().enumerated() {
            results.append(
                DetectedSystemController(
                    id: "gc-\(index)-\(gc.vendorName ?? "controller")",
                    name: gc.vendorName ?? "GCController #\(index + 1)",
                    source: "GameController.framework",
                    transport: gc.productCategory
                )
            )
        }

        let manager = IOHIDManagerCreate(kCFAllocatorDefault, IOOptionBits(kIOHIDOptionsTypeNone))
        let matching: [[String: Any]] = [
            [
                kIOHIDDeviceUsagePageKey as String: kHIDPage_GenericDesktop,
                kIOHIDDeviceUsageKey as String: kHIDUsage_GD_GamePad
            ],
            [
                kIOHIDDeviceUsagePageKey as String: kHIDPage_GenericDesktop,
                kIOHIDDeviceUsageKey as String: kHIDUsage_GD_Joystick
            ],
            [
                kIOHIDDeviceUsagePageKey as String: kHIDPage_GenericDesktop,
                kIOHIDDeviceUsageKey as String: kHIDUsage_GD_MultiAxisController
            ]
        ]
        IOHIDManagerSetDeviceMatchingMultiple(manager, matching as CFArray)
        let openResult = IOHIDManagerOpen(manager, IOOptionBits(kIOHIDOptionsTypeNone))
        if openResult == kIOReturnSuccess, let deviceSet = IOHIDManagerCopyDevices(manager) as? Set<IOHIDDevice> {
            for (idx, dev) in deviceSet.enumerated() {
                let product = (IOHIDDeviceGetProperty(dev, kIOHIDProductKey as CFString) as? String) ?? "HID Controller"
                let vid = IOHIDDeviceGetProperty(dev, kIOHIDVendorIDKey as CFString) as? Int
                let pid = IOHIDDeviceGetProperty(dev, kIOHIDProductIDKey as CFString) as? Int
                let transport = (IOHIDDeviceGetProperty(dev, kIOHIDTransportKey as CFString) as? String) ?? "HID"
                results.append(
                    DetectedSystemController(
                        id: "iohid-\(idx)-\(vid ?? 0)-\(pid ?? 0)",
                        name: product,
                        source: "IOHIDManager",
                        vendorId: vid,
                        productId: pid,
                        transport: transport
                    )
                )
            }
        }
        IOHIDManagerClose(manager, IOOptionBits(kIOHIDOptionsTypeNone))
        return results
    }
}
