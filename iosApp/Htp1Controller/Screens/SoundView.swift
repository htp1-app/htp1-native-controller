import SwiftUI
import Shared

struct SoundView: View {
    @Environment(AppModel.self) private var model
    @Environment(BeqCatalogModel.self) private var beqCatalog
    @Environment(\.horizontalSizeClass) private var sizeClass

    /// iPad portrait: Night/Dialog/Bass-reinforcement share one line so the
    /// whole stacked column fits without scrolling.
    var condensed: Bool = false


    var body: some View {
        if let mso = model.mso {
            VStack(spacing: 10) {
                if condensed {
                    HStack(alignment: .top, spacing: 10) {
                        nightCard(mso, stacked: true)
                        dialogCard(mso, stacked: true)
                        bassReinforcementRow(mso, stacked: true)
                    }
                } else {
                    nightCard(mso, stacked: false)
                    dialogCard(mso, stacked: false)
                }

                eqCard(mso)

                Card {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            rowTitle("Panel brightness")
                            Spacer()
                            if let bright = mso.fpBright {
                                Text("\(bright)/7")
                                    .font(Theme.numeric(.callout))
                                    .foregroundStyle(Theme.textHi)
                            }
                        }
                        BrightnessBar(level: mso.fpBright.map(Int.init(truncating:)) ?? 0) {
                            model.controller.setFrontPanelBrightness(level: Int32($0))
                        }
                    }
                }

                if !condensed { bassReinforcementRow(mso, stacked: false) }
                lipsyncRow(mso)
            }
            .padding(.top, 4)
        }
    }

    private func rowTitle(_ text: String) -> some View {
        Text(text)
            .font(Theme.rowTitle)
            .foregroundStyle(Theme.textHi)
            .lineLimit(1)
            .minimumScaleFactor(0.75)
    }

    // MARK: Night / Dialog (row and stacked variants)

    private func nightCard(_ mso: MsoView, stacked: Bool) -> some View {
        Card {
            adaptiveRow(stacked: stacked, title: "Night mode") {
                Segmented(
                    options: [
                        SegmentOption(value: "off", label: "Off"),
                        SegmentOption(value: "auto", label: "Auto"),
                        SegmentOption(value: "on", label: "On"),
                    ],
                    selection: mso.night
                ) { model.controller.setNight(mode: $0) }
                .frame(maxWidth: stacked ? .infinity : 190)
            }
        }
    }

    private func dialogCard(_ mso: MsoView, stacked: Bool) -> some View {
        Card {
            adaptiveRow(stacked: stacked, title: "Dialog enhancement") {
                StepperRow(
                    value: Int(mso.dialogEnh), range: 0...6,
                    label: "Dialog enhancement",
                    display: { $0 == 0 ? "Off" : "+\($0) dB" }
                ) { model.controller.setDialogEnhancement(level: Int32($0)) }
            }
        }
    }

    /// Title-beside-control (full-width rows) or title-above-control
    /// (condensed one-line grouping).
    @ViewBuilder
    private func adaptiveRow(
        stacked: Bool, title: String, @ViewBuilder control: () -> some View
    ) -> some View {
        if stacked {
            VStack(alignment: .leading, spacing: 12) {
                rowTitle(title)
                control()
                    .frame(maxWidth: .infinity, alignment: .center)
            }
        } else {
            HStack {
                rowTitle(title)
                Spacer()
                control()
            }
        }
    }

    // MARK: EQ (Bass EQ + PEQ share ONE ROW — both EQ-domain)

    /// Bass EQ + PEQ: one row where width allows (iPad), two rows on
    /// compact widths — seven elements never fit an iPhone row.
    private func eqCard(_ mso: MsoView) -> some View {
        Card {
            if sizeClass == .regular {
                HStack(spacing: 10) {
                    rowTitle("Bass EQ")
                    beqContent(mso)
                    Spacer(minLength: 12)
                    peqContent(mso)
                }
            } else {
                VStack(spacing: 12) {
                    HStack(spacing: 10) {
                        rowTitle("Bass EQ")
                        Spacer(minLength: 8)
                        beqContent(mso)
                    }
                    Rectangle().fill(Theme.surfaceInset).frame(height: 1)
                    HStack(spacing: 10) {
                        rowTitle("PEQ")
                        Spacer(minLength: 8)
                        peqContent(mso)
                    }
                }
            }
        }
    }

    /// Active: tappable title chip with inline ✕ (Clear). Idle: explicit
    /// "None active" + Choose pill. Clear is the only removal path.
    @ViewBuilder
    private func beqContent(_ mso: MsoView) -> some View {
        if let active = mso.peq.beqActive {
            Button {
                model.beqPickerInitialDigest = active
                model.beqPickerShown = true
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "waveform")
                        .font(.caption)
                        .foregroundStyle(Theme.accentText)
                    Text(beqCatalog.title(forActive: active))
                        .font(Theme.controlLabel)
                        .foregroundStyle(Theme.textHi)
                        .lineLimit(1)
                    Button {
                        UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
                        Task {
                            _ = try? await model.controller.clearBeq()
                            model.show(toast: "Bass EQ cleared")
                        }
                    } label: {
                        Image(systemName: "xmark")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(Theme.textMid)
                            .frame(width: 28, height: 28)
                    }
                    .buttonStyle(.pressable)
                    .accessibilityLabel("Clear Bass EQ")
                }
                .padding(.leading, 10)
                .background(Theme.surfaceInset, in: Capsule())
            }
            .buttonStyle(.pressable)
            .accessibilityHint("Tap to change the Bass EQ title")
        } else {
            HStack(spacing: 6) {
                Circle()
                    .strokeBorder(Theme.textDisabled, lineWidth: 1.5)
                    .frame(width: 7, height: 7)
                Text("None active")
                    .font(Theme.controlLabel)
                    .foregroundStyle(Theme.textLow)
                    .lineLimit(1)
                    .fixedSize()
            }
            .accessibilityElement(children: .combine)
            Button {
                model.beqPickerShown = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "plus")
                        .font(.caption.weight(.semibold))
                    Text("Choose")
                        .font(Theme.controlLabel.weight(.semibold))
                        .lineLimit(1)
                }
                .fixedSize()
                .foregroundStyle(Theme.accentText)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(Theme.selectedFill, in: Capsule())
                .overlay(Capsule().strokeBorder(Theme.accent.opacity(0.35), lineWidth: 1))
            }
            .buttonStyle(.pressable)
            .accessibilityLabel("Choose a Bass EQ")
        }
    }

    /// PEQ master toggle + web-UI band-editing link (currentpeqslot
    /// is the web editor's band cursor; band editing stays in the web UI).
    @ViewBuilder
    private func peqContent(_ mso: MsoView) -> some View {
        if let host = model.host, let url = URL(string: "http://\(host)/#/peq") {
            Link(destination: url) {
                Image(systemName: "arrow.up.right.square")
                    .font(.subheadline)
                    .foregroundStyle(Theme.accentText)
                    .frame(width: 30, height: 30)
            }
            .accessibilityLabel("Edit PEQ bands in the web UI")
        }
        AmberToggle(isOn: mso.peq.enabled, label: "PEQ") {
            model.controller.setPeqEnabled(enabled: $0)
        }
    }

    // MARK: Bass reinforcement / Lipsync

    private func bassReinforcementRow(_ mso: MsoView, stacked: Bool) -> some View {
        // Dirac Bass Control owns bass while a Bass Control filter is engaged;
        // bass reinforcement is then shown disabled with the reason.
        let currentSlot = mso.dirac.slots.first { $0.index == mso.dirac.currentSlot }
        let bassOwnedByDirac = mso.dirac.mode == "on"
            && (currentSlot?.filterType.contains("Bass Control") ?? false)

        return Card {
            VStack(alignment: .leading, spacing: stacked ? 12 : 8) {
                adaptiveRow(stacked: stacked, title: "Bass reinforcement") {
                    AmberToggle(isOn: mso.advanced.bassEnhance, label: "Bass reinforcement") {
                        model.controller.setBassEnhance(on: $0)
                    }
                    .disabled(bassOwnedByDirac)
                    .opacity(bassOwnedByDirac ? 0.4 : 1)
                }
                .opacity(bassOwnedByDirac && stacked ? 0.5 : 1)
                if bassOwnedByDirac {
                    Text("Dirac Bass Control owns bass while this slot is active.")
                        .font(Theme.controlLabel.italic())
                        .foregroundStyle(Theme.textLow)
                }
            }
        }
    }

    private func lipsyncRow(_ mso: MsoView) -> some View {
        Card {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    rowTitle("Lipsync")
                    Spacer()
                    Text("\(mso.advanced.lipsyncMs) ms")
                        .font(Theme.numeric(.subheadline))
                        .foregroundStyle(Theme.readout)
                        .contentTransition(.numericText())
                }
                Slider(
                    value: Binding(
                        get: { Double(mso.advanced.lipsyncMs) },
                        set: { model.controller.setLipsync(ms: Int32($0.rounded())) }
                    ),
                    in: 0...340, step: 5
                )
                .tint(Theme.accent)
                .accessibilityLabel("Lipsync delay")
                .accessibilityValue("\(mso.advanced.lipsyncMs) milliseconds")
            }
        }
    }
}

