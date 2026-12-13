using System.Diagnostics;
using System.IO.Compression;
using System.Net.Http.Json;
using System.Reflection;
using System.Text.Json;

namespace DrivePad.Core.Services;

public sealed record WindowsUpdateInfo(
    string CurrentVersion,
    string LatestVersion,
    string ReleaseTag,
    string ZipDownloadUrl,
    string ExeDownloadUrl,
    string ReleasePageUrl,
    bool IsUpdateAvailable);

public sealed record WindowsUpdateApplyResult(bool Success, string Message);

/// <summary>
/// Checks GitHub Releases (Tushar-AI-Dev/DrivePad) for newer Windows Companion releases
/// and self-updates either a portable folder install (.zip) or standalone single-file (.exe).
/// </summary>
public static class WindowsAppUpdater
{
    private const string LatestApiUrl = "https://api.github.com/repos/Tushar-AI-Dev/DrivePad/releases/latest";

    public static string GetCurrentVersionString()
    {
        Version? v = Assembly.GetEntryAssembly()?.GetName().Version
                     ?? Assembly.GetExecutingAssembly().GetName().Version;
        if (v is null) return "1.0.0";
        return v.Build >= 0 ? $"{v.Major}.{v.Minor}.{v.Build}" : $"{v.Major}.{v.Minor}.0";
    }

    public static async Task<WindowsUpdateInfo> CheckForUpdateAsync(CancellationToken cancellationToken = default)
    {
        string current = GetCurrentVersionString();
        using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(10) };
        http.DefaultRequestHeaders.UserAgent.ParseAdd($"DrivePad-Windows/{current}");
        http.DefaultRequestHeaders.Accept.ParseAdd("application/vnd.github+json");

        using JsonDocument? doc = await http.GetFromJsonAsync<JsonDocument>(LatestApiUrl, cancellationToken).ConfigureAwait(false);
        if (doc is null)
        {
            return new WindowsUpdateInfo(current, current, $"v{current}", "", "", "https://github.com/Tushar-AI-Dev/DrivePad/releases/latest", false);
        }

        JsonElement root = doc.RootElement;
        string tag = root.TryGetProperty("tag_name", out var tagEl) ? (tagEl.GetString() ?? "").Trim() : "";
        string latest = tag.TrimStart('v', 'V');
        string pageUrl = root.TryGetProperty("html_url", out var urlEl)
            ? (urlEl.GetString() ?? "https://github.com/Tushar-AI-Dev/DrivePad/releases/latest")
            : "https://github.com/Tushar-AI-Dev/DrivePad/releases/latest";

        string zipUrl = "";
        string exeUrl = "";
        if (root.TryGetProperty("assets", out JsonElement assets))
        {
            foreach (JsonElement asset in assets.EnumerateArray())
            {
                string name = asset.GetProperty("name").GetString() ?? "";
                string dl = asset.GetProperty("browser_download_url").GetString() ?? "";
                if (name.EndsWith("-win-x64.zip", StringComparison.OrdinalIgnoreCase)) zipUrl = dl;
                else if (name.EndsWith("-win-x64.exe", StringComparison.OrdinalIgnoreCase)) exeUrl = dl;
            }
        }

