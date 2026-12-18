import SwiftUI
import DrivePadCore
import DrivePadProtocol

struct DashboardView: View {
    @ObservedObject var coordinator: CompanionCoordinator
    @Binding var selectedTab: CompanionTab

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                headerBar

                if let error = coordinator.lastErrorMessage {
                    HStack(spacing: 10) {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .foregroundStyle(DrivePadTheme.accentRed)
                        Text(error)
                            .font(.system(size: 12))
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(DrivePadTheme.accentRed.opacity(0.14), in: RoundedRectangle(cornerRadius: 10))
                }

                if let update = coordinator.availableUpdate,
                   update.isUpdateAvailable,
                   !coordinator.isUpdateBannerDismissed {
                    HStack(spacing: 12) {
                        Image(systemName: "arrow.down.circle.fill")
                            .font(.system(size: 18))
                            .foregroundStyle(DrivePadTheme.accentCyan)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("New Update Available: \(update.releaseTag)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundStyle(DrivePadTheme.accentCyan)
                            Text(coordinator.updateStatusMessage ?? "Download & install directly without opening a browser.")
                                .font(.system(size: 11))
                                .foregroundStyle(DrivePadTheme.textSecondary)
                        }
                        Spacer()
                        Button("Remind Me Later") {
                            coordinator.remindMeLaterForUpdate()
                        }
                        .disabled(coordinator.isInstallingUpdate)
                        .buttonStyle(.bordered)
                        Button(coordinator.isInstallingUpdate ? "Updating..." : "Update Now") {
                            Task { await coordinator.installAvailableUpdate() }
                        }
                        .disabled(coordinator.isInstallingUpdate)
                        .buttonStyle(.borderedProminent)
                        .tint(DrivePadTheme.accentCyan)
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(DrivePadTheme.accentCyan.opacity(0.14), in: RoundedRectangle(cornerRadius: 10))
                }

                if case .unavailable(let reason, let remediation) = coordinator.backendStatus {
                    HStack(spacing: 12) {
                        Image(systemName: "hand.raised.fill")
                            .font(.system(size: 18))
                            .foregroundStyle(DrivePadTheme.accentAmber)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(reason)
                                .font(.system(size: 12, weight: .bold))
                                .foregroundStyle(DrivePadTheme.accentAmber)
                            Text(remediation)
                                .font(.system(size: 11))
                                .foregroundStyle(DrivePadTheme.textSecondary)
                        }
                        Spacer()
                        if coordinator.activeBackend.capabilities.requiresAccessibility {
                            Button("Grant Accessibility") {
                                coordinator.requestAccessibilityPermission()
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(DrivePadTheme.accentAmber)

                            Button("Re-check") {
                                Task { await coordinator.connectSelectedBackend() }
                            }
                            .buttonStyle(.bordered)
                        } else {
                            Button("Switch to Keyboard/Mouse Bridge") {
                                Task { await coordinator.selectBackend(id: "cgevent_bridge") }
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(DrivePadTheme.accentCyan)
                        }
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(DrivePadTheme.accentAmber.opacity(0.14), in: RoundedRectangle(cornerRadius: 10))
                }

                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())], spacing: 14) {
                    statusSummaryCard
                    backendSummaryCard
                    connectionPairingCard
                }

                HStack(alignment: .top, spacing: 14) {
                    liveTelemetryPreviewCard
                    recentActivityCard
                }
            }
            .padding(24)
        }
    }

    private var headerBar: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text("Companion Dashboard")
                    .font(.system(size: 24, weight: .bold))
                Text("Real-time Wi-Fi bridge between Android DrivePad and macOS / GameHub")
                    .font(.system(size: 13))
                    .foregroundStyle(DrivePadTheme.textSecondary)
            }
            Spacer()
            Button {
                Task { await coordinator.checkForUpdates(silent: false) }
            } label: {
                Label(coordinator.isCheckingUpdate ? "Checking..." : "Check Updates", systemImage: "arrow.triangle.2.circlepath")
            }
            .disabled(coordinator.isCheckingUpdate)
            .buttonStyle(.bordered)

            Button {
                Task { await coordinator.runSyntheticBackendTestPulse() }
            } label: {
                Label("Send Test Pulse", systemImage: "bolt.horizontal.fill")
            }
            .buttonStyle(.bordered)

            Button {
                Task {
                    if coordinator.isServerRunning {
                        await coordinator.stopServices()
                    } else {
                        await coordinator.startServices()
                    }
                }
            } label: {
                Label(
                    coordinator.isServerRunning ? "Stop Server" : "Start Server",
                    systemImage: coordinator.isServerRunning ? "stop.fill" : "play.fill"
                )
            }
            .buttonStyle(.borderedProminent)
            .tint(coordinator.isServerRunning ? DrivePadTheme.accentRed : DrivePadTheme.accentCyan)
        }
    }

    private var statusSummaryCard: some View {
        let onlineCount = coordinator.connectedDevices.filter(\.isOnline).count
        return CockpitCard(title: "Wi-Fi Receiver", subtitle: "UDP Input + TCP Control") {
            HStack {
                StatusPill(
                    label: coordinator.isServerRunning ? "Listening" : "Stopped",
                    color: coordinator.isServerRunning ? DrivePadTheme.accentGreen : DrivePadTheme.accentRed
                )
                Spacer()
                Text("\(onlineCount) online")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(DrivePadTheme.textSecondary)
            }
            Divider().overlay(DrivePadTheme.borderSubtle)
            VStack(alignment: .leading, spacing: 4) {
                Text("Packet Rate: \(String(format: "%.0f Hz", coordinator.diagnostics.packetRateHz))")
                Text("Latency: \(String(format: "%.1f ms", coordinator.diagnostics.estimatedLatencyMs))  •  Jitter: \(String(format: "%.1f ms", coordinator.diagnostics.jitterMs))")
                Text("State: \(coordinator.controllerState.isNeutralized ? "Safe Neutral" : "Active Input")")
            }
            .font(.system(size: 12, design: .monospaced))
            .foregroundStyle(DrivePadTheme.textSecondary)
        }
    }

    private var backendSummaryCard: some View {
        let status = coordinator.backendStatus
        let pillColor: Color = switch status {
        case .active: DrivePadTheme.accentGreen
        case .unavailable: DrivePadTheme.accentAmber
        case .error: DrivePadTheme.accentRed
        default: DrivePadTheme.textMuted
        }
        return CockpitCard(title: "Output Backend", subtitle: coordinator.activeBackend.displayName) {
            HStack {
                StatusPill(label: status.shortLabel, color: pillColor)
                Spacer()
                Button("Configure") { selectedTab = .backend }
                    .buttonStyle(.link)
            }
            Divider().overlay(DrivePadTheme.borderSubtle)
            Text(backendMessage(status))
                .font(.system(size: 12))
                .foregroundStyle(DrivePadTheme.textSecondary)
                .lineLimit(3)
        }
    }

    private var connectionPairingCard: some View {
        CockpitCard(title: "Pairing & LAN Address", subtitle: "Connect from Android Connections tab") {
            VStack(alignment: .leading, spacing: 6) {
                if coordinator.localIPAddresses.isEmpty {
                    Text("No active en* IPv4 interface detected")
                        .font(.system(size: 12))
                        .foregroundStyle(DrivePadTheme.accentAmber)
                } else {
                    ForEach(coordinator.localIPAddresses, id: \.self) { addr in
                        Text(addr)
                            .font(.system(size: 12, weight: .semibold, design: .monospaced))
                            .foregroundStyle(DrivePadTheme.accentCyan)
                    }
                }
                Text("UDP \(coordinator.settings.udpPort)  •  TCP \(coordinator.settings.tcpPort)")
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundStyle(DrivePadTheme.textMuted)
                HStack {
                    Text("PIN: \(coordinator.settings.requirePairingPin ? coordinator.settings.pairingPin : "Disabled")")
                        .font(.system(size: 13, weight: .bold, design: .monospaced))
                        .foregroundStyle(DrivePadTheme.accentAmber)
                    Spacer()
                    Button("New PIN") { coordinator.regeneratePairingPin() }
                        .font(.system(size: 11))
                        .buttonStyle(.bordered)
                }
            }
        }
    }

    private var liveTelemetryPreviewCard: some View {
        CockpitCard(title: "Live Cockpit Telemetry", subtitle: "Continuous steering & analog pedals") {
            HStack(spacing: 20) {
                SteeringGaugeView(steering: coordinator.controllerState.steering, size: 120)
                VStack(alignment: .leading, spacing: 10) {
                    AnalogMeterRow(label: "Accelerator", value: coordinator.controllerState.accelerator, color: DrivePadTheme.accentGreen)
                    AnalogMeterRow(label: "Brake", value: coordinator.controllerState.brake, color: DrivePadTheme.accentRed)
                    AnalogMeterRow(label: "Left Stick X", value: (coordinator.controllerState.leftStickX + 1) / 2, color: DrivePadTheme.accentCyan)
                    Button("Open Full Input Monitor") { selectedTab = .monitor }
                        .buttonStyle(.bordered)
                }
            }
        }
    }

    private var recentActivityCard: some View {
        CockpitCard(title: "Event Log", subtitle: "Recent pairing, sync, and backend events") {
            if coordinator.eventLog.isEmpty {
                Text("No events recorded yet.")
                    .font(.system(size: 12))
                    .foregroundStyle(DrivePadTheme.textMuted)
            } else {
                VStack(alignment: .leading, spacing: 5) {
                    ForEach(coordinator.eventLog.prefix(7), id: \.self) { entry in
                        Text(entry)
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundStyle(DrivePadTheme.textSecondary)
                            .lineLimit(1)
                    }
                }
            }
        }
    }

    private func backendMessage(_ status: BackendStatus) -> String {
        switch status {
        case .disconnected: return "Backend idle."
        case .initializing: return "Initializing backend..."
        case .active(let detail): return detail
        case .unavailable(let reason, _): return reason
        case .error(let msg): return msg
        }
    }
}
