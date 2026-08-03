import SwiftUI
import Shared

/// Full upmixer names for the device's upmix keys (spell out what
/// each upmixer actually is — "DTS Neural:X", not "DTS").
func upmixLabel(_ key: String) -> String {
    switch key {
    case "off": "Direct"
    case "native": "Native"
    case "dolby": "Dolby Surround"
    case "dts": "DTS Neural:X"
    case "auro": "Auro-3D"
    case "mono": "Mono"
    case "stereo": "Stereo"
    default: key.capitalized
    }
}

struct RemoteView: View {
    @Environment(AppModel.self) private var model
    @Environment(BeqCatalogModel.self) private var beqCatalog
    @Environment(\.horizontalSizeClass) private var sizeClass

    @State private var slotPickerShown = false
    @State private var diracHealthAlert = false

    var body: some View {
        if let mso = model.mso {
            VStack(alignment: .leading, spacing: 18) {
                nowPlayingHero(mso)

                VStack(alignment: .leading, spacing: 8) {
                    SectionLabel(text: "Input")
                    inputGrid(mso)
                }

                VStack(alignment: .leading, spacing: 8) {
                    SectionLabel(text: "Upmixer")
                    upmixGrid(mso)
                }

                diracRow(mso)
            }
            .padding(.top, 4)
        }
    }

    // MARK: Now playing

