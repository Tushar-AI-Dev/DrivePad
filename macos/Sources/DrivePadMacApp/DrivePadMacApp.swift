import SwiftUI
import AppKit
import DrivePadCore

@main
struct DrivePadMacApp: App {
    @StateObject private var coordinator = CompanionCoordinator()

    init() {
        NSApplication.shared.setActivationPolicy(.regular)
    }

    var body: some Scene {
        WindowGroup("DrivePad Companion") {
            MainContentView(coordinator: coordinator)
                .frame(minWidth: 1020, minHeight: 680)
                .preferredColorScheme(.dark)
                .task {
                    if !coordinator.isServerRunning {
                        await coordinator.startServices()
                    }
                }
        }
        .windowStyle(.titleBar)
    }
}

enum CompanionTab: String, CaseIterable, Identifiable {
    case dashboard = "Dashboard"
    case devices = "Android Devices"
    case monitor = "Input Monitor"
    case mapping = "Controller Mapping"
    case backend = "Output Backend"
    case network = "Network Settings"
    case diagnostics = "Diagnostics"

    var id: String { rawValue }

    var icon: String {
        switch self {
        case .dashboard: return "gauge.with.dots.needle.67percent"
        case .devices: return "iphone.radiowaves.left.and.right"
        case .monitor: return "gamecontroller.fill"
        case .mapping: return "slider.horizontal.3"
        case .backend: return "cpu.fill"
        case .network: return "wifi"
        case .diagnostics: return "waveform.path.ecg"
        }
    }
}

struct MainContentView: View {
    @ObservedObject var coordinator: CompanionCoordinator
    @State private var selectedTab: CompanionTab = .dashboard

    var body: some View {
        NavigationSplitView {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    Image(systemName: "steeringwheel")
                        .font(.system(size: 22, weight: .bold))
                        .foregroundStyle(DrivePadTheme.accentCyan)
                    VStack(alignment: .leading, spacing: 1) {
                        Text("DRIVEPAD")
                            .font(.system(size: 15, weight: .heavy, design: .rounded))
                            .tracking(1.2)
                        Text("macOS Companion")
                            .font(.system(size: 11))
                            .foregroundStyle(DrivePadTheme.textMuted)
                    }
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)

                List(CompanionTab.allCases, selection: $selectedTab) { tab in
                    Label(tab.rawValue, systemImage: tab.icon)
                        .font(.system(size: 13, weight: .medium))
                        .padding(.vertical, 4)
                        .tag(tab)
                }
                .listStyle(.sidebar)

                Divider()
                    .overlay(DrivePadTheme.borderSubtle)

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        StatusPill(
                            label: coordinator.isServerRunning ? "Server Online" : "Server Stopped",
                            color: coordinator.isServerRunning ? DrivePadTheme.accentGreen : DrivePadTheme.accentRed
                        )
                        Spacer()
                    }
                    Text("Rate: \(Int(coordinator.diagnostics.packetRateHz.rounded())) Hz  •  Loss: \(String(format: "%.1f%%", coordinator.diagnostics.packetLossPercentage))")
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundStyle(DrivePadTheme.textSecondary)
                }
                .padding(14)
            }
            .background(DrivePadTheme.bgPrimary)
            .navigationSplitViewColumnWidth(min: 220, ideal: 240, max: 270)
        } detail: {
            Group {
                switch selectedTab {
                case .dashboard:
                    DashboardView(coordinator: coordinator, selectedTab: $selectedTab)
                case .devices:
                    ConnectedDevicesView(coordinator: coordinator)
                case .monitor:
                    InputMonitorView(coordinator: coordinator)
                case .mapping:
                    ControllerMappingView(coordinator: coordinator)
                case .backend:
                    BackendSettingsView(coordinator: coordinator)
                case .network:
                    NetworkSettingsView(coordinator: coordinator)
                case .diagnostics:
                    DiagnosticsView(coordinator: coordinator)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(DrivePadTheme.bgPrimary)
        }
        .alert(
            "New Update Available: \(coordinator.availableUpdate?.releaseTag ?? "")",
            isPresented: $coordinator.showUpdatePrompt
        ) {
            Button("Update Now") {
                Task { await coordinator.installAvailableUpdate() }
            }
            Button("Remind Me Later", role: .cancel) {
                coordinator.remindMeLaterForUpdate()
            }
        } message: {
            Text(coordinator.updateStatusMessage ?? "A new version of DrivePad Companion is ready to download and install.")
        }
    }
}
