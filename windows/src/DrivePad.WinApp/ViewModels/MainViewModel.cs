using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Diagnostics;
using System.Runtime.CompilerServices;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using DrivePad.Core;
using DrivePad.Core.Backends;
using DrivePad.Core.Models;
using DrivePad.Core.Services;
using DrivePad.Protocol;

namespace DrivePad.WinApp.ViewModels;

public enum CompanionTab
{
    Dashboard,
    Devices,
    Monitor,
    Mapping,
    Backend,
    Network,
    Diagnostics
}

public sealed class ButtonChannelItem : INotifyPropertyChanged
{
    public event PropertyChangedEventHandler? PropertyChanged;

    private static readonly Brush ActiveBg = new SolidColorBrush(Color.FromArgb(46, 51, 214, 125));
    private static readonly Brush IdleBg = new SolidColorBrush(Color.FromRgb(32, 39, 54));
    private static readonly Brush ActiveDot = new SolidColorBrush(Color.FromRgb(51, 214, 125));
    private static readonly Brush IdleDot = new SolidColorBrush(Color.FromArgb(80, 255, 255, 255));
    private static readonly Brush ActiveText = Brushes.White;
    private static readonly Brush IdleText = new SolidColorBrush(Color.FromArgb(173, 255, 255, 255));

    public DrivePadButton Button { get; }
    public string DisplayName { get; }

    private bool _isPressed;
    public bool IsPressed
    {
        get => _isPressed;
        set
        {
            if (_isPressed == value) return;
            _isPressed = value;
            PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(IsPressed)));
            PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(CardBackground)));
            PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(DotBrush)));
            PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(LabelBrush)));
        }
    }

    public Brush CardBackground => _isPressed ? ActiveBg : IdleBg;
    public Brush DotBrush => _isPressed ? ActiveDot : IdleDot;
    public Brush LabelBrush => _isPressed ? ActiveText : IdleText;

    public ButtonChannelItem(DrivePadButton button)
    {
        Button = button;
        DisplayName = button.DisplayName();
    }
}

public sealed class BackendCardItem
{
    public required string Id { get; init; }
    public required string DisplayName { get; init; }
    public required string Summary { get; init; }
    public required bool IsSelected { get; init; }
    public required string StatusLabel { get; init; }
    public required Brush StatusBrush { get; init; }
    public required string AnalogBadge { get; init; }
    public required string GamepadBadge { get; init; }
    public required string? DriverRequirement { get; init; }
    public required string? UnavailableReason { get; init; }
    public required string? UnavailableRemediation { get; init; }
    public Visibility ShowUnavailable => UnavailableReason is not null ? Visibility.Visible : Visibility.Collapsed;
    public Visibility ShowDriverNote => DriverRequirement is not null ? Visibility.Visible : Visibility.Collapsed;
    public string ActionLabel => IsSelected ? "Selected" : "Use Backend";
    public bool CanSelect => !IsSelected;
}

public sealed class AxisRuleItem
{
    private readonly Action _onChanged;
    public AxisMappingRule Rule { get; }
    public string SourceName => Rule.Source.DisplayName();
    public HidTargetAxis[] AllTargets { get; } = Enum.GetValues<HidTargetAxis>();

    public HidTargetAxis TargetHidAxis
    {
        get => Rule.TargetHidAxis;
        set { if (Rule.TargetHidAxis != value) { Rule.TargetHidAxis = value; _onChanged(); } }
    }

    public bool Inverted
    {
        get => Rule.Inverted;
        set { if (Rule.Inverted != value) { Rule.Inverted = value; _onChanged(); } }
    }

    public double Sensitivity
    {
        get => Rule.Sensitivity;
        set { if (Math.Abs(Rule.Sensitivity - value) > 0.001) { Rule.Sensitivity = (float)value; _onChanged(); } }
    }

    public string SensitivityText => $"Sens {Rule.Sensitivity:F2}";

    public AxisRuleItem(AxisMappingRule rule, Action onChanged)
    {
        Rule = rule;
        _onChanged = onChanged;
    }
}

public sealed class ButtonRuleItem
{
    private readonly Action _onChanged;
    public ButtonMappingRule Rule { get; }
    public string SourceName => Rule.Source.DisplayName();
    public int[] AllHidIndices { get; } = Enumerable.Range(1, 32).ToArray();

    public int HidButtonIndex
    {
        get => Rule.HidButtonIndex;
        set { if (Rule.HidButtonIndex != value) { Rule.HidButtonIndex = value; _onChanged(); } }
    }

    public string KeyLabel => string.IsNullOrWhiteSpace(Rule.KeyLabel) ? "Unbound" : Rule.KeyLabel;

    public ButtonRuleItem(ButtonMappingRule rule, Action onChanged)
    {
        Rule = rule;
        _onChanged = onChanged;
    }
}

public sealed class MainViewModel : INotifyPropertyChanged, IDisposable
{
    public event PropertyChangedEventHandler? PropertyChanged;

    private static readonly Brush CyanBrush = new SolidColorBrush(Color.FromRgb(46, 199, 245));
    private static readonly Brush AmberBrush = new SolidColorBrush(Color.FromRgb(250, 173, 46));
    private static readonly Brush GreenBrush = new SolidColorBrush(Color.FromRgb(51, 214, 125));
    private static readonly Brush RedBrush = new SolidColorBrush(Color.FromRgb(245, 77, 87));
    private static readonly Brush MutedBrush = new SolidColorBrush(Color.FromArgb(140, 255, 255, 255));

    private readonly Dispatcher _dispatcher;
    public CompanionCoordinator Coordinator { get; }

    private CompanionTab _selectedTab = CompanionTab.Dashboard;
    public CompanionTab SelectedTab
    {
        get => _selectedTab;
        set
        {
            if (_selectedTab == value) return;
            _selectedTab = value;
            OnPropertyChanged();
            OnPropertyChanged(nameof(IsDashboardTab));
            OnPropertyChanged(nameof(IsDevicesTab));
            OnPropertyChanged(nameof(IsMonitorTab));
            OnPropertyChanged(nameof(IsMappingTab));
            OnPropertyChanged(nameof(IsBackendTab));
            OnPropertyChanged(nameof(IsNetworkTab));
            OnPropertyChanged(nameof(IsDiagnosticsTab));
        }
    }

