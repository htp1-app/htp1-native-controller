import SwiftUI
import Shared

enum Tab: String, CaseIterable {
    case remote = "Remote"
    case sound = "Sound"
}

struct RootView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass
    // Test hook: HTP1_TAB=sound (simctl launch env) opens on the Sound tab.
    @State private var tab: Tab =
        ProcessInfo.processInfo.environment["HTP1_TAB"] == "sound" ? .sound : .remote

    var body: some View {
        NavigationStack {
            Group {
                switch model.presentation {
                case .firstRun:
                    ConnectView()
                case .connecting:
                    ConnectingView()
                case .takeover:
                    TakeoverView()
                case .processorOff:
                    shell(processorOff: true, bannerVisible: false)
                case .live(let bannerVisible):
                    shell(processorOff: false, bannerVisible: bannerVisible)
                }
            }
            // Fill first, then paint: without this the Group sizes to its
            // content (the small connecting stack), leaving Theme.bg as a
            // lighter patch on the window's black instead of the whole screen.
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Theme.bg.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
        }
        .tint(Theme.accent)
        .toastOverlay()
    }

    /// Regular width (iPad): everything is visible at once — two columns in
    /// landscape, one tall stacked column in portrait. No tab pill either way.
    private var isRegular: Bool { sizeClass == .regular }

    /// The main shell. In standby the content ghosts to 32% with Wake as the
    /// only primary action; while briefly unreachable a banner rides on top
    /// and controls stay visible ("ghost-live").
    private func shell(processorOff: Bool, bannerVisible: Bool) -> some View {
        VStack(spacing: 0) {
            HeaderBar(processorOff: processorOff)
            if model.firmwareUnsupported {
                FirmwareWarningBanner(swVer: model.mso?.firmware.swVer ?? "unknown")
            }
            if bannerVisible {
                UnreachableBanner()
            }
            GeometryReader { geo in
                ZStack {
                ScrollView {
                    if isRegular && geo.size.width > geo.size.height {
                        // Landscape: side by side.
                        HStack(alignment: .top, spacing: Theme.pageGutter) {
                            RemoteView().frame(maxWidth: .infinity, alignment: .top)
                            SoundView().frame(maxWidth: .infinity, alignment: .top)
                        }
                        .padding(.horizontal, Theme.pageGutter)
                        .padding(.bottom, 12)
                        .frame(maxWidth: 1100)
                        .frame(maxWidth: .infinity)
                    } else if isRegular {
                        // Portrait: one tall column, everything stacked.
                        VStack(alignment: .leading, spacing: 26) {
                            RemoteView()
                            SoundView(condensed: true)
                        }
                        .padding(.horizontal, Theme.pageGutter)
                        .padding(.bottom, 12)
                        .frame(maxWidth: 700)
                        .frame(maxWidth: .infinity)
                    } else {
                        Group {
                            switch tab {
                            case .remote: RemoteView()
                            case .sound: SoundView()
                            }
                        }
                        .id(tab)
                        .transition(.opacity.combined(with: .move(edge: tab == .sound ? .trailing : .leading)))
                        .padding(.horizontal, Theme.pageGutter)
                        .padding(.bottom, 12)
                    }
                }
                // Ghost-live while briefly unreachable: stale state
                // stays visible and tappable but reads as stale, so a standby
                // reveal after reconnect doesn't feel like a sudden takeover.
                .opacity(processorOff ? 0.32 : bannerVisible ? 0.55 : 1)
                .allowsHitTesting(!processorOff)

                if processorOff {
                    ProcessorOffOverlay()
                        .transition(.opacity)
                }
                }
            }
            .frame(maxHeight: .infinity)
            .animation(.easeOut(duration: 0.16), value: processorOff)
            .animation(.easeOut(duration: 0.16), value: bannerVisible)
            .safeAreaInset(edge: .bottom, spacing: 0) {
                bottomDock(processorOff: processorOff, bannerVisible: bannerVisible)
            }
            // Keyboard must not change the measured aspect: without this, the
            // keyboard flips portrait iPads into the landscape branch, which
            // swaps view identities mid-interaction.
            .ignoresSafeArea(.keyboard)
        }
        .sheet(isPresented: Bindable(model).beqPickerShown) {
            BeqPickerView()
        }
    }

    /// Floating glass bottom elements, inset from every edge (no collision
    /// with device corners): the volume card, and a separate floating tab
    /// pill — the iOS-26 tab-bar idiom rather than a fake nav strip.
    private func bottomDock(processorOff: Bool, bannerVisible: Bool) -> some View {
        VStack(spacing: 10) {
            VolumeCluster(reachable: !processorOff && !bannerVisible)
                .frame(maxWidth: isRegular ? 640 : .infinity)
                .liquidGlass(
                    tint: Theme.surface1.opacity(0.55),
                    in: RoundedRectangle(cornerRadius: 26)
                )
            if !isRegular {
                TabPill(tab: $tab)
            }
        }
        .padding(.horizontal, Theme.pageGutter)
        .padding(.bottom, 6)
        .opacity(processorOff ? 0.32 : 1)
        .allowsHitTesting(!processorOff)
    }
}

