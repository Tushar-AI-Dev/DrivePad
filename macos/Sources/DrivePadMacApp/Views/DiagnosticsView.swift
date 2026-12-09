import SwiftUI
import DrivePadCore
import DrivePadProtocol

struct DiagnosticsView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    private var diag: NetworkDiagnostics { coordinator.diagnostics }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Diagnostics & GameHub Verification")
                            .font(.system(size: 24, weight: .bold))
                        Text("Verify network telemetry, macOS HID / GCController visibility, and ETS2 input reception")
                            .font(.system(size: 13))
                            .foregroundStyle(DrivePadTheme.textSecondary)
                    }
                    Spacer()
                    Button("Refresh OS Controllers") {
                        coordinator.refreshSystemControllers()
                    }
                    .buttonStyle(.bordered)

                    Button("Send Test Input Pulse") {
                        Task { await coordinator.runSyntheticBackendTestPulse() }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(DrivePadTheme.accentCyan)
                }

                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
                    metricBox("Packet Rate", String(format: "%.1f Hz", diag.packetRateHz), DrivePadTheme.accentCyan)
                    metricBox("Est. Latency", String(format: "%.2f ms", diag.estimatedLatencyMs), DrivePadTheme.accentGreen)
                    metricBox("Packet Loss", String(format: "%.2f%%", diag.packetLossPercentage), diag.packetsLost > 0 ? DrivePadTheme.accentAmber : DrivePadTheme.accentGreen)
                    metricBox("Jitter", String(format: "%.2f ms", diag.jitterMs), DrivePadTheme.textPrimary)
                }

                HStack(alignment: .top, spacing: 16) {
                    CockpitCard(title: "Packet & Sequence Counters", subtitle: "Live UDP pipeline integrity") {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Packets Received:    \(diag.packetsReceived)")
                            Text("Packets Lost (gaps): \(diag.packetsLost)")
                            Text("Out-of-Order Drops:  \(diag.packetsDroppedOutOfOrder)")
                            Text("CRC-32 Errors:       \(diag.crcErrors)")
                            Text("Invalid Frames:      \(diag.invalidPackets)")
                            Text("Stale Timeouts:      \(diag.staleTimeouts)")
                            Text("Last Sequence #:     \(diag.lastSequence)")
                            Divider().overlay(DrivePadTheme.borderSubtle)
                            Text("Last Packet Hex (first 24B):")
                                .foregroundStyle(DrivePadTheme.textMuted)
                            Text(diag.lastPacketHex.isEmpty ? "No packet received yet" : diag.lastPacketHex)
                                .foregroundStyle(DrivePadTheme.accentCyan)
                        }
                        .font(.system(size: 12, design: .monospaced))
                    }

                    CockpitCard(title: "macOS Detected Controllers", subtitle: "Live query of GCController & IOHIDManager") {
                        if coordinator.systemControllers.isEmpty {
                            VStack(alignment: .leading, spacing: 6) {
                                Text("No virtual or physical game controllers currently reported by macOS.")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(DrivePadTheme.accentAmber)
                                Text("If CoreHID Virtual Gamepad is selected and reports missing entitlement, macOS will not expose a virtual HID gamepad until signed with com.apple.developer.hid.virtual.device. You can still test with CGEvent Bridge.")
                                    .font(.system(size: 12))
                                    .foregroundStyle(DrivePadTheme.textSecondary)
                            }
                        } else {
                            VStack(alignment: .leading, spacing: 8) {
                                ForEach(coordinator.systemControllers) { ctrl in
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(ctrl.name)
                                                .font(.system(size: 13, weight: .semibold))
                                            Text("\(ctrl.source) • \(ctrl.transport)")
                                                .font(.system(size: 11))
                                                .foregroundStyle(DrivePadTheme.textMuted)
                                        }
                                        Spacer()
                                        if let vid = ctrl.vendorId, let pid = ctrl.productId {
                                            Text(String(format: "0x%04X:0x%04X", vid, pid))
                                                .font(.system(size: 11, design: .monospaced))
                                                .foregroundStyle(DrivePadTheme.accentCyan)
                                        }
                                    }
                                    .padding(8)
                                    .background(DrivePadTheme.bgElevated, in: RoundedRectangle(cornerRadius: 8))
                                }
                            }
                        }
                    }
                }

                CockpitCard(title: "5-Step GameHub & ETS2 Diagnostic Checklist", subtitle: "Independent verification stages — no unverified compatibility assumptions") {
                    let hasDevice = !coordinator.connectedDevices.filter(\.isOnline).isEmpty
                    let hasPackets = diag.packetsReceived > 0
                    let exposesGamepad = coordinator.backendStatus.isReady && coordinator.activeBackend.capabilities.exposesSystemGamepad
                    let osVisible = !coordinator.systemControllers.isEmpty

                    VStack(alignment: .leading, spacing: 10) {
                        checklistRow(
                            step: 1,
                            title: "Verify Android-to-Mac Wi-Fi pairing & control channel",
                            passed: hasDevice,
                            detail: hasDevice ? "Android device paired online." : "Pair from Android Connections tab."
                        )
                        checklistRow(
                            step: 2,
                            title: "Verify Mac receives real-time analog steering & pedal UDP packets",
                            passed: hasPackets,
                            detail: hasPackets ? "Received \(diag.packetsReceived) valid CRC-32 frames." : "Move steering wheel or tap Send Test Pulse."
                        )
                        checklistRow(
                            step: 3,
                            title: "Verify output backend exposes a controller to macOS",
                            passed: exposesGamepad && osVisible,
                            detail: (exposesGamepad && osVisible)
                                ? "Virtual gamepad detected by macOS IOHIDManager / GCController."
                                : "Requires entitled CoreHID Virtual Gamepad (or use CGEvent Bridge for keyboard/mouse)."
                        )
                        checklistRow(
                            step: 4,
                            title: "Test whether GameSir GameHub detects the exposed controller",
                            passed: nil,
                            detail: "Launch GameHub -> Controller settings and check if 'DrivePad Virtual Gamepad' appears."
                        )
                        checklistRow(
                            step: 5,
                            title: "Test whether ETS2 receives analog steering & pedal axes",
                            passed: nil,
                            detail: "Inside ETS2 -> Options -> Controls, bind Steering Axis and Acceleration/Brake Axes."
                        )
                    }
                }
            }
            .padding(24)
        }
    }

    private func metricBox(_ title: String, _ value: String, _ color: Color) -> some View {
        CockpitCard {
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(.system(size: 11))
                    .foregroundStyle(DrivePadTheme.textMuted)
                Text(value)
                    .font(.system(size: 20, weight: .bold, design: .monospaced))
                    .foregroundStyle(color)
            }
        }
    }

    private func checklistRow(step: Int, title: String, passed: Bool?, detail: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: passed == true ? "checkmark.circle.fill" : (passed == false ? "circle.dashed" : "person.crop.circle.badge.questionmark"))
                .font(.system(size: 18))
                .foregroundStyle(passed == true ? DrivePadTheme.accentGreen : (passed == false ? DrivePadTheme.accentAmber : DrivePadTheme.accentCyan))
            VStack(alignment: .leading, spacing: 2) {
                Text("Step \(step): \(title)")
                    .font(.system(size: 13, weight: .semibold))
                Text(detail)
                    .font(.system(size: 12))
                    .foregroundStyle(DrivePadTheme.textSecondary)
            }
        }
    }
}