    public bool IsDashboardTab { get => SelectedTab == CompanionTab.Dashboard; set { if (value) SelectedTab = CompanionTab.Dashboard; } }
    public bool IsDevicesTab { get => SelectedTab == CompanionTab.Devices; set { if (value) SelectedTab = CompanionTab.Devices; } }
    public bool IsMonitorTab { get => SelectedTab == CompanionTab.Monitor; set { if (value) SelectedTab = CompanionTab.Monitor; } }
    public bool IsMappingTab { get => SelectedTab == CompanionTab.Mapping; set { if (value) SelectedTab = CompanionTab.Mapping; } }
    public bool IsBackendTab { get => SelectedTab == CompanionTab.Backend; set { if (value) SelectedTab = CompanionTab.Backend; } }
    public bool IsNetworkTab { get => SelectedTab == CompanionTab.Network; set { if (value) SelectedTab = CompanionTab.Network; } }
    public bool IsDiagnosticsTab { get => SelectedTab == CompanionTab.Diagnostics; set { if (value) SelectedTab = CompanionTab.Diagnostics; } }

    public ObservableCollection<ButtonChannelItem> ButtonChannels { get; } = new();
    public ObservableCollection<BackendCardItem> BackendCards { get; } = new();
    public ObservableCollection<AxisRuleItem> AxisRules { get; } = new();
    public ObservableCollection<ButtonRuleItem> ButtonRules { get; } = new();

    public ICommand ToggleServerCommand { get; }
    public ICommand SendTestPulseCommand { get; }
    public ICommand RegeneratePinCommand { get; }
    public ICommand ApplyNetworkSettingsCommand { get; }
    public ICommand RefreshControllersCommand { get; }
    public ICommand RecenterMouseCommand { get; }
    public ICommand SelectBackendCommand { get; }
    public ICommand ReconnectBackendCommand { get; }
    public ICommand DisconnectDeviceCommand { get; }
    public ICommand NavigateTabCommand { get; }
    public ICommand OpenViGEmDownloadCommand { get; }
    public ICommand InstallViGEmCommand { get; }
    public ICommand CopyFirewallCommand { get; }
    public ICommand AllowFirewallCommand { get; }
    public ICommand CheckUpdatesCommand { get; }
    public ICommand ApplyUpdateCommand { get; }
    public ICommand RemindLaterCommand { get; }

    private WindowsUpdateInfo? _availableUpdate;
    private bool _isCheckingUpdate;
    private bool _isApplyingUpdate;
    private bool _showUpdatePrompt;
    private bool _isUpdateNotificationDismissed;
    private string? _updateStatusMessage;

