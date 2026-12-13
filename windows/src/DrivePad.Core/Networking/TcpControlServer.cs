using System.Collections.Concurrent;
using System.Diagnostics;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using DrivePad.Core.Models;
using DrivePad.Protocol;

namespace DrivePad.Core.Networking;

public abstract record ControlServerEvent
{
    public sealed record DevicePaired(ConnectedAndroidDevice Device) : ControlServerEvent;
    public sealed record DeviceLayoutUpdated(string DeviceId, LayoutSyncPayload Layout) : ControlServerEvent;
    public sealed record DevicePingMeasured(string DeviceId, double RttMs) : ControlServerEvent;
    public sealed record DeviceDisconnected(string DeviceId, string Reason) : ControlServerEvent;
    public sealed record PairingRejected(string DeviceName, string Reason) : ControlServerEvent;
}

/// <summary>
/// Reliable TCP server handling pairing, PIN verification, RTT ping/pong, and layout sync.
/// </summary>
public sealed class TcpControlServer : IDisposable
{
    public event Action<ControlServerEvent>? EventRaised;

    private sealed class PeerSession
    {
        public required Guid PeerKey { get; init; }
        public required TcpClient Client { get; init; }
        public required NetworkStream Stream { get; init; }
        public List<byte> Buffer { get; } = new();
        public SemaphoreSlim SendLock { get; } = new(1, 1);
        public string? DeviceId { get; set; }
        public uint? SessionId { get; set; }
    }

    private readonly object _configGate = new();
    private readonly ConcurrentDictionary<Guid, PeerSession> _peers = new();
    private TcpListener? _listener;
    private CancellationTokenSource? _cts;
    private Task? _acceptTask;

    private ushort _udpPort = DrivePadProtocolConstants.DefaultUdpPort;
    private bool _requirePin = true;
    private string _pairingPin = "482910";
    private readonly string _hostName = Environment.MachineName;

    public void UpdateConfiguration(ushort udpPort, bool requirePin, string pairingPin)
    {
        lock (_configGate)
        {
            _udpPort = udpPort;
            _requirePin = requirePin;
            _pairingPin = pairingPin;
        }
    }

    public void Start(ushort port)
    {
        Stop();

        var listener = new TcpListener(IPAddress.Any, port);
        listener.Server.ExclusiveAddressUse = true;
        listener.Start();

        _listener = listener;
        var cts = new CancellationTokenSource();
        _cts = cts;
        _acceptTask = Task.Run(() => AcceptLoopAsync(listener, cts.Token), cts.Token);
    }

    public void Stop()
    {
        try { _cts?.Cancel(); } catch { }
        try { _listener?.Stop(); } catch { }
        _listener = null;

        foreach (var kv in _peers)
        {
            if (_peers.TryRemove(kv.Key, out var peer))
            {
                try { peer.Client.Close(); } catch { }
                try { peer.SendLock.Dispose(); } catch { }
            }
        }

        _cts?.Dispose();
        _cts = null;
        _acceptTask = null;
    }

    public void DisconnectDevice(string deviceId)
    {
        foreach (var kv in _peers)
        {
            if (kv.Value.DeviceId == deviceId && _peers.TryRemove(kv.Key, out var peer))
            {
                _ = Task.Run(async () =>
                {
                    await SendAsync(peer, new ControlMessage.Disconnect(new DisconnectPayload { Reason = "host_disconnected" })).ConfigureAwait(false);
                    try { peer.Client.Close(); } catch { }
                    try { peer.SendLock.Dispose(); } catch { }
                });
                break;
            }
        }
    }

