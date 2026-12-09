import SwiftUI
import DrivePadCore

struct NetworkSettingsView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Network Settings")
                            .font(.system(size: 24, weight: .bold))
                        Text("Configure Wi-Fi ports, discovery beacons, pairing security, and disconnect safety")
                            .font(.system(size: 13))
                            .foregroundStyle(DrivePadTheme.textSecondary)
                    }
                    Spacer()
                    Button("Apply & Restart Server") {
                        coordinator.saveSettings()
                        Task { await coordinator.startServices() }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(DrivePadTheme.accentCyan)
                }

                CockpitCard(title: "Transport Ports", subtitle: "UDP for 60–120 Hz input frames, TCP for pairing & layout sync") {
                    Grid(alignment: .leading, horizontalSpacing: 16, verticalSpacing: 12) {
                        GridRow {
                            Text("UDP Input Port").frame(width: 180, alignment: .leading)
                            TextField("47800", value: $coordinator.settings.udpPort, format: .number)
                                .textFieldStyle(.roundedBorder)
                                .frame(width: 120)
                        }
                        GridRow {
                            Text("TCP Control Port")
                            TextField("47802", value: $coordinator.settings.tcpPort, format: .number)
                                .textFieldStyle(.roundedBorder)
                                .frame(width: 120)
                        }
                        GridRow {
                            Text("UDP Discovery Beacon Port")
                            TextField("47801", value: $coordinator.settings.discoveryPort, format: .number)
                                .textFieldStyle(.roundedBorder)
                                .frame(width: 120)
                        }
                    }
                }

                CockpitCard(title: "Discovery & Pairing Security") {
                    VStack(alignment: .leading, spacing: 12) {
                        Toggle("Advertise via Bonjour (_drivepad._tcp)", isOn: $coordinator.settings.enableBonjour)
                        Toggle("Broadcast UDP Discovery Beacon", isOn: $coordinator.settings.enableUdpBroadcastBeacon)
                        Toggle("Require 6-Digit Pairing PIN", isOn: $coordinator.settings.requirePairingPin)

                        HStack(spacing: 12) {
                            Text("Current PIN:")
                            Text(coordinator.settings.pairingPin)
                                .font(.system(size: 16, weight: .bold, design: .monospaced))
                                .foregroundStyle(DrivePadTheme.accentAmber)
                            Button("Regenerate") {
                                coordinator.regeneratePairingPin()
                            }
                            .buttonStyle(.bordered)
                        }
                    }
                }

                CockpitCard(title: "Stale Input & Disconnect Failsafe") {
                    VStack(alignment: .leading, spacing: 12) {
                        Toggle("Reset controller to Safe Neutral on disconnect or timeout", isOn: $coordinator.settings.neutralizeOnDisconnect)
                        HStack {
                            Text("Stale Input Timeout: \(coordinator.settings.staleInputTimeoutMs) ms")
                                .font(.system(size: 13, design: .monospaced))
                                .frame(width: 240, alignment: .leading)
                            Slider(
                                value: Binding(
                                    get: { Double(coordinator.settings.staleInputTimeoutMs) },
                                    set: { coordinator.settings.staleInputTimeoutMs = Int($0) }
                                ),
                                in: 150...1500,
                                step: 50
                            )
                            .frame(width: 240)
                        }
                    }
                }
            }
            .padding(24)
        }
    }
}