    public MainViewModel(Dispatcher dispatcher)
    {
        _dispatcher = dispatcher;
        Coordinator = new CompanionCoordinator(uiDispatcher: action =>
        {
            if (dispatcher.CheckAccess()) action();
            else dispatcher.BeginInvoke(action);
        });

        foreach (DrivePadButton btn in Enum.GetValues<DrivePadButton>())
        {
            ButtonChannels.Add(new ButtonChannelItem(btn));
        }

        Coordinator.PropertyChanged += (_, args) =>
        {
            if (_dispatcher.CheckAccess()) OnCoordinatorChanged(args.PropertyName);
            else _dispatcher.BeginInvoke(() => OnCoordinatorChanged(args.PropertyName));
        };
        Coordinator.ConnectedDevices.CollectionChanged += (_, _) =>
        {
            OnPropertyChanged(nameof(OnlineDevicesSummary));
            OnPropertyChanged(nameof(HasNoConnectedDevices));
            OnPropertyChanged(nameof(HasConnectedDevices));
            OnPropertyChanged(nameof(ChecklistStep1Icon));
            OnPropertyChanged(nameof(ChecklistStep1Color));
            OnPropertyChanged(nameof(ChecklistStep1Detail));
        };
        Coordinator.SystemControllers.CollectionChanged += (_, _) =>
        {
            OnPropertyChanged(nameof(HasNoSystemControllers));
            OnPropertyChanged(nameof(HasSystemControllers));
            OnPropertyChanged(nameof(ChecklistStep3Icon));
            OnPropertyChanged(nameof(ChecklistStep3Color));
            OnPropertyChanged(nameof(ChecklistStep3Detail));
        };
        Coordinator.LocalIpAddresses.CollectionChanged += (_, _) =>
        {
            OnPropertyChanged(nameof(HasNoLocalIps));
        };
        Coordinator.EventLog.CollectionChanged += (_, _) =>
        {
            OnPropertyChanged(nameof(HasNoEvents));
        };

        ToggleServerCommand = new RelayCommand(async () =>
        {
            if (Coordinator.IsServerRunning) await Coordinator.StopServicesAsync();
            else await Coordinator.StartServicesAsync();
        });
        SendTestPulseCommand = new RelayCommand(async () => await Coordinator.RunSyntheticBackendTestPulseAsync());
        RegeneratePinCommand = new RelayCommand(() =>
        {
            Coordinator.RegeneratePairingPin();
            OnPropertyChanged(nameof(PairingPinDisplay));
            OnPropertyChanged(nameof(PairingPinRaw));
        });
        ApplyNetworkSettingsCommand = new RelayCommand(async () =>
        {
            Coordinator.SaveSettings();
            await Coordinator.StartServicesAsync();
            OnPropertyChanged(nameof(PortsSummary));
            OnPropertyChanged(nameof(PairingPinDisplay));
        });
        RefreshControllersCommand = new RelayCommand(() => Coordinator.RefreshSystemControllers());
        RecenterMouseCommand = new RelayCommand(() => Coordinator.RecenterMouseSteering());
        SelectBackendCommand = new RelayCommand(async param =>
        {
            if (param is string id) await Coordinator.SelectBackendAsync(id);
        });
        ReconnectBackendCommand = new RelayCommand(async () => await Coordinator.ConnectSelectedBackendAsync());
        DisconnectDeviceCommand = new RelayCommand(param =>
        {
            if (param is string deviceId) Coordinator.DisconnectDevice(deviceId);
        });
        NavigateTabCommand = new RelayCommand(param =>
        {
            if (param is CompanionTab tab) SelectedTab = tab;
            else if (param is string s && Enum.TryParse<CompanionTab>(s, out var parsed)) SelectedTab = parsed;
        });
        OpenViGEmDownloadCommand = new RelayCommand(() =>
        {
            try
            {
                Process.Start(new ProcessStartInfo("https://github.com/nefarius/ViGEmBus/releases") { UseShellExecute = true });
            }
            catch { }
        });
        InstallViGEmCommand = new RelayCommand(async () =>
        {
            ViGEmInstallResult res = await Coordinator.InstallViGEmDriverAsync();
            if (res.Success)
            {
                MessageBox.Show(
                    "Xbox 360 Controller driver (ViGEmBus) installed and activated! Controller games like Resident Evil, GTA, Forza, and ETS2 will now detect DrivePad as a real Xbox 360 Controller.",
                    "DrivePad Xbox 360 Driver Ready",
                    MessageBoxButton.OK,
                    MessageBoxImage.Information);
            }
            else
            {
                var choice = MessageBox.Show(
                    $"{res.Message}\n\nOpen the official ViGEmBus download page in your browser instead?",
                    "ViGEmBus Setup",
                    MessageBoxButton.YesNo,
                    MessageBoxImage.Warning);
                if (choice == MessageBoxResult.Yes)
                {
                    OpenViGEmDownloadCommand.Execute(null);
                }
            }
        });
        CopyFirewallCommand = new RelayCommand(() =>
        {
            string cmd = $"netsh advfirewall firewall add rule name=\"DrivePad Companion UDP\" dir=in action=allow protocol=UDP localport={Coordinator.Settings.UdpPort},{Coordinator.Settings.DiscoveryPort} profile=any && netsh advfirewall firewall add rule name=\"DrivePad Companion TCP\" dir=in action=allow protocol=TCP localport={Coordinator.Settings.TcpPort} profile=any";
            try
            {
                Clipboard.SetText(cmd);
                MessageBox.Show(
                    "Copied Windows Firewall rule commands to clipboard.\nRun them in an Administrator Command Prompt / PowerShell if Android cannot connect or shows 0 Hz.",
                    "DrivePad Firewall Helper",
                    MessageBoxButton.OK,
                    MessageBoxImage.Information);
            }
            catch { }
        });

        AllowFirewallCommand = new RelayCommand(() =>
        {
            ushort udpPort = Coordinator.Settings.UdpPort;
            ushort discPort = Coordinator.Settings.DiscoveryPort;
            ushort tcpPort = Coordinator.Settings.TcpPort;
            string args = $"/c \"netsh advfirewall firewall delete rule name=\\\"DrivePad Companion UDP\\\" >nul 2>&1 & netsh advfirewall firewall add rule name=\\\"DrivePad Companion UDP\\\" dir=in action=allow protocol=UDP localport={udpPort},{discPort} profile=any & netsh advfirewall firewall delete rule name=\\\"DrivePad Companion TCP\\\" >nul 2>&1 & netsh advfirewall firewall add rule name=\\\"DrivePad Companion TCP\\\" dir=in action=allow protocol=TCP localport={tcpPort} profile=any\"";
            try
            {
                using var proc = Process.Start(new ProcessStartInfo("cmd.exe", args)
                {
                    Verb = "runas",
                    UseShellExecute = true,
                    WindowStyle = ProcessWindowStyle.Hidden
                });
                proc?.WaitForExit(10000);
                if (proc?.ExitCode == 0)
                {
                    MessageBox.Show(
                        $"Windows Firewall rules added for UDP {udpPort}, {discPort} and TCP {tcpPort} (Private & Public networks).",
                        "DrivePad Firewall Configured",
                        MessageBoxButton.OK,
                        MessageBoxImage.Information);
                }
            }
            catch (Win32Exception)
            {
                // User cancelled UAC prompt
            }
            catch (Exception ex)
            {
                MessageBox.Show($"Could not configure firewall automatically:\n{ex.Message}", "DrivePad Firewall", MessageBoxButton.OK, MessageBoxImage.Warning);
            }
        });

        CheckUpdatesCommand = new RelayCommand(async () => await CheckForUpdatesAsync(silent: false));
        ApplyUpdateCommand = new RelayCommand(async () => await ApplyAvailableUpdateAsync());
        RemindLaterCommand = new RelayCommand(RemindLaterForUpdate);

        RebuildBackendCards();
        RebuildMappingCollections();
    }

    public async Task InitializeAsync()
    {
        try
        {
            if (!Coordinator.IsServerRunning)
            {
                await Coordinator.StartServicesAsync();
                RebuildBackendCards();
            }
            _ = CheckForUpdatesAsync(silent: true);
        }
        catch (Exception ex)
        {
            OnPropertyChanged(nameof(ErrorBannerVisibility));
            OnPropertyChanged(nameof(ErrorBannerText));
            System.Diagnostics.Debug.WriteLine($"DrivePad init failed: {ex}");
        }
    }

    private async Task CheckForUpdatesAsync(bool silent)
    {
        if (_isCheckingUpdate || _isApplyingUpdate) return;
        _isCheckingUpdate = true;
        if (!silent) _updateStatusMessage = "Checking GitHub Releases...";
        NotifyUpdateChanged();
        try
        {
            WindowsUpdateInfo info = await WindowsAppUpdater.CheckForUpdateAsync();
            _availableUpdate = info;
            if (info.IsUpdateAvailable)
            {
                bool snoozed = silent &&
                    Coordinator.Settings.SnoozedUpdateVersion == info.ReleaseTag &&
                    Coordinator.Settings.SnoozedUpdateUntilUtc is DateTimeOffset until &&
                    DateTimeOffset.UtcNow < until;

                _updateStatusMessage = $"New version {info.ReleaseTag} ready (current v{info.CurrentVersion}). Click Update Now to install automatically.";
                _isUpdateNotificationDismissed = snoozed;
                _showUpdatePrompt = !snoozed;
            }
            else
            {
                if (Coordinator.Settings.SnoozedUpdateVersion is not null || Coordinator.Settings.SnoozedUpdateUntilUtc is not null)
                {
                    Coordinator.Settings.SnoozedUpdateVersion = null;
                    Coordinator.Settings.SnoozedUpdateUntilUtc = null;
                    Coordinator.SaveSettings();
                }
                _isUpdateNotificationDismissed = true;
                _showUpdatePrompt = false;
                if (!silent)
                {
                    _updateStatusMessage = $"Up to date (v{info.CurrentVersion}).";
                    MessageBox.Show($"You are already running the latest version (v{info.CurrentVersion}).", "DrivePad Updates", MessageBoxButton.OK, MessageBoxImage.Information);
                }
                else
                {
                    _updateStatusMessage = null;
                }
            }
        }
        catch (Exception ex)
        {
            if (!silent)
            {
                _updateStatusMessage = $"Update check failed: {ex.Message}";
                MessageBox.Show($"Could not check for updates:\n{ex.Message}", "DrivePad Updates", MessageBoxButton.OK, MessageBoxImage.Warning);
            }
        }
        finally
        {
            _isCheckingUpdate = false;
            NotifyUpdateChanged();
        }
    }

