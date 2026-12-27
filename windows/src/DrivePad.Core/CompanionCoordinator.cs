using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Diagnostics;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Runtime.CompilerServices;
using System.Security.Cryptography;
using System.Text.Json;
using DrivePad.Core.Backends;
using DrivePad.Core.Models;
using DrivePad.Core.Networking;
using DrivePad.Protocol;

namespace DrivePad.Core;

/// <summary>
/// Top-level coordinator bridging Windows UDP/TCP receivers, pairing state, settings persistence,
/// and the modular IControllerBackend output driver.
/// </summary>
public sealed class CompanionCoordinator : INotifyPropertyChanged, IDisposable
{
    public event PropertyChangedEventHandler? PropertyChanged;

    private readonly Action<Action> _dispatchToUi;
    private readonly string _configDirectory;
    private readonly UdpInputReceiver _udpReceiver = new();
    private readonly TcpControlServer _tcpServer = new();
    private readonly DiscoveryBeaconBroadcaster _beacon = new();

    private static readonly JsonSerializerOptions JsonOptions = new()
    {
        WriteIndented = true,
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase
    };

    private bool _isServerRunning;
    private ControllerState _controllerState = ControllerState.Neutral;
    private NetworkDiagnostics _diagnostics = new();
    private BackendStatus _backendStatus = new BackendStatus.Disconnected();
    private string? _lastErrorMessage;
    private bool _isViGEmInstalled;
    private bool _isInstallingViGEm;
    private string? _viGEmInstallStatusMessage;
    private ControllerMappingProfile _cachedActiveProfile;
    private IControllerBackend _cachedActiveBackend;
    private long _lastUiDispatchTicks;
    private uint _lastUiButtons;
    private bool _lastUiNeutralized = true;

    public bool IsServerRunning
    {
        get => _isServerRunning;
        private set => SetField(ref _isServerRunning, value);
    }

    public ControllerState ControllerState
    {
        get => _controllerState;
        private set => SetField(ref _controllerState, value);
    }

    public NetworkDiagnostics Diagnostics
    {
        get => _diagnostics;
        private set => SetField(ref _diagnostics, value);
    }

    public BackendStatus BackendStatus
    {
        get => _backendStatus;
        private set => SetField(ref _backendStatus, value);
    }

    public string? LastErrorMessage
    {
        get => _lastErrorMessage;
        private set => SetField(ref _lastErrorMessage, value);
    }

    public bool IsViGEmInstalled
    {
        get => _isViGEmInstalled;
        private set => SetField(ref _isViGEmInstalled, value);
    }

    public bool IsInstallingViGEm
    {
        get => _isInstallingViGEm;
        private set => SetField(ref _isInstallingViGEm, value);
    }

    public string? ViGEmInstallStatusMessage
    {
        get => _viGEmInstallStatusMessage;
        private set => SetField(ref _viGEmInstallStatusMessage, value);
    }

    public ObservableCollection<ConnectedAndroidDevice> ConnectedDevices { get; } = new();
    public ObservableCollection<DetectedSystemController> SystemControllers { get; } = new();
    public ObservableCollection<string> LocalIpAddresses { get; } = new();
    public ObservableCollection<string> EventLog { get; } = new();

    public CompanionServerSettings Settings { get; }
    public ObservableCollection<ControllerMappingProfile> MappingProfiles { get; }
    public IReadOnlyList<IControllerBackend> AvailableBackends { get; }

    public IControllerBackend ActiveBackend => _cachedActiveBackend;

    public ControllerMappingProfile ActiveMappingProfile => _cachedActiveProfile;

