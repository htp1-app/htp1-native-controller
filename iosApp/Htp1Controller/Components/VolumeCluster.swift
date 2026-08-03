import SwiftUI
import Shared

/// The global volume cluster docked above the tab bar on every tab.
/// − / mono readout / + steppers; hold repeats 3/s with a haptic tick;
/// tapping the readout toggles mute (steppers stay live while muted).
struct VolumeCluster: View {
    @Environment(AppModel.self) private var model
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Unreachable: 45% opacity, inert.
    var reachable: Bool = true

    @State private var pulse = false
    @ScaledMetric(relativeTo: .largeTitle) private var readoutSize: CGFloat = 46

    /// Crisp default-design SF, bold, tabular — precision-instrument look.
    private var readoutFont: Font {
        .system(size: readoutSize, weight: .bold).monospacedDigit()
    }

    var body: some View {
        let volume = model.mso?.volume
        HStack(spacing: 12) {
            HoldRepeatButton(systemImage: "minus", accessibilityLabel: "Volume down") {
                model.controller.volumeDown()
            }
            Spacer(minLength: 0)
            readout(volume)
            Spacer(minLength: 0)
            HoldRepeatButton(systemImage: "plus", accessibilityLabel: "Volume up") {
                model.controller.volumeUp()
            }
        }
        // The surrounding floating glass card is applied by RootView.
        .padding(.horizontal, 22)
        .padding(.vertical, 12)
        .opacity(reachable ? 1 : 0.45)
        .allowsHitTesting(reachable)
        .onChange(of: model.mso?.volume.display) { _, _ in
            guard !reduceMotion else { return }
            pulse = true
            Task {
                try? await Task.sleep(for: .milliseconds(140))
                pulse = false
            }
        }
    }

    @ViewBuilder
    private func readout(_ volume: VolumeView?) -> some View {
        let muted = volume?.muted ?? false
        Button {
            model.controller.toggleMute()
        } label: {
            VStack(spacing: 7) {
                HStack(alignment: .bottom, spacing: 6) {
                    Text(volume.map { String($0.display) } ?? "--")
                        .font(readoutFont)
                        .foregroundStyle(muted ? Theme.textDisabled : Theme.readout)
                        .contentTransition(.numericText())
                        .scaleEffect(pulse ? 1.03 : 1)
                        .animation(.easeOut(duration: 0.14), value: pulse)
                        .overlay {
                            if muted {
                                // Component spec: the slash overlays the digits.
                                Image(systemName: "speaker.slash.fill")
                                    .font(.title3)
                                    .foregroundStyle(Theme.warnText)
                                    .shadow(color: Theme.bg.opacity(0.9), radius: 5)
                            }
                        }
                    // Unit sits at the number's optical baseline,
                    // Apple-Fitness style.
                    Text("dB")
                        .font(Theme.label.weight(.medium))
                        .foregroundStyle(Theme.textLow)
                        .padding(.bottom, 9)
                }
                // Fixed width for the widest value ("-100 dB") so steppers
                // never shift as digits change; capped so large Dynamic Type
                // can never push the mute target over the steppers.
                .frame(width: min(readoutSize, 56) * 3.1)
                levelTrack(volume, muted: muted)
            }
        }
        .buttonStyle(.pressable)
        .accessibilityLabel(muted ? "Muted, tap to unmute" : "Volume \(volume?.display ?? 0) decibels, tap to mute")
    }

    /// Slim level indicator: where the volume sits within the unit's range.
    private func levelTrack(_ volume: VolumeView?, muted: Bool) -> some View {
        let fraction: CGFloat = {
            guard let v = volume, v.displayMax > v.displayMin else { return 0 }
            let f = CGFloat(v.display - v.displayMin) / CGFloat(v.displayMax - v.displayMin)
            return min(1, max(0, f))
        }()
        return GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(Theme.surface3)
                Capsule()
                    .fill(Theme.accentFill)
                    .frame(width: max(4, geo.size.width * fraction))
                    .opacity(muted ? 0.3 : 1)
            }
        }
        .frame(width: 148, height: 4)
        .animation(.easeOut(duration: 0.16), value: fraction)
        .accessibilityHidden(true)
    }
}

/// 54 pt circular stepper that fires once on press and repeats 3/s while
/// held, with a light haptic tick per step. Built as a REAL Button whose
/// press state drives the repeat — raw drag gestures proved unreliable
/// under glass effects; Button hit-testing composes with everything.
struct HoldRepeatButton: View {
    let systemImage: String
    let accessibilityLabel: String
    let action: () -> Void

    @State private var repeatTask: Task<Void, Never>?

    var body: some View {
        Button {
            // Primary fire happens on press-begin (below); tap needs no-op.
        } label: {
            Image(systemName: systemImage)
                .font(.title3.weight(.medium))
                .foregroundStyle(Theme.textControl)
                .frame(width: Theme.stepperPrimary, height: Theme.stepperPrimary)
                .liquidGlass(tint: Theme.surface3.opacity(0.65), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(PressDrivenStyle { pressed in
            if pressed { beginPress() } else { endPress() }
        })
        .accessibilityLabel(accessibilityLabel)
    }

    private func beginPress() {
        guard repeatTask == nil else { return }
        fire()
        repeatTask = Task {
            try? await Task.sleep(for: .milliseconds(450))
            while !Task.isCancelled {
                fire()
                try? await Task.sleep(for: .milliseconds(333))
            }
        }
    }

    private func endPress() {
        repeatTask?.cancel()
        repeatTask = nil
    }

    private func fire() {
        UIImpactFeedbackGenerator(style: .light).impactOccurred(intensity: 0.6)
        action()
    }
}

/// ButtonStyle that surfaces press begin/end — the reliable way to drive
/// press-and-hold behavior through any effect stack.
private struct PressDrivenStyle: ButtonStyle {
    let onPressChange: (Bool) -> Void

    init(onPressChange: @escaping (Bool) -> Void) {
        self.onPressChange = onPressChange
    }

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.94 : 1)
            .opacity(configuration.isPressed ? 0.85 : 1)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
            .onChange(of: configuration.isPressed) { _, pressed in
                onPressChange(pressed)
            }
    }
}