/// Floating segmented tab pill: 52 pt targets, icon + label, and a sliding
/// filled highlight behind the active tab (not just a text-color change).
private struct TabPill: View {
    @Binding var tab: Tab
    @Namespace private var highlight
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private func icon(for tab: Tab) -> String {
        tab == .remote ? "av.remote.fill" : "slider.horizontal.3"
    }

    var body: some View {
        HStack(spacing: 4) {
            ForEach(Tab.allCases, id: \.self) { item in
                let selected = item == tab
                Button {
                    if reduceMotion {
                        tab = item
                    } else {
                        withAnimation(.snappy(duration: 0.28)) { tab = item }
                    }
                } label: {
                    HStack(spacing: 7) {
                        Image(systemName: icon(for: item))
                            .font(Theme.label.weight(.medium))
                        Text(item.rawValue)
                            .font(selected ? Theme.control.weight(.semibold) : Theme.control)
                    }
                    .foregroundStyle(selected ? Theme.accentText : Theme.textMid)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .background {
                        if selected {
                            Capsule()
                                .fill(Theme.selectedFill)
                                .overlay(Capsule().strokeBorder(Theme.accent.opacity(0.35), lineWidth: 1))
                                .matchedGeometryEffect(id: "tab-highlight", in: highlight)
                        }
                    }
                    .contentShape(Capsule())
                }
                .buttonStyle(.pressable)
                .accessibilityAddTraits(selected ? [.isSelected] : [])
            }
        }
        .padding(5)
        .liquidGlass(tint: Theme.surface1.opacity(0.55), in: Capsule())
        .frame(maxWidth: 340)
    }
}

// MARK: - Header

private struct HeaderBar: View {
    @Environment(AppModel.self) private var model
    let processorOff: Bool

    @State private var powerSheetShown = false

    var body: some View {
        HStack {
            Button {
                if processorOff {
                    model.controller.powerOn()
                } else {
                    powerSheetShown = true
                }
            } label: {
                Image(systemName: "power")
                    .font(.body.weight(.medium))
                    .foregroundStyle(Theme.textControl)
                    .frame(width: Theme.hitTargetMin, height: Theme.hitTargetMin)
                    .liquidGlass(tint: Theme.surface1.opacity(0.7), interactive: true, in: Circle())
            }
            .buttonStyle(.pressable)
            .accessibilityLabel(processorOff ? "Wake processor" : "Power options")
            .sheet(isPresented: $powerSheetShown) {
                PowerSheet()
                    .presentationDetents([.height(400)])
                    .presentationBackground(Theme.surfaceQuiet)
                    .presentationDragIndicator(.visible)
            }

            Spacer()
            Text(model.mso?.unitName ?? model.lastKnownName ?? "HTP-1")
                .font(Theme.title)
                .foregroundStyle(Theme.textHi)
            Spacer()

            NavigationLink {
                DeviceSettingsView()
            } label: {
                Image(systemName: "gearshape.fill")
                    .font(.body)
                    .foregroundStyle(Theme.textControl)
                    .frame(width: Theme.hitTargetMin, height: Theme.hitTargetMin)
                    .liquidGlass(tint: Theme.surface1.opacity(0.7), interactive: true, in: Circle())
                    .overlay(alignment: .topTrailing) {
                        if model.mso?.firmware.updateAvailable == true {
                            Circle()
                                .fill(Theme.accent)
                                .frame(width: 11, height: 11)
                                .overlay(Circle().stroke(Theme.bg, lineWidth: 2))
                                .offset(x: -2, y: 2)
                        }
                    }
            }
            .accessibilityLabel(
                model.mso?.firmware.updateAvailable == true
                    ? "Device settings — firmware update available"
                    : "Device settings"
            )
        }
        .padding(.horizontal, Theme.pageGutter)
        .padding(.vertical, 10)
    }
}