    public CompanionCoordinator(string? configDirectory = null, Action<Action>? uiDispatcher = null)
    {
        _dispatchToUi = uiDispatcher ?? (action => action());

        string appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
        string defaultDir = Path.Combine(
            string.IsNullOrWhiteSpace(appData) ? Path.GetTempPath() : appData,
            "DrivePad");
        _configDirectory = configDirectory ?? defaultDir;
        Directory.CreateDirectory(_configDirectory);

        Settings = LoadJson<CompanionServerSettings>(Path.Combine(_configDirectory, "settings.json"))
            ?? new CompanionServerSettings();

        var defaults = new List<ControllerMappingProfile>
        {
            ControllerMappingProfile.CreateEts2Default(),
            ControllerMappingProfile.CreateForzaRacing(),
            ControllerMappingProfile.CreateStandardGamepad(),
            ControllerMappingProfile.CreateTouchpadMouse()
        };
        var loadedProfiles = LoadJson<List<ControllerMappingProfile>>(Path.Combine(_configDirectory, "mappings.json"));
        List<ControllerMappingProfile> mergedProfiles;
        if (loadedProfiles is { Count: > 0 })
        {
            mergedProfiles = loadedProfiles;
            var existingIds = new HashSet<string>(mergedProfiles.Select(p => p.Id), StringComparer.OrdinalIgnoreCase);
            bool modified = false;
            foreach (ControllerMappingProfile p in mergedProfiles)
            {
                if (p.RightStickDeadZone >= 0.05f)
                {
                    p.RightStickDeadZone = 0.012f;
                    modified = true;
                }
                if (p.Id == "forza_default" && !p.ForwardExtraButtonsAsKeyboard)
                {
                    p.ForwardExtraButtonsAsKeyboard = true;
                    modified = true;
                }
            }
            foreach (ControllerMappingProfile def in defaults)
            {
                if (!existingIds.Contains(def.Id))
                {
                    mergedProfiles.Add(def);
                    modified = true;
                }
            }
            if (modified)
            {
                SaveJson(mergedProfiles, Path.Combine(_configDirectory, "mappings.json"));
            }
        }
        else
        {
            mergedProfiles = defaults;
        }
        MappingProfiles = new ObservableCollection<ControllerMappingProfile>(mergedProfiles);

        AvailableBackends = new IControllerBackend[]
        {
            new ViGEmXbox360Backend(),
            new Win32SendInputBackend(),
            new MonitorOnlyBackend()
        };

        _cachedActiveBackend = AvailableBackends.FirstOrDefault(b => b.Id == Settings.SelectedBackendId) ?? AvailableBackends[0];
        _cachedActiveProfile = MappingProfiles.FirstOrDefault(p => p.Id == Settings.SelectedMappingProfileId) ?? MappingProfiles[0];

        RefreshLocalIpAddresses();
        WireCallbacks();
        RefreshSystemControllers();
    }

    public async Task StartServicesAsync()
    {
        StopServicesInternal();
        LastErrorMessage = null;
        RefreshLocalIpAddresses();

        _udpReceiver.UpdateWatchdogSettings(Settings.StaleInputTimeoutMs, Settings.NeutralizeOnDisconnect);
        _tcpServer.UpdateConfiguration(Settings.UdpPort, Settings.RequirePairingPin, Settings.PairingPin);

        try
        {
            _udpReceiver.Start(Settings.UdpPort);
            _tcpServer.Start(Settings.TcpPort);
            if (Settings.EnableUdpBroadcastBeacon)
            {
                _beacon.Start(Settings.DiscoveryPort, Settings.TcpPort, Settings.UdpPort, Settings.RequirePairingPin);
            }
            IsServerRunning = true;
            AppendLog($"Server listening on UDP {Settings.UdpPort} / TCP {Settings.TcpPort}");
        }
        catch (Exception ex)
        {
            LastErrorMessage = $"Network startup failed: {ex.Message}";
            AppendLog($"Network error: {ex.Message}");
        }

        await ConnectSelectedBackendAsync();
        RefreshSystemControllers();
    }

