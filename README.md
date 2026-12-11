<p align="center">
  <img src="assets/drivepad-logo.png" alt="DrivePad Logo" width="128" />
</p>

# DRIVEPAD — Universal Android Game Controller for Windows & macOS

DrivePad turns any Android phone or tablet into a low-latency, fully customizable Wi-Fi game controller with native Desktop Companion apps for **Windows 10/11** and **macOS 15+**—featuring a flagship **Euro Truck Simulator 2 (ETS2)** cockpit layout and modular virtual-controller driver backends.

## Downloads (Auto-Updated on Every Release)

Download the latest pre-built binaries directly from [**GitHub Releases (Latest)**](https://github.com/Tushar-AI-Dev/DrivePad/releases/latest):

| Platform | Download | Notes |
| --- | --- | --- |
| **Windows (x64)** | `DrivePadCompanion-v*-win-x64.zip` *(Recommended)* or `DrivePadCompanion-v*-win-x64.exe` | Self-contained Windows 10/11 app (no .NET runtime required). Unzip `.zip` and run `DrivePadCompanion.exe` for instant startup. |
| **macOS (15+)** | `DrivePadCompanion-v*-macOS.dmg` | Universal `.app` bundle inside DMG |
| **Android (8.0+)** | `DrivePad-v*-android.apk` | Ready-to-install APK |

Every push to `main` automatically runs tests across all three platforms and publishes a new versioned GitHub Release (`v1.0.<build>`), or bump [`VERSION`](VERSION) / push a `v*` tag.

---

## 1. Architecture Overview

DrivePad separates UI, analog input math, networking, and OS controller output cleanly across three platforms sharing one deterministic wire protocol:

```
┌───────────────────────────────────────────┐      Wi-Fi LAN       ┌───────────────────────────────────────────┐
│              ANDROID APP                  │                      │        WINDOWS & macOS COMPANIONS         │
│  Kotlin • Jetpack Compose • Material 3    │                      │   Windows: .NET 8 WPF  │  macOS: Swift 6  │
├───────────────────────────────────────────┤                      ├───────────────────────────────────────────┤
│ • Home / Controllers / Editor / Conn / Set│                      │ • Dashboard / Devices / Monitor / Mapping │
│ • Interactive Multi-Touch Canvas          │                      │ • Output Backend / Network / Diagnostics  │
│ • SteeringWheelEngine (Abs/Rel/Gyro)      │                      │ • Live OS Controller Probe (XInput/HID)   │
│ • PedalEngine / AnalogStickEngine         │                      ├───────────────────────────────────────────┤
│ • LiveControllerStateAccumulator          │                      │          Network Receiver Layer           │
├───────────────────────────────────────────┤                      │ • UDP Input Receiver (48B CRC-32 + Watch) │
│           Transport Layer                 │  UDP 47800 (60-120Hz)│ • TCP Control Server (PIN Auth + RTT)     │
│ • DrivePadPacketCodec (zero-alloc 48B)    │ ───────────────────▶ │ • Discovery Beacon Broadcaster (UDP 47801)│
│ • TCP Control Client (JSON framing)       │ ◀──────────────────▶ ├───────────────────────────────────────────┤
│ • NsdManager + UDP Discovery Listener     │  TCP 47802 (Reliable)│      Modular ControllerBackend Drivers    │
└───────────────────────────────────────────┘                      │ Windows:                                  │
                                                                   │  1. ViGEmXbox360Backend (Virtual Xbox 360)│
                                                                   │  2. Win32SendInputBackend (Keys & Mouse)  │
                                                                   │  3. MonitorOnlyBackend (Diagnostics)      │
                                                                   │ macOS:                                    │
                                                                   │  1. CoreHIDVirtualGamepadBackend          │
                                                                   │  2. CGEventBridgeBackend (Keys & Mouse)   │
                                                                   │  3. MonitorOnlyBackend (Diagnostics)      │
                                                                   └───────────────────────────────────────────┘
```

### Repository Structure
- [`protocol/`](protocol/) — Shared binary UDP & TCP JSON specification ([`PROTOCOL.md`](protocol/PROTOCOL.md), [`test_vectors.json`](protocol/test_vectors.json))
- [`windows/`](windows/) — Native .NET 8 WPF Windows Companion (`DrivePad.Protocol`, `DrivePad.Core`, `DrivePad.WinApp`, `DrivePad.Tests`, `Scripts/build_windows.ps1`, `Scripts/install_vigembus.ps1`)
- [`macos/`](macos/) — Native Swift 6 macOS Companion (`DrivePadProtocol`, `DrivePadCore`, `DrivePadMacApp`, `DrivePadMacTests`, `Scripts/build_app.sh`)
- [`android/`](android/) — Native Kotlin + Jetpack Compose Android app (`com.drivepad.app`)
- [`.github/workflows/`](.github/workflows/) — Cross-platform CI (`ci.yml`) and multi-platform release packaging (`release.yml`)

---

## 2. Features Implemented

### Android Application (`android/`)
- **5-Tab Navigation**: Home, My Controllers, Layout Editor, Connections, Settings + immersive Landscape/Portrait Gameplay Mode.
- **9 Functional Controller Presets**:
  1. Xbox Controller
  2. PlayStation Controller
  3. Generic Gamepad
  4. Racing Controller
  5. ETS2 Truck Simulator (Flagship)
  6. FPS Controller
  7. Platformer Controller
  8. Minimal Joystick
  9. Custom Controller
- **Universal Visual Drag-and-Drop Layout Editor**:
  - Add/delete controls (`Button`, `Analog Stick`, `D-Pad`, `Slider`, `Trigger`, `Steering Wheel`, `Touch Area`)
  - Drag to reposition with snap-grid spacing, resize width/height, rotate, customize color/accent/opacity/corner radius
  - Bind any button bit or analog axis, toggle switch behavior, tune steering wheel parameters
  - Landscape & Portrait support, normalized coordinates (`0..1`), layout duplication, JSON export/import, auto-save, live editor preview, and gameplay launch
- **Continuous Analog Steering & Pedals**:
  - Mode A (**Absolute positioning**) & Mode B (**Relative incremental rotation**) with continuous angle unwrapping across ±180° (no steering jumps)
  - Configurable max angle (90°–900°), sensitivity, dead zone, response curve (Linear / Smooth / Progressive S-Curve), return-to-center spring speed, and optional gyroscope tilt steering
  - Independent `0.0–1.0` analog accelerator & brake pedals with isolated per-control `PointerId` multi-touch tracking

### Windows Companion (`windows/`)
- **7 Native WPF Cockpit Screens**: Dashboard, Android Devices, Input Monitor, Controller Mapping, Output Backend, Network Settings, Diagnostics.
- **Modular `IControllerBackend` Architecture**:
  1. `ViGEmXbox360Backend`: Kernel-level **Virtual Xbox 360 Controller** via `Nefarius.ViGEm.Client` (XInput + DirectInput). Exposes smooth 16-bit analog steering, triggers, dual sticks, D-pad, and buttons directly to ETS2, Assetto Corsa, Forza, Steam, and any Windows game — plus optional keyboard forwarding for extra ETS2 cockpit buttons (bits 11–31). Never fakes readiness: if `ViGEmBus` is not installed, it reports `Unavailable` with one-click setup guidance and falls back to `Win32SendInputBackend`.
  2. `Win32SendInputBackend`: Zero-driver Windows `user32.dll` `SendInput` (hardware scan-code keys + exact pixel-tracked relative mouse steering + mouse look + mouse clicks). Works out-of-the-box on any Windows 10/11 PC without extra drivers.
  3. `MonitorOnlyBackend`: Non-intrusive live packet and input telemetry monitor.
- **Live Windows Controller Probe**: Queries `XInput` (`xinput1_4.dll` / `xinput9_1_0.dll`) and `WinMM` (`joyGetPosEx`) in real time.
- **Multi-NIC LAN Discovery**: Broadcasts UDP discovery beacons (`47801`) across every active IPv4 subnet interface so Android discovers the Windows PC automatically even when VPN/WSL/Hyper-V adapters are present.

### macOS Companion (`macos/`)
- **7 Native SwiftUI Screens**: Dashboard, Connected Android Devices, Live Input Monitor, Controller Mapping, Output Backend Settings, Network Settings, Diagnostics.
- **Modular `ControllerBackend` Architecture**:
  1. `CoreHIDVirtualGamepadBackend`: Uses Apple `CoreHID.HIDVirtualDevice` (macOS 15+) with a standard 21-byte USB HID Gamepad report descriptor (32 buttons, 8-way hat switch, 8 x 16-bit axes). **Never fakes readiness**: if the signed `com.apple.developer.hid.virtual.device` entitlement is absent, it honestly reports `.unavailable` with remediation steps.
  2. `CGEventBridgeBackend`: Real macOS `CGEvent` keyboard + smooth pixel-tracked mouse-steering bridge (uses Accessibility permission) so you can immediately play ETS2 without Apple virtual HID entitlements.
  3. `MonitorOnlyBackend`: Non-intrusive packet and input telemetry monitor.
- **Live OS Controller Probe**: Queries `GameController.framework` (`GCController.controllers()`) and `IOHIDManager` in real time.

---

## 3. Networking Protocol Summary

See [protocol/PROTOCOL.md](protocol/PROTOCOL.md) for the complete specification.
- **UDP `47800`**: 48-byte little-endian binary state frame (`'D''P'`, version, flags, sessionId, sequence, microsecond timestamp, 32-bit button mask, D-pad hat, 5 signed `Int16` axes, 4 unsigned `UInt16` axes, IEEE 802.3 CRC-32).
- **UDP `47801`**: JSON LAN discovery beacon every 1500 ms.
- **TCP `47802`**: Length-prefixed JSON control frames (`pair_request`/`pair_response` with 6-digit PIN, `ping`/`pong` RTT measurement, `layout_sync`, `disconnect`) + Bonjour `_drivepad._tcp` (macOS).
- **Safety**: Out-of-order rejection (`Int32` wraparound-safe), gap loss counting, and automatic Safe Neutral reset if packets stop arriving for `staleInputTimeoutMs` (default 350 ms).

---

## 4. Build & Run Instructions

### Windows Companion (`windows/`)
Requires **Windows 10/11 (x64)** and the [.NET 8 SDK](https://dotnet.microsoft.com/download/dotnet/8.0).

```powershell
cd windows
dotnet test DrivePadWin.sln -c Release
dotnet run --project src\DrivePad.WinApp\DrivePad.WinApp.csproj
```

To build a self-contained single-file `windows\dist\DrivePadCompanion.exe` (runs on any Windows 10/11 PC without requiring .NET installed):

```powershell
cd windows
.\Scripts\build_windows.ps1
```

> **Optional Virtual Xbox 360 Driver (`ViGEmBus`)**:
> - For **zero-driver** setup, `Win32 Keyboard & Mouse Bridge` works immediately out of the box.
> - For **true analog Virtual Xbox 360 Controller** support in ETS2, Forza, Assetto Corsa, and Steam, install the free open-source [ViGEmBus driver](https://github.com/nefarius/ViGEmBus/releases) (or run `.\Scripts\install_vigembus.ps1` / `winget install Nefarius.ViGEmBus`).
> - If Windows Defender Firewall blocks LAN pairing, allow UDP `47800`, UDP `47801`, and TCP `47802` (there is a **Copy Firewall Rule** button in **Network Settings**).

### macOS Companion (`macos/`)
Requires macOS 15+ (Apple Silicon M-series or Intel) and Xcode / Swift 6 toolchain.

```bash
cd macos
swift test
swift run DrivePadMacApp
```

To package a clickable `.app` bundle at `macos/dist/DrivePad Companion.app`:

```bash
cd macos
./Scripts/build_app.sh
```

> **Important Note on `CoreHID` Virtual Gamepad Entitlement**:
> Apple restricts `CoreHID.HIDVirtualDevice` and `IOHIDUserDeviceCreateWithProperties` to apps signed with the entitlement `com.apple.developer.hid.virtual.device` (embedded in `macos/Resources/DrivePad.entitlements`).
> - An ad-hoc/unsigned build will launch normally, receive all Android packets, drive the **Input Monitor**, and support **CGEvent Bridge** (`Accessibility` permission), while `CoreHID Virtual Gamepad` will accurately report `Unavailable (missing entitlement)`.
> - To activate the kernel virtual HID gamepad, open or sign `DrivePad Companion.app` in Xcode with an Apple Developer provisioning profile that includes `com.apple.developer.hid.virtual.device`.

### Android App (`android/`)
1. Open `android/` in **Android Studio** (JDK 17+, Android SDK 36).
2. Let Gradle sync dependencies (Compose BOM, Material 3, Navigation Compose, DataStore, Kotlin Coroutines).
3. Build & install to your Android phone/tablet over USB/Wi-Fi (`Run 'app'` or `./gradlew assembleDebug`).

---

## 5. ETS2 & Game Verification Process

### On Windows
1. **Android-to-PC Pairing**: Launch `DrivePad Companion` on Windows, then pair from Android **Connections** using auto-discovery or your PC's LAN IP + 6-digit PIN.
2. **Analog UDP Stream**: Open ETS2 layout on Android and rotate the steering wheel / press pedals; confirm live response in the Windows **Input Monitor** and **Diagnostics** packet counters.
3. **Virtual Controller Exposure**:
   - With **ViGEm Virtual Xbox 360 Gamepad** active, press `Win + R` -> run `joy.cpl` (or click **Refresh OS Controllers** in Diagnostics) to confirm `Controller (XBOX 360 For Windows)` is live.
   - Without ViGEmBus, **Win32 Keyboard & Mouse Bridge** works immediately via scan-code keys and smooth mouse steering.
4. **ETS2 Axis Binding**: Launch ETS2 -> *Options -> Controls*, select `XInput / Controller (XBOX 360 For Windows)` (or *Keyboard + Mouse Steering*), and verify smooth continuous steering and independent throttle/brake travel.

### On macOS (GameSir GameHub & ETS2)
Because GameHub runs Windows games via Wine (`libwine_engine_monitor.dylib`), controller detection depends on how macOS HID / `GCController` devices are forwarded into the Wine layer. Follow the built-in **5-Step Checklist** in the macOS **Diagnostics** tab:

1. **Android-to-Mac Pairing**: Pair Android in **Connections** using auto-discovery or your Mac's LAN IP + 6-digit PIN.
2. **Analog UDP Stream**: Open ETS2 layout on Android and rotate the steering wheel / press pedals; confirm live response in macOS **Input Monitor** and **Diagnostics** packet counters.
3. **macOS System Exposure**: Select `CoreHID Virtual Gamepad` (entitled build) and click **Refresh OS Controllers** in Diagnostics to confirm `DrivePad Virtual Gamepad` appears in `IOHIDManager` / `GCController`.
   - *Fallback*: If you do not yet have the Apple virtual HID entitlement, switch Output Backend to `CGEvent Keyboard & Mouse Bridge`, grant Accessibility permission, and enable Mouse Steering or Key Mapping in **Controller Mapping**.
4. **GameHub Detection**: Open GameHub -> Controller Settings and verify whether `DrivePad Virtual Gamepad` is listed.
5. **ETS2 Axis Binding**: Launch ETS2 -> *Options -> Controls*, select the controller (or Keyboard + Mouse Steering when using CGEvent Bridge), and verify smooth continuous steering and independent throttle/brake travel.

---

## 6. Known Limitations

- **Windows ViGEmBus Driver**: Kernel-level Virtual Xbox 360 emulation requires the free [ViGEmBus](https://github.com/nefarius/ViGEmBus/releases) driver; without it, DrivePad automatically falls back to `Win32 Keyboard & Mouse Bridge`.
- **Apple Virtual HID Entitlement**: Without an Apple Developer profile granted `com.apple.developer.hid.virtual.device`, macOS denies `HIDVirtualDevice` creation at runtime; use `CGEvent Bridge` as the immediate working alternative or sign with an entitled profile.
- **GameHub Compatibility (macOS)**: Wine/GameHub controller passthrough varies by GameHub build and game input API (DirectInput vs. XInput vs. macOS SDL/HID). Use the Diagnostics tab to verify Step 3 & Step 4 before configuring ETS2.
- **Android Gradle Offline Environment**: The `android/` Gradle project requires an initial Gradle sync with Maven/Google network access in Android Studio (or via GitHub Actions CI) to download Compose/DataStore artifacts.
