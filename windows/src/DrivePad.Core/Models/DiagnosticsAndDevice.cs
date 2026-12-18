namespace DrivePad.Core.Models;

public sealed class NetworkDiagnostics
{
    public ulong PacketsReceived { get; set; }
    public ulong PacketsDroppedOutOfOrder { get; set; }
    public ulong PacketsLost { get; set; }
    public ulong CrcErrors { get; set; }
    public ulong InvalidPackets { get; set; }
    public ulong StaleTimeouts { get; set; }
    public double PacketRateHz { get; set; }
    public double EstimatedLatencyMs { get; set; }
    public double JitterMs { get; set; }
    public uint LastSequence { get; set; }
    public DateTimeOffset? LastPacketReceivedAt { get; set; }
    public string LastPacketHex { get; set; } = string.Empty;

    public double PacketLossPercentage
    {
        get
        {
            ulong totalExpected = PacketsReceived + PacketsLost;
            if (totalExpected == 0) return 0.0;
            return (double)PacketsLost / totalExpected * 100.0;
        }
    }

    public NetworkDiagnostics Clone() => (NetworkDiagnostics)MemberwiseClone();
}

public sealed class ConnectedAndroidDevice
{
    public string DeviceId { get; set; } = string.Empty;
    public string DeviceName { get; set; } = string.Empty;
    public string DeviceModel { get; set; } = string.Empty;
    public string OsVersion { get; set; } = string.Empty;
    public string RemoteAddress { get; set; } = string.Empty;
    public uint SessionId { get; set; }
    public string ActiveLayoutName { get; set; } = "ETS2 Truck Simulator";
    public string ActivePresetId { get; set; } = "ets2";
    public DateTimeOffset ConnectedAt { get; set; } = DateTimeOffset.UtcNow;
    public DateTimeOffset LastSeenAt { get; set; } = DateTimeOffset.UtcNow;
    public bool IsOnline { get; set; } = true;
    public double? RttMs { get; set; }

    public ConnectedAndroidDevice Clone() => (ConnectedAndroidDevice)MemberwiseClone();
}

public sealed class CompanionServerSettings
{
    public ushort UdpPort { get; set; } = 47800;
    public ushort DiscoveryPort { get; set; } = 47801;
    public ushort TcpPort { get; set; } = 47802;
    public bool EnableUdpBroadcastBeacon { get; set; } = true;
    public bool RequirePairingPin { get; set; } = true;
    public string PairingPin { get; set; } = "482910";
    public int StaleInputTimeoutMs { get; set; } = 350;
    public bool NeutralizeOnDisconnect { get; set; } = true;
    public string SelectedBackendId { get; set; } = "vigem_xbox360";
    public string SelectedMappingProfileId { get; set; } = "ets2_default";
    public string? SnoozedUpdateVersion { get; set; }
    public DateTimeOffset? SnoozedUpdateUntilUtc { get; set; }
}

public sealed record DetectedSystemController(
    string Id,
    string Name,
    string Source,
    string Transport,
    int? VendorId = null,
    int? ProductId = null);
