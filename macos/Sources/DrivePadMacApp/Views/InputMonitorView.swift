import SwiftUI
import DrivePadCore
import DrivePadProtocol

struct InputMonitorView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    private var state: ControllerState { coordinator.controllerState }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Live Input Monitor")
                            .font(.system(size: 24, weight: .bold))
                        Text("Real-time continuous axes, pedals, sticks, and 32-bit button states")
                            .font(.system(size: 13))
                            .foregroundStyle(DrivePadTheme.textSecondary)
                    }
                    Spacer()
                    StatusPill(
                        label: state.isNeutralized ? "Safe Neutral" : "Live Stream",
                        color: state.isNeutralized ? DrivePadTheme.accentAmber : DrivePadTheme.accentGreen
                    )
                    Text("Seq #\(state.sequence)")
                        .font(.system(size: 12, design: .monospaced))
                        .foregroundStyle(DrivePadTheme.textSecondary)
                }

                HStack(alignment: .top, spacing: 16) {
                    CockpitCard(title: "Steering Axis", subtitle: "Continuous [-1.000 .. +1.000]") {
                        HStack(spacing: 24) {
                            SteeringGaugeView(steering: state.steering, size: 170)
                            VStack(alignment: .leading, spacing: 10) {
                                Text(String(format: "%.3f", state.steering))
                                    .font(.system(size: 28, weight: .bold, design: .monospaced))
                                    .foregroundStyle(DrivePadTheme.accentCyan)
                                Text(String(format: "%.1f° (450° ref)", state.steering * 450.0))
                                    .font(.system(size: 12, design: .monospaced))
                                    .foregroundStyle(DrivePadTheme.textSecondary)
                                Text("Gyro Flag: \(state.flags.contains(.gyroActive) ? "ON" : "OFF")")
                                    .font(.system(size: 11, design: .monospaced))
                                    .foregroundStyle(DrivePadTheme.textMuted)
                            }
                        }
                    }

                    CockpitCard(title: "Pedals & Triggers", subtitle: "Independent 0.000 .. 1.000 analog channels") {
                        VStack(spacing: 12) {
                            AnalogMeterRow(label: "Accelerator", value: state.accelerator, color: DrivePadTheme.accentGreen)
                            AnalogMeterRow(label: "Brake", value: state.brake, color: DrivePadTheme.accentRed)
                            AnalogMeterRow(label: "Left Trigger (LT)", value: state.leftTrigger, color: DrivePadTheme.accentAmber)
                            AnalogMeterRow(label: "Right Trigger (RT)", value: state.rightTrigger, color: DrivePadTheme.accentCyan)
                        }
                    }
                }

                HStack(alignment: .top, spacing: 16) {
                    CockpitCard(title: "Thumbsticks & D-Pad", subtitle: "Dual XY sticks + 8-way hat switch") {
                        HStack(spacing: 24) {
                            StickVisualizerView(title: "Left Stick", x: state.leftStickX, y: state.leftStickY)
                            StickVisualizerView(title: "Right Stick", x: state.rightStickX, y: state.rightStickY)
                            DPadVisualizerView(hat: state.dpadHat)
                        }
                    }
                }

                CockpitCard(title: "Button Matrix (32 Channels)", subtitle: "Highlights active buttons from Android controller") {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                        ForEach(DrivePadButton.allCases) { btn in
                            let pressed = state.isPressed(btn)
                            HStack {
                                Circle()
                                    .fill(pressed ? DrivePadTheme.accentGreen : DrivePadTheme.textMuted.opacity(0.3))
                                    .frame(width: 8, height: 8)
                                Text(btn.displayName)
                                    .font(.system(size: 11, weight: pressed ? .bold : .regular))
                                    .foregroundStyle(pressed ? DrivePadTheme.textPrimary : DrivePadTheme.textSecondary)
                                Spacer()
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 7)
                            .background(
                                RoundedRectangle(cornerRadius: 8)
                                    .fill(pressed ? DrivePadTheme.accentGreen.opacity(0.18) : DrivePadTheme.bgElevated)
                            )
                        }
                    }
                }
            }
            .padding(24)
        }
    }
}