    private async Task AcceptLoopAsync(TcpListener listener, CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            try
            {
                TcpClient client = await listener.AcceptTcpClientAsync(token).ConfigureAwait(false);
                client.NoDelay = true;
                client.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.KeepAlive, true);
                var peer = new PeerSession
                {
                    PeerKey = Guid.NewGuid(),
                    Client = client,
                    Stream = client.GetStream()
                };
                _peers[peer.PeerKey] = peer;
                _ = Task.Run(() => PeerReadLoopAsync(peer, token), token);
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch (ObjectDisposedException)
            {
                break;
            }
            catch (SocketException)
            {
                if (token.IsCancellationRequested) break;
            }
        }
    }

    private async Task PeerReadLoopAsync(PeerSession peer, CancellationToken token)
    {
        byte[] recvBuf = new byte[65536];
        string disconnectReason = "eof";
        try
        {
            while (!token.IsCancellationRequested)
            {
                int bytesRead = await peer.Stream.ReadAsync(recvBuf.AsMemory(), token).ConfigureAwait(false);
                if (bytesRead <= 0)
                {
                    break;
                }

                peer.Buffer.AddRange(recvBuf.AsSpan(0, bytesRead));
                List<ControlMessage> messages;
                try
                {
                    messages = ControlFrameCodec.DecodeFrames(peer.Buffer);
                }
                catch
                {
                    disconnectReason = "invalid_frame";
                    break;
                }

                foreach (ControlMessage msg in messages)
                {
                    bool keepAlive = await HandleMessageAsync(peer, msg).ConfigureAwait(false);
                    if (!keepAlive)
                    {
                        disconnectReason = "peer_disconnected";
                        return;
                    }
                }
            }
        }
        catch (OperationCanceledException)
        {
            disconnectReason = "server_stopped";
        }
        catch (Exception ex)
        {
            disconnectReason = ex.Message;
        }
        finally
        {
            RemovePeer(peer.PeerKey, disconnectReason);
        }
    }

    private async Task<bool> HandleMessageAsync(PeerSession peer, ControlMessage message)
    {
        switch (message)
        {
            case ControlMessage.PairRequest req:
            {
                bool requirePin;
                string expectedPin;
                ushort udpPort;
                lock (_configGate)
                {
                    requirePin = _requirePin;
                    expectedPin = _pairingPin;
                    udpPort = _udpPort;
                }

                var payload = req.Payload;
                if (requirePin && payload.Pin != expectedPin)
                {
                    var rejectedResp = new PairResponsePayload
                    {
                        Accepted = false,
                        SessionId = 0,
                        UdpPort = udpPort,
                        HostName = _hostName,
                        Reason = "Invalid pairing PIN"
                    };
                    await SendAsync(peer, new ControlMessage.PairResponse(rejectedResp)).ConfigureAwait(false);
                    EventRaised?.Invoke(new ControlServerEvent.PairingRejected(payload.DeviceName, "Invalid PIN"));
                    return true;
                }

                uint sessionId = (uint)RandomNumberGenerator.GetInt32(1, int.MaxValue);
                string remoteAddr = ExtractRemoteHost(peer.Client);
                var device = new ConnectedAndroidDevice
                {
                    DeviceId = payload.DeviceId,
                    DeviceName = payload.DeviceName,
                    DeviceModel = payload.DeviceModel,
                    OsVersion = payload.OsVersion,
                    RemoteAddress = remoteAddr,
                    SessionId = sessionId
                };

                peer.DeviceId = payload.DeviceId;
                peer.SessionId = sessionId;

                var okResp = new PairResponsePayload
                {
                    Accepted = true,
                    SessionId = sessionId,
                    UdpPort = udpPort,
                    HostName = _hostName,
                    Reason = null
                };
                await SendAsync(peer, new ControlMessage.PairResponse(okResp)).ConfigureAwait(false);
                EventRaised?.Invoke(new ControlServerEvent.DevicePaired(device));
                return true;
            }

            case ControlMessage.Ping ping:
            {
                ulong nowMicros = GetUptimeMicros();
                var pong = new PongPayload
                {
                    ClientTimeMicros = ping.Payload.ClientTimeMicros,
                    ServerTimeMicros = nowMicros
                };
                await SendAsync(peer, new ControlMessage.Pong(pong)).ConfigureAwait(false);
                return true;
            }

            case ControlMessage.Pong pong:
            {
                ulong nowMicros = GetUptimeMicros();
                double rttMs = unchecked((long)(nowMicros - pong.Payload.ClientTimeMicros)) / 1000.0;
                if (peer.DeviceId is not null)
                {
                    EventRaised?.Invoke(new ControlServerEvent.DevicePingMeasured(peer.DeviceId, Math.Max(0.0, rttMs)));
                }
                return true;
            }

            case ControlMessage.LayoutSync layout:
            {
                if (peer.DeviceId is not null)
                {
                    EventRaised?.Invoke(new ControlServerEvent.DeviceLayoutUpdated(peer.DeviceId, layout.Payload));
                }
                return true;
            }

            case ControlMessage.Disconnect disconnect:
            {
                RemovePeer(peer.PeerKey, disconnect.Payload.Reason);
                return false;
            }

            default:
                return true;
        }
    }

    private void RemovePeer(Guid key, string reason)
    {
        if (_peers.TryRemove(key, out var peer))
        {
            try { peer.Client.Close(); } catch { }
            try { peer.SendLock.Dispose(); } catch { }
            if (peer.DeviceId is not null)
            {
                EventRaised?.Invoke(new ControlServerEvent.DeviceDisconnected(peer.DeviceId, reason));
            }
        }
    }

    private static async Task SendAsync(PeerSession peer, ControlMessage message)
    {
        byte[] frame = ControlFrameCodec.Encode(message);
        await peer.SendLock.WaitAsync().ConfigureAwait(false);
        try
        {
            await peer.Stream.WriteAsync(frame).ConfigureAwait(false);
            await peer.Stream.FlushAsync().ConfigureAwait(false);
        }
        catch
        {
            // Peer closed
        }
        finally
        {
            peer.SendLock.Release();
        }
    }

    private static string ExtractRemoteHost(TcpClient client)
    {
        if (client.Client.RemoteEndPoint is IPEndPoint ep)
        {
            return ep.Address.IsIPv4MappedToIPv6 ? ep.Address.MapToIPv4().ToString() : ep.Address.ToString();
        }
        return "Wi-Fi Peer";
    }

    private static ulong GetUptimeMicros() =>
        (ulong)(Stopwatch.GetTimestamp() * 1_000_000.0 / Stopwatch.Frequency);

    public void Dispose() => Stop();
}
