import SwiftUI
import Shared

/// Device Settings — everything writes live, no save buttons.
/// Cinema Native surfaces, not stock List: one design system app-wide.
struct DeviceSettingsView: View {
    @Environment(AppModel.self) private var model

    @State private var addressDraft = ""
    @State private var addressAlertShown = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                if let mso = model.mso {
                    if mso.firmware.updateAvailable {
                        updateAvailableCard
                    }

                    section("Power") {
                        if let row = powerOnVolumeRow(mso) { row }
                    }

                    section("Inputs") {
                        // ALL inputs, including hidden ones.
                        VStack(spacing: 1) {
                            ForEach(mso.inputs, id: \.id) { input in
                                NavigationLink {
                                    InputEditorView(inputId: input.id)
                                } label: {
                                    HStack {
                                        Text(input.label)
                                            .font(Theme.control)
                                            .foregroundStyle(Theme.textHi)
                                        Spacer()
                                        if !model.isInputVisible(input.id) {
                                            Text("Hidden")
                                                .font(Theme.controlLabel)
                                                .foregroundStyle(Theme.textLow)
                                        }
                                        Image(systemName: "chevron.right")
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(Theme.textLow)
                                    }
                                    .padding(.horizontal, Theme.cardPadding)
                                    .frame(minHeight: Theme.hitTargetMin)
                                    .background(Theme.surface1)
                                }
                                .buttonStyle(.pressable)
                            }
                        }
                        .clipShape(RoundedRectangle(cornerRadius: Theme.radiusCard))
                    }

                    section("Visible upmixers") {
                        Card(padding: 0) {
                            VStack(spacing: 0) {
                                ForEach(mso.upmix.allModes, id: \.key) { mode in
                                    HStack {
                                        Text(upmixLabel(mode.key))
                                            .font(Theme.control)
                                            .foregroundStyle(Theme.textHi)
                                        Spacer()
                                        AmberToggle(isOn: mode.homeVisible, label: "Show \(upmixLabel(mode.key))") {
                                            model.controller.setUpmixHomeVisible(key: mode.key, visible: $0)
                                        }
                                    }
                                    .padding(.horizontal, Theme.cardPadding)
                                    .frame(minHeight: Theme.hitTargetMin)
                                    if mode.key != mso.upmix.allModes.last?.key {
                                        Rectangle().fill(Theme.surfaceInset).frame(height: 1)
                                    }
                                }
                            }
                        }
                    }

                    section("Unit") {
                        Card(padding: 0) {
                            VStack(spacing: 0) {
                                infoRow("Name", mso.unitName)
                                divider
                                Button {
                                    addressDraft = model.host ?? ""
                                    addressAlertShown = true
                                } label: {
                                    HStack {
                                        Text("Processor address")
                                            .font(Theme.control)
                                            .foregroundStyle(Theme.textHi)
                                        Spacer()
                                        Text(model.host ?? "—")
                                            .font(Theme.numeric(.subheadline, weight: .regular))
                                            .foregroundStyle(Theme.accentText)
                                    }
                                    .padding(.horizontal, Theme.cardPadding)
                                    .frame(minHeight: Theme.hitTargetMin)
                                }
                                .buttonStyle(.pressable)
                                divider
                                if let host = model.host, let url = URL(string: "http://\(host)/") {
                                    HStack {
                                        Text("Web UI")
                                            .font(Theme.control)
                                            .foregroundStyle(Theme.textHi)
                                        Spacer()
                                        AccentLink(title: "Open", url: url)
                                    }
                                    .padding(.horizontal, Theme.cardPadding)
                                    .frame(minHeight: Theme.hitTargetMin)
                                    divider
                                }
                                if let serial = mso.firmware.serialNumber {
                                    infoRow("Serial number", serial, mono: true)
                                    divider
                                }
                                infoRow("Firmware", mso.firmware.swVer ?? "unknown", mono: true)
                            }
                        }
                        if mso.firmware.supported == nil {
                            Text("Unrecognized firmware version — compatibility unknown.")
                                .font(Theme.controlLabel.italic())
                                .foregroundStyle(Theme.textLow)
                                .padding(.horizontal, 4)
                        }
                    }
                } else {
                    Text("Waiting for the processor…")
                        .font(Theme.control)
                        .foregroundStyle(Theme.textMid)
                }
            }
            .padding(.horizontal, Theme.pageGutter)
            .padding(.vertical, 12)
            .frame(maxWidth: 700)
            .frame(maxWidth: .infinity)
        }
        .background(Theme.bg.ignoresSafeArea())
        .navigationTitle("Device Settings")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(Theme.bg, for: .navigationBar)
        .toolbarBackground(.visible, for: .navigationBar)
        .alert("Processor address", isPresented: $addressAlertShown) {
            TextField("192.168.1.40", text: $addressDraft)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
            Button("Reconnect") { model.setHost(addressDraft) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Changing the address reconnects immediately.")
        }
    }

    private var divider: some View {
        Rectangle().fill(Theme.surfaceInset).frame(height: 1)
    }

    /// The unit checked its update server and found newer firmware; installs
    /// run from the web UI's System page.
    private var updateAvailableCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label("Firmware update available", systemImage: "arrow.down.circle.fill")
                .font(Theme.label.weight(.semibold))
                .foregroundStyle(Theme.accentText)
            Text("Your HTP-1 found a newer firmware version. Install it from the web UI — the processor stays on during download and restarts to apply.")
                .font(Theme.controlLabel)
                .foregroundStyle(Theme.textMid)
            if let host = model.host, let url = URL(string: "http://\(host)/#/system") {
                AccentLink(title: "Open System page", url: url)
            }
        }
        .padding(Theme.cardPadding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.selectedFill, in: RoundedRectangle(cornerRadius: Theme.radiusCard))
        .overlay(
            RoundedRectangle(cornerRadius: Theme.radiusCard)
                .stroke(Theme.accent.opacity(0.4), lineWidth: 1)
        )
    }

    @ViewBuilder
    private func section(_ title: String, @ViewBuilder content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionLabel(text: title)
            content()
        }
    }

    private func infoRow(_ label: String, _ value: String, mono: Bool = false) -> some View {
        HStack {
            Text(label)
                .font(Theme.control)
                .foregroundStyle(Theme.textHi)
            Spacer()
            Text(value)
                .font(mono ? Theme.numeric(.subheadline, weight: .regular) : Theme.label)
                .foregroundStyle(Theme.textMid)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
        }
        .padding(.horizontal, Theme.cardPadding)
        .frame(minHeight: Theme.hitTargetMin)
    }

    /// Power-on volume in display dB; the shared setter re-adds zeroPoint
    /// and clamps to the unit's limits.
    private func powerOnVolumeRow(_ mso: MsoView) -> AnyView? {
        guard let raw = mso.powerOnVolume else { return nil }
        let display = Int(truncating: raw) - Int(mso.volume.zeroPoint)
        return AnyView(Card {
            HStack {
                Text("Power-on volume")
                    .font(Theme.control)
                    .foregroundStyle(Theme.textHi)
                Spacer()
                StepperRow(
                    value: display,
                    range: Int(mso.volume.displayMin)...Int(mso.volume.displayMax),
                    label: "Power-on volume"
                ) {
                    model.controller.setPowerOnVolume(rawDb: Int32($0 + Int(mso.volume.zeroPoint)))
                }
            }
        })
    }
}

