import SwiftUI
import Shared

/// First-run: the search starts from an explicit button press — never
/// automatically — so the iOS Local Network permission prompt arrives in
/// context, after the user has been told why it's needed. Once running, the
/// browse stays open (streaming results, "Scan again" available) so the
/// prompt can't race a timeout.
struct ConnectView: View {
    @Environment(AppModel.self) private var model

    @State private var discovery = DiscoveryModel()
    @State private var searchStarted = false
    @State private var manualAddress = ""
    @FocusState private var addressFocused: Bool

    var body: some View {
        ScrollView {
            VStack(spacing: 24) {
                Spacer(minLength: 60)
                let found = discovery.devices.count
                VStack(spacing: 8) {
                    Image(systemName: found > 0 ? "checkmark.circle.fill" : "av.remote")
                        .font(.system(size: 44, weight: .regular))
                        .foregroundStyle(Theme.accent)
                        .contentTransition(.symbolEffect(.replace))
                    Text(
                        found == 1 ? "Found your HTP-1"
                            : found > 1 ? "Found \(found) HTP-1s"
                            : searchStarted ? "Looking for your HTP-1"
                            : "Connect your HTP-1"
                    )
                    .font(Theme.title)
                    .foregroundStyle(Theme.textHi)
                    if found > 0 {
                        Text("Tap it to connect")
                            .font(Theme.controlLabel)
                            .foregroundStyle(Theme.textMid)
                    } else if searchStarted && !discovery.permissionDenied {
                        HStack(spacing: 8) {
                            ProgressView().tint(Theme.textMid)
                            Text("Searching this network…")
                                .font(Theme.controlLabel)
                                .foregroundStyle(Theme.textMid)
                        }
                    }
                }
                .animation(.easeOut(duration: 0.16), value: found)

                if !searchStarted {
                    VStack(spacing: 14) {
                        Text("The app finds and controls your HTP-1 over your home network, so iOS will ask to allow **Local Network** access — the app can't see the processor without it.")
                            .font(Theme.controlLabel)
                            .foregroundStyle(Theme.textMid)
                            .multilineTextAlignment(.center)
                        Button {
                            searchStarted = true
                            discovery.start()
                        } label: {
                            Text("Search for my HTP-1")
                                .font(Theme.rowTitle)
                                .foregroundStyle(Theme.onAccent)
                                .frame(maxWidth: .infinity, minHeight: 50)
                                .background(Theme.accentFill, in: RoundedRectangle(cornerRadius: Theme.radiusTile))
                        }
                        .buttonStyle(.pressable)
                    }
                }

                if discovery.permissionDenied {
                    permissionDeniedCard
                }

                ForEach(discovery.devices) { device in
                    FoundDeviceCard(device: device) {
                        model.setHost(device.host)
                    }
                }

                if searchStarted {
                    Button {
                        discovery.restart()
                    } label: {
                        Label("Scan again", systemImage: "arrow.clockwise")
                            .font(Theme.label.weight(.medium))
                            .foregroundStyle(Theme.accentText)
                            .frame(minHeight: Theme.hitTargetMin)
                    }
                    .buttonStyle(.pressable)
                }

                VStack(alignment: .leading, spacing: 8) {
                    SectionLabel(text: "Enter address manually")
                    HStack(spacing: 8) {
                        TextField("192.168.1.40", text: $manualAddress)
                            .font(Theme.numeric(.callout, weight: .regular))
                            .foregroundStyle(Theme.textHi)
                            .keyboardType(.URL)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                            .focused($addressFocused)
                            .padding(12)
                            .background(Theme.surfaceInset, in: RoundedRectangle(cornerRadius: Theme.radiusTile))
                            .onSubmit(connectManually)
                        Button("Connect", action: connectManually)
                            .font(Theme.label.weight(.semibold))
                            .foregroundStyle(Theme.onAccent)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 12)
                            .background(Theme.accentFill, in: RoundedRectangle(cornerRadius: Theme.radiusTile))
                            .buttonStyle(.pressable)
                            .disabled(manualAddress.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }

                Text("Auto-find requires HTP-1 firmware 2.1.2 or newer. Updating your HTP-1 to that version or later is highly recommended for use with this app — older firmware can still connect by address above.")
                    .font(Theme.controlLabel)
                    .foregroundStyle(Theme.textLow)
                    .multilineTextAlignment(.center)
                    .padding(.top, 4)
            }
            .padding(.horizontal, Theme.pageGutter)
            .padding(.bottom, 32)
        }
        .scrollBounceBehavior(.basedOnSize)
        .onAppear {
            // Test hook: lets automation (simctl launch env) skip the explicit
            // start button. Real first-run behavior is unaffected.
            if ProcessInfo.processInfo.environment["HTP1_AUTOSTART_SCAN"] == "1", !searchStarted {
                searchStarted = true
                discovery.start()
            }
        }
        .onDisappear { discovery.stop() }
    }

    private var permissionDeniedCard: some View {
        LocalNetworkDeniedCard(
            message: "iOS is blocking the search for your HTP-1. Allow Local Network access for this app in Settings, then scan again."
        )
    }

    private func connectManually() {
        model.setHost(manualAddress)
    }
}

/// A discovered processor: prominent, obviously tappable, amber-accented.
private struct FoundDeviceCard: View {
    let device: DiscoveryModel.Device
    let action: () -> Void