    private async Task ApplyAvailableUpdateAsync()
    {
        if (_availableUpdate is null || !_availableUpdate.IsUpdateAvailable || _isApplyingUpdate) return;
        _isApplyingUpdate = true;
        _updateStatusMessage = $"Downloading {_availableUpdate.ReleaseTag}...";
        NotifyUpdateChanged();

        WindowsUpdateApplyResult res = await WindowsAppUpdater.DownloadAndStageSelfUpdateAsync(
            _availableUpdate,
            status => _dispatcher.BeginInvoke(() =>
            {
                _updateStatusMessage = status;
                NotifyUpdateChanged();
            }));

        if (res.Success)
        {
            _dispatcher.Invoke(() => Application.Current.Shutdown(0));
            return;
        }

        _isApplyingUpdate = false;
        _updateStatusMessage = res.Message;
        NotifyUpdateChanged();
        MessageBox.Show(res.Message, "DrivePad Update Error", MessageBoxButton.OK, MessageBoxImage.Warning);
    }

    private void RemindLaterForUpdate()
    {
        if (_availableUpdate is not null)
        {
            Coordinator.Settings.SnoozedUpdateVersion = _availableUpdate.ReleaseTag;
            Coordinator.Settings.SnoozedUpdateUntilUtc = DateTimeOffset.UtcNow.AddHours(12);
            Coordinator.SaveSettings();
        }
        _showUpdatePrompt = false;
        _isUpdateNotificationDismissed = true;
        NotifyUpdateChanged();
    }

    private void NotifyUpdateChanged()
    {
        OnPropertyChanged(nameof(UpdateBannerVisibility));
        OnPropertyChanged(nameof(UpdatePromptVisibility));
        OnPropertyChanged(nameof(UpdateBannerTitle));
        OnPropertyChanged(nameof(UpdateBannerDetail));
        OnPropertyChanged(nameof(UpdateButtonText));
        OnPropertyChanged(nameof(IsNotUpdatingApp));
        OnPropertyChanged(nameof(CheckUpdatesButtonText));
        OnPropertyChanged(nameof(IsNotCheckingUpdate));
    }

    // Header & Sidebar
    public string MachineNameDisplay => Environment.MachineName;
    public string SidebarSubtitle => $"Windows Companion v{WindowsAppUpdater.GetCurrentVersionString()}";
    public Visibility UpdateBannerVisibility =>
        _availableUpdate?.IsUpdateAvailable == true && !_isUpdateNotificationDismissed ? Visibility.Visible : Visibility.Collapsed;
    public Visibility UpdatePromptVisibility =>
        _availableUpdate?.IsUpdateAvailable == true && _showUpdatePrompt ? Visibility.Visible : Visibility.Collapsed;
    public string UpdateBannerTitle =>
        _availableUpdate is not null ? $"New Update Available: {_availableUpdate.ReleaseTag}" : string.Empty;
    public string UpdateBannerDetail => _updateStatusMessage ?? string.Empty;
    public string UpdateButtonText => _isApplyingUpdate ? "Updating..." : "Update Now";
    public bool IsNotUpdatingApp => !_isApplyingUpdate;
    public string CheckUpdatesButtonText => _isCheckingUpdate ? "Checking..." : "Check Updates";
    public bool IsNotCheckingUpdate => !_isCheckingUpdate;
    public string ServerSidebarLabel => Coordinator.IsServerRunning ? "Server Online" : "Server Stopped";
    public string ServerCardLabel => Coordinator.IsServerRunning ? "Listening" : "Stopped";
    public Brush ServerStatusBrush => Coordinator.IsServerRunning ? GreenBrush : RedBrush;
    public string ServerToggleLabel => Coordinator.IsServerRunning ? "Stop Server" : "Start Server";
    public string RateLossFooterText =>
        $"Rate: {Math.Round(Coordinator.Diagnostics.PacketRateHz):F0} Hz  •  Loss: {Coordinator.Diagnostics.PacketLossPercentage:F1}%";

    // Dashboard & Errors
    public Visibility ErrorBannerVisibility =>
        string.IsNullOrWhiteSpace(Coordinator.LastErrorMessage) ? Visibility.Collapsed : Visibility.Visible;
    public string ErrorBannerText => Coordinator.LastErrorMessage ?? string.Empty;

    public Visibility BackendWarningVisibility =>
        Coordinator.BackendStatus is BackendStatus.Unavailable ? Visibility.Visible : Visibility.Collapsed;
    public Visibility ViGEmPromptVisibility =>
        !Coordinator.IsViGEmInstalled && Coordinator.BackendStatus is not BackendStatus.Unavailable
            ? Visibility.Visible
            : Visibility.Collapsed;
    public bool IsNotInstallingViGEm => !Coordinator.IsInstallingViGEm;
    public string InstallViGEmButtonText =>
        Coordinator.IsInstallingViGEm ? "Installing Driver..." : "Install Xbox 360 Driver";
    public string ViGEmStatusHint =>
        string.IsNullOrWhiteSpace(Coordinator.ViGEmInstallStatusMessage)
            ? "Currently in Keyboard & Mouse mode. Controller games like Resident Evil, GTA, Forza, and Steam need the free ViGEmBus driver (~5s install) to emulate an Xbox 360 Controller."
            : Coordinator.ViGEmInstallStatusMessage!;
    public string BackendWarningReason =>
        Coordinator.BackendStatus is BackendStatus.Unavailable u ? u.Reason : string.Empty;
    public string BackendWarningRemediation =>
        Coordinator.BackendStatus is BackendStatus.Unavailable u ? u.Remediation : string.Empty;