    public async Task StopServicesAsync()
    {
        StopServicesInternal();
        await ActiveBackend.DisconnectAsync();
        _dispatchToUi(() => BackendStatus = ActiveBackend.GetStatus());
        AppendLog("Companion services stopped");
    }

    public async Task SelectBackendAsync(string backendId)
    {
        if (Settings.SelectedBackendId == backendId) return;
        await ActiveBackend.DisconnectAsync();
        Settings.SelectedBackendId = backendId;
        _cachedActiveBackend = AvailableBackends.FirstOrDefault(b => b.Id == backendId) ?? AvailableBackends[0];
        SaveSettings();
        OnPropertyChanged(nameof(ActiveBackend));
        await ConnectSelectedBackendAsync();
        RefreshSystemControllers();
    }

    public async Task ConnectSelectedBackendAsync()
    {
        IControllerBackend backend = ActiveBackend;
        await backend.ConnectAsync();
        BackendStatus status = backend.GetStatus();

        if (backend.Id == "vigem_xbox360" && status is BackendStatus.Unavailable)
        {
            IsViGEmInstalled = false;
            AppendLog("ViGEmBus driver not detected; falling back to Win32 Keyboard & Mouse Bridge");
            Settings.SelectedBackendId = "win32_sendinput";
            _cachedActiveBackend = AvailableBackends.FirstOrDefault(b => b.Id == "win32_sendinput") ?? AvailableBackends[0];
            SaveSettings();
            OnPropertyChanged(nameof(ActiveBackend));
            backend = ActiveBackend;
            await backend.ConnectAsync();
            status = backend.GetStatus();
        }
        else if (backend.Id == "vigem_xbox360" && status.IsReady)
        {
            IsViGEmInstalled = true;
        }
        else
        {
            IsViGEmInstalled = ViGEmXbox360Backend.IsDriverAvailable();
        }

        _dispatchToUi(() => BackendStatus = status);
        AppendLog($"Backend '{backend.DisplayName}' -> {status.ShortLabel}");
        RefreshSystemControllers();
    }

    public async Task<ViGEmInstallResult> InstallViGEmDriverAsync()
    {
        if (IsInstallingViGEm)
        {
            return new ViGEmInstallResult(false, "ViGEmBus installation already in progress.");
        }

        IsInstallingViGEm = true;
        ViGEmInstallStatusMessage = "Starting ViGEmBus installer...";
        AppendLog("Downloading & installing ViGEmBus Virtual Xbox 360 driver...");

        try
        {
            ViGEmInstallResult result = await ViGEmDriverInstaller.DownloadAndRunInstallerAsync(
                msg => ViGEmInstallStatusMessage = msg);

            ViGEmInstallStatusMessage = result.Message;
            AppendLog(result.Message);

            if (result.Success)
            {
                IsViGEmInstalled = ViGEmXbox360Backend.IsDriverAvailable();
                if (IsViGEmInstalled)
                {
                    await SelectBackendAsync("vigem_xbox360");
                }
            }
            return result;
        }
        finally
        {
            IsInstallingViGEm = false;
        }
    }

    public void DisconnectDevice(string deviceId)
    {
        _tcpServer.DisconnectDevice(deviceId);
        MarkDeviceOffline(deviceId, "disconnected_by_host");
    }

    public void RegeneratePairingPin()
    {
        Settings.PairingPin = RandomNumberGenerator.GetInt32(100000, 1000000).ToString("D6");
        SaveSettings();
        _tcpServer.UpdateConfiguration(Settings.UdpPort, Settings.RequirePairingPin, Settings.PairingPin);
        if (Settings.EnableUdpBroadcastBeacon && IsServerRunning)
        {
            _beacon.Start(Settings.DiscoveryPort, Settings.TcpPort, Settings.UdpPort, Settings.RequirePairingPin);
        }
        AppendLog("Pairing PIN rotated");
    }

