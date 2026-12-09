# DrivePad Network Protocol Specification (v1)

DrivePad uses a dual-channel local Wi-Fi protocol designed for deterministic low-latency gameplay input alongside reliable device discovery, pairing, and layout/mapping synchronization.

## 1. Transport Overview

| Channel | Transport | Default Port | Purpose |
| --- | --- | --- | --- |
| Discovery | mDNS / Bonjour (`_drivepad._tcp`) + UDP Broadcast | UDP `47801` | Zero-config discovery of Windows & macOS Companion hosts on LAN |
| Control & Sync | TCP (length-prefixed UTF-8 JSON) | TCP `47802` | Pairing handshake, PIN verification, session token, RTT ping/pong, layout & profile sync |
| Real-Time Input | UDP (fixed 48-byte little-endian binary frame) | UDP `47800` | High-frequency (60–120 Hz) controller state updates |

All multi-byte integers and IEEE-754 floats in the binary UDP packet are encoded in **little-endian** byte order.

---

## 2. Binary Input Packet (`48` bytes fixed)

Designed for zero-allocation encoding on Android (`ByteArray` + `ByteBuffer`) and zero-copy decoding on Windows & macOS.

| Offset | Size | Type | Field | Range / Description |
| --- | --- | --- | --- | --- |
| `0` | 2 | `UInt16` | `magic` | Constant `0x4450` (`'D'`, `'P'` in big-endian, stored LE `0x50, 0x44` or byte `0='D'`, `1='P'`) — explicitly bytes `[0x44, 0x50]` |
| `2` | 1 | `UInt8` | `version` | Protocol version = `1` |
| `3` | 1 | `UInt8` | `flags` | Bit 0 (`0x01`): Neutral/Reset state, Bit 1 (`0x02`): Steering active, Bit 2 (`0x04`): Gyro active, Bit 3 (`0x08`): Heartbeat/Keepalive |
| `4` | 4 | `UInt32` | `sessionId` | Assigned during TCP pairing handshake (`0` only in local loopback tests) |
| `8` | 4 | `UInt32` | `sequence` | Monotonically increasing sequence counter (handles `UInt32` wraparound via modular signed delta) |
| `12` | 8 | `UInt64` | `timestampMicros` | Monotonic sender timestamp in microseconds |
| `20` | 4 | `UInt32` | `buttons` | 32-bit bitmask of digital buttons (`bit 0..31`) |
| `24` | 1 | `UInt8` | `dpadHat` | `0x0F` = centered, `0..7` = N, NE, E, SE, S, SW, W, NW |
| `25` | 1 | `UInt8` | `reserved` | `0` |
| `26` | 2 | `Int16` | `leftStickX` | Quantized `[-32767, +32767]` mapped from `[-1.0, +1.0]` |
| `28` | 2 | `Int16` | `leftStickY` | Quantized `[-32767, +32767]` mapped from `[-1.0, +1.0]` |
| `30` | 2 | `Int16` | `rightStickX` | Quantized `[-32767, +32767]` mapped from `[-1.0, +1.0]` |
| `32` | 2 | `Int16` | `rightStickY` | Quantized `[-32767, +32767]` mapped from `[-1.0, +1.0]` |
| `34` | 2 | `Int16` | `steering` | Quantized `[-32767, +32767]` mapped from `[-1.0, +1.0]` (continuous wheel axis) |
| `36` | 2 | `UInt16` | `accelerator` | Quantized `[0, 65535]` mapped from `[0.0, 1.0]` |
| `38` | 2 | `UInt16` | `brake` | Quantized `[0, 65535]` mapped from `[0.0, 1.0]` |
| `40` | 2 | `UInt16` | `leftTrigger` | Quantized `[0, 65535]` mapped from `[0.0, 1.0]` |
| `42` | 2 | `UInt16` | `rightTrigger` | Quantized `[0, 65535]` mapped from `[0.0, 1.0]` |
| `44` | 4 | `UInt32` | `crc32` | IEEE 802.3 CRC-32 over bytes `0..<44` |

Total: **48 bytes** — fits cleanly in a single Ethernet/Wi-Fi MTU with negligible airtime overhead even at 120 Hz (`5.76 KB/s`).

