using System.Buffers.Binary;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using DrivePad.Core;
using DrivePad.Core.Models;
using DrivePad.Core.Networking;
using DrivePad.Protocol;
using Xunit;

namespace DrivePad.Tests;

public sealed class DrivePadTests
{
    [Fact]
    public void PacketEncodeDecodeRoundTrip()
    {
        var original = new DrivePadInputPacket(
            Flags: PacketFlags.SteeringActive | PacketFlags.GyroActive,
            SessionId: 0x12345678u,
            Sequence: 42u,
            TimestampMicros: 9_876_543_210ul,
            Buttons: DrivePadButton.Rb.BitMask() | DrivePadButton.IndicatorLeft.BitMask(),
            DpadHat: 2,
            LeftStickX: -0.5f,
            LeftStickY: 0.25f,
            RightStickX: 0.75f,
            RightStickY: -1.0f,
            Steering: -0.625f,
            Accelerator: 0.85f,
            Brake: 0.0f,
            LeftTrigger: 0.1f,
            RightTrigger: 0.9f);

        byte[] data = DrivePadPacketCodec.Encode(original);
        Assert.Equal(48, data.Length);
        Assert.Equal((byte)0x44, data[0]);
        Assert.Equal((byte)0x50, data[1]);
        Assert.Equal((byte)1, data[2]);

        DrivePadInputPacket decoded = DrivePadPacketCodec.Decode(data);
        Assert.Equal(original.Flags, decoded.Flags);
        Assert.Equal(original.SessionId, decoded.SessionId);
        Assert.Equal(original.Sequence, decoded.Sequence);
        Assert.Equal(original.TimestampMicros, decoded.TimestampMicros);
        Assert.Equal(original.Buttons, decoded.Buttons);
        Assert.Equal(original.DpadHat, decoded.DpadHat);
        Assert.Equal(original.Steering, decoded.Steering, 4);
        Assert.Equal(original.Accelerator, decoded.Accelerator, 4);
        Assert.Equal(original.Brake, decoded.Brake, 4);
        Assert.Equal(original.LeftStickX, decoded.LeftStickX, 4);
        Assert.Equal(original.RightStickY, decoded.RightStickY, 4);
    }

    [Fact]
    public void CorruptedPacketFailsCrc()
    {
        byte[] data = DrivePadPacketCodec.Encode(new DrivePadInputPacket(Sequence: 1, Steering: 0.5f));
        data[34] ^= 0xFF;

        var ex = Assert.Throws<PacketDecodeException>(() => DrivePadPacketCodec.Decode(data));
        Assert.Equal(PacketDecodeFailureReason.ChecksumMismatch, ex.Reason);
    }

    [Fact]
    public void ControlFrameCodecRoundTripAndPartialBuffer()
    {
        var req = new ControlMessage.PairRequest(new PairRequestPayload
        {
            DeviceId = "pixel-9",
            DeviceName = "Pixel 9 Pro",
            DeviceModel = "Pixel 9 Pro",
            OsVersion = "Android 15",
            Pin = "482910"
        });
        var ping = new ControlMessage.Ping(new PingPayload { ClientTimeMicros = 123456 });

        byte[] reqBytes = ControlFrameCodec.Encode(req);
        byte[] pingBytes = ControlFrameCodec.Encode(ping);

        var buffer = new List<byte>();
        buffer.AddRange(reqBytes.AsSpan(0, 10).ToArray());
        Assert.Empty(ControlFrameCodec.DecodeFrames(buffer));

        buffer.AddRange(reqBytes.AsSpan(10).ToArray());
        buffer.AddRange(pingBytes);

        List<ControlMessage> decoded = ControlFrameCodec.DecodeFrames(buffer);
        Assert.Equal(2, decoded.Count);
        Assert.Equal(req, decoded[0]);
        Assert.Equal(ping, decoded[1]);
        Assert.Empty(buffer);
    }

    [Fact]
    public void UdpReceiverSequenceLossOutOfOrderAndWraparound()
    {
        using var receiver = new UdpInputReceiver();
        byte[] p1 = DrivePadPacketCodec.Encode(new DrivePadInputPacket(Sequence: 10, Steering: 0.25f));
        byte[] p3 = DrivePadPacketCodec.Encode(new DrivePadInputPacket(Sequence: 12, Steering: 0.50f));
        byte[] p2Late = DrivePadPacketCodec.Encode(new DrivePadInputPacket(Sequence: 11, Steering: -0.90f));
        byte[] pMax = DrivePadPacketCodec.Encode(new DrivePadInputPacket(Sequence: uint.MaxValue, Steering: 0.10f));
        byte[] pWrap = DrivePadPacketCodec.Encode(new DrivePadInputPacket(Sequence: 0, Steering: 0.75f));

        receiver.IngestPacketData(p1);
        receiver.IngestPacketData(p3);
        receiver.IngestPacketData(p2Late);

        var (state, diag) = receiver.Snapshot();
        Assert.Equal(2ul, diag.PacketsReceived);
        Assert.Equal(1ul, diag.PacketsLost);
        Assert.Equal(1ul, diag.PacketsDroppedOutOfOrder);
        Assert.Equal(0.50f, state.Steering, 4);

        // Wraparound check: uint.MaxValue -> 0 is delta +1 (not lost or out of order)
        using var wrapReceiver = new UdpInputReceiver();
        wrapReceiver.IngestPacketData(pMax);
        wrapReceiver.IngestPacketData(pWrap);
        var (wrapState, wrapDiag) = wrapReceiver.Snapshot();
        Assert.Equal(2ul, wrapDiag.PacketsReceived);
        Assert.Equal(0ul, wrapDiag.PacketsLost);
        Assert.Equal(0.75f, wrapState.Steering, 4);
    }