    public void SaveSettings()
    {
        SaveJson(Settings, Path.Combine(_configDirectory, "settings.json"));
        _udpReceiver.UpdateWatchdogSettings(Settings.StaleInputTimeoutMs, Settings.NeutralizeOnDisconnect);
        _tcpServer.UpdateConfiguration(Settings.UdpPort, Settings.RequirePairingPin, Settings.PairingPin);
    }

    public void UpdateMappingProfile(ControllerMappingProfile profile)
    {
        _dispatchToUi(() =>
        {
            int idx = -1;
            for (int i = 0; i < MappingProfiles.Count; i++)
            {
                if (MappingProfiles[i].Id == profile.Id)
                {
                    idx = i;
                    break;
                }
            }
            if (idx >= 0) MappingProfiles[idx] = profile;
            else MappingProfiles.Add(profile);

            SaveJson(MappingProfiles.ToList(), Path.Combine(_configDirectory, "mappings.json"));
            _cachedActiveProfile = MappingProfiles.FirstOrDefault(p => p.Id == Settings.SelectedMappingProfileId) ?? MappingProfiles[0];
            OnPropertyChanged(nameof(ActiveMappingProfile));
            ActiveBackend.UpdateState(ControllerState, ActiveMappingProfile);
        });
    }

    public void SelectMappingProfile(string id)
    {
        Settings.SelectedMappingProfileId = id;
        _cachedActiveProfile = MappingProfiles.FirstOrDefault(p => p.Id == id) ?? MappingProfiles[0];
        SaveSettings();
        OnPropertyChanged(nameof(ActiveMappingProfile));
        ActiveBackend.UpdateState(ControllerState, ActiveMappingProfile);
    }

    public void RecenterMouseSteering()
    {
        if (ActiveBackend is Win32SendInputBackend sendInput)
        {
            sendInput.RecenterMouseSteeringTracker();
            AppendLog("Mouse steering center re-aligned");
        }
    }

    public void RefreshSystemControllers()
    {
        List<DetectedSystemController> detected = WindowsControllerProbe.EnumerateDetectedControllers();
        _dispatchToUi(() =>
        {
            SystemControllers.Clear();
            foreach (DetectedSystemController ctrl in detected)
            {
                SystemControllers.Add(ctrl);
            }
        });
    }

    public void RefreshLocalIpAddresses()
    {
        List<string> ips = FetchLocalIPv4Addresses();
        _dispatchToUi(() =>
        {
            LocalIpAddresses.Clear();
            foreach (string ip in ips) LocalIpAddresses.Add(ip);
        });
    }

    /// <summary>
    /// Injects a short synthetic steering/throttle/horn pulse through the active backend
    /// to verify Windows &amp; ETS2 input reception independently of Android Wi-Fi.
    /// </summary>
    public async Task RunSyntheticBackendTestPulseAsync()
    {
        uint nextSeq = unchecked(Diagnostics.LastSequence + 1);
        ulong nowMicros = (ulong)(Stopwatch.GetTimestamp() * 1_000_000.0 / Stopwatch.Frequency);
        var testPacket = new DrivePadInputPacket(
            Flags: PacketFlags.SteeringActive,
            SessionId: 0,
            Sequence: nextSeq,
            TimestampMicros: nowMicros,
            Buttons: DrivePadButton.Horn.BitMask(),
            DpadHat: DrivePadProtocolConstants.DpadCentered,
            Steering: -0.45f,
            Accelerator: 0.50f,
            Brake: 0.0f);

        _udpReceiver.IngestPacketData(DrivePadPacketCodec.Encode(testPacket));
        AppendLog("Injected synthetic steering (-0.45) + accelerator (0.50) + horn test frame");

        await Task.Delay(250).ConfigureAwait(false);

        ulong neutralMicros = (ulong)(Stopwatch.GetTimestamp() * 1_000_000.0 / Stopwatch.Frequency);
        var neutralPacket = new DrivePadInputPacket(
            Flags: PacketFlags.NeutralReset,
            SessionId: 0,
            Sequence: unchecked(nextSeq + 1),
            TimestampMicros: neutralMicros);

        _udpReceiver.IngestPacketData(DrivePadPacketCodec.Encode(neutralPacket));
    }

