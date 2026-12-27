import SwiftUI
import DrivePadCore
import DrivePadProtocol

struct ControllerMappingView: View {
    @ObservedObject var coordinator: CompanionCoordinator

    private var activeProfile: ControllerMappingProfile {
        coordinator.activeMappingProfile
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Controller Mapping")
                            .font(.system(size: 24, weight: .bold))
                        Text("Configure how DrivePad axes and buttons map to Virtual HID or CGEvent keys")
                            .font(.system(size: 13))
                            .foregroundStyle(DrivePadTheme.textSecondary)
                    }
                    Spacer()
                    Picker("Active Profile", selection: Binding(
                        get: { coordinator.settings.selectedMappingProfileId },
                        set: { coordinator.selectMappingProfile(id: $0) }
                    )) {
                        ForEach(coordinator.mappingProfiles) { profile in
                            Text(profile.name).tag(profile.id)
                        }
                    }
                    .frame(width: 240)
                }

                CockpitCard(title: "Axis Mapping", subtitle: activeProfile.description) {
                    VStack(spacing: 10) {
                        ForEach(Array(activeProfile.axisRules.enumerated()), id: \.offset) { idx, rule in
                            HStack(spacing: 14) {
                                Text(rule.source.displayName)
                                    .font(.system(size: 12, weight: .semibold))
                                    .frame(width: 150, alignment: .leading)

                                Image(systemName: "arrow.right")
                                    .foregroundStyle(DrivePadTheme.textMuted)

                                Picker("HID Target", selection: axisTargetBinding(idx)) {
                                    ForEach(HIDTargetAxis.allCases) { target in
                                        Text(target.displayName).tag(target)
                                    }
                                }
                                .labelsHidden()
                                .frame(width: 100)

                                Toggle("Invert", isOn: axisInvertBinding(idx))
                                    .toggleStyle(.checkbox)

                                HStack(spacing: 6) {
                                    Text("Sens \(String(format: "%.2f", rule.sensitivity))")
                                        .font(.system(size: 11, design: .monospaced))
                                        .frame(width: 72, alignment: .leading)
                                    Slider(value: axisSensitivityBinding(idx), in: 0.2...2.5)
                                        .frame(width: 120)
                                }
                            }
                        }
                    }
                }

                CockpitCard(title: "CGEvent Bridge Steering & Camera Mode", subtitle: "Used when CGEvent Keyboard & Mouse Bridge is active") {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 16) {
                            Toggle("Use Smooth Mouse X-Delta for Steering (ETS2 Mouse Steering)", isOn: mouseSteeringBinding)
                            if activeProfile.cgEventMouseSteeringEnabled {
                                HStack {
                                    Text("Half-Lock Range: \(activeProfile.cgEventMouseHalfLockPixels) px")
                                        .font(.system(size: 12, design: .monospaced))
                                    Slider(value: mouseHalfLockBinding, in: 60...500, step: 10)
                                        .frame(width: 160)
                                }
                                Button("Re-align Center") {
                                    (coordinator.activeBackend as? CGEventBridgeBackend)?.recenterMouseSteeringTracker()
                                }
                                .buttonStyle(.bordered)
                            }
                        }
                        if activeProfile.cgEventMouseSteeringEnabled {
                            Text("Calibration: Start at 160–200 px. If releasing from full turn overshoots to the opposite side, LOWER Half-Lock Range (ETS2 clamped early). Also uncheck 'Steering autocenter' & set 'Steering non-linearity' = 0 in ETS2.")
                                .font(.system(size: 11))
                                .foregroundStyle(DrivePadTheme.accentAmber)
                        }
                        Toggle("Proportional PWM A/D Key Steering (when Mouse Steering is off)", isOn: pwmSteeringBinding)
                        HStack(spacing: 12) {
                            Text("Steering Sensitivity: \(String(format: "%.2fx", steeringSensitivityValue))")
                                .font(.system(size: 12, design: .monospaced))
                                .foregroundStyle(DrivePadTheme.textSecondary)
                                .frame(width: 210, alignment: .leading)
                            Slider(value: steeringSensitivityBinding, in: 0.4...2.2, step: 0.05)
                                .frame(width: 180)
                        }
                        Toggle("Map Right Stick to Mouse Look", isOn: rightStickMouseBinding)
                        HStack(spacing: 12) {
                            Text("Mouse / Touchpad Speed: \(String(format: "%.1f", activeProfile.cgEventRightStickMouseSensitivity))")
                                .font(.system(size: 12, design: .monospaced))
                                .foregroundStyle(DrivePadTheme.textSecondary)
                                .frame(width: 210, alignment: .leading)
                            Slider(value: rightStickMouseSensBinding, in: 2.0...22.0, step: 0.5)
                                .frame(width: 180)
                        }
                        Toggle("Map LT / RT Triggers to Right / Left Mouse Clicks", isOn: triggersMouseClickBinding)
                    }
                }

                CockpitCard(title: "Button Bindings", subtitle: "Virtual HID button indices (1–32) and CGEvent key labels") {
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                        ForEach(Array(activeProfile.buttonRules.enumerated()), id: \.offset) { idx, rule in
                            HStack {
                                Text(rule.source.displayName)
                                    .font(.system(size: 12, weight: .medium))
                                Spacer()
                                Picker("HID #", selection: buttonHidBinding(idx)) {
                                    ForEach(1...32, id: \.self) { num in
                                        Text("HID \(num)").tag(num)
                                    }
                                }
                                .labelsHidden()
                                .frame(width: 90)
                                Text(rule.keyLabel.isEmpty ? "Unbound" : rule.keyLabel)
                                    .font(.system(size: 11, design: .monospaced))
                                    .foregroundStyle(DrivePadTheme.textMuted)
                                    .frame(width: 110, alignment: .trailing)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(DrivePadTheme.bgElevated, in: RoundedRectangle(cornerRadius: 8))
                        }
                    }
                }
            }
            .padding(24)
        }
    }

    private func axisTargetBinding(_ index: Int) -> Binding<HIDTargetAxis> {
        Binding(
            get: { activeProfile.axisRules[index].targetHidAxis },
            set: { newVal in
                var updated = activeProfile
                updated.axisRules[index].targetHidAxis = newVal
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private func axisInvertBinding(_ index: Int) -> Binding<Bool> {
        Binding(
            get: { activeProfile.axisRules[index].inverted },
            set: { newVal in
                var updated = activeProfile
                updated.axisRules[index].inverted = newVal
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private func axisSensitivityBinding(_ index: Int) -> Binding<Double> {
        Binding(
            get: { Double(activeProfile.axisRules[index].sensitivity) },
            set: { newVal in
                var updated = activeProfile
                updated.axisRules[index].sensitivity = Float(newVal)
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private func buttonHidBinding(_ index: Int) -> Binding<Int> {
        Binding(
            get: { activeProfile.buttonRules[index].hidButtonIndex },
            set: { newVal in
                var updated = activeProfile
                updated.buttonRules[index].hidButtonIndex = newVal
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private var mouseSteeringBinding: Binding<Bool> {
        Binding(
            get: { activeProfile.cgEventMouseSteeringEnabled },
            set: { newVal in
                var updated = activeProfile
                updated.cgEventMouseSteeringEnabled = newVal
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private var mouseHalfLockBinding: Binding<Double> {
        Binding(
            get: { Double(activeProfile.cgEventMouseHalfLockPixels) },
            set: { newVal in
                var updated = activeProfile
                updated.cgEventMouseHalfLockPixels = Int(newVal.rounded())
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private var pwmSteeringBinding: Binding<Bool> {
        Binding(
            get: { activeProfile.cgEventAnalogPwmSteering },
            set: { newVal in
                var updated = activeProfile
                updated.cgEventAnalogPwmSteering = newVal
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private var rightStickMouseBinding: Binding<Bool> {
        Binding(
            get: { activeProfile.cgEventRightStickMouseLookEnabled },
            set: { newVal in
                var updated = activeProfile
                updated.cgEventRightStickMouseLookEnabled = newVal
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private var rightStickMouseSensBinding: Binding<Double> {
        Binding(
            get: { Double(activeProfile.cgEventRightStickMouseSensitivity) },
            set: { newVal in
                var updated = activeProfile
                updated.cgEventRightStickMouseSensitivity = Float(newVal)
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private var triggersMouseClickBinding: Binding<Bool> {
        Binding(
            get: { activeProfile.cgEventTriggersAsMouseClicks },
            set: { newVal in
                var updated = activeProfile
                updated.cgEventTriggersAsMouseClicks = newVal
                coordinator.updateMappingProfile(updated)
            }
        )
    }

    private var steeringSensitivityValue: Double {
        let rule = activeProfile.axisRules.first(where: { $0.source == .steering })
            ?? activeProfile.axisRules.first(where: { $0.source == .leftStickX })
        return Double(rule?.sensitivity ?? 1.0)
    }

    private var steeringSensitivityBinding: Binding<Double> {
        Binding(
            get: { steeringSensitivityValue },
            set: { newVal in
                var updated = activeProfile
                if let idx = updated.axisRules.firstIndex(where: { $0.source == .steering }) {
                    updated.axisRules[idx].sensitivity = Float(newVal)
                } else if let idx = updated.axisRules.firstIndex(where: { $0.source == .leftStickX }) {
                    updated.axisRules[idx].sensitivity = Float(newVal)
                }
                coordinator.updateMappingProfile(updated)
            }
        )
    }
}
