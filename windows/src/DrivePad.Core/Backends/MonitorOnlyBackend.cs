using DrivePad.Core.Models;

namespace DrivePad.Core.Backends;

/// <summary>
/// Non-intrusive packet and input telemetry backend.
/// </summary>
public sealed class MonitorOnlyBackend : IControllerBackend
{
    public string Id => "monitor_only";
    public string DisplayName => "Monitor Only (No OS Injection)";
    public string Summary => "Receives packets, validates CRC-32, and drives the Input Monitor without injecting OS events.";
    public BackendCapability Capabilities { get; } = new(
        SupportsAnalogAxes: true,
        ExposesSystemGamepad: false,
        DriverRequirement: null);

    private readonly object _gate = new();
    private BackendStatus _status = new BackendStatus.Disconnected();

    public Task ConnectAsync()
    {
        lock (_gate)
        {
            _status = new BackendStatus.Active("Monitoring live Android packets (OS output disabled)");
        }
        return Task.CompletedTask;
    }

    public Task DisconnectAsync()
    {
        lock (_gate)
        {
            _status = new BackendStatus.Disconnected();
        }
        return Task.CompletedTask;
    }

    public void UpdateState(ControllerState state, ControllerMappingProfile mapping)
    {
        // Intentional no-op; UI reads CompanionCoordinator.ControllerState directly.
    }

    public BackendStatus GetStatus()
    {
        lock (_gate) { return _status; }
    }

    public void Dispose() { }
}
