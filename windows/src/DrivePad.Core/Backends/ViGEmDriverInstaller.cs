using System.ComponentModel;
using System.Diagnostics;
using System.Net.Http.Json;
using System.Text.Json;

namespace DrivePad.Core.Backends;

public sealed record ViGEmInstallResult(bool Success, string Message);

/// <summary>
/// Downloads and launches the official signed Nefarius ViGEmBus installer on Windows
/// so controller-based games (Resident Evil, GTA, Forza, ETS2, Steam) see a real Xbox 360 gamepad.
/// </summary>
public static class ViGEmDriverInstaller
{
    private const string LatestApiUrl = "https://api.github.com/repos/nefarius/ViGEmBus/releases/latest";
    private const string FallbackDownloadUrl =
        "https://github.com/nefarius/ViGEmBus/releases/download/v1.22.0/ViGEmBus_1.22.0_x64_x86_arm64.exe";

    public static async Task<ViGEmInstallResult> DownloadAndRunInstallerAsync(
        Action<string>? onProgress = null,
        CancellationToken cancellationToken = default)
    {
        if (!OperatingSystem.IsWindows())
        {
            return new ViGEmInstallResult(false, "ViGEmBus installer only runs on Windows.");
        }

        string tempExe = Path.Combine(Path.GetTempPath(), "DrivePad_ViGEmBusSetup.exe");
        try
        {
            onProgress?.Invoke("Resolving latest official ViGEmBus release...");
            string downloadUrl = await ResolveDownloadUrlAsync(cancellationToken).ConfigureAwait(false);

            onProgress?.Invoke("Downloading ViGEmBus driver setup...");
            using var http = new HttpClient { Timeout = TimeSpan.FromMinutes(2) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("DrivePad-Windows-Companion/1.0");

            await using (var src = await http.GetStreamAsync(downloadUrl, cancellationToken).ConfigureAwait(false))
            await using (var dst = File.Create(tempExe))
            {
                await src.CopyToAsync(dst, cancellationToken).ConfigureAwait(false);
            }

            onProgress?.Invoke("Running ViGEmBus setup (accept UAC prompt)...");
            var psi = new ProcessStartInfo(tempExe)
            {
                UseShellExecute = true,
                Verb = "runas"
            };
            using Process? proc = Process.Start(psi);
            if (proc is null)
            {
                return new ViGEmInstallResult(false, "Could not launch ViGEmBus installer.");
            }

            await proc.WaitForExitAsync(cancellationToken).ConfigureAwait(false);
            if (proc.ExitCode != 0)
            {
                return new ViGEmInstallResult(false, $"ViGEmBus installer exited with code {proc.ExitCode}.");
            }

            return new ViGEmInstallResult(true, "ViGEmBus driver installed successfully.");
        }
        catch (Win32Exception ex) when (ex.NativeErrorCode == 1223)
        {
            return new ViGEmInstallResult(false, "Installation cancelled at UAC prompt.");
        }
        catch (Exception ex)
        {
            return new ViGEmInstallResult(false, $"Automatic download failed: {ex.Message}");
        }
    }

    private static async Task<string> ResolveDownloadUrlAsync(CancellationToken cancellationToken)
    {
        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(10) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("DrivePad-Windows-Companion/1.0");
            using JsonDocument? doc = await http.GetFromJsonAsync<JsonDocument>(LatestApiUrl, cancellationToken).ConfigureAwait(false);
            if (doc is not null && doc.RootElement.TryGetProperty("assets", out JsonElement assets))
            {
                foreach (JsonElement asset in assets.EnumerateArray())
                {
                    string? name = asset.GetProperty("name").GetString();
                    string? url = asset.GetProperty("browser_download_url").GetString();
                    if (!string.IsNullOrWhiteSpace(name) &&
                        !string.IsNullOrWhiteSpace(url) &&
                        name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                    {
                        return url;
                    }
                }
            }
        }
        catch
        {
            // Fall back to known v1.22.0 URL
        }

        return FallbackDownloadUrl;
    }
}