### Quantization Rules
- Signed axis `v in [-1.0, 1.0]`: `round(clamp(v, -1.0, 1.0) * 32767.0)` -> `Int16`
- Unsigned axis `v in [0.0, 1.0]`: `round(clamp(v, 0.0, 1.0) * 65535.0)` -> `UInt16`

### Packet Loss & Stale-Input Handling
- Receiver checks magic (`0x44, 0x50`), version (`1`), length (`48`), and CRC-32.
- Sequence ordering uses wraparound-safe 32-bit comparison: `delta = Int32(bitPattern: incoming &- lastSequence)`.
- Packets with `delta <= 0` are dropped as out-of-order / duplicate.
- Gaps `delta > 1` increment `lostPackets += UInt64(delta - 1)`.
- If no valid packet arrives for `staleTimeoutMs` (default `350 ms`), the Desktop Companion transitions the controller state to **Safe Neutral** (all buttons released, steering/sticks `0.0`, pedals/triggers `0.0`) so a truck in ETS2 never remains stuck turning or accelerating on Wi-Fi drop.

---

## 3. Standard Button Bitmask Assignments (`buttons: UInt32`)

| Bit | Standard Name | ETS2 Default Role |
| --- | --- | --- |
| 0 | `A` / Cross | Select / Confirm |
| 1 | `B` / Circle | Back / Cancel |
| 2 | `X` / Square | Action 1 |
| 3 | `Y` / Triangle | Action 2 |
| 4 | `LB` / L1 | Gear Down |
| 5 | `RB` / R1 | Gear Up |
| 6 | `Back` / View | Dashboard / Map |
| 7 | `Start` / Menu | Pause / Menu |
| 8 | `Guide` / Home | Center / Guide |
| 9 | `L3` | Left Stick Click |
| 10 | `R3` | Right Stick Click |
| 11 | `EngineStartStop` | Engine Start/Stop |
| 12 | `IndicatorLeft` | Left Turn Indicator |
| 13 | `IndicatorRight` | Right Turn Indicator |
| 14 | `HazardLights` | Hazard Lights |
| 15 | `Headlights` | Headlights Cycle |
| 16 | `Horn` | Horn |
| 17 | `Wipers` | Wipers Cycle |
| 18 | `CruiseControl` | Cruise Control Toggle |
| 19 | `CameraCycle` | Camera Cycle |
| 20 | `ParkingBrake` | Parking Brake |
| 21 | `Handbrake` | Trailer / Handbrake |
| 22 | `EngineBrake` | Engine Brake |
| 23 | `RetarderUp` | Retarder Increase |
| 24 | `RetarderDown` | Retarder Decrease |
| 25 | `LookLeft` | Look Left |
| 26 | `LookRight` | Look Right |
| 27 | `DashboardNav` | Dashboard Info Cycle |
| 28 | `VehicleReset` | Vehicle Reset / Tow |
| 29 | `Custom1` | Custom User Action 1 |
| 30 | `Custom2` | Custom User Action 2 |
| 31 | `Custom3` | Custom User Action 3 |

---

## 4. Discovery Beacon (UDP Broadcast `47801`)

JSON payload broadcast every `1500 ms` by the Windows or macOS Companion (when discovery is enabled):

```json
{
  "protocol": "drivepad",
  "version": 1,
  "hostId": "uuid-string",
  "hostName": "MacBook Air",
  "tcpPort": 47802,
  "udpPort": 47800,
  "requiresPin": true
}
```

---

## 5. Reliable TCP Control Channel (`47802`)

Each frame on TCP consists of a **4-byte big-endian `UInt32` payload length** followed by UTF-8 JSON bytes (`max 1 MB`).

### Message Types
- `pair_request`: `{ "type": "pair_request", "deviceId": "...", "deviceName": "...", "deviceModel": "...", "osVersion": "...", "pin": "123456" }`
- `pair_response`: `{ "type": "pair_response", "accepted": true, "sessionId": 12345678, "udpPort": 47800, "reason": null }`
- `ping`: `{ "type": "ping", "clientTimeMicros": 1700000000000 }`
- `pong`: `{ "type": "pong", "clientTimeMicros": 1700000000000, "serverTimeMicros": 1700000001200 }`
- `layout_sync`: `{ "type": "layout_sync", "layoutId": "...", "layoutName": "...", "presetId": "..." }`
- `disconnect`: `{ "type": "disconnect", "reason": "user_initiated" }`
