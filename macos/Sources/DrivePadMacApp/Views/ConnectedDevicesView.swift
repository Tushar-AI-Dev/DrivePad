import SwiftUI
import DrivePadCore

struct ConnectedDevicesView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Connected Android Devices")
                            .font(.system(size: 24, weight: .bold))
                        Text("Manage paired phones & tablets, active layouts, and RTT latency")
                            .font(.system(size: 13))
                            .foregroundStyle(DrivePadTheme.textSecondary)
                    }
                    Spacer()
                }

                if coordinator.connectedDevices.isEmpty {
                    CockpitCard(title: "Waiting for Android Device", subtitle: "Zero-config Bonjour & UDP broadcast active") {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("1. Ensure your Android phone and MacBook are on the same Wi-Fi network.")
                            Text("2. Open DrivePad on Android -> Connections.")
                            Text("3. Select this Mac (\(Host.current().localizedName ?? "MacBook")) or enter one of the LAN IPs below:")
                            ForEach(coordinator.localIPAddresses, id: \.self) { ip in
                                Text("• \(ip)  (TCP \(coordinator.settings.tcpPort))")
                                    .font(.system(size: 12, weight: .semibold, design: .monospaced))
                                    .foregroundStyle(DrivePadTheme.accentCyan)
                            }
                            if coordinator.settings.requirePairingPin {
                                Text("4. Enter Pairing PIN: \(coordinator.settings.pairingPin)")
                                    .font(.system(size: 13, weight: .bold, design: .monospaced))
                                    .foregroundStyle(DrivePadTheme.accentAmber)
                            }
                        }
                        .font(.system(size: 13))
                        .foregroundStyle(DrivePadTheme.textSecondary)
                    }
                } else {
                    ForEach(coordinator.connectedDevices) { device in
                        CockpitCard {
                            HStack(alignment: .center, spacing: 16) {
                                Image(systemName: "smartphone")
                                    .font(.system(size: 28))
                                    .foregroundStyle(device.isOnline ? DrivePadTheme.accentCyan : DrivePadTheme.textMuted)

                                VStack(alignment: .leading, spacing: 4) {
                                    HStack(spacing: 8) {
                                        Text(device.deviceName)
                                            .font(.system(size: 16, weight: .semibold))
                                        StatusPill(
                                            label: device.isOnline ? "Online" : "Offline",
                                            color: device.isOnline ? DrivePadTheme.accentGreen : DrivePadTheme.textMuted
                                        )
                                    }
                                    Text("\(device.deviceModel) • \(device.osVersion) • IP \(device.remoteAddress)")
                                        .font(.system(size: 12))
                                        .foregroundStyle(DrivePadTheme.textSecondary)
                                    Text("Active Layout: \(device.activeLayoutName)  •  Session #\(device.sessionId)")
                                        .font(.system(size: 12, design: .monospaced))
                                        .foregroundStyle(DrivePadTheme.textMuted)
                                }

                                Spacer()

                                VStack(alignment: .trailing, spacing: 6) {
                                    if let rtt = device.rttMs {
                                        Text(String(format: "RTT %.1f ms", rtt))
                                            .font(.system(size: 12, weight: .semibold, design: .monospaced))
                                            .foregroundStyle(DrivePadTheme.accentGreen)
                                    }
                                    if device.isOnline {
                                        Button("Disconnect") {
                                            coordinator.disconnectDevice(device.deviceId)
                                        }
                                        .buttonStyle(.bordered)
                                        .tint(DrivePadTheme.accentRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .padding(24)
        }
    }
}