struct SteeringGaugeView: View {
    let steering: Float
    let size: CGFloat

    var body: some View {
        ZStack {
            Circle()
                .stroke(DrivePadTheme.bgElevated, lineWidth: 14)
            Circle()
                .stroke(DrivePadTheme.accentCyan.opacity(0.35), lineWidth: 2)
                .padding(8)

            // Center marker at top
            RoundedRectangle(cornerRadius: 2)
                .fill(DrivePadTheme.accentAmber)
                .frame(width: 4, height: 14)
                .offset(y: -size * 0.44)
                .rotationEffect(.degrees(Double(steering) * 180.0))

            // Wheel spokes
            Group {
                RoundedRectangle(cornerRadius: 3)
                    .fill(DrivePadTheme.textSecondary)
                    .frame(width: size * 0.72, height: 8)
                RoundedRectangle(cornerRadius: 3)
                    .fill(DrivePadTheme.textSecondary)
                    .frame(width: 8, height: size * 0.36)
                    .offset(y: size * 0.18)
            }
            .rotationEffect(.degrees(Double(steering) * 180.0))

            Circle()
                .fill(DrivePadTheme.bgPrimary)
                .frame(width: size * 0.24, height: size * 0.24)
                .overlay(
                    Circle().stroke(DrivePadTheme.accentCyan, lineWidth: 2)
                )
        }
        .frame(width: size, height: size)
        .animation(.interactiveSpring(response: 0.08, dampingFraction: 0.9), value: steering)
    }
}

struct AnalogMeterRow: View {
    let label: String
    let value: Float
    let color: Color

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(label)
                    .font(.system(size: 12, weight: .medium))
                Spacer()
                Text(String(format: "%.3f", value))
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundStyle(color)
            }
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    RoundedRectangle(cornerRadius: 4)
                        .fill(DrivePadTheme.bgElevated)
                    RoundedRectangle(cornerRadius: 4)
                        .fill(color)
                        .frame(width: max(0, min(1, CGFloat(value))) * geo.size.width)
                }
            }
            .frame(height: 10)
        }
    }
}

struct StickVisualizerView: View {
    let title: String
    let x: Float
    let y: Float

    var body: some View {
        VStack(spacing: 8) {
            ZStack {
                Circle()
                    .fill(DrivePadTheme.bgElevated)
                    .frame(width: 110, height: 110)
                    .overlay(Circle().stroke(DrivePadTheme.borderSubtle, lineWidth: 1))
                Rectangle().fill(DrivePadTheme.borderSubtle).frame(width: 110, height: 1)
                Rectangle().fill(DrivePadTheme.borderSubtle).frame(width: 1, height: 110)
                Circle()
                    .fill(DrivePadTheme.accentCyan)
                    .frame(width: 18, height: 18)
                    .offset(x: CGFloat(x) * 42, y: CGFloat(y) * 42)
            }
            Text("\(title) (\(String(format: "%.2f, %.2f", x, y)))")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(DrivePadTheme.textSecondary)
        }
    }
}

struct DPadVisualizerView: View {
    let hat: UInt8

    var body: some View {
        VStack(spacing: 8) {
            ZStack {
                RoundedRectangle(cornerRadius: 12)
                    .fill(DrivePadTheme.bgElevated)
                    .frame(width: 110, height: 110)
                Text(hatLabel)
                    .font(.system(size: 18, weight: .bold, design: .monospaced))
                    .foregroundStyle(hat <= 7 ? DrivePadTheme.accentAmber : DrivePadTheme.textMuted)
            }
            Text("D-Pad Hat")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(DrivePadTheme.textSecondary)
        }
    }

    private var hatLabel: String {
        switch hat {
        case 0: return "N"
        case 1: return "NE"
        case 2: return "E"
        case 3: return "SE"
        case 4: return "S"
        case 5: return "SW"
        case 6: return "W"
        case 7: return "NW"
        default: return "•"
        }
    }
}
