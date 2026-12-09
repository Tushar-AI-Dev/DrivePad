import Foundation
import DrivePadProtocol

/// Standard USB HID Gamepad Report Descriptor + 21-byte binary report builder.
/// Layout:
/// - Bytes 0..3: 32 buttons (1 bit each)
/// - Byte 4: Hat switch (bits 0..3, 0..7 = N..NW, 8..15 = centered), bits 4..7 constant padding
/// - Bytes 5..20: 8 x 16-bit signed axes [-32767, 32767]: X, Y, Z, Rx, Ry, Rz, Slider, Dial
public enum HIDGamepadDescriptor {
    public static let reportLength = 21

    public static let descriptorBytes: [UInt8] = [
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x05,       // Usage (Game Pad)
        0xA1, 0x01,       // Collection (Application)

        // 32 Buttons (4 bytes)
        0x05, 0x09,       //   Usage Page (Button)
        0x19, 0x01,       //   Usage Minimum (Button 1)
        0x29, 0x20,       //   Usage Maximum (Button 32)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x01,       //   Logical Maximum (1)
        0x75, 0x01,       //   Report Size (1)
        0x95, 0x20,       //   Report Count (32)
        0x81, 0x02,       //   Input (Data, Variable, Absolute)

        // Hat Switch (4 bits) + 4 bits padding (1 byte)
        0x05, 0x01,       //   Usage Page (Generic Desktop)
        0x09, 0x39,       //   Usage (Hat switch)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x07,       //   Logical Maximum (7)
        0x35, 0x00,       //   Physical Minimum (0)
        0x46, 0x3B, 0x01, //   Physical Maximum (315)
        0x65, 0x14,       //   Unit (Eng Rot: Angular Pos)
        0x75, 0x04,       //   Report Size (4)
        0x95, 0x01,       //   Report Count (1)
        0x81, 0x42,       //   Input (Data, Variable, Absolute, Null State)
        0x75, 0x04,       //   Report Size (4)
        0x95, 0x01,       //   Report Count (1)
        0x81, 0x03,       //   Input (Constant, Variable, Absolute)

        // 8 x 16-bit Signed Axes: X, Y, Z, Rx, Ry, Rz, Slider, Dial (16 bytes)
        0x05, 0x01,       //   Usage Page (Generic Desktop)
        0x09, 0x30,       //   Usage (X)
        0x09, 0x31,       //   Usage (Y)
        0x09, 0x32,       //   Usage (Z)
        0x09, 0x33,       //   Usage (Rx)
        0x09, 0x34,       //   Usage (Ry)
        0x09, 0x35,       //   Usage (Rz)
        0x09, 0x36,       //   Usage (Slider)
        0x09, 0x37,       //   Usage (Dial)
        0x16, 0x01, 0x80, //   Logical Minimum (-32767)
        0x26, 0xFF, 0x7F, //   Logical Maximum (32767)
        0x75, 0x10,       //   Report Size (16)
        0x95, 0x08,       //   Report Count (8)
        0x81, 0x02,       //   Input (Data, Variable, Absolute)

        0xC0              // End Collection
    ]

    public static var descriptorData: Data {
        Data(descriptorBytes)
    }

    public static func buildReport(state: ControllerState, mapping: ControllerMappingProfile) -> Data {
        var report = Data(count: reportLength)

        var mappedButtons: UInt32 = 0
        for rule in mapping.buttonRules {
            if state.isPressed(rule.source), (1...32).contains(rule.hidButtonIndex) {
                mappedButtons |= (UInt32(1) << (rule.hidButtonIndex - 1))
            }
        }

        var axes: [HIDTargetAxis: Int16] = [:]
        for rule in mapping.axisRules {
            var v = state.axisValue(rule.source)
            if rule.source.isSigned {
                if abs(v) < rule.deadZone {
                    v = 0
                }
                v = max(-1.0, min(1.0, v * rule.sensitivity * (rule.inverted ? -1.0 : 1.0)))
                axes[rule.targetHidAxis] = Int16((v * 32767.0).rounded())
            } else {
                // Map unsigned [0.0, 1.0] to full signed HID range [-32767, +32767] for universal game compatibility
                if v < rule.deadZone {
                    v = 0
                }
                let scaled = max(0.0, min(1.0, v * rule.sensitivity))
                let signed = (rule.inverted ? (1.0 - scaled) : scaled) * 2.0 - 1.0
                axes[rule.targetHidAxis] = Int16((signed * 32767.0).rounded())
            }
        }

        report.withUnsafeMutableBytes { raw in
            guard let ptr = raw.baseAddress?.assumingMemoryBound(to: UInt8.self) else { return }
            ptr[0] = UInt8(mappedButtons & 0xFF)
            ptr[1] = UInt8((mappedButtons >> 8) & 0xFF)
            ptr[2] = UInt8((mappedButtons >> 16) & 0xFF)
            ptr[3] = UInt8((mappedButtons >> 24) & 0xFF)
            ptr[4] = state.dpadHat <= 7 ? state.dpadHat : 0x08

            let orderedAxes: [HIDTargetAxis] = [.x, .y, .z, .rx, .ry, .rz, .slider, .dial]
            for (idx, axis) in orderedAxes.enumerated() {
                let rawVal = axes[axis] ?? (axis == .z || axis == .rz || axis == .slider || axis == .dial ? -32767 : 0)
                let u = UInt16(bitPattern: rawVal)
                let offset = 5 + idx * 2
                ptr[offset] = UInt8(u & 0xFF)
                ptr[offset + 1] = UInt8((u >> 8) & 0xFF)
            }
        }
        return report
    }
}
