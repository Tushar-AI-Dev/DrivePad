import SwiftUI
import AppKit
import DrivePadCore

struct BackendSettingsView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Output Backend Settings")
                            .font(.system(size: 24, weight: .bold))
                        Text("Modular output drivers — network input stays completely decoupled from OS output")
                            .font(.system(size: 13))
                            .foregroundStyle(DrivePadTheme.textSecondary)
                    }
                    Spacer()
                    Button("Reconnect Backend") {
                        Task { await coordinator.connectSelectedBackend() }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(DrivePadTheme.accentCyan)
                }

                ForEach(coordinator.availableBackends, id: \.id) { backend in
                    let isSelected = coordinator.settings.selectedBackendId == backend.id
                    let status = isSelected ? coordinator.backendStatus : backend.getStatus()
                    CockpitCard {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    HStack(spacing: 8) {
                                        Text(backend.displayName)
                                            .font(.system(size: 16, weight: .semibold))
                                        if isSelected {
                                            StatusPill(label: status.shortLabel, color: statusColor(status))
                                        }
                                    }
                                    Text(backend.summary)
                                        .font(.system(size: 12))
                                        .foregroundStyle(DrivePadTheme.textSecondary)
                                }
                                Spacer()
                                Button(isSelected ? "Selected" : "Use Backend") {
                                    Task { await coordinator.selectBackend(id: backend.id) }
                                }
                                .buttonStyle(.borderedProminent)
                                .disabled(isSelected)
                            }

                            HStack(spacing: 12) {
                                capabilityBadge("Analog Axes", enabled: backend.capabilities.supportsAnalogAxes)
                                capabilityBadge("System Gamepad", enabled: backend.capabilities.exposesSystemGamepad)
                                if let ent = backend.capabilities.requiresEntitlement {
                                    Text("Entitlement: \(ent)")
                                        .font(.system(size: 11, design: .monospaced))
                                        .foregroundStyle(DrivePadTheme.accentAmber)
                                }
                                if backend.capabilities.requiresAccessibility {
                                    Button("Request Accessibility") {
                                        coordinator.requestAccessibilityPermission()
                                    }
                                    .font(.system(size: 11))
                                    .buttonStyle(.bordered)
                                }
                            }

                            if isSelected, case .unavailable(let reason, let remediation) = status {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text("Status: \(reason)")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundStyle(DrivePadTheme.accentAmber)
                                    Text("How to resolve: \(remediation)")
                                        .font(.system(size: 12))
                                        .foregroundStyle(DrivePadTheme.textSecondary)
                                }
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(DrivePadTheme.accentAmber.opacity(0.12), in: RoundedRectangle(cornerRadius: 8))
                            }

                            if backend.id == "ets2_plugin_relay" {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text("ETS2 Setup: Place `drivepad_ets2.dll` inside your ETS2 game folder at `bin/win_x64/plugins/drivepad_ets2.dll`, launch ETS2, accept the SDK popup, and bind `DrivePad Virtual Wheel` in Options -> Controls -> Input Wizard.")
                                        .font(.system(size: 11))
                                        .foregroundStyle(DrivePadTheme.textSecondary)

                                    HStack(spacing: 10) {
                                        Button("Install DLL into ETS2 Folder...") {
                                            installPluginIntoETS2Folder()
                                        }
                                        .buttonStyle(.borderedProminent)
                                        .tint(DrivePadTheme.accentCyan)

                                        Button("Reveal drivepad_ets2.dll") {
                                            revealPluginInFinder()
                                        }
                                        .buttonStyle(.bordered)
                                    }
                                }
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(DrivePadTheme.accentCyan.opacity(0.10), in: RoundedRectangle(cornerRadius: 8))
                            }
                        }
                    }
                }
            }
            .padding(24)
        }
    }

    private func capabilityBadge(_ title: String, enabled: Bool) -> some View {
        Text("\(enabled ? "✓" : "–") \(title)")
            .font(.system(size: 11, weight: .medium))
            .foregroundStyle(enabled ? DrivePadTheme.accentGreen : DrivePadTheme.textMuted)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(DrivePadTheme.bgElevated, in: Capsule())
    }

    private func statusColor(_ status: BackendStatus) -> Color {
        switch status {
        case .active: return DrivePadTheme.accentGreen
        case .unavailable: return DrivePadTheme.accentAmber
        case .error: return DrivePadTheme.accentRed
        default: return DrivePadTheme.textMuted
        }
    }

    private func locateBundledPluginDLL() -> URL? {
        if let bundled = Bundle.main.url(forResource: "drivepad_ets2", withExtension: "dll") {
            return bundled
        }
        let repoRelative = URL(fileURLWithPath: "/Users/tusharchannawat/WORK AREA/controller/ets2-plugin/dist/drivepad_ets2.dll")
        if FileManager.default.fileExists(atPath: repoRelative.path) {
            return repoRelative
        }
        return nil
    }

    private func revealPluginInFinder() {
        guard let url = locateBundledPluginDLL() else { return }
        NSWorkspace.shared.activateFileViewerSelecting([url])
    }

    private func installPluginIntoETS2Folder() {
        guard let sourceUrl = locateBundledPluginDLL() else { return }
        let panel = NSOpenPanel()
        panel.title = "Select Euro Truck Simulator 2 Folder (or bin/win_x64)"
        panel.message = "Choose your ETS2 installation folder. DrivePad will copy drivepad_ets2.dll into bin/win_x64/plugins/."
        panel.canChooseDirectories = true
        panel.canChooseFiles = false
        panel.allowsMultipleSelection = false
        guard panel.runModal() == .OK, let selected = panel.url else { return }

        let targetPluginsDir: URL
        if selected.lastPathComponent == "plugins" {
            targetPluginsDir = selected
        } else if selected.lastPathComponent == "win_x64" {
            targetPluginsDir = selected.appendingPathComponent("plugins", isDirectory: true)
        } else if FileManager.default.fileExists(atPath: selected.appendingPathComponent("bin/win_x64").path) {
            targetPluginsDir = selected.appendingPathComponent("bin/win_x64/plugins", isDirectory: true)
        } else {
            targetPluginsDir = selected.appendingPathComponent("bin/win_x64/plugins", isDirectory: true)
        }

        do {
            try FileManager.default.createDirectory(at: targetPluginsDir, withIntermediateDirectories: true)
            let destUrl = targetPluginsDir.appendingPathComponent("drivepad_ets2.dll")
            if FileManager.default.fileExists(atPath: destUrl.path) {
                try FileManager.default.removeItem(at: destUrl)
            }
            try FileManager.default.copyItem(at: sourceUrl, to: destUrl)
            NSWorkspace.shared.activateFileViewerSelecting([destUrl])
        } catch {
            let alert = NSAlert(error: error)
            alert.runModal()
        }
    }
}