    public string OnlineDevicesSummary => $"{Coordinator.ConnectedDevices.Count(d => d.IsOnline)} online";
    public string PacketRateCardText => $"Packet Rate: {Coordinator.Diagnostics.PacketRateHz:F0} Hz";
    public string LatencyJitterCardText =>
        $"Latency: {Coordinator.Diagnostics.EstimatedLatencyMs:F1} ms  •  Jitter: {Coordinator.Diagnostics.JitterMs:F1} ms";
    public string InputStateCardText =>
        $"State: {(Coordinator.ControllerState.IsNeutralized ? "Safe Neutral" : "Active Input")}";

    public string ActiveBackendName => Coordinator.ActiveBackend.DisplayName;
    public string BackendShortLabel => Coordinator.BackendStatus.ShortLabel;
    public Brush BackendStatusBrush => Coordinator.BackendStatus switch
    {
        BackendStatus.Active => GreenBrush,
        BackendStatus.Unavailable => AmberBrush,
        BackendStatus.Error => RedBrush,
        _ => MutedBrush
    };
    public string BackendDetailMessage => Coordinator.BackendStatus switch
    {
        BackendStatus.Disconnected => "Backend idle.",
        BackendStatus.Initializing => "Initializing backend...",
        BackendStatus.Active a => a.Detail,
        BackendStatus.Unavailable u => u.Reason,
        BackendStatus.Error e => e.Message,
        _ => string.Empty
    };

    public string PortsSummary => $"UDP {Coordinator.Settings.UdpPort}  •  TCP {Coordinator.Settings.TcpPort}";
    public string PairingPinDisplay => $"PIN: {(Coordinator.Settings.RequirePairingPin ? Coordinator.Settings.PairingPin : "Disabled")}";
    public string PairingPinRaw => Coordinator.Settings.PairingPin;

    public Visibility HasNoLocalIps => Coordinator.LocalIpAddresses.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    public Visibility HasNoEvents => Coordinator.EventLog.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    public Visibility HasNoConnectedDevices => Coordinator.ConnectedDevices.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    public Visibility HasConnectedDevices => Coordinator.ConnectedDevices.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
    public Visibility HasNoSystemControllers => Coordinator.SystemControllers.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    public Visibility HasSystemControllers => Coordinator.SystemControllers.Count > 0 ? Visibility.Visible : Visibility.Collapsed;

    // Telemetry & Monitor
    public double WheelRotationAngle => Coordinator.ControllerState.Steering * 180.0;
    public string SteeringFormatted => $"{Coordinator.ControllerState.Steering:F3}";
    public string SteeringAngleFormatted => $"{Coordinator.ControllerState.Steering * 450.0:F1}° (450° ref)";
    public string GyroFlagText => $"Gyro Flag: {(Coordinator.ControllerState.Flags.HasFlag(PacketFlags.GyroActive) ? "ON" : "OFF")}";
    public string SequenceLabel => $"Seq #{Coordinator.ControllerState.Sequence}";
    public string StreamPillLabel => Coordinator.ControllerState.IsNeutralized ? "Safe Neutral" : "Live Stream";
    public Brush StreamPillBrush => Coordinator.ControllerState.IsNeutralized ? AmberBrush : GreenBrush;

    public double AcceleratorValue => Math.Clamp(Coordinator.ControllerState.Accelerator, 0f, 1f);
    public string AcceleratorText => $"{Coordinator.ControllerState.Accelerator:F3}";
    public double BrakeValue => Math.Clamp(Coordinator.ControllerState.Brake, 0f, 1f);
    public string BrakeText => $"{Coordinator.ControllerState.Brake:F3}";
    public double LeftTriggerValue => Math.Clamp(Coordinator.ControllerState.LeftTrigger, 0f, 1f);
    public string LeftTriggerText => $"{Coordinator.ControllerState.LeftTrigger:F3}";
    public double RightTriggerValue => Math.Clamp(Coordinator.ControllerState.RightTrigger, 0f, 1f);
    public string RightTriggerText => $"{Coordinator.ControllerState.RightTrigger:F3}";
    public double LeftStickXNorm => Math.Clamp((Coordinator.ControllerState.LeftStickX + 1.0f) / 2.0f, 0f, 1f);
    public string LeftStickXNormText => $"{LeftStickXNorm:F3}";

    // Canvas positions for 110x110 stick visualizer (dot 18x18 => center (46,46), travel +-42)
    public double LeftStickCanvasLeft => 46.0 + Coordinator.ControllerState.LeftStickX * 42.0;
    public double LeftStickCanvasTop => 46.0 + Coordinator.ControllerState.LeftStickY * 42.0;
    public string LeftStickLabel => $"Left Stick ({Coordinator.ControllerState.LeftStickX:F2}, {Coordinator.ControllerState.LeftStickY:F2})";

    public double RightStickCanvasLeft => 46.0 + Coordinator.ControllerState.RightStickX * 42.0;
    public double RightStickCanvasTop => 46.0 + Coordinator.ControllerState.RightStickY * 42.0;
    public string RightStickLabel => $"Right Stick ({Coordinator.ControllerState.RightStickX:F2}, {Coordinator.ControllerState.RightStickY:F2})";

    public string DpadLabel => Coordinator.ControllerState.DpadHat switch
    {
        0 => "N",
        1 => "NE",
        2 => "E",
        3 => "SE",
        4 => "S",
        5 => "SW",
        6 => "W",
        7 => "NW",
        _ => "•"
    };
    public Brush DpadBrush => Coordinator.ControllerState.DpadHat <= 7 ? AmberBrush : MutedBrush;

