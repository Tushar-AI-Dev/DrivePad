using System.Diagnostics;
using System.Net;
using System.Net.Sockets;
using DrivePad.Core.Models;
using DrivePad.Protocol;

namespace DrivePad.Core.Networking;

/// <summary>
/// Receives 48-byte UDP input packets, validates CRC-32 & sequence ordering,
/// tracks packet rate/jitter/loss, and triggers Safe Neutral on stale input.
/// </summary>
public sealed class UdpInputReceiver : IDisposable
{
    public event Action<ControllerState, NetworkDiagnostics>? StateUpdated;
    public event Action<string>? FirstPacketReceived;

    private readonly object _gate = new();
    private UdpClient? _udpClient;
    private CancellationTokenSource? _cts;
    private Task? _receiveTask;
    private Task? _watchdogTask;

    private uint? _expectedSessionId;
    private int _staleTimeoutMs = 350;
    private bool _neutralizeOnDisconnect = true;
    private bool _hasReceivedFirstPacket;
    private uint _lastSequence;
    private NetworkDiagnostics _diagnostics = new();
    private ControllerState _currentState = ControllerState.Neutral;

    private long _rateWindowStartTicks = Stopwatch.GetTimestamp();
    private ulong _rateWindowCount;
    private double? _lastInterArrivalMs;
    private long? _lastArrivalTicks;

    public void SetExpectedSessionId(uint? sessionId)
    {
        lock (_gate)
        {
            _expectedSessionId = sessionId;
            _hasReceivedFirstPacket = false;
        }
    }

    public void UpdateWatchdogSettings(int staleTimeoutMs, bool neutralizeOnDisconnect)
    {
        lock (_gate)
        {
            _staleTimeoutMs = Math.Max(100, staleTimeoutMs);
            _neutralizeOnDisconnect = neutralizeOnDisconnect;
        }
    }

    public void Start(ushort port)
    {
        Stop();

        var client = new UdpClient();
        client.Client.ExclusiveAddressUse = true;
        client.Client.Bind(new IPEndPoint(IPAddress.Any, port));

        lock (_gate)
        {
            _hasReceivedFirstPacket = false;
            _rateWindowStartTicks = Stopwatch.GetTimestamp();
            _rateWindowCount = 0;
            _lastArrivalTicks = null;
            _lastInterArrivalMs = null;
        }

        _udpClient = client;
        var cts = new CancellationTokenSource();
        _cts = cts;
        _receiveTask = Task.Run(() => ReceiveLoopAsync(client, cts.Token), cts.Token);
        _watchdogTask = Task.Run(() => WatchdogLoopAsync(cts.Token), cts.Token);
    }

    public void Stop()
    {
        try { _cts?.Cancel(); } catch { }
        try { _udpClient?.Close(); } catch { }
        try { _udpClient?.Dispose(); } catch { }
        _udpClient = null;
        _cts?.Dispose();
        _cts = null;
        _receiveTask = null;
        _watchdogTask = null;
        ForceNeutralize(reasonStale: false);
    }