// MARK: - Power sheet

/// Designed power surface replacing the bare system menu: each action with
/// its consequence spelled out, armed by a first tap and executed by a
/// second ("tap again to confirm") — no nested dialogs.
private struct PowerSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss

    private enum Action: String, CaseIterable {
        case sleep, reboot, shutDown
    }

    @State private var armed: Action?
    @State private var disarmTask: Task<Void, Never>?
    @State private var confirmShutdown = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 3) {
                SectionLabel(text: "Power")
                Text(model.mso?.unitName ?? "HTP-1")
                    .font(Theme.title)
                    .foregroundStyle(Theme.textHi)
            }
            .padding(.top, 22)

            powerRow(
                .sleep, icon: "moon.fill", tint: Theme.accentText,
                title: "Sleep",
                subtitle: "Standby — wake from this app or the front panel"
            ) { model.controller.sleep() }

            powerRow(
                .reboot, icon: "arrow.trianglehead.clockwise", tint: Theme.warnText,
                title: "Reboot",
                subtitle: "Restarts the processor; audio stops for about a minute"
            ) { model.controller.reboot() }

            powerRow(
                .shutDown, icon: "power", tint: Theme.errorText,
                title: "Shut Down",
                subtitle: "Full power-off. The app can't turn it back on.",
                immediate: true
            ) { confirmShutdown = true }

            Spacer(minLength: 0)
        }
        .padding(.horizontal, Theme.pageGutter)
        .presentationCornerRadius(Theme.radiusCardLg + 8)
        .alert("Shut down the processor?", isPresented: $confirmShutdown) {
            Button("Shut Down", role: .destructive) {
                UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
                model.controller.powerOff()
                dismiss()
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("After a full shutdown the app cannot power the processor back on. You'll need to press the power button on the processor itself.")
        }
    }

    private func powerRow(
        _ action: Action, icon: String, tint: Color,
        title: String, subtitle: String,
        /// Skip the two-step arm (the row leads to its own confirmation).
        immediate: Bool = false, perform: @escaping () -> Void
    ) -> some View {
        let isArmed = armed == action
        return Button {
            if immediate {
                UISelectionFeedbackGenerator().selectionChanged()
                perform()
            } else if isArmed {
                UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
                perform()
                dismiss()
            } else {
                UISelectionFeedbackGenerator().selectionChanged()
                armed = action
                disarmTask?.cancel()
                disarmTask = Task {
                    try? await Task.sleep(for: .seconds(3))
                    guard !Task.isCancelled else { return }
                    armed = nil
                }
            }
        } label: {
            HStack(spacing: 14) {
                ZStack {
                    Circle()
                        .fill(isArmed ? AnyShapeStyle(Theme.accentFill) : AnyShapeStyle(Theme.surface3))
                        .frame(width: 44, height: 44)
                    Image(systemName: icon)
                        .font(Theme.label.weight(.semibold))
                        .foregroundStyle(isArmed ? Theme.onAccent : tint)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(isArmed ? "Tap again to confirm" : title)
                        .font(Theme.rowTitle)
                        .foregroundStyle(isArmed ? Theme.accentText : Theme.textHi)
                        .contentTransition(.opacity)
                    Text(subtitle)
                        .font(Theme.controlLabel)
                        .foregroundStyle(Theme.textMid)
                        .lineLimit(2)
                }
                Spacer(minLength: 0)
            }
            .padding(Theme.cardPadding)
            .background(
                isArmed ? Theme.selectedFill : Theme.surface1,
                in: RoundedRectangle(cornerRadius: Theme.radiusCard)
            )
            .overlay(
                RoundedRectangle(cornerRadius: Theme.radiusCard)
                    .strokeBorder(
                        isArmed ? Theme.accent.opacity(0.5) : Theme.textHi.opacity(0.045),
                        lineWidth: 1
                    )
            )
        }
        .buttonStyle(.pressable)
        .animation(.easeOut(duration: 0.16), value: isArmed)
        .accessibilityLabel(isArmed ? "\(title): tap again to confirm" : title)
        .accessibilityHint(subtitle)
    }
}