    private void StopServicesInternal()
    {
        _beacon.Stop();
        _tcpServer.Stop();
        _udpReceiver.Stop();
        _dispatchToUi(() => IsServerRunning = false);
    }

    private void WireCallbacks()
    {
        _udpReceiver.StateUpdated += (state, diag) =>
        {
            // Apply OS controller output immediately at full 120+ Hz with zero LINQ allocations.
            _cachedActiveBackend.UpdateState(state, _cachedActiveProfile);

            // Throttle WPF UI telemetry redraws to ~30 Hz (unless buttons or neutral state changed)
            // so the UI Dispatcher never backs up during high-rate gameplay streaming.
            long nowTicks = Stopwatch.GetTimestamp();
            bool urgentUi = state.Buttons != _lastUiButtons || state.IsNeutralized != _lastUiNeutralized;
            if (urgentUi || Stopwatch.GetElapsedTime(_lastUiDispatchTicks, nowTicks).TotalMilliseconds >= 33.0)
            {
                _lastUiDispatchTicks = nowTicks;
                _lastUiButtons = state.Buttons;
                _lastUiNeutralized = state.IsNeutralized;
                _dispatchToUi(() =>
                {
                    ControllerState = state;
                    Diagnostics = diag;
                });
            }
        };

        _udpReceiver.FirstPacketReceived += sender =>
        {
            AppendLog($"Receiving live UDP input stream from {sender}");
        };

        _tcpServer.EventRaised += evt =>
        {
            _dispatchToUi(() => HandleControlEvent(evt));
        };
    }

    private void HandleControlEvent(ControlServerEvent evt)
    {
        switch (evt)
        {
            case ControlServerEvent.DevicePaired paired:
            {
                ConnectedAndroidDevice device = paired.Device;
                int idx = FindDeviceIndex(device.DeviceId);
                if (idx >= 0) ConnectedDevices[idx] = device;
                else ConnectedDevices.Add(device);

                _udpReceiver.SetExpectedSessionId(null);
                AppendLog($"Paired {device.DeviceName} ({device.RemoteAddress})");
                break;
            }
            case ControlServerEvent.DeviceLayoutUpdated updated:
            {
                int idx = FindDeviceIndex(updated.DeviceId);
                if (idx >= 0)
                {
                    ConnectedAndroidDevice clone = ConnectedDevices[idx].Clone();
                    clone.ActiveLayoutName = updated.Layout.LayoutName;
                    clone.ActivePresetId = updated.Layout.PresetId;
                    clone.LastSeenAt = DateTimeOffset.UtcNow;
                    ConnectedDevices[idx] = clone;
                }
                string? recommendedProfile = RecommendedProfileIdForPreset(updated.Layout.PresetId);
                if (recommendedProfile is not null && Settings.SelectedMappingProfileId != recommendedProfile)
                {
                    SelectMappingProfile(recommendedProfile);
                    AppendLog($"Layout synced: {updated.Layout.LayoutName} (auto-switched profile to {ActiveMappingProfile.Name})");
                }
                else
                {
                    AppendLog($"Layout synced: {updated.Layout.LayoutName}");
                }
                break;
            }
            case ControlServerEvent.DevicePingMeasured ping:
            {
                int idx = FindDeviceIndex(ping.DeviceId);
                if (idx >= 0)
                {
                    ConnectedAndroidDevice clone = ConnectedDevices[idx].Clone();
                    clone.RttMs = ping.RttMs;
                    clone.LastSeenAt = DateTimeOffset.UtcNow;
                    ConnectedDevices[idx] = clone;
                }
                _udpReceiver.UpdateEstimatedLatency(ping.RttMs);
                break;
            }
            case ControlServerEvent.DeviceDisconnected disc:
                MarkDeviceOffline(disc.DeviceId, disc.Reason);
                break;

            case ControlServerEvent.PairingRejected rejected:
                AppendLog($"Rejected pairing from {rejected.DeviceName}: {rejected.Reason}");
                break;
        }
    }

