using System.Buffers.Binary;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.Json.Serialization;

namespace DrivePad.Protocol;

/// <summary>
/// UDP broadcast beacon sent by the Desktop Companion so Android devices discover it without hardcoded IPs.
/// </summary>
public sealed record DiscoveryBeacon
{
    [JsonPropertyName("protocol")]
    public string ProtocolName { get; init; } = "drivepad";

    [JsonPropertyName("version")]
    public int Version { get; init; } = 1;

    [JsonPropertyName("hostId")]
    public string HostId { get; init; } = string.Empty;

    [JsonPropertyName("hostName")]
    public string HostName { get; init; } = string.Empty;

    [JsonPropertyName("tcpPort")]
    public ushort TcpPort { get; init; } = DrivePadProtocolConstants.DefaultTcpPort;

    [JsonPropertyName("udpPort")]
    public ushort UdpPort { get; init; } = DrivePadProtocolConstants.DefaultUdpPort;

    [JsonPropertyName("requiresPin")]
    public bool RequiresPin { get; init; } = true;
}

public abstract record ControlMessage
{
    public sealed record PairRequest(PairRequestPayload Payload) : ControlMessage;
    public sealed record PairResponse(PairResponsePayload Payload) : ControlMessage;
    public sealed record Ping(PingPayload Payload) : ControlMessage;
    public sealed record Pong(PongPayload Payload) : ControlMessage;
    public sealed record LayoutSync(LayoutSyncPayload Payload) : ControlMessage;
    public sealed record Disconnect(DisconnectPayload Payload) : ControlMessage;
}

public sealed record PairRequestPayload
{
    [JsonPropertyName("deviceId")]
    public string DeviceId { get; init; } = string.Empty;

    [JsonPropertyName("deviceName")]
    public string DeviceName { get; init; } = string.Empty;

    [JsonPropertyName("deviceModel")]
    public string DeviceModel { get; init; } = string.Empty;

    [JsonPropertyName("osVersion")]
    public string OsVersion { get; init; } = string.Empty;

    [JsonPropertyName("pin")]
    public string? Pin { get; init; }
}

public sealed record PairResponsePayload
{
    [JsonPropertyName("accepted")]
    public bool Accepted { get; init; }

    [JsonPropertyName("sessionId")]
    public uint SessionId { get; init; }

    [JsonPropertyName("udpPort")]
    public ushort UdpPort { get; init; }

    [JsonPropertyName("hostName")]
    public string HostName { get; init; } = string.Empty;

    [JsonPropertyName("reason")]
    public string? Reason { get; init; }
}

public sealed record PingPayload
{
    [JsonPropertyName("clientTimeMicros")]
    public ulong ClientTimeMicros { get; init; }
}

public sealed record PongPayload
{
    [JsonPropertyName("clientTimeMicros")]
    public ulong ClientTimeMicros { get; init; }

    [JsonPropertyName("serverTimeMicros")]
    public ulong ServerTimeMicros { get; init; }
}

public sealed record LayoutSyncPayload
{
    [JsonPropertyName("layoutId")]
    public string LayoutId { get; init; } = string.Empty;

    [JsonPropertyName("layoutName")]
    public string LayoutName { get; init; } = string.Empty;

    [JsonPropertyName("presetId")]
    public string PresetId { get; init; } = string.Empty;
}

public sealed record DisconnectPayload
{
    [JsonPropertyName("reason")]
    public string Reason { get; init; } = string.Empty;
}

/// <summary>
/// Reliable TCP control frame codec (4-byte big-endian UInt32 length + flat UTF-8 JSON payload).
/// </summary>
public static class ControlFrameCodec
{
    public const int MaxPayloadBytes = 1_048_576;

    private static readonly JsonSerializerOptions JsonOptions = new()
    {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull
    };

    public static string SerializeJson(ControlMessage message)
    {
        var (typeName, payloadObj) = message switch
        {
            ControlMessage.PairRequest m => ("pair_request", JsonSerializer.SerializeToNode(m.Payload, JsonOptions)!.AsObject()),
            ControlMessage.PairResponse m => ("pair_response", JsonSerializer.SerializeToNode(m.Payload, JsonOptions)!.AsObject()),
            ControlMessage.Ping m => ("ping", JsonSerializer.SerializeToNode(m.Payload, JsonOptions)!.AsObject()),
            ControlMessage.Pong m => ("pong", JsonSerializer.SerializeToNode(m.Payload, JsonOptions)!.AsObject()),
            ControlMessage.LayoutSync m => ("layout_sync", JsonSerializer.SerializeToNode(m.Payload, JsonOptions)!.AsObject()),
            ControlMessage.Disconnect m => ("disconnect", JsonSerializer.SerializeToNode(m.Payload, JsonOptions)!.AsObject()),
            _ => throw new ArgumentOutOfRangeException(nameof(message))
        };

        payloadObj["type"] = typeName;
        return payloadObj.ToJsonString(JsonOptions);
    }

    public static ControlMessage DeserializeJson(ReadOnlySpan<byte> utf8Json)
    {
        using var doc = JsonDocument.Parse(utf8Json.ToArray());
        var root = doc.RootElement;
        if (!root.TryGetProperty("type", out var typeEl) || typeEl.ValueKind != JsonValueKind.String)
        {
            throw new JsonException("Control message missing string 'type' property.");
        }

        string msgType = typeEl.GetString() ?? string.Empty;
        return msgType switch
        {
            "pair_request" => new ControlMessage.PairRequest(root.Deserialize<PairRequestPayload>(JsonOptions)!),
            "pair_response" => new ControlMessage.PairResponse(root.Deserialize<PairResponsePayload>(JsonOptions)!),
            "ping" => new ControlMessage.Ping(root.Deserialize<PingPayload>(JsonOptions)!),
            "pong" => new ControlMessage.Pong(root.Deserialize<PongPayload>(JsonOptions)!),
            "layout_sync" => new ControlMessage.LayoutSync(root.Deserialize<LayoutSyncPayload>(JsonOptions)!),
            "disconnect" => new ControlMessage.Disconnect(root.Deserialize<DisconnectPayload>(JsonOptions)!),
            _ => throw new JsonException($"Unknown control message type: {msgType}")
        };
    }

    public static byte[] Encode(ControlMessage message)
    {
        byte[] jsonBytes = Encoding.UTF8.GetBytes(SerializeJson(message));
        var frame = new byte[4 + jsonBytes.Length];
        BinaryPrimitives.WriteUInt32BigEndian(frame.AsSpan(0, 4), (uint)jsonBytes.Length);
        jsonBytes.CopyTo(frame, 4);
        return frame;
    }

    public static List<ControlMessage> DecodeFrames(List<byte> buffer)
    {
        var messages = new List<ControlMessage>();
        while (buffer.Count >= 4)
        {
            Span<byte> lenBytes = stackalloc byte[4];
            for (int i = 0; i < 4; i++) lenBytes[i] = buffer[i];
            uint length = BinaryPrimitives.ReadUInt32BigEndian(lenBytes);

            if (length == 0 || length > MaxPayloadBytes)
            {
                buffer.Clear();
                throw new InvalidDataException($"Control frame exceeds max payload size: {length}");
            }

            int totalNeeded = 4 + (int)length;
            if (buffer.Count < totalNeeded)
            {
                break;
            }

            byte[] jsonSlice = buffer.GetRange(4, (int)length).ToArray();
            buffer.RemoveRange(0, totalNeeded);
            messages.Add(DeserializeJson(jsonSlice));
        }
        return messages;
    }
}