        bool newer = IsNewerVersion(latest, current) && (!string.IsNullOrWhiteSpace(zipUrl) || !string.IsNullOrWhiteSpace(exeUrl));
        return new WindowsUpdateInfo(current, string.IsNullOrWhiteSpace(latest) ? current : latest, tag, zipUrl, exeUrl, pageUrl, newer);
    }

    public static async Task<WindowsUpdateApplyResult> DownloadAndStageSelfUpdateAsync(
        WindowsUpdateInfo info,
        Action<string>? onStatus = null,
        CancellationToken cancellationToken = default)
    {
        if (!OperatingSystem.IsWindows())
        {
            return new WindowsUpdateApplyResult(false, "Self-update is only supported on Windows.");
        }

        string? exePath = Environment.ProcessPath;
        if (string.IsNullOrWhiteSpace(exePath) || !File.Exists(exePath))
        {
            return new WindowsUpdateApplyResult(false, "Cannot determine running executable path.");
        }

        string baseDir = AppContext.BaseDirectory;
        bool isPortableFolder = File.Exists(Path.Combine(baseDir, "DrivePad.Core.dll"));
        string downloadUrl = (isPortableFolder && !string.IsNullOrWhiteSpace(info.ZipDownloadUrl))
            ? info.ZipDownloadUrl
            : (!string.IsNullOrWhiteSpace(info.ExeDownloadUrl) ? info.ExeDownloadUrl : info.ZipDownloadUrl);

        if (string.IsNullOrWhiteSpace(downloadUrl))
        {
            return new WindowsUpdateApplyResult(false, "No Windows update asset found in release.");
        }

        string stageRoot = Path.Combine(Path.GetTempPath(), $"DrivePadUpdate_{Guid.NewGuid():N}");
        Directory.CreateDirectory(stageRoot);

        try
        {
            onStatus?.Invoke($"Downloading {info.ReleaseTag}...");
            using var http = new HttpClient { Timeout = TimeSpan.FromMinutes(3) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd($"DrivePad-Windows/{info.CurrentVersion}");

            int pid = Environment.ProcessId;
            string scriptPath = Path.Combine(stageRoot, "apply_update.ps1");

            if (downloadUrl.EndsWith(".zip", StringComparison.OrdinalIgnoreCase))
            {
                string zipFile = Path.Combine(stageRoot, "update.zip");
                string extractDir = Path.Combine(stageRoot, "extracted");
                await using (var src = await http.GetStreamAsync(downloadUrl, cancellationToken).ConfigureAwait(false))
                await using (var dst = File.Create(zipFile))
                {
                    await src.CopyToAsync(dst, cancellationToken).ConfigureAwait(false);
                }

                onStatus?.Invoke("Extracting update files...");
                ZipFile.ExtractToDirectory(zipFile, extractDir, overwriteFiles: true);

                string targetDir = Path.GetDirectoryName(exePath) ?? baseDir;
                string ps = $$"""
                    $ErrorActionPreference = 'SilentlyContinue'
                    Wait-Process -Id {{pid}} -Timeout 15
                    Start-Sleep -Milliseconds 400
                    Copy-Item -Path "{{extractDir}}\*" -Destination "{{targetDir}}" -Recurse -Force
                    Start-Process -FilePath "{{exePath}}"
                    """;
                await File.WriteAllTextAsync(scriptPath, ps, cancellationToken).ConfigureAwait(false);
            }
            else
            {
                string newExe = Path.Combine(stageRoot, "DrivePadCompanion_new.exe");
                await using (var src = await http.GetStreamAsync(downloadUrl, cancellationToken).ConfigureAwait(false))
                await using (var dst = File.Create(newExe))
                {
                    await src.CopyToAsync(dst, cancellationToken).ConfigureAwait(false);
                }

                string ps = $$"""
                    $ErrorActionPreference = 'SilentlyContinue'
                    Wait-Process -Id {{pid}} -Timeout 15
                    Start-Sleep -Milliseconds 400
                    Copy-Item -Path "{{newExe}}" -Destination "{{exePath}}" -Force
                    Start-Process -FilePath "{{exePath}}"
                    """;
                await File.WriteAllTextAsync(scriptPath, ps, cancellationToken).ConfigureAwait(false);
            }

            onStatus?.Invoke("Restarting to apply update...");
            Process.Start(new ProcessStartInfo("powershell.exe", $"-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \"{scriptPath}\"")
            {
                UseShellExecute = true,
                WindowStyle = ProcessWindowStyle.Hidden
            });

            return new WindowsUpdateApplyResult(true, "Update staged. Restarting DrivePad Companion...");
        }
        catch (Exception ex)
        {
            return new WindowsUpdateApplyResult(false, $"Update failed: {ex.Message}");
        }
    }

    public static bool IsNewerVersion(string candidate, string current)
    {
        if (string.IsNullOrWhiteSpace(candidate)) return false;
        int[] a = candidate.Split('-')[0].Split('.').Select(s => int.TryParse(s, out int n) ? n : 0).ToArray();
        int[] b = current.Split('-')[0].Split('.').Select(s => int.TryParse(s, out int n) ? n : 0).ToArray();
        int max = Math.Max(a.Length, b.Length);
        for (int i = 0; i < max; i++)
        {
            int av = i < a.Length ? a[i] : 0;
            int bv = i < b.Length ? b[i] : 0;
            if (av != bv) return av > bv;
        }
        return false;
    }
}