    /// Hero per remote.png: kicker / big title / right-aligned mono signal
    /// stack, BEQ badge as a chip.
    private func nowPlayingHero(_ mso: MsoView) -> some View {
        let currentLabel = mso.inputs.first { $0.id == mso.currentInput }?.label
            ?? mso.currentInput ?? "—"
        return Card(padding: 16, fill: Theme.heroFill) {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 7) {
                    SectionLabel(text: "Now playing")
                    Text(currentLabel)
                        .font(.title.weight(.bold))
                        .foregroundStyle(Theme.textHi)
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                }
                Spacer(minLength: 8)
                VStack(alignment: .trailing, spacing: 4) {
                    ForEach(signalLines(mso)) { line in
                        HStack(spacing: 6) {
                            if let dot = line.dot {
                                Circle()
                                    .fill(dot)
                                    .frame(width: 6, height: 6)
                                    .accessibilityHidden(true)
                            }
                            Text(line.text)
                                .font(Theme.numeric(.footnote, weight: .regular))
                                .foregroundStyle(line.bright ? Theme.textControl : Theme.textMid)
                                .multilineTextAlignment(.trailing)
                                .lineLimit(1)
                                .minimumScaleFactor(0.7)
                        }
                    }
                }
                // iPad has the width for full titles; iPhone stays compact.
                .frame(maxWidth: sizeClass == .regular ? 360 : 200, alignment: .trailing)
                .padding(.top, 2)
            }
        }
    }

    /// One styled row of the hero's signal stack. Active processing lines
    /// (Dirac, Bass EQ) carry a status dot — the Dirac dot mirrors the web
    /// UI's green/yellow/red health badge.
    private struct SignalLine: Identifiable {
        let text: String
        var dot: Color?
        var bright = false

        var id: String { text }
    }

    private func signalLines(_ mso: MsoView) -> [SignalLine] {
        var lines: [SignalLine] = []
        let path = mso.signalPath
        var audio = [path.sourceProgram, path.programFormat]
            .compactMap { $0 }.joined(separator: " ")
        if let mode = path.surroundMode, !mode.isEmpty {
            audio = audio.isEmpty ? mode : "\(audio) → \(mode)"
        }
        if !audio.isEmpty { lines.append(SignalLine(text: audio)) }

        // Dirac: product flavor (from the active slot's filterType) + slot
        // name, with the health-colored dot.
        if mso.dirac.mode == "on" {
            let slot = mso.dirac.slots.first { $0.index == mso.dirac.currentSlot }
            var dirac = Self.diracFlavorName(slot?.filterType)
            if let name = slot?.name, !name.isEmpty {
                dirac += " · \(name)"
            }
            let dot: Color = switch mso.diracHealth {
            case .error: Theme.errorText
            case .unexpectedState: Theme.warnText
            default: Theme.okDot
            }
            lines.append(SignalLine(text: dirac, dot: dot, bright: true))
        } else if mso.dirac.mode == "bypass" {
            lines.append(SignalLine(text: "Dirac Bypass"))
        }

        if let active = mso.peq.beqActive {
            lines.append(SignalLine(
                text: "Bass EQ · \(beqCatalog.title(forActive: active))",
                dot: Theme.okDot, bright: true
            ))
        }

        let video = mso.videoStatus
        if video.hasVideo, let resolution = video.resolution {
            var v = resolution
            if let hdr = video.hdrStatus, !hdr.isEmpty, !hdr.allSatisfy({ $0 == "-" }) {
                v += " \(hdr)"
            }
            lines.append(SignalLine(text: v))
        }
        return lines
    }

    /// Real Dirac product names from the slot's filterType (the web UI's
    /// RC/BC/ART classification, spelled out).
    static func diracFlavorName(_ filterType: String?) -> String {
        guard let f = filterType?.lowercased() else { return "Dirac Live" }
        if f.contains("active room treatment") { return "Dirac Live ART" }
        if f.contains("bass control") || f.contains("bass management") {
            return "Dirac Live Bass Control"
        }
        return "Dirac Live"
    }

    // MARK: Input grid

    private func inputGrid(_ mso: MsoView) -> some View {
        // App-local visibility, not the device flag; see AppModel.
        let visible = mso.inputs.filter { model.isInputVisible($0.id) }
        let switching = model.switchingInputId
        return LazyVGrid(
            columns: Array(repeating: GridItem(.flexible(), spacing: Theme.gridGap), count: 3),
            spacing: Theme.gridGap
        ) {
            ForEach(visible, id: \.id) { input in
                InputTile(
                    label: input.label,
                    state: tileState(input: input, mso: mso, switching: switching)
                ) {
                    UISelectionFeedbackGenerator().selectionChanged()
                    model.selectInput(input.id)
                }
            }
        }
    }

    private func tileState(input: InputView, mso: MsoView, switching: String?) -> InputTile.TileState {
        if let switching {
            return switching == input.id ? .switching : .inert
        }
        return mso.currentInput == input.id ? .selected : .idle
    }

    // MARK: Upmixer

    /// Full-name upmixer tiles, wrapping to as many rows as needed (typically
    /// two) — larger targets than a segmented control and no abbreviations.
    private func upmixGrid(_ mso: MsoView) -> some View {
        LazyVGrid(
            columns: [GridItem(.adaptive(minimum: 108), spacing: Theme.gridGap)],
            spacing: Theme.gridGap
        ) {
            ForEach(mso.upmix.visibleModes, id: \.self) { key in
                let selected = key == mso.upmix.selected
                Button {
                    guard !selected else { return }
                    UISelectionFeedbackGenerator().selectionChanged()
                    model.controller.selectUpmix(key: key)
                } label: {
                    Text(upmixLabel(key))
                        .font(selected ? Theme.label.weight(.semibold) : Theme.label)
                        .foregroundStyle(selected ? Theme.onAccent : Theme.textControl)
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)
                        .padding(.horizontal, 6)
                        .frame(maxWidth: .infinity, minHeight: Theme.hitTargetMin)
                        .background(
                            selected ? AnyShapeStyle(Theme.accentFill) : AnyShapeStyle(Theme.surface2),
                            in: RoundedRectangle(cornerRadius: Theme.radiusTile)
                        )
                        .shadow(color: selected ? Theme.accent.opacity(0.24) : .clear, radius: 10, y: 3)
                }
                .buttonStyle(.pressable)
                .accessibilityLabel("\(upmixLabel(key)) upmixer")
                .accessibilityAddTraits(selected ? [.isSelected] : [])
            }
        }
    }

    // MARK: Dirac

    private func diracRow(_ mso: MsoView) -> some View {
        let health = mso.diracHealth
        return Card {
            HStack(spacing: 12) {
                Text("Dirac")
                    .font(Theme.rowTitle)
                    .foregroundStyle(Theme.textHi)
                // Engine-health indicator (web UI's yellow/red badge): shown
                // only when something is wrong; tap explains and prescribes.
                if health == .unexpectedState || health == .error {
                    Button {
                        diracHealthAlert = true
                    } label: {
                        Image(systemName: health == .error
                            ? "exclamationmark.octagon.fill"
                            : "exclamationmark.triangle.fill")
                            .font(.footnote)
                            .foregroundStyle(health == .error ? Theme.errorText : Theme.warnText)
                            .frame(width: 28, height: 28)
                    }
                    .buttonStyle(.pressable)
                    .accessibilityLabel(health == .error
                        ? "Dirac error — tap for details"
                        : "Dirac warning — tap for details")
                }
                Segmented(
                    options: [
                        SegmentOption(value: "on", label: "On"),
                        SegmentOption(value: "bypass", label: "Bypass"),
                        SegmentOption(value: "off", label: "Off"),
                    ],
                    selection: mso.dirac.mode
                ) { model.controller.setDiracMode(mode: $0) }
                Spacer(minLength: 0)
                Button {
                    slotPickerShown = true
                } label: {
                    HStack(spacing: 4) {
                        Text(currentSlotName(mso))
                            .font(Theme.label.weight(.medium))
                            .lineLimit(1)
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.caption2)
                    }
                    .foregroundStyle(Theme.accentText)
                }
                .buttonStyle(.pressable)
                .accessibilityLabel("Dirac slot: \(currentSlotName(mso))")
            }
        }
        .sheet(isPresented: $slotPickerShown) {
            DiracSlotPicker()
                .presentationDetents([.medium])
                .presentationBackground(Theme.surface1)
        }
        .alert(
            health == .error ? "Dirac Live error" : "Dirac Live warning",
            isPresented: $diracHealthAlert
        ) {
            Button("OK") {}
        } message: {
            Text(health == .error
                ? "The Dirac Live filter failed to load. Restart the processor (power menu → Reboot) to resolve it."
                : "Dirac Live calibration is in an unexpected state. Turn Dirac off and back on to resolve it.")
        }
    }

    private func currentSlotName(_ mso: MsoView) -> String {
        mso.dirac.slots.first { $0.index == mso.dirac.currentSlot }?.name
            ?? "Slot \(mso.dirac.currentSlot + 1)"
    }
}

