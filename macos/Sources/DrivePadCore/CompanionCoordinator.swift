import Foundation
import Darwin
import Combine
import AppKit
import DrivePadProtocol

/// Top-level coordinator bridging network receivers, pairing state, settings persistence,
/// and the modular `ControllerBackend` output driver.
@MainActor
public final class CompanionCoordinator: ObservableObject {
    @Published public private(set) var isServerRunning: Bool = false
    @Published public private(set) var controllerState: ControllerState = .neutral
    @Published public private(set) var diagnostics: NetworkDiagnostics = NetworkDiagnostics()
    @Published public private(set) var connectedDevices: [ConnectedAndroidDevice] = []
    @Published public private(set) var backendStatus: BackendStatus = .disconnected
    @Published public private(set) var systemControllers: [DetectedSystemController] = []
    @Published public private(set) var lastErrorMessage: String?
    @Published public private(set) var localIPAddresses: [String] = []
    @Published public private(set) var eventLog: [String] = []
    @Published public private(set) var availableUpdate: MacUpdateInfo?
    @Published public private(set) var isCheckingUpdate: Bool = false
    @Published public private(set) var isInstallingUpdate: Bool = false
    @Published public private(set) var updateStatusMessage: String?
    @Published public var showUpdatePrompt: Bool = false
    @Published public private(set) var isUpdateBannerDismissed: Bool = false

    @Published public var settings: CompanionServerSettings
    @Published public var mappingProfiles: [ControllerMappingProfile]

    public let availableBackends: [any ControllerBackend]
    private let udpReceiver = UDPInputReceiver()
    private let tcpServer = TCPControlServer()
    private let beacon = DiscoveryBeaconBroadcaster()
    private let configDirectory: URL
    private var accessibilityWatchTask: Task<Void, Never>?

    public var activeBackend: any ControllerBackend {
        availableBackends.first(where: { $0.id == settings.selectedBackendId }) ?? availableBackends[0]
    }

    public var activeMappingProfile: ControllerMappingProfile {
        mappingProfiles.first(where: { $0.id == settings.selectedMappingProfileId }) ?? .ets2Default
    }

    public init(configDirectory: URL? = nil) {
        let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        let dir = configDirectory ?? appSupport.appendingPathComponent("DrivePad", isDirectory: true)
        self.configDirectory = dir
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)

        self.settings = Self.loadJSON(from: dir.appendingPathComponent("settings.json")) ?? CompanionServerSettings()
        let defaults: [ControllerMappingProfile] = [.ets2Default, .forzaDefault, .standardGamepad, .touchpadMouse]
        if let loaded = Self.loadJSON(from: dir.appendingPathComponent("mappings.json")) as [ControllerMappingProfile]?, !loaded.isEmpty {
            var merged = loaded
            let existingIds = Set(merged.map(\.id))
            var added = false
            for def in defaults where !existingIds.contains(def.id) {
                merged.append(def)
                added = true
            }
            self.mappingProfiles = merged
            if added {
                Self.saveJSON(merged, to: dir.appendingPathComponent("mappings.json"))
            }
        } else {
            self.mappingProfiles = defaults
        }
        self.availableBackends = [
            CoreHIDVirtualGamepadBackend(),
            ETS2PluginRelayBackend(),
            CGEventBridgeBackend(),
            MonitorOnlyBackend()
        ]
        self.localIPAddresses = Self.fetchLocalIPv4Addresses()

