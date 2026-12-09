using DrivePad.Core.Models;

namespace DrivePad.Core.Backends;

public sealed record BackendCapability(
    bool SupportsAnalogAxes,
    bool ExposesSystemGamepad,
    string? DriverRequirement = null);

public abstract record BackendStatus
{
    public sealed record Disconnected : BackendStatus;
    public sealed record Initializing : BackendStatus;
    public sealed record Active(string Detail) : BackendStatus;
    public sealed record Unavailable(string Reason, string Remediation) : BackendStatus;
    public sealed record Error(string Message) : BackendStatus;

    public bool IsReady => this is Active;

    public string ShortLabel => this switch
    {
        Disconnected => "Disconnected",
        Initializing => "Initializing...",
        Active => "Active",
        Unavailable => "Unavailable",
        Error => "Error",
        _ => "Unknown"
    };
}

public interface IControllerBackend : IDisposable
{
    string Id { get; }
    string DisplayName { get; }
    string Summary { get; }
    BackendCapability Capabilities { get; }

    Task ConnectAsync();
    Task DisconnectAsync();
    void UpdateState(ControllerState state, ControllerMappingProfile mapping);
    BackendStatus GetStatus();
}