// MARK: - Tab bar

private struct TabBar: View {
    @Binding var tab: Tab

    var body: some View {
        HStack {
            ForEach(Tab.allCases, id: \.self) { item in
                let selected = item == tab
                Button {
                    withAnimation(.easeOut(duration: 0.18)) { tab = item }
                } label: {
                    Text(item.rawValue)
                        .font(selected ? Theme.control.weight(.semibold) : Theme.control)
                        .foregroundStyle(selected ? Theme.accent : Theme.textMid)
                        .frame(maxWidth: .infinity, minHeight: Theme.hitTargetMin)
                }
                .buttonStyle(.pressable)
                .accessibilityAddTraits(selected ? [.isSelected] : [])
            }
        }
    }
}

// MARK: - State banners / overlays

private struct UnreachableBanner: View {
    var body: some View {
        Label("Reconnecting to the processor…", systemImage: "wifi.exclamationmark")
            .font(Theme.controlLabel)
            .foregroundStyle(Theme.warnText)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
            .background(Theme.warnSurface)
            .overlay(alignment: .bottom) {
                Rectangle().fill(Theme.warnBorder).frame(height: 1)
            }
    }
}

private struct FirmwareWarningBanner: View {
    let swVer: String

    var body: some View {
        Text("This app is built for firmware V2.0 (Dirac ART) or newer — your processor reports \(swVer). Some controls will not work. Update the processor.")
            .font(Theme.controlLabel)
            .foregroundStyle(Theme.warnText)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(10)
            .background(Theme.warnSurface)
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(Theme.warnBorder))
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .padding(.horizontal, Theme.pageGutter)
            .padding(.bottom, 4)
    }
}

/// Standby: a designed composition — focusing scrim, glass panel with a
/// breathing power ring, and the amber Wake button as the ONLY tap target
/// Reduce Motion stills the breathing.
private struct ProcessorOffOverlay: View {
    @Environment(AppModel.self) private var model
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var breathe = false

    var body: some View {
        ZStack {
            // Scrim pulls focus to the panel without hiding the ghosted UI.
            RadialGradient(
                colors: [Theme.bg.opacity(0.55), Theme.bg.opacity(0.92)],
                center: .center, startRadius: 60, endRadius: 420
            )
            .allowsHitTesting(false)
            .ignoresSafeArea()

            VStack(spacing: 22) {
                ZStack {
                    Circle()
                        .stroke(Theme.accent.opacity(breathe ? 0.45 : 0.15), lineWidth: 2)
                        .frame(width: 108, height: 108)
                        .scaleEffect(breathe ? 1.06 : 1)
                    Circle()
                        .fill(Theme.surface2)
                        .frame(width: 88, height: 88)
                        .overlay(Circle().strokeBorder(Theme.textHi.opacity(0.06), lineWidth: 1))
                    Image(systemName: "power")
                        .font(.system(size: 34, weight: .medium))
                        .foregroundStyle(Theme.accentText)
                }
                .accessibilityHidden(true)

                VStack(spacing: 5) {
                    Text(model.mso?.unitName ?? model.lastKnownName ?? "HTP-1")
                        .font(Theme.title)
                        .foregroundStyle(Theme.textHi)
                    Text("is in standby")
                        .font(Theme.label)
                        .foregroundStyle(Theme.textMid)
                }

                Button {
                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    model.controller.powerOn()
                } label: {
                    Label("Wake", systemImage: "power")
                        .font(Theme.rowTitle)
                        .foregroundStyle(Theme.onAccent)
                        .frame(width: 220, height: 54)
                        .background(Theme.accentFill, in: Capsule())
                        .shadow(color: Theme.accent.opacity(0.35), radius: 16, y: 4)
                }
                .buttonStyle(.pressable)

                Text("You can also wake it from the front panel")
                    .font(Theme.controlLabel)
                    .foregroundStyle(Theme.textLow)
            }
            .padding(.vertical, 34)
            .padding(.horizontal, 30)
            .liquidGlass(tint: Theme.surface1.opacity(0.6), in: RoundedRectangle(cornerRadius: 28))
            .padding(.horizontal, 40)
        }
        .onAppear {
            guard !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 2.2).repeatForever(autoreverses: true)) {
                breathe = true
            }
        }
    }
}