    public static string? RecommendedProfileIdForPreset(string presetId)
    {
        return presetId.ToLowerInvariant() switch
        {
            "forza" => "forza_default",
            "touchpad" => "touchpad_mouse",
            "ets2" or "ets2_steering" or "racing" => "ets2_default",
            "xbox" or "playstation" or "generic" or "generic_gamepad" or "fps" or "platformer" or "minimal" => "standard_gamepad",
            _ => null
        };
    }

    private void MarkDeviceOffline(string deviceId, string reason)
    {
        _dispatchToUi(() =>
        {
            int idx = FindDeviceIndex(deviceId);
            if (idx >= 0)
            {
                ConnectedAndroidDevice clone = ConnectedDevices[idx].Clone();
                clone.IsOnline = false;
                ConnectedDevices[idx] = clone;
                AppendLog($"Disconnected {clone.DeviceName} ({reason})");
            }
        });

        if (Settings.NeutralizeOnDisconnect)
        {
            _udpReceiver.ForceNeutralize(reasonStale: false);
        }
    }

    private int FindDeviceIndex(string deviceId)
    {
        for (int i = 0; i < ConnectedDevices.Count; i++)
        {
            if (ConnectedDevices[i].DeviceId == deviceId) return i;
        }
        return -1;
    }

    private void AppendLog(string message)
    {
        string line = $"[{DateTime.Now:HH:mm:ss}] {message}";
        _dispatchToUi(() =>
        {
            EventLog.Insert(0, line);
            while (EventLog.Count > 100)
            {
                EventLog.RemoveAt(EventLog.Count - 1);
            }
        });
    }

    public static List<string> FetchLocalIPv4Addresses()
    {
        var addresses = new List<string>();
        try
        {
            foreach (NetworkInterface nic in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (nic.OperationalStatus != OperationalStatus.Up ||
                    nic.NetworkInterfaceType == NetworkInterfaceType.Loopback)
                {
                    continue;
                }

                foreach (UnicastIPAddressInformation ua in nic.GetIPProperties().UnicastAddresses)
                {
                    if (ua.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                    string ip = ua.Address.ToString();
                    if (!ip.StartsWith("127.", StringComparison.Ordinal) &&
                        !ip.StartsWith("169.254.", StringComparison.Ordinal))
                    {
                        addresses.Add($"{nic.Name}: {ip}");
                    }
                }
            }
        }
        catch
        {
            // Ignore interface enumeration errors
        }
        return addresses;
    }

    private static T? LoadJson<T>(string path)
    {
        try
        {
            if (!File.Exists(path)) return default;
            string json = File.ReadAllText(path);
            return JsonSerializer.Deserialize<T>(json, JsonOptions);
        }
        catch
        {
            return default;
        }
    }

    private static void SaveJson<T>(T value, string path)
    {
        try
        {
            string json = JsonSerializer.Serialize(value, JsonOptions);
            File.WriteAllText(path, json);
        }
        catch
        {
            // Ignore write errors
        }
    }

    private bool SetField<T>(ref T field, T value, [CallerMemberName] string? name = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value)) return false;
        field = value;
        OnPropertyChanged(name);
        return true;
    }

    private void OnPropertyChanged([CallerMemberName] string? name = null) =>
        _dispatchToUi(() => PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name)));

    public void Dispose()
    {
        StopServicesInternal();
        _udpReceiver.Dispose();
        _tcpServer.Dispose();
        _beacon.Dispose();
        foreach (IControllerBackend backend in AvailableBackends)
        {
            backend.Dispose();
        }
    }
}