// MARK: - Reusable controls

/// − value + stepper matching the PNG (circular ± around a mono readout).
struct StepperRow: View {
    let value: Int
    let range: ClosedRange<Int>
    let label: String
    /// Readout text for a value (e.g. 0 → "Off").
    var display: (Int) -> String = { "\($0)" }
    let onChange: (Int) -> Void

    var body: some View {
        HStack(spacing: 14) {
            stepButton("minus", enabled: value > range.lowerBound) { onChange(value - 1) }
            Text(display(value))
                .font(Theme.numeric(.title3, weight: .semibold))
                .foregroundStyle(Theme.textHi)
                .frame(minWidth: 30)
                .contentTransition(.numericText())
            stepButton("plus", enabled: value < range.upperBound) { onChange(value + 1) }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(display(value))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: if value < range.upperBound { onChange(value + 1) }
            case .decrement: if value > range.lowerBound { onChange(value - 1) }
            @unknown default: break
            }
        }
    }

    private func stepButton(_ icon: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button {
            UIImpactFeedbackGenerator(style: .light).impactOccurred(intensity: 0.6)
            action()
        } label: {
            Image(systemName: icon)
                .font(Theme.label.weight(.medium))
                .foregroundStyle(enabled ? Theme.textControl : Theme.textDisabled)
                .frame(width: 44, height: 44)
                .background(Theme.surface3, in: Circle())
        }
        .buttonStyle(.pressable)
        .disabled(!enabled)
    }
}