    [Fact]
    public void SharedProtocolTestVectorsFileMatchesCodec()
    {
        string? dir = AppContext.BaseDirectory;
        string? vectorPath = null;
        while (dir is not null)
        {
            string candidate = Path.Combine(dir, "protocol", "test_vectors.json");
            if (File.Exists(candidate))
            {
                vectorPath = candidate;
                break;
            }
            dir = Directory.GetParent(dir)?.FullName;
        }

        Assert.NotNull(vectorPath);
        using JsonDocument doc = JsonDocument.Parse(File.ReadAllText(vectorPath!));
        JsonElement vectors = doc.RootElement.GetProperty("vectors");
        Assert.Equal(2, vectors.GetArrayLength());

        foreach (JsonElement vec in vectors.EnumerateArray())
        {
            JsonElement p = vec.GetProperty("packet");
            var packet = new DrivePadInputPacket(
                Flags: (PacketFlags)p.GetProperty("flags").GetByte(),
                SessionId: p.GetProperty("sessionId").GetUInt32(),
                Sequence: p.GetProperty("sequence").GetUInt32(),
                TimestampMicros: p.GetProperty("timestampMicros").GetUInt64(),
                Buttons: p.GetProperty("buttons").GetUInt32(),
                DpadHat: p.GetProperty("dpadHat").GetByte(),
                LeftStickX: p.GetProperty("leftStickX").GetSingle(),
                LeftStickY: p.GetProperty("leftStickY").GetSingle(),
                RightStickX: p.GetProperty("rightStickX").GetSingle(),
                RightStickY: p.GetProperty("rightStickY").GetSingle(),
                Steering: p.GetProperty("steering").GetSingle(),
                Accelerator: p.GetProperty("accelerator").GetSingle(),
                Brake: p.GetProperty("brake").GetSingle(),
                LeftTrigger: p.GetProperty("leftTrigger").GetSingle(),
                RightTrigger: p.GetProperty("rightTrigger").GetSingle());

            byte[] encoded = DrivePadPacketCodec.Encode(packet);
            DrivePadInputPacket decoded = DrivePadPacketCodec.Decode(encoded);
            Assert.Equal(packet.Sequence, decoded.Sequence);
            Assert.Equal(packet.Buttons, decoded.Buttons);
            Assert.Equal(packet.Steering, decoded.Steering, 3);
            Assert.Equal(packet.Accelerator, decoded.Accelerator, 3);
        }
    }

    [Fact]
    public void DefaultMappingProfilesContainExpectedRules()
    {
        var ets2 = ControllerMappingProfile.CreateEts2Default();
        var std = ControllerMappingProfile.CreateStandardGamepad();
        Assert.Equal(8, ets2.AxisRules.Count);
        Assert.Equal(32, ets2.ButtonRules.Count);
        Assert.Equal(6, std.AxisRules.Count);
        Assert.Equal(32, std.ButtonRules.Count);
        Assert.Equal("standard_gamepad", CompanionCoordinator.RecommendedProfileIdForPreset("xbox"));
        Assert.Equal("standard_gamepad", CompanionCoordinator.RecommendedProfileIdForPreset("playstation"));
        Assert.Equal("ets2_default", CompanionCoordinator.RecommendedProfileIdForPreset("ets2"));
    }