        wireCallbacks()
        refreshSystemControllers()
    }

    public func startServices() async {
        stopServicesInternal()
        lastErrorMessage = nil
        localIPAddresses = Self.fetchLocalIPv4Addresses()

        udpReceiver.updateWatchdogSettings(
            staleTimeoutMs: settings.staleInputTimeoutMs,
            neutralizeOnDisconnect: settings.neutralizeOnDisconnect
        )
        tcpServer.updateConfiguration(
            udpPort: settings.udpPort,
            requirePin: settings.requirePairingPin,
            pairingPin: settings.pairingPin
        )

        do {
            try udpReceiver.start(port: settings.udpPort)
            try tcpServer.start(port: settings.tcpPort, advertiseBonjour: settings.enableBonjour)
            if settings.enableUdpBroadcastBeacon {
                beacon.start(
                    discoveryPort: settings.discoveryPort,
                    tcpPort: settings.tcpPort,
                    udpPort: settings.udpPort,
                    requiresPin: settings.requirePairingPin
                )
            }
            isServerRunning = true
            appendLog("Server listening on UDP \(settings.udpPort) / TCP \(settings.tcpPort)")
        } catch {
            lastErrorMessage = "Network startup failed: \(error.localizedDescription)"
            appendLog("Network error: \(error.localizedDescription)")
        }

        await connectSelectedBackend()
        refreshSystemControllers()
        Task { await checkForUpdates(silent: true) }
    }

    public func checkForUpdates(silent: Bool = false) async {
        guard !isCheckingUpdate, !isInstallingUpdate else { return }
        isCheckingUpdate = true
        if !silent { updateStatusMessage = "Checking GitHub Releases..." }
        do {
            let info = try await MacAppUpdater.checkForUpdate()
            availableUpdate = info
            if info.isUpdateAvailable {
                let now = Date().timeIntervalSince1970
                let snoozed = silent &&
                    settings.snoozedUpdateVersion == info.releaseTag &&
                    (settings.snoozedUpdateUntilEpoch ?? 0) > now
                updateStatusMessage = "Update \(info.releaseTag) available (current v\(info.currentVersion))."
                isUpdateBannerDismissed = snoozed
                showUpdatePrompt = !snoozed
            } else {
                if settings.snoozedUpdateVersion != nil || settings.snoozedUpdateUntilEpoch != nil {
                    settings.snoozedUpdateVersion = nil
                    settings.snoozedUpdateUntilEpoch = nil
                    saveSettings()
                }
                isUpdateBannerDismissed = true
                showUpdatePrompt = false
                updateStatusMessage = silent ? nil : "Up to date (v\(info.currentVersion))."
            }
        } catch {
            if !silent {
                updateStatusMessage = "Update check failed: \(error.localizedDescription)"
            }
        }
        isCheckingUpdate = false
    }

    public func remindMeLaterForUpdate() {
        if let tag = availableUpdate?.releaseTag {
            settings.snoozedUpdateVersion = tag
            settings.snoozedUpdateUntilEpoch = Date().timeIntervalSince1970 + 12 * 3600
            saveSettings()
        }
        showUpdatePrompt = false
        isUpdateBannerDismissed = true
    }

    public func installAvailableUpdate() async {
        guard let info = availableUpdate, info.isUpdateAvailable, !isInstallingUpdate else { return }
        isInstallingUpdate = true
        updateStatusMessage = "Downloading \(info.releaseTag)..."
        do {
            let msg = try await MacAppUpdater.downloadAndInstall(info: info)
            updateStatusMessage = msg
        } catch {
            updateStatusMessage = "Update failed: \(error.localizedDescription)"
        }
        isInstallingUpdate = false
    }

    public func stopServices() async {
        stopServicesInternal()
        await activeBackend.disconnect()
        backendStatus = activeBackend.getStatus()
        appendLog("Companion services stopped")
    }

    public func selectBackend(id: String) async {
        guard settings.selectedBackendId != id else { return }
        await activeBackend.disconnect()
        settings.selectedBackendId = id
        saveSettings()
        await connectSelectedBackend()
        refreshSystemControllers()
    }

    public func connectSelectedBackend() async {
        var backend = activeBackend
        await backend.connect()
        var status = backend.getStatus()

        if backend.id == "corehid_virtual_gamepad", case .unavailable = status {
            appendLog("CoreHID Virtual Gamepad unavailable (no Apple entitlement); switching to CGEvent Keyboard & Mouse Bridge")
            settings.selectedBackendId = "cgevent_bridge"
            saveSettings()
            backend = activeBackend
            await backend.connect()
            status = backend.getStatus()
        }

        backendStatus = status
        appendLog("Backend '\(backend.displayName)' -> \(backendStatus.shortLabel)")
        refreshSystemControllers()

        if backend.id == "cgevent_bridge", case .unavailable = status {
            startAccessibilityWatcher()
        } else {
            accessibilityWatchTask?.cancel()
            accessibilityWatchTask = nil
        }
    }

    public func requestAccessibilityPermission() {
        let granted = CGEventBridgeBackend.isAccessibilityTrusted(prompt: true)
        if !granted {
            if let url = URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility") {
                NSWorkspace.shared.open(url)
            }
            startAccessibilityWatcher()
        } else {
            Task { await connectSelectedBackend() }
        }
    }

    private func startAccessibilityWatcher() {
        accessibilityWatchTask?.cancel()
        accessibilityWatchTask = Task { [weak self] in
            for _ in 0..<120 {
                try? await Task.sleep(for: .seconds(1.5))
                if Task.isCancelled { return }
                guard let self else { return }
                if CGEventBridgeBackend.isAccessibilityTrusted(prompt: false) {
                    self.appendLog("macOS Accessibility permission detected — activating CGEvent Mouse & Touchpad Bridge")
                    await self.connectSelectedBackend()
                    return
                }
            }
        }
    }

    public func disconnectDevice(_ deviceId: String) {
        tcpServer.disconnectDevice(deviceId: deviceId)
        markDeviceOffline(deviceId: deviceId, reason: "disconnected_by_host")
    }

    public func regeneratePairingPin() {
        settings.pairingPin = String(format: "%06d", Int.random(in: 100000...999999))
        saveSettings()
        tcpServer.updateConfiguration(
            udpPort: settings.udpPort,
            requirePin: settings.requirePairingPin,
            pairingPin: settings.pairingPin
        )
        if settings.enableUdpBroadcastBeacon && isServerRunning {
            beacon.start(
                discoveryPort: settings.discoveryPort,
                tcpPort: settings.tcpPort,
                udpPort: settings.udpPort,
                requiresPin: settings.requirePairingPin
            )
        }
        appendLog("Pairing PIN rotated")
    }

    public func saveSettings() {
        Self.saveJSON(settings, to: configDirectory.appendingPathComponent("settings.json"))
        udpReceiver.updateWatchdogSettings(
            staleTimeoutMs: settings.staleInputTimeoutMs,
            neutralizeOnDisconnect: settings.neutralizeOnDisconnect
        )
        tcpServer.updateConfiguration(
            udpPort: settings.udpPort,
            requirePin: settings.requirePairingPin,
            pairingPin: settings.pairingPin
        )
    }

    public func updateMappingProfile(_ profile: ControllerMappingProfile) {
        if let idx = mappingProfiles.firstIndex(where: { $0.id == profile.id }) {
            mappingProfiles[idx] = profile
        } else {
            mappingProfiles.append(profile)
        }
        Self.saveJSON(mappingProfiles, to: configDirectory.appendingPathComponent("mappings.json"))
        activeBackend.updateState(controllerState, mapping: activeMappingProfile)
    }

    public func selectMappingProfile(id: String) {
        settings.selectedMappingProfileId = id
        saveSettings()
        activeBackend.updateState(controllerState, mapping: activeMappingProfile)
    }

    public func refreshSystemControllers() {
        systemControllers = GameControllerSystemProbe.enumerateDetectedControllers()
    }

    /// Injects a short synthetic steering/throttle test pulse through the active backend
    /// to help verify macOS / GameHub / ETS2 input reception independently of Android Wi-Fi.
    public func runSyntheticBackendTestPulse() async {
        let profile = activeMappingProfile
        let testPacket = DrivePadInputPacket(
            flags: [.steeringActive],
            sessionId: 0,
            sequence: diagnostics.lastSequence &+ 1,
            timestampMicros: UInt64(DispatchTime.now().uptimeNanoseconds / 1_000),
            buttons: DrivePadButton.horn.bitMask,
            dpadHat: DrivePadProtocolConstants.dpadCentered,
            steering: -0.45,
            accelerator: 0.5,
            brake: 0.0
        )
        let encoded = DrivePadPacketCodec.encode(testPacket)
        udpReceiver.ingestPacketData(encoded)
        appendLog("Injected synthetic steering (-0.45) + accelerator (0.50) + horn test frame")

        try? await Task.sleep(for: .milliseconds(250))
        let neutral = DrivePadInputPacket(
            flags: [.neutralReset],
            sessionId: 0,
            sequence: testPacket.sequence &+ 1,
            timestampMicros: UInt64(DispatchTime.now().uptimeNanoseconds / 1_000)
        )
        udpReceiver.ingestPacketData(DrivePadPacketCodec.encode(neutral))
        _ = profile
    }

    private func stopServicesInternal() {
        beacon.stop()
        tcpServer.stop()
        udpReceiver.stop()
        isServerRunning = false
    }

    private func wireCallbacks() {
        udpReceiver.setStateHandler { [weak self] state, diag in
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.controllerState = state
                self.diagnostics = diag
                self.activeBackend.updateState(state, mapping: self.activeMappingProfile)
            }
        }

        tcpServer.setEventHandler { [weak self] event in
            Task { @MainActor [weak self] in
                self?.handleControlEvent(event)
            }
        }
    }

    private func handleControlEvent(_ event: ControlServerEvent) {
        switch event {
        case .devicePaired(let device):
            if let idx = connectedDevices.firstIndex(where: { $0.deviceId == device.deviceId }) {
                connectedDevices[idx] = device
            } else {
                connectedDevices.append(device)
            }
            udpReceiver.setExpectedSessionId(nil) // Accept validated session & allow reconnect cleanly
            appendLog("Paired \(device.deviceName) (\(device.remoteAddress))")

        case .deviceLayoutUpdated(let deviceId, let layout):
            if let idx = connectedDevices.firstIndex(where: { $0.deviceId == deviceId }) {
                connectedDevices[idx].activeLayoutName = layout.layoutName
                connectedDevices[idx].activePresetId = layout.presetId
                connectedDevices[idx].lastSeenAt = Date()
            }
            if let recommended = Self.recommendedProfileId(forPreset: layout.presetId),
               settings.selectedMappingProfileId != recommended {
                selectMappingProfile(id: recommended)
                appendLog("Layout synced: \(layout.layoutName) (auto-switched profile to \(activeMappingProfile.name))")
            } else {
                appendLog("Layout synced: \(layout.layoutName)")
            }

        case .devicePingMeasured(let deviceId, let rttMs):
            if let idx = connectedDevices.firstIndex(where: { $0.deviceId == deviceId }) {
                connectedDevices[idx].rttMs = rttMs
                connectedDevices[idx].lastSeenAt = Date()
            }
            udpReceiver.updateEstimatedLatency(rttMs: rttMs)

        case .deviceDisconnected(let deviceId, let reason):
            markDeviceOffline(deviceId: deviceId, reason: reason)

        case .pairingRejected(let deviceName, let reason):
            appendLog("Rejected pairing from \(deviceName): \(reason)")
        }
    }

    private func markDeviceOffline(deviceId: String, reason: String) {
        if let idx = connectedDevices.firstIndex(where: { $0.deviceId == deviceId }) {
            connectedDevices[idx].isOnline = false
            appendLog("Disconnected \(connectedDevices[idx].deviceName) (\(reason))")
        }
        if settings.neutralizeOnDisconnect {
            udpReceiver.forceNeutralize(reasonStale: false)
        }
    }

    private func appendLog(_ message: String) {
        let formatter = DateFormatter()
        formatter.dateFormat = "HH:mm:ss"
        let line = "[\(formatter.string(from: Date()))] \(message)"
        eventLog.insert(line, at: 0)
        if eventLog.count > 100 {
            eventLog.removeLast(eventLog.count - 100)
        }
    }

    private static func loadJSON<T: Decodable>(from url: URL) -> T? {
        guard let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(T.self, from: data)
    }

    private static func saveJSON<T: Encodable>(_ value: T, to url: URL) {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        guard let data = try? encoder.encode(value) else { return }
        try? data.write(to: url, options: .atomic)
    }

    public static func recommendedProfileId(forPreset presetId: String) -> String? {
        switch presetId.lowercased() {
        case "forza":
            return "forza_default"
        case "ets2", "ets2_steering", "racing":
            return "ets2_default"
        case "touchpad":
            return "touchpad_mouse"
        case "xbox", "playstation", "generic", "generic_gamepad", "fps", "platformer", "minimal":
            return "standard_gamepad"
        default:
            return nil
        }
    }

    public static func fetchLocalIPv4Addresses() -> [String] {
        var addresses: [String] = []
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else { return [] }
        defer { freeifaddrs(ifaddr) }

        for ptr in sequence(first: firstAddr, next: { $0.pointee.ifa_next }) {
            let addr = ptr.pointee
            guard let sa = addr.ifa_addr, sa.pointee.sa_family == UInt8(AF_INET) else { continue }
            let name = String(cString: addr.ifa_name)
            guard name.hasPrefix("en") else { continue }
            var hostname = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            if getnameinfo(sa, socklen_t(sa.pointee.sa_len), &hostname, socklen_t(hostname.count), nil, 0, NI_NUMERICHOST) == 0 {
                let bytes = hostname.prefix(while: { $0 != 0 }).map { UInt8(bitPattern: $0) }
                let ip = String(decoding: bytes, as: UTF8.self)
                if !ip.hasPrefix("127.") {
                    addresses.append("\(name): \(ip)")
                }
            }
        }
        return addresses
    }
}