/// Toggle in the amber accent, driven by device state (optimistic writes come
/// back through the view flow).
struct AmberToggle: View {
    let isOn: Bool
    let label: String
    let onChange: (Bool) -> Void

    var body: some View {
        Toggle(label, isOn: Binding(get: { isOn }, set: onChange))
            .labelsHidden()
            .tint(Theme.accent)
            .accessibilityLabel(label)
    }
}

/// The 8-segment 0–7 panel-brightness bar from the PNG; tap or drag a segment.
struct BrightnessBar: View {
    let level: Int
    let onChange: (Int) -> Void

    var body: some View {
        GeometryReader { geo in
            let segmentWidth = (geo.size.width - 7 * 6) / 8
            HStack(spacing: 6) {
                ForEach(0..<8, id: \.self) { index in
                    // "4/7" fills exactly 4 segments (the 8th lights at 7).
                    RoundedRectangle(cornerRadius: 6)
                        .fill(index < level || (level == 7 && index == 7)
                              ? Theme.accent : Theme.surface3)
                        .frame(height: 26)
                }
            }
            .animation(.easeOut(duration: 0.14), value: level)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0).onChanged { gesture in
                    let index = Int((gesture.location.x / (segmentWidth + 6)).rounded(.down))
                    let clamped = min(7, max(0, index))
                    if clamped != level {
                        UISelectionFeedbackGenerator().selectionChanged()
                        onChange(clamped)
                    }
                }
            )
        }
        .frame(height: 26)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Panel brightness")
        .accessibilityValue("\(level) of 7")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: onChange(min(7, level + 1))
            case .decrement: onChange(max(0, level - 1))
            @unknown default: break
            }
        }
    }
}