    [Fact]
    public async Task EndToEndLocalhostTcpPairingAndUdpInputFlow()
    {
        const ushort testTcpPort = 49802;
        const ushort testUdpPort = 49800;

        using var tcpServer = new TcpControlServer();
        using var udpReceiver = new UdpInputReceiver();
        ConnectedAndroidDevice? pairedDevice = null;
        var pairedTcs = new TaskCompletionSource<ConnectedAndroidDevice>(TaskCreationOptions.RunContinuationsAsynchronously);
        var udpTcs = new TaskCompletionSource<ControllerState>(TaskCreationOptions.RunContinuationsAsynchronously);

        tcpServer.UpdateConfiguration(testUdpPort, requirePin: true, pairingPin: "482910");
        tcpServer.EventRaised += evt =>
        {
            if (evt is ControlServerEvent.DevicePaired p)
            {
                pairedDevice = p.Device;
                pairedTcs.TrySetResult(p.Device);
            }
        };
        udpReceiver.StateUpdated += (state, _) =>
        {
            if (!state.IsNeutralized && state.Steering < -0.5f)
            {
                udpTcs.TrySetResult(state);
            }
        };

        tcpServer.Start(testTcpPort);
        udpReceiver.Start(testUdpPort);

        using var tcpClient = new TcpClient();
        await tcpClient.ConnectAsync(IPAddress.Loopback, testTcpPort);
        NetworkStream stream = tcpClient.GetStream();

        string pairJson = """{"type":"pair_request","deviceId":"android-1","deviceName":"Pixel Test","deviceModel":"Pixel","osVersion":"Android 15","pin":"482910"}""";
        byte[] jsonBytes = Encoding.UTF8.GetBytes(pairJson);
        var frame = new byte[4 + jsonBytes.Length];
        BinaryPrimitives.WriteUInt32BigEndian(frame.AsSpan(0, 4), (uint)jsonBytes.Length);
        jsonBytes.CopyTo(frame, 4);
        await stream.WriteAsync(frame);
        await stream.FlushAsync();

        var lenBuf = new byte[4];
        await stream.ReadExactlyAsync(lenBuf);
        uint respLen = BinaryPrimitives.ReadUInt32BigEndian(lenBuf);
        var respBuf = new byte[respLen];
        await stream.ReadExactlyAsync(respBuf);
        var respMsg = ControlFrameCodec.DeserializeJson(respBuf) as ControlMessage.PairResponse;

        Assert.NotNull(respMsg);
        Assert.True(respMsg!.Payload.Accepted);
        Assert.Equal(testUdpPort, respMsg.Payload.UdpPort);

        ConnectedAndroidDevice device = await pairedTcs.Task.WaitAsync(TimeSpan.FromSeconds(3));
        Assert.Equal("android-1", device.DeviceId);
        Assert.NotNull(pairedDevice);

        using var udpSender = new UdpClient();
        byte[] pkt = DrivePadPacketCodec.Encode(new DrivePadInputPacket(
            Flags: PacketFlags.SteeringActive,
            SessionId: respMsg.Payload.SessionId,
            Sequence: 1,
            TimestampMicros: 12345,
            Buttons: DrivePadButton.Horn.BitMask(),
            Steering: -0.75f,
            Accelerator: 0.90f));
        await udpSender.SendAsync(pkt, pkt.Length, new IPEndPoint(IPAddress.Loopback, testUdpPort));

        ControllerState received = await udpTcs.Task.WaitAsync(TimeSpan.FromSeconds(3));
        Assert.Equal(-0.75f, received.Steering, 3);
        Assert.Equal(0.90f, received.Accelerator, 3);
        Assert.True(received.IsPressed(DrivePadButton.Horn));
    }

    [Fact]
    public void UpdaterVersionComparisonAndPresetRecommendation()
    {
        Assert.True(DrivePad.Core.Services.WindowsAppUpdater.IsNewerVersion("1.0.10", "1.0.9"));
        Assert.False(DrivePad.Core.Services.WindowsAppUpdater.IsNewerVersion("1.0.9", "1.0.9"));
        Assert.True(DrivePad.Core.Services.WindowsAppUpdater.IsNewerVersion("2.0.0", "1.9.9"));
        Assert.False(DrivePad.Core.Services.WindowsAppUpdater.IsNewerVersion("1.0.8", "1.0.9"));
        Assert.Equal("ets2_default", CompanionCoordinator.RecommendedProfileIdForPreset("ets2_steering"));
        Assert.Equal("forza_default", CompanionCoordinator.RecommendedProfileIdForPreset("forza"));
        Assert.Equal("touchpad_mouse", CompanionCoordinator.RecommendedProfileIdForPreset("touchpad"));

        var touchpad = ControllerMappingProfile.CreateTouchpadMouse();
        Assert.True(touchpad.DesktopMouseMode);
        Assert.True(touchpad.RightStickMouseLookEnabled);
        Assert.True(touchpad.TriggersAsMouseClicks);

        var forza = ControllerMappingProfile.CreateForzaRacing();
        Assert.Equal("forza_default", forza.Id);
        Assert.Contains(forza.AxisRules, r => r.Source == DrivePadAxis.Steering && r.TargetHidAxis == HidTargetAxis.X);
        Assert.Contains(forza.AxisRules, r => r.Source == DrivePadAxis.Accelerator && r.TargetHidAxis == HidTargetAxis.Rz);
        Assert.Contains(forza.AxisRules, r => r.Source == DrivePadAxis.Brake && r.TargetHidAxis == HidTargetAxis.Z);

        byte[] touchEncoded = DrivePadPacketCodec.Encode(new DrivePadInputPacket(
            Flags: PacketFlags.TouchpadActive,
            Sequence: 7,
            RightStickX: 0.35f,
            RightStickY: -0.20f,
            RightTrigger: 1.0f));
        DrivePadInputPacket touchDecoded = DrivePadPacketCodec.Decode(touchEncoded);
        Assert.True(touchDecoded.Flags.HasFlag(PacketFlags.TouchpadActive));
        Assert.Equal(1.0f, touchDecoded.RightTrigger, 3);
    }
}