struct InputTile: View {
    enum TileState {
        case idle, selected, switching, inert
    }

    let label: String
    let state: TileState
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                Text(label)
                    .font(state == .selected ? Theme.control.weight(.semibold) : Theme.control)
                    .foregroundStyle(foreground)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .opacity(state == .switching ? 0 : 1)
                if state == .switching {
                    ProgressView().tint(Theme.accentText)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 62)
            .background(background, in: RoundedRectangle(cornerRadius: Theme.radiusTile))
            .shadow(color: state == .selected ? Theme.accent.opacity(0.28) : .clear, radius: 12, y: 3)
            .overlay {
                if state == .switching {
                    RoundedRectangle(cornerRadius: Theme.radiusTile)
                        .stroke(Theme.accent, lineWidth: 1.5)
                }
            }
        }
        .buttonStyle(.pressable)
        .disabled(state == .inert)
        .opacity(state == .inert ? 0.5 : 1)
        .accessibilityLabel("\(label) input")
        .accessibilityAddTraits(state == .selected ? [.isSelected] : [])
    }

    private var foreground: Color {
        switch state {
        case .selected: Theme.onAccent
        case .inert: Theme.textDisabled
        default: Theme.textControl
        }
    }

    private var background: AnyShapeStyle {
        state == .selected ? AnyShapeStyle(Theme.accentFill) : AnyShapeStyle(Theme.surface2)
    }
}

/// Sheet listing only selectable Dirac slots (name + filter type) — invalid
/// and empty slots never appear (the controller refuses them anyway).
struct DiracSlotPicker: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionLabel(text: "Dirac slot")
                .padding(.top, 18)
            if let dirac = model.mso?.dirac {
                ForEach(dirac.selectableSlots, id: \.index) { slot in
                    let selected = slot.index == dirac.currentSlot
                    Button {
                        if model.controller.selectDiracSlot(index: slot.index) {
                            UISelectionFeedbackGenerator().selectionChanged()
                            dismiss()
                        }
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(slot.name)
                                    .font(selected ? Theme.control.weight(.semibold) : Theme.control)
                                    .foregroundStyle(selected ? Theme.accentText : Theme.textHi)
                                Text(slot.filterType)
                                    .font(Theme.controlLabel)
                                    .foregroundStyle(Theme.textMid)
                            }
                            Spacer()
                            if selected {
                                Image(systemName: "checkmark")
                                    .foregroundStyle(Theme.accent)
                            }
                        }
                        .padding(12)
                        .background(
                            selected ? Theme.selectedFill : Theme.surface2,
                            in: RoundedRectangle(cornerRadius: Theme.radiusTile)
                        )
                    }
                    .buttonStyle(.pressable)
                }
            }
            Spacer()
        }
        .padding(.horizontal, Theme.pageGutter)
    }
}