    // Mapping properties
    public string SelectedMappingProfileId
    {
        get => Coordinator.Settings.SelectedMappingProfileId;
        set
        {
            if (Coordinator.Settings.SelectedMappingProfileId == value) return;
            Coordinator.SelectMappingProfile(value);
            RebuildMappingCollections();
            NotifyMappingChanged();
        }
    }

    public string ActiveMappingDescription => Coordinator.ActiveMappingProfile.Description;

    public bool MouseSteeringEnabled
    {
        get => Coordinator.ActiveMappingProfile.MouseSteeringEnabled;
        set { Coordinator.ActiveMappingProfile.MouseSteeringEnabled = value; Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile); NotifyMappingChanged(); }
    }

    public int MouseHalfLockPixels
    {
        get => Coordinator.ActiveMappingProfile.MouseHalfLockPixels;
        set { Coordinator.ActiveMappingProfile.MouseHalfLockPixels = value; Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile); NotifyMappingChanged(); }
    }
    public string MouseHalfLockLabel => $"Half-Lock Range: {MouseHalfLockPixels} px";
    public Visibility MouseSteeringCalibrationVisibility => MouseSteeringEnabled ? Visibility.Visible : Visibility.Collapsed;

    public bool AnalogPwmSteering
    {
        get => Coordinator.ActiveMappingProfile.AnalogPwmSteering;
        set { Coordinator.ActiveMappingProfile.AnalogPwmSteering = value; Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile); NotifyMappingChanged(); }
    }

    public double SteeringSensitivity
    {
        get
        {
            AxisMappingRule? rule = Coordinator.ActiveMappingProfile.AxisRules.FirstOrDefault(r => r.Source == DrivePadAxis.Steering)
                ?? Coordinator.ActiveMappingProfile.AxisRules.FirstOrDefault(r => r.Source == DrivePadAxis.LeftStickX);
            return rule?.Sensitivity ?? 1.0;
        }
        set
        {
            ControllerMappingProfile profile = Coordinator.ActiveMappingProfile;
            AxisMappingRule? rule = profile.AxisRules.FirstOrDefault(r => r.Source == DrivePadAxis.Steering)
                ?? profile.AxisRules.FirstOrDefault(r => r.Source == DrivePadAxis.LeftStickX);
            if (rule is not null)
            {
                rule.Sensitivity = (float)Math.Clamp(value, 0.4, 2.2);
                Coordinator.UpdateMappingProfile(profile);
                RebuildMappingCollections();
                OnPropertyChanged(nameof(SteeringSensitivity));
                OnPropertyChanged(nameof(SteeringSensitivityLabel));
            }
        }
    }
    public string SteeringSensitivityLabel => $"Steering Sensitivity: {SteeringSensitivity:F2}x";

    public bool RightStickMouseLookEnabled
    {
        get => Coordinator.ActiveMappingProfile.RightStickMouseLookEnabled;
        set { Coordinator.ActiveMappingProfile.RightStickMouseLookEnabled = value; Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile); NotifyMappingChanged(); }
    }

    public double RightStickMouseSensitivity
    {
        get => Coordinator.ActiveMappingProfile.RightStickMouseSensitivity;
        set
        {
            Coordinator.ActiveMappingProfile.RightStickMouseSensitivity = (float)value;
            Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile);
            OnPropertyChanged(nameof(RightStickMouseSensitivity));
            OnPropertyChanged(nameof(RightStickMouseSensLabel));
        }
    }
    public string RightStickMouseSensLabel => $"Mouse Look Speed: {RightStickMouseSensitivity:F1} px/tick";

    public bool TriggersAsMouseClicks
    {
        get => Coordinator.ActiveMappingProfile.TriggersAsMouseClicks;
        set { Coordinator.ActiveMappingProfile.TriggersAsMouseClicks = value; Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile); NotifyMappingChanged(); }
    }

    public bool ForwardExtraButtonsAsKeyboard
    {
        get => Coordinator.ActiveMappingProfile.ForwardExtraButtonsAsKeyboard;
        set { Coordinator.ActiveMappingProfile.ForwardExtraButtonsAsKeyboard = value; Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile); NotifyMappingChanged(); }
    }

    public bool DesktopMouseMode
    {
        get => Coordinator.ActiveMappingProfile.DesktopMouseMode;
        set { Coordinator.ActiveMappingProfile.DesktopMouseMode = value; Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile); NotifyMappingChanged(); }
    }

    // Network Settings properties
    public ushort UdpPortSetting
    {
        get => Coordinator.Settings.UdpPort;
        set { Coordinator.Settings.UdpPort = value; OnPropertyChanged(); }
    }
    public ushort TcpPortSetting
    {
        get => Coordinator.Settings.TcpPort;
        set { Coordinator.Settings.TcpPort = value; OnPropertyChanged(); }
    }
    public ushort DiscoveryPortSetting
    {
        get => Coordinator.Settings.DiscoveryPort;
        set { Coordinator.Settings.DiscoveryPort = value; OnPropertyChanged(); }
    }
    public bool EnableUdpBeaconSetting
    {
        get => Coordinator.Settings.EnableUdpBroadcastBeacon;
        set { Coordinator.Settings.EnableUdpBroadcastBeacon = value; OnPropertyChanged(); }
    }
    public bool RequirePinSetting
    {
        get => Coordinator.Settings.RequirePairingPin;
        set { Coordinator.Settings.RequirePairingPin = value; OnPropertyChanged(); }
    }
    public bool NeutralizeOnDisconnectSetting
    {
        get => Coordinator.Settings.NeutralizeOnDisconnect;
        set { Coordinator.Settings.NeutralizeOnDisconnect = value; OnPropertyChanged(); }
    }
    public int StaleTimeoutMsSetting
    {
        get => Coordinator.Settings.StaleInputTimeoutMs;
        set
        {
            Coordinator.Settings.StaleInputTimeoutMs = value;
            OnPropertyChanged();
            OnPropertyChanged(nameof(StaleTimeoutLabel));
        }
    }
    public string StaleTimeoutLabel => $"Stale Input Timeout: {Coordinator.Settings.StaleInputTimeoutMs} ms";

    // Diagnostics properties
    public string DiagPacketRateText => $"{Coordinator.Diagnostics.PacketRateHz:F1} Hz";
    public string DiagLatencyText => $"{Coordinator.Diagnostics.EstimatedLatencyMs:F2} ms";
    public string DiagLossText => $"{Coordinator.Diagnostics.PacketLossPercentage:F2}%";
    public Brush DiagLossBrush => Coordinator.Diagnostics.PacketsLost > 0 ? AmberBrush : GreenBrush;
    public string DiagJitterText => $"{Coordinator.Diagnostics.JitterMs:F2} ms";

    public string DiagPacketsReceivedLine => $"Packets Received:    {Coordinator.Diagnostics.PacketsReceived}";
    public string DiagPacketsLostLine => $"Packets Lost (gaps): {Coordinator.Diagnostics.PacketsLost}";
    public string DiagOutOfOrderLine => $"Out-of-Order Drops:  {Coordinator.Diagnostics.PacketsDroppedOutOfOrder}";
    public string DiagCrcErrorsLine => $"CRC-32 Errors:       {Coordinator.Diagnostics.CrcErrors}";
    public string DiagInvalidFramesLine => $"Invalid Frames:      {Coordinator.Diagnostics.InvalidPackets}";
    public string DiagStaleTimeoutsLine => $"Stale Timeouts:      {Coordinator.Diagnostics.StaleTimeouts}";
    public string DiagLastSeqLine => $"Last Sequence #:     {Coordinator.Diagnostics.LastSequence}";
    public string DiagLastPacketHex =>
        string.IsNullOrEmpty(Coordinator.Diagnostics.LastPacketHex)
            ? "No packet received yet"
            : Coordinator.Diagnostics.LastPacketHex;

    // 5-Step Checklist
    public string ChecklistStep1Icon => Coordinator.ConnectedDevices.Any(d => d.IsOnline) ? "✓" : "○";
    public Brush ChecklistStep1Color => Coordinator.ConnectedDevices.Any(d => d.IsOnline) ? GreenBrush : AmberBrush;
    public string ChecklistStep1Detail => Coordinator.ConnectedDevices.Any(d => d.IsOnline)
        ? "Android device paired online."
        : "Pair from Android Connections tab.";

    public string ChecklistStep2Icon => Coordinator.Diagnostics.PacketsReceived > 0 ? "✓" : "○";
    public Brush ChecklistStep2Color => Coordinator.Diagnostics.PacketsReceived > 0 ? GreenBrush : AmberBrush;
    public string ChecklistStep2Detail => Coordinator.Diagnostics.PacketsReceived > 0
        ? $"Received {Coordinator.Diagnostics.PacketsReceived} valid CRC-32 frames."
        : "Move steering wheel or click Send Test Pulse.";

    private bool Step3Passed =>
        Coordinator.BackendStatus.IsReady &&
        Coordinator.ActiveBackend.Capabilities.ExposesSystemGamepad &&
        Coordinator.SystemControllers.Count > 0;
    public string ChecklistStep3Icon => Step3Passed ? "✓" : "○";
    public Brush ChecklistStep3Color => Step3Passed ? GreenBrush : AmberBrush;
    public string ChecklistStep3Detail => Step3Passed
        ? "Virtual Xbox 360 gamepad detected by Windows XInput / WinMM."
        : "Requires ViGEm Virtual Xbox 360 driver (or use Win32 Keyboard & Mouse Bridge).";

    private void OnCoordinatorChanged(string? propName)
    {
        switch (propName)
        {
            case nameof(CompanionCoordinator.IsServerRunning):
                OnPropertyChanged(nameof(ServerSidebarLabel));
                OnPropertyChanged(nameof(ServerCardLabel));
                OnPropertyChanged(nameof(ServerStatusBrush));
                OnPropertyChanged(nameof(ServerToggleLabel));
                break;

            case nameof(CompanionCoordinator.BackendStatus):
            case nameof(CompanionCoordinator.ActiveBackend):
            case nameof(CompanionCoordinator.IsViGEmInstalled):
            case nameof(CompanionCoordinator.IsInstallingViGEm):
            case nameof(CompanionCoordinator.ViGEmInstallStatusMessage):
                OnPropertyChanged(nameof(ActiveBackendName));
                OnPropertyChanged(nameof(BackendShortLabel));
                OnPropertyChanged(nameof(BackendStatusBrush));
                OnPropertyChanged(nameof(BackendDetailMessage));
                OnPropertyChanged(nameof(BackendWarningVisibility));
                OnPropertyChanged(nameof(ViGEmPromptVisibility));
                OnPropertyChanged(nameof(IsNotInstallingViGEm));
                OnPropertyChanged(nameof(InstallViGEmButtonText));
                OnPropertyChanged(nameof(ViGEmStatusHint));
                OnPropertyChanged(nameof(BackendWarningReason));
                OnPropertyChanged(nameof(BackendWarningRemediation));
                OnPropertyChanged(nameof(ChecklistStep3Icon));
                OnPropertyChanged(nameof(ChecklistStep3Color));
                OnPropertyChanged(nameof(ChecklistStep3Detail));
                RebuildBackendCards();
                break;

            case nameof(CompanionCoordinator.ActiveMappingProfile):
                RebuildMappingCollections();
                NotifyMappingChanged();
                break;

            case nameof(CompanionCoordinator.LastErrorMessage):
                OnPropertyChanged(nameof(ErrorBannerVisibility));
                OnPropertyChanged(nameof(ErrorBannerText));
                break;

            case nameof(CompanionCoordinator.ControllerState):
                UpdateTelemetryBindings();
                break;

            case nameof(CompanionCoordinator.Diagnostics):
                UpdateDiagnosticsBindings();
                break;
        }
    }

    private void UpdateTelemetryBindings()
    {
        ControllerState state = Coordinator.ControllerState;
        foreach (ButtonChannelItem item in ButtonChannels)
        {
            item.IsPressed = state.IsPressed(item.Button);
        }

        OnPropertyChanged(nameof(InputStateCardText));
        OnPropertyChanged(nameof(WheelRotationAngle));
        OnPropertyChanged(nameof(SteeringFormatted));
        OnPropertyChanged(nameof(SteeringAngleFormatted));
        OnPropertyChanged(nameof(GyroFlagText));
        OnPropertyChanged(nameof(SequenceLabel));
        OnPropertyChanged(nameof(StreamPillLabel));
        OnPropertyChanged(nameof(StreamPillBrush));
        OnPropertyChanged(nameof(AcceleratorValue));
        OnPropertyChanged(nameof(AcceleratorText));
        OnPropertyChanged(nameof(BrakeValue));
        OnPropertyChanged(nameof(BrakeText));
        OnPropertyChanged(nameof(LeftTriggerValue));
        OnPropertyChanged(nameof(LeftTriggerText));
        OnPropertyChanged(nameof(RightTriggerValue));
        OnPropertyChanged(nameof(RightTriggerText));
        OnPropertyChanged(nameof(LeftStickXNorm));
        OnPropertyChanged(nameof(LeftStickXNormText));
        OnPropertyChanged(nameof(LeftStickCanvasLeft));
        OnPropertyChanged(nameof(LeftStickCanvasTop));
        OnPropertyChanged(nameof(LeftStickLabel));
        OnPropertyChanged(nameof(RightStickCanvasLeft));
        OnPropertyChanged(nameof(RightStickCanvasTop));
        OnPropertyChanged(nameof(RightStickLabel));
        OnPropertyChanged(nameof(DpadLabel));
        OnPropertyChanged(nameof(DpadBrush));
    }

    private void UpdateDiagnosticsBindings()
    {
        OnPropertyChanged(nameof(RateLossFooterText));
        OnPropertyChanged(nameof(PacketRateCardText));
        OnPropertyChanged(nameof(LatencyJitterCardText));
        OnPropertyChanged(nameof(DiagPacketRateText));
        OnPropertyChanged(nameof(DiagLatencyText));
        OnPropertyChanged(nameof(DiagLossText));
        OnPropertyChanged(nameof(DiagLossBrush));
        OnPropertyChanged(nameof(DiagJitterText));
        OnPropertyChanged(nameof(DiagPacketsReceivedLine));
        OnPropertyChanged(nameof(DiagPacketsLostLine));
        OnPropertyChanged(nameof(DiagOutOfOrderLine));
        OnPropertyChanged(nameof(DiagCrcErrorsLine));
        OnPropertyChanged(nameof(DiagInvalidFramesLine));
        OnPropertyChanged(nameof(DiagStaleTimeoutsLine));
        OnPropertyChanged(nameof(DiagLastSeqLine));
        OnPropertyChanged(nameof(DiagLastPacketHex));
        OnPropertyChanged(nameof(ChecklistStep2Icon));
        OnPropertyChanged(nameof(ChecklistStep2Color));
        OnPropertyChanged(nameof(ChecklistStep2Detail));
    }

    private void RebuildBackendCards()
    {
        BackendCards.Clear();
        foreach (IControllerBackend backend in Coordinator.AvailableBackends)
        {
            bool isSelected = Coordinator.Settings.SelectedBackendId == backend.Id;
            BackendStatus status = isSelected ? Coordinator.BackendStatus : backend.GetStatus();
            Brush statusBrush = status switch
            {
                BackendStatus.Active => GreenBrush,
                BackendStatus.Unavailable => AmberBrush,
                BackendStatus.Error => RedBrush,
                _ => MutedBrush
            };

            string? unavailReason = null;
            string? unavailRemediation = null;
            if (isSelected && status is BackendStatus.Unavailable u)
            {
                unavailReason = u.Reason;
                unavailRemediation = u.Remediation;
            }

            BackendCards.Add(new BackendCardItem
            {
                Id = backend.Id,
                DisplayName = backend.DisplayName,
                Summary = backend.Summary,
                IsSelected = isSelected,
                StatusLabel = status.ShortLabel,
                StatusBrush = statusBrush,
                AnalogBadge = $"{(backend.Capabilities.SupportsAnalogAxes ? "✓" : "–")} Analog Axes",
                GamepadBadge = $"{(backend.Capabilities.ExposesSystemGamepad ? "✓" : "–")} System Gamepad",
                DriverRequirement = backend.Capabilities.DriverRequirement is string d ? $"Driver: {d}" : null,
                UnavailableReason = unavailReason,
                UnavailableRemediation = unavailRemediation
            });
        }
    }

    private void RebuildMappingCollections()
    {
        AxisRules.Clear();
        foreach (AxisMappingRule rule in Coordinator.ActiveMappingProfile.AxisRules)
        {
            AxisRules.Add(new AxisRuleItem(rule, () =>
            {
                Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile);
                OnPropertyChanged(nameof(AxisRules));
            }));
        }

        ButtonRules.Clear();
        foreach (ButtonMappingRule rule in Coordinator.ActiveMappingProfile.ButtonRules)
        {
            ButtonRules.Add(new ButtonRuleItem(rule, () =>
            {
                Coordinator.UpdateMappingProfile(Coordinator.ActiveMappingProfile);
            }));
        }
    }

    private void NotifyMappingChanged()
    {
        OnPropertyChanged(nameof(SelectedMappingProfileId));
        OnPropertyChanged(nameof(ActiveMappingDescription));
        OnPropertyChanged(nameof(MouseSteeringEnabled));
        OnPropertyChanged(nameof(MouseHalfLockPixels));
        OnPropertyChanged(nameof(MouseHalfLockLabel));
        OnPropertyChanged(nameof(MouseSteeringCalibrationVisibility));
        OnPropertyChanged(nameof(AnalogPwmSteering));
        OnPropertyChanged(nameof(SteeringSensitivity));
        OnPropertyChanged(nameof(SteeringSensitivityLabel));
        OnPropertyChanged(nameof(RightStickMouseLookEnabled));
        OnPropertyChanged(nameof(RightStickMouseSensitivity));
        OnPropertyChanged(nameof(RightStickMouseSensLabel));
        OnPropertyChanged(nameof(TriggersAsMouseClicks));
        OnPropertyChanged(nameof(ForwardExtraButtonsAsKeyboard));
        OnPropertyChanged(nameof(DesktopMouseMode));
    }

    private void OnPropertyChanged([CallerMemberName] string? name = null) =>
        PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name));

    public void Dispose() => Coordinator.Dispose();
}
