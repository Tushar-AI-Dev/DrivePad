import Foundation
import AppKit

public struct MacUpdateInfo: Sendable, Equatable {
    public let currentVersion: String
    public let latestVersion: String
    public let releaseTag: String
    public let dmgDownloadUrl: String
    public let isUpdateAvailable: Bool
}

public enum MacAppUpdater {
    private static let latestApiUrl = URL(string: "https://api.github.com/repos/Tushar-AI-Dev/DrivePad/releases/latest")!

    public static func currentVersionString() -> String {
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0.0"
    }

    public static func checkForUpdate() async throws -> MacUpdateInfo {
        let current = currentVersionString()
        var request = URLRequest(url: latestApiUrl, timeoutInterval: 10)
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("DrivePad-macOS/\(current)", forHTTPHeaderField: "User-Agent")

        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw NSError(domain: "DrivePadUpdater", code: 1, userInfo: [NSLocalizedDescriptionKey: "GitHub Releases request failed"])
        }

        guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw NSError(domain: "DrivePadUpdater", code: 2, userInfo: [NSLocalizedDescriptionKey: "Invalid GitHub API response"])
        }

        let tag = (json["tag_name"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let latest = tag.hasPrefix("v") || tag.hasPrefix("V") ? String(tag.dropFirst()) : tag
        let assets = json["assets"] as? [[String: Any]] ?? []
        let dmgUrl = assets.first(where: {
            (($0["name"] as? String) ?? "").lowercased().hasSuffix(".dmg")
        })?["browser_download_url"] as? String ?? ""

        let isNewer = isNewerVersion(candidate: latest, current: current) && !dmgUrl.isEmpty
        return MacUpdateInfo(
            currentVersion: current,
            latestVersion: latest.isEmpty ? current : latest,
            releaseTag: tag,
            dmgDownloadUrl: dmgUrl,
            isUpdateAvailable: isNewer
        )
    }

    public static func downloadAndInstall(info: MacUpdateInfo) async throws -> String {
        guard let url = URL(string: info.dmgDownloadUrl) else {
            throw NSError(domain: "DrivePadUpdater", code: 3, userInfo: [NSLocalizedDescriptionKey: "Invalid DMG download URL"])
        }

        let (tmpFile, _) = try await URLSession.shared.download(from: url)
        let dmgPath = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("DrivePadCompanion-\(info.releaseTag).dmg")
        try? FileManager.default.removeItem(at: dmgPath)
        try FileManager.default.moveItem(at: tmpFile, to: dmgPath)

        // Mount DMG quietly and open it (or replace running .app if inside .app bundle)
        let mountDir = "/tmp/DrivePadUpdateMount"
        try? FileManager.default.createDirectory(atPath: mountDir, withIntermediateDirectories: true)

        let attach = Process()
        attach.executableURL = URL(fileURLWithPath: "/usr/bin/hdiutil")
        attach.arguments = ["attach", dmgPath.path, "-mountpoint", mountDir, "-nobrowse", "-quiet"]
        try attach.run()
        attach.waitUntilExit()

        let mountedApp = URL(fileURLWithPath: mountDir).appendingPathComponent("DrivePad Companion.app")
        let bundleURL = Bundle.main.bundleURL

        if attach.terminationStatus == 0,
           bundleURL.pathExtension == "app",
           FileManager.default.fileExists(atPath: mountedApp.path),
           FileManager.default.isWritableFile(atPath: bundleURL.deletingLastPathComponent().path) {
            let pid = ProcessInfo.processInfo.processIdentifier
            let script = """
            while kill -0 \(pid) 2>/dev/null; do sleep 0.2; done
            rm -rf "\(bundleURL.path)"
            cp -R "\(mountedApp.path)" "\(bundleURL.path)"
            hdiutil detach "\(mountDir)" -quiet || true
            open -n "\(bundleURL.path)"
            """
            let relaunch = Process()
            relaunch.executableURL = URL(fileURLWithPath: "/bin/zsh")
            relaunch.arguments = ["-c", script]
            try relaunch.run()
            await MainActor.run {
                NSApplication.shared.terminate(nil)
            }
            return "Updating and relaunching DrivePad Companion..."
        } else {
            NSWorkspace.shared.open(dmgPath)
            return "Downloaded \(dmgPath.lastPathComponent) and opened installer."
        }
    }

    public static func isNewerVersion(candidate: String, current: String) -> Bool {
        let candParts = candidate.split(separator: "-", maxSplits: 1).first?.split(separator: ".").compactMap { Int($0) } ?? []
        let curParts = current.split(separator: "-", maxSplits: 1).first?.split(separator: ".").compactMap { Int($0) } ?? []
        guard !candParts.isEmpty else { return false }
        let maxLen = max(candParts.count, curParts.count)
        for i in 0..<maxLen {
            let a = i < candParts.count ? candParts[i] : 0
            let b = i < curParts.count ? curParts[i] : 0
            if a != b { return a > b }
        }
        return false
    }
}
