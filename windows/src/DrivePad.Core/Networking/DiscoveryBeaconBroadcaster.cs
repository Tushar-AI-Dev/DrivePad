using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using DrivePad.Protocol;

namespace DrivePad.Core.Networking;

/// <summary>
/// Broadcasts lightweight JSON discovery beacons over UDP (47801) across active IPv4 subnets
/// so Android devices on the same Wi-Fi LAN discover the Windows Companion automatically.
/// </summary>
public sealed class DiscoveryBeaconBroadcaster : IDisposable
{
    private readonly string _hostId;
    private CancellationTokenSource? _cts;
    private Task? _broadcastTask;

    public DiscoveryBeaconBroadcaster(string? hostId = null)
    {
        _hostId = hostId ?? Guid.NewGuid().ToString();
    }

    public void Start(ushort discoveryPort, ushort tcpPort, ushort udpPort, bool requiresPin)
    {
        Stop();

        var beacon = new DiscoveryBeacon
        {
            HostId = _hostId,
            HostName = $"{Environment.MachineName} (Windows)",
            TcpPort = tcpPort,
            UdpPort = udpPort,
            RequiresPin = requiresPin
        };

        byte[] payload = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(beacon));
        var cts = new CancellationTokenSource();
        _cts = cts;
        _broadcastTask = Task.Run(() => BroadcastLoopAsync(discoveryPort, payload, cts.Token), cts.Token);
    }

    public void Stop()
    {
        try { _cts?.Cancel(); } catch { }
        _cts?.Dispose();
        _cts = null;
        _broadcastTask = null;
    }

    private static async Task BroadcastLoopAsync(ushort port, byte[] payload, CancellationToken token)
    {
        using var udp = new UdpClient();
        udp.EnableBroadcast = true;

        using var timer = new PeriodicTimer(TimeSpan.FromMilliseconds(1500));
        try
        {
            await SendToBroadcastTargetsAsync(udp, port, payload).ConfigureAwait(false);
            while (await timer.WaitForNextTickAsync(token).ConfigureAwait(false))
            {
                await SendToBroadcastTargetsAsync(udp, port, payload).ConfigureAwait(false);
            }
        }
        catch (OperationCanceledException)
        {
            // Expected on stop
        }
    }

    private static async Task SendToBroadcastTargetsAsync(UdpClient udp, ushort port, byte[] payload)
    {
        var targets = new HashSet<IPAddress> { IPAddress.Broadcast };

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
                    if (ua.Address.AddressFamily != AddressFamily.InterNetwork || ua.IPv4Mask is null)
                    {
                        continue;
                    }

                    byte[] ipBytes = ua.Address.GetAddressBytes();
                    byte[] maskBytes = ua.IPv4Mask.GetAddressBytes();
                    if (ipBytes.Length != 4 || maskBytes.Length != 4) continue;

                    var broadcastBytes = new byte[4];
                    for (int i = 0; i < 4; i++)
                    {
                        broadcastBytes[i] = (byte)(ipBytes[i] | ~maskBytes[i]);
                    }
                    targets.Add(new IPAddress(broadcastBytes));
                }
            }
        }
        catch
        {
            // Fallback to 255.255.255.255 only
        }

        foreach (IPAddress target in targets)
        {
            try
            {
                await udp.SendAsync(payload, payload.Length, new IPEndPoint(target, port)).ConfigureAwait(false);
            }
            catch
            {
                // Ignore transient NIC send failures
            }
        }
    }

    public void Dispose() => Stop();
}