    /// <summary>
    /// Directly ingests raw 48-byte UDP packet bytes (used by network loop, synthetic test pulses, and unit tests).
    /// </summary>
    public void IngestPacketData(ReadOnlySpan<byte> data, string? remoteEndpoint = null)
    {
        long nowTicks = Stopwatch.GetTimestamp();
        DateTimeOffset nowDate = DateTimeOffset.UtcNow;

        try
        {
            DrivePadInputPacket packet = DrivePadPacketCodec.Decode(data);
            ControllerState? emittedState = null;
            NetworkDiagnostics? emittedDiag = null;
            bool isFirstEver = false;

            lock (_gate)
            {
                if (_expectedSessionId.HasValue && packet.SessionId != 0 && packet.SessionId != _expectedSessionId.Value)
                {
                    _diagnostics.InvalidPackets++;
                    return;
                }

                if (_hasReceivedFirstPacket)
                {
                    int delta = unchecked((int)(packet.Sequence - _lastSequence));
                    if (delta <= 0)
                    {
                        _diagnostics.PacketsDroppedOutOfOrder++;
                        return;
                    }
                    if (delta > 1)
                    {
                        _diagnostics.PacketsLost += (ulong)(delta - 1);
                    }
                }
                else
                {
                    _hasReceivedFirstPacket = true;
                    isFirstEver = remoteEndpoint is not null;
                }

                _lastSequence = packet.Sequence;
                _diagnostics.PacketsReceived++;
                _diagnostics.LastSequence = packet.Sequence;
                _diagnostics.LastPacketReceivedAt = nowDate;

                int hexCount = Math.Min(24, data.Length);
                _diagnostics.LastPacketHex = BitConverter.ToString(data[..hexCount].ToArray()).Replace('-', ' ');

                _rateWindowCount++;
                double elapsedSec = Stopwatch.GetElapsedTime(_rateWindowStartTicks, nowTicks).TotalSeconds;
                if (elapsedSec >= 0.5)
                {
                    _diagnostics.PacketRateHz = _rateWindowCount / elapsedSec;
                    _rateWindowStartTicks = nowTicks;
                    _rateWindowCount = 0;
                }

                if (_lastArrivalTicks.HasValue)
                {
                    double interMs = Stopwatch.GetElapsedTime(_lastArrivalTicks.Value, nowTicks).TotalMilliseconds;
                    if (_lastInterArrivalMs.HasValue)
                    {
                        double diff = Math.Abs(interMs - _lastInterArrivalMs.Value);
                        _diagnostics.JitterMs = _diagnostics.JitterMs * 0.85 + diff * 0.15;
                    }
                    _lastInterArrivalMs = interMs;
                }
                _lastArrivalTicks = nowTicks;

                _currentState = ControllerState.FromPacket(packet);
                emittedState = _currentState;
                emittedDiag = _diagnostics.Clone();
            }

            if (isFirstEver && remoteEndpoint is not null)
            {
                FirstPacketReceived?.Invoke(remoteEndpoint);
            }
            if (emittedState is not null && emittedDiag is not null)
            {
                StateUpdated?.Invoke(emittedState, emittedDiag);
            }
        }
        catch (PacketDecodeException ex) when (ex.Reason == PacketDecodeFailureReason.ChecksumMismatch)
        {
            lock (_gate) { _diagnostics.CrcErrors++; }
        }
        catch (PacketDecodeException)
        {
            lock (_gate) { _diagnostics.InvalidPackets++; }
        }
    }

    public (ControllerState State, NetworkDiagnostics Diagnostics) Snapshot()
    {
        lock (_gate)
        {
            return (_currentState, _diagnostics.Clone());
        }
    }

    public void UpdateEstimatedLatency(double rttMs)
    {
        lock (_gate)
        {
            _diagnostics.EstimatedLatencyMs = rttMs / 2.0;
        }
    }

    public void ForceNeutralize(bool reasonStale)
    {
        ControllerState? emittedState = null;
        NetworkDiagnostics? emittedDiag = null;

        lock (_gate)
        {
            if (reasonStale)
            {
                _diagnostics.StaleTimeouts++;
            }
            if (_currentState.IsNeutralized)
            {
                return;
            }
            _currentState = ControllerState.Neutral;
            emittedState = _currentState;
            emittedDiag = _diagnostics.Clone();
        }

        if (emittedState is not null && emittedDiag is not null)
        {
            StateUpdated?.Invoke(emittedState, emittedDiag);
        }
    }

    private async Task ReceiveLoopAsync(UdpClient client, CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            try
            {
                UdpReceiveResult result = await client.ReceiveAsync(token).ConfigureAwait(false);
                if (result.Buffer.Length > 0)
                {
                    string sender = result.RemoteEndPoint.Address.IsIPv4MappedToIPv6
                        ? result.RemoteEndPoint.Address.MapToIPv4().ToString()
                        : result.RemoteEndPoint.Address.ToString();
                    IngestPacketData(result.Buffer, $"{sender}:{result.RemoteEndPoint.Port}");
                }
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

    private async Task WatchdogLoopAsync(CancellationToken token)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromMilliseconds(50));
        try
        {
            while (await timer.WaitForNextTickAsync(token).ConfigureAwait(false))
            {
                bool shouldNeutralize;
                long nowTicks = Stopwatch.GetTimestamp();
                lock (_gate)
                {
                    shouldNeutralize = _neutralizeOnDisconnect
                        && !_currentState.IsNeutralized
                        && _lastArrivalTicks.HasValue
                        && Stopwatch.GetElapsedTime(_lastArrivalTicks.Value, nowTicks).TotalMilliseconds >= _staleTimeoutMs;
                }

                if (shouldNeutralize)
                {
                    ForceNeutralize(reasonStale: true);
                }
            }
        }
        catch (OperationCanceledException)
        {
            // Expected on stop
        }
    }

    public void Dispose() => Stop();
}