    /// "HTP-1 · 192.168.1.40", skipping the model when it just repeats the
    /// display name (a unit still named "HTP-1").
    private var caption: String {
        let model = device.model?.nonBlank
        return [model == device.displayName ? nil : model, device.host]
            .compactMap { $0 }
            .joined(separator: " · ")
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                ZStack {
                    Circle()
                        .fill(Theme.selectedFill)
                        .frame(width: 52, height: 52)
                    Image(systemName: "hifispeaker.fill")
                        .font(.title2)
                        .foregroundStyle(Theme.accent)
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(device.displayName)
                        .font(Theme.rowTitle)
                        .foregroundStyle(Theme.textHi)
                    Text(caption)
                        .font(Theme.numeric(.footnote, weight: .regular))
                        .foregroundStyle(Theme.textMid)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }
                Spacer(minLength: 10)
                Text("Connect")
                    .font(Theme.controlLabel.weight(.semibold))
                    .foregroundStyle(Theme.onAccent)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(Theme.accentFill, in: Capsule())
            }
            .padding(Theme.cardPadding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .liquidGlass(tint: Theme.surface2.opacity(0.7), in: RoundedRectangle(cornerRadius: Theme.radiusCardLg))
            .overlay(
                RoundedRectangle(cornerRadius: Theme.radiusCardLg)
                    .stroke(Theme.accent.opacity(0.45), lineWidth: 1)
            )
        }
        .buttonStyle(.pressable)
        .accessibilityLabel("Connect to \(device.displayName) at \(device.host)")
    }
}

/// Warning card shown when a probe has confirmed iOS denied Local Network
/// access — the only recovery is the Settings toggle (iOS never re-prompts).
struct LocalNetworkDeniedCard: View {
    let message: String

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Local network access is off", systemImage: "exclamationmark.triangle.fill")
                .font(Theme.label.weight(.semibold))
                .foregroundStyle(Theme.warnText)
            Text(message)
                .font(Theme.controlLabel)
                .foregroundStyle(Theme.textMid)
            if let url = URL(string: UIApplication.openSettingsURLString) {
                AccentLink(title: "Open Settings", url: url)
            }
        }
        .padding(Theme.cardPadding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.warnSurface, in: RoundedRectangle(cornerRadius: Theme.radiusCard))
        .overlay(RoundedRectangle(cornerRadius: Theme.radiusCard).stroke(Theme.warnBorder))
    }
}

/// Dialing a known host before takeover — quiet spinner over the brand mark.
struct ConnectingView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        VStack(spacing: 14) {
            ProgressView().tint(Theme.accent).scaleEffect(1.4)
            Text("Connecting to \(model.lastKnownName ?? "your HTP-1")…")
                .font(Theme.controlLabel)
                .foregroundStyle(Theme.textMid)
        }
    }
}

/// Unreachable ≥ 5 s: full takeover — Retry now · Change address ·
/// last-known card at 60%.
struct TakeoverView: View {
    @Environment(AppModel.self) private var model
    @State private var changingAddress = false
    @State private var newAddress = ""
    /// A failed WebSocket can't distinguish "permission denied" from "unit
    /// off/unreachable" — this probe browse can, and upgrades the hint.
    @State private var permissionProbe = DiscoveryModel()

    private var offline: Bool { !model.networkAvailable }

    var body: some View {
        VStack(spacing: 20) {
            Spacer()
            GhostMark(size: 110)
            Image(systemName: offline ? "wifi.slash" : "wifi.exclamationmark")
                .font(.title)
                .foregroundStyle(Theme.warnText)
            Text(offline ? "No network connection" : "Can't reach the processor")
                .font(Theme.title)
                .foregroundStyle(Theme.textHi)
            if offline {
                Text("Your \(UIDevice.current.userInterfaceIdiom == .pad ? "iPad" : "iPhone") isn't connected to a network. Join your home Wi-Fi to control the processor.")
                    .font(Theme.controlLabel)
                    .foregroundStyle(Theme.textMid)
                    .multilineTextAlignment(.center)
            }

            VStack(alignment: .leading, spacing: 2) {
                Text(model.lastKnownName ?? "HTP-1")
                    .font(Theme.rowTitle)
                    .foregroundStyle(Theme.textHi)
                Text(model.host ?? "")
                    .font(Theme.numeric(.footnote, weight: .regular))
                    .foregroundStyle(Theme.textMid)
            }
            .padding(Theme.cardPadding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .liquidGlass(tint: Theme.surface1.opacity(0.6), in: RoundedRectangle(cornerRadius: Theme.radiusCard))
            .opacity(0.6)

            Button {
                model.retryNow()
            } label: {
                Text("Retry now")
                    .font(Theme.rowTitle)
                    .foregroundStyle(Theme.onAccent)
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .background(Theme.accentFill, in: RoundedRectangle(cornerRadius: Theme.radiusTile))
            }
            .buttonStyle(.pressable)

            Button("Change address") { changingAddress = true }
                .font(Theme.control)
                .foregroundStyle(Theme.accentText)

            if permissionProbe.permissionDenied {
                LocalNetworkDeniedCard(
                    message: "This is why the processor can't be reached: iOS is blocking the app's Local Network access. Allow it in Settings, then retry."
                )
            } else {
                VStack(spacing: 6) {
                    Text("Connecting requires Local Network access. If it was denied, allow it in Settings.")
                        .font(Theme.controlLabel)
                        .foregroundStyle(Theme.textLow)
                        .multilineTextAlignment(.center)
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        AccentLink(title: "Open Settings", url: url)
                    }
                }
            }
            Spacer()
            Spacer()
        }
        .padding(.horizontal, Theme.pageGutter)
        .onAppear { permissionProbe.start() }
        .onDisappear { permissionProbe.stop() }
        .alert("Processor address", isPresented: $changingAddress) {
            TextField("192.168.1.40", text: $newAddress)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
            Button("Connect") { model.setHost(newAddress) }
            Button("Cancel", role: .cancel) {}
        }
    }
}