// MARK: - Per-input editor

/// Looks the input up by id on every render so external renames/edits arrive
/// live; controls write through the shared controller immediately.
struct InputEditorView: View {
    @Environment(AppModel.self) private var model
    let inputId: String

    @State private var nameDraft = ""
    @State private var nameLoaded = false

    private static let upmixKeys = ["off", "native", "dolby", "dts", "auro", "mono", "stereo"]

    var body: some View {
        if let mso = model.mso, let input = mso.inputs.first(where: { $0.id == inputId }) {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    VStack(alignment: .leading, spacing: 8) {
                        SectionLabel(text: inputId)
                        Card(padding: 0) {
                            VStack(spacing: 0) {
                                TextField("Name", text: $nameDraft)
                                    .font(Theme.control)
                                    .foregroundStyle(Theme.textHi)
                                    .onAppear {
                                        guard !nameLoaded else { return }
                                        nameDraft = input.label
                                        nameLoaded = true
                                    }
                                    .onSubmit { commitRename(input) }
                                    .submitLabel(.done)
                                    .padding(.horizontal, Theme.cardPadding)
                                    .frame(minHeight: Theme.hitTargetMin)
                                Rectangle().fill(Theme.surfaceInset).frame(height: 1)
                                // App-local only: never writes
                                // /inputs/<id>/visible (also drives the web UI).
                                HStack {
                                    Text("Show on Remote")
                                        .font(Theme.control)
                                        .foregroundStyle(Theme.textHi)
                                    Spacer()
                                    AmberToggle(isOn: model.isInputVisible(inputId), label: "Show on Remote") {
                                        model.setInputVisibleLocally(inputId, $0)
                                    }
                                }
                                .padding(.horizontal, Theme.cardPadding)
                                .frame(minHeight: Theme.hitTargetMin)
                            }
                        }
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        SectionLabel(text: "Default upmixer")
                        upmixChips(input)
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        SectionLabel(text: "AV delay")
                        Card {
                            HStack {
                                Text("Delay")
                                    .font(Theme.control)
                                    .foregroundStyle(Theme.textHi)
                                Spacer()
                                Text("\(input.delayMs) ms")
                                    .font(Theme.numeric(.subheadline))
                                    .foregroundStyle(Theme.readout)
                                    .contentTransition(.numericText())
                                Stepper("AV delay", onIncrement: {
                                    model.controller.setInputDelay(id: inputId, ms: input.delayMs + 5)
                                }, onDecrement: {
                                    model.controller.setInputDelay(id: inputId, ms: input.delayMs - 5)
                                })
                                .labelsHidden()
                            }
                        }
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        SectionLabel(text: "Dirac slot")
                        diracSlotMenu(input, mso: mso)
                    }
                }
                .padding(.horizontal, Theme.pageGutter)
                .padding(.vertical, 12)
                .frame(maxWidth: 700)
                .frame(maxWidth: .infinity)
            }
            .background(Theme.bg.ignoresSafeArea())
            .navigationTitle(input.label)
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(Theme.bg, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .onDisappear { commitRename(input) }
        }
    }

    private func commitRename(_ input: InputView) {
        let trimmed = nameDraft.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty, trimmed != input.label else { return }
        model.controller.renameInput(id: inputId, label: trimmed)
    }

    /// Default-upmixer chips including "Last used" (= nil).
    private func upmixChips(_ input: InputView) -> some View {
        let options: [(String?, String)] = [(nil, "Last used")]
            + Self.upmixKeys.map { ($0, upmixLabel($0)) }
        return FlowChips(
            options: options.map { ChipOption(value: $0.0, label: $0.1) },
            selection: input.defaultUpmix
        ) { model.controller.setInputDefaultUpmix(id: inputId, upmix: $0) }
    }

    /// Dirac slot binding including "Last used" (= nil).
    private func diracSlotMenu(_ input: InputView, mso: MsoView) -> some View {
        let bound = input.diracSlot.map(Int.init(truncating:))
        let boundName = bound.flatMap { index in
            mso.dirac.slots.first { $0.index == Int32(index) }?.name
        }
        return Card {
            Menu {
                Button("Last used") { model.controller.setInputDiracSlot(id: inputId, slot: nil) }
                ForEach(mso.dirac.selectableSlots, id: \.index) { slot in
                    Button(slot.name) {
                        model.controller.setInputDiracSlot(id: inputId, slot: KotlinInt(int: slot.index))
                    }
                }
            } label: {
                HStack {
                    Text("Slot")
                        .font(Theme.control)
                        .foregroundStyle(Theme.textHi)
                    Spacer()
                    Text(boundName ?? "Last used")
                        .font(Theme.label.weight(.medium))
                        .foregroundStyle(Theme.accentText)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption2)
                        .foregroundStyle(Theme.textLow)
                }
            }
        }
    }
}

// MARK: - Chip row

struct ChipOption: Identifiable {
    let value: String?
    let label: String

    var id: String { value ?? "·last-used" }
}

struct FlowChips: View {
    let options: [ChipOption]
    let selection: String?
    let onSelect: (String?) -> Void

    private let columns = [GridItem(.adaptive(minimum: 104), spacing: 8)]

    var body: some View {
        LazyVGrid(columns: columns, alignment: .leading, spacing: 8) {
            ForEach(options) { option in
                let selected = option.value == selection
                Button {
                    UISelectionFeedbackGenerator().selectionChanged()
                    onSelect(option.value)
                } label: {
                    Text(option.label)
                        .font(selected ? Theme.controlLabel.weight(.semibold) : Theme.controlLabel)
                        .foregroundStyle(selected ? Theme.onAccent : Theme.textControl)
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .frame(maxWidth: .infinity)
                        .background(
                            selected ? AnyShapeStyle(Theme.accentFill) : AnyShapeStyle(Theme.surface3),
                            in: Capsule()
                        )
                }
                .buttonStyle(.pressable)
                .accessibilityAddTraits(selected ? [.isSelected] : [])
            }
        }
        .padding(.vertical, 4)
    }
}
