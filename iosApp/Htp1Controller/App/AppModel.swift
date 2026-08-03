import SwiftUI
import Shared

/// What the top level of the UI should show for the current connection state.
enum AppPresentation {
    /// No host configured yet — first-run search / manual entry.
    case firstRun
    /// Dialing a configured host, before the ≥5 s takeover threshold.
    case connecting
    /// Reachable, unit in standby — Wake is the only primary action.
    case processorOff
    /// Full UI. `bannerVisible` = unreachable < 5 s (controls ghost-live).
    case live(bannerVisible: Bool)
    /// Unreachable ≥ 5 s — Retry now / Change address / last-known card.
    case takeover
}

struct Toast: Equatable, Identifiable {
    let id = UUID()
    let message: String
}

@MainActor
@Observable
final class AppModel {
    let stack = createIosHtp1Stack()
    /// App-level network watch (the engine has its own for retry pacing —
    /// this one drives HONEST UI: no pretending controls work with no Wi-Fi).
    private let networkMonitor = IosNetworkMonitor()
    private(set) var networkAvailable = true

    private(set) var mso: MsoView?
    private(set) var phase: ConnectionPhase = ConnectionPhaseIdle()

    /// Persisted processor host.
    private(set) var host: String? = UserDefaults.standard.string(forKey: Keys.host)
    /// Last known unit name, shown on the takeover card while unreachable.
    private(set) var lastKnownName: String? = UserDefaults.standard.string(forKey: Keys.unitName)

    var toast: Toast?
    /// BEQ picker presentation — lives here so layout-branch changes (iPad
    /// orientation/keyboard reflows) can never destroy the sheet's state.
    var beqPickerShown = false
    /// When set, the picker opens straight onto this entry's detail page
    /// (tapping the active BEQ chip), search seeded with its title.
    var beqPickerInitialDigest: String?
    /// Input id currently in the ~3 s "switching" transient.
    private(set) var switchingInputId: String?

    /// App-local input visibility: hiding an input in this app must
    /// NOT write `/inputs/<id>/visible` — that flag also drives the web UI.
    /// Seeded from the web UI's current list on first connect to a unit,
    /// persisted per unit, independent thereafter.
    private(set) var localVisibleInputs: Set<String> = []
    private var visibilityKey: String?

    /// True once this connection attempt has been Open (distinguishes
    /// "connecting to a known host" from "lost an open session").
    private var hasBeenOpen = false
    private var takeoverReached = false
    private var takeoverTimer: Task<Void, Never>?
    private var switchingTimer: Task<Void, Never>?
    private var started = false

    private enum Keys {
        static let host = "htp1.host"
        static let unitName = "htp1.unitName"
        static let beqBandsWarningShown = "htp1.beqBandsWarningShown"
        static let visibleInputsPrefix = "htp1.visibleInputs."
    }

    // MARK: Lifecycle

    func start() {
        guard !started else { return }
        started = true
        observe()
        if let host { stack.connect(host: host) }
    }

    /// Foreground re-entry: restart the dial loop unless already open — the
    /// engine may be sitting in up to 5 s of retry backoff, and waiting it out
    /// leaves stale UI (e.g. the unit went to standby while we were away)
    /// on screen noticeably longer.
    func onForeground() {
        guard started, let host else { return }
        if !(phase is ConnectionPhaseOpen) { stack.connect(host: host) }
    }

    func setHost(_ newHost: String) {
        let trimmed = newHost.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        host = trimmed
        UserDefaults.standard.set(trimmed, forKey: Keys.host)
        mso = nil
        hasBeenOpen = false
        takeoverReached = false
        takeoverTimer?.cancel()
        stack.connect(host: trimmed)
    }

    // MARK: Presentation

    var presentation: AppPresentation {
        // Test hook: force the standby screen for UI automation/screenshots.
        if ProcessInfo.processInfo.environment["HTP1_FORCE_STANDBY"] == "1", mso != nil {
            return .processorOff
        }
        guard host != nil else { return .firstRun }
        // No network on the phone itself → the device is unreachable by
        // definition; say so immediately instead of ghost-live controls.
        if !networkAvailable { return .takeover }
        if takeoverReached { return .takeover }
        // Before the first-ever state there is nothing to show but the dial.
        guard let mso else { return .connecting }
        // Last-known state drives the screen even while reconnecting, so a
        // unit left in standby shows Wake immediately on return instead of
        // flashing the live UI until fresh state confirms it.
        if !mso.powerIsOn { return .processorOff }
        let open = phase is ConnectionPhaseOpen
        return .live(bannerVisible: !open && hasBeenOpen)
    }

    var controller: Htp1Controller { stack.controller }

    var firmwareUnsupported: Bool {
        mso?.firmware.supported?.boolValue == false
    }

    // MARK: Intents needing app-level state

    func selectInput(_ id: String) {
        guard let mso else { return }
        if mso.currentInput == id {
            controller.selectInput(id: id)
            if id.hasPrefix("h") { show(toast: "HDMI re-handshake sent") }
            return
        }
        controller.selectInput(id: id)
        switchingInputId = id
        switchingTimer?.cancel()
        switchingTimer = Task { [weak self] in
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled else { return }
            self?.switchingInputId = nil
        }
    }

    func show(toast message: String) {
        toast = Toast(message: message)
    }

    // MARK: App-local input visibility

    func isInputVisible(_ id: String) -> Bool {
        localVisibleInputs.contains(id)
    }

    func setInputVisibleLocally(_ id: String, _ visible: Bool) {
        if visible { localVisibleInputs.insert(id) } else { localVisibleInputs.remove(id) }
        if let visibilityKey {
            UserDefaults.standard.set(
                Array(localVisibleInputs).sorted(),
                forKey: Keys.visibleInputsPrefix + visibilityKey
            )
        }
    }

    /// Keyed by serial number (falls back to host) so each unit keeps its own
    /// list. First contact with a unit adopts the web UI's visible inputs.
    private func seedInputVisibilityIfNeeded(_ view: MsoView) {
        let key = view.firmware.serialNumber ?? host ?? "default"
        guard key != visibilityKey else { return }
        visibilityKey = key
        if let stored = UserDefaults.standard.stringArray(forKey: Keys.visibleInputsPrefix + key) {
            localVisibleInputs = Set(stored)
        } else {
            let visible = view.inputs.filter(\.visible).map(\.id)
            localVisibleInputs = Set(visible)
            UserDefaults.standard.set(visible.sorted(), forKey: Keys.visibleInputsPrefix + key)
        }
    }

    var beqBandsWarningShown: Bool {
        get { UserDefaults.standard.bool(forKey: Keys.beqBandsWarningShown) }
        set { UserDefaults.standard.set(newValue, forKey: Keys.beqBandsWarningShown) }
    }

    // MARK: Observation

    private func observe() {
        Task { [weak self] in
            guard let stack = self?.stack else { return }
            for await view in stack.client.view {
                guard let self else { return }
                self.mso = view
                if let view {
                    self.seedInputVisibilityIfNeeded(view)
                    if view.unitName != self.lastKnownName {
                        self.lastKnownName = view.unitName
                        UserDefaults.standard.set(view.unitName, forKey: Keys.unitName)
                    }
                    // End the switching transient as soon as the device
                    // confirms the target input.
                    if let switching = self.switchingInputId, view.currentInput == switching {
                        self.switchingTimer?.cancel()
                        self.switchingInputId = nil
                    }
                }
            }
        }
        Task { [weak self] in
            guard let stack = self?.stack else { return }
            for await phase in stack.client.connection {
                guard let self else { return }
                self.phase = phase
                if phase is ConnectionPhaseOpen {
                    self.hasBeenOpen = true
                    self.takeoverReached = false
                    self.takeoverTimer?.cancel()
                    self.takeoverTimer = nil
                } else if !(phase is ConnectionPhaseIdle), self.mso != nil, !self.takeoverReached,
                          self.takeoverTimer == nil {
                    self.startTakeoverCountdown()
                }
            }
        }
        Task { [weak self] in
            guard let monitor = self?.networkMonitor else { return }
            for await available in monitor.available {
                guard let self else { return }
                let wasAvailable = self.networkAvailable
                self.networkAvailable = available.boolValue
                // Network came back: dial immediately (don't wait out backoff)
                // and restart the takeover clock from the banner state.
                if !wasAvailable, available.boolValue, let host = self.host {
                    self.takeoverReached = false
                    self.takeoverTimer?.cancel()
                    self.takeoverTimer = nil
                    self.stack.connect(host: host)
                }
            }
        }
        Task { [weak self] in
            guard let stack = self?.stack else { return }
            for await event in stack.client.events {
                guard let self else { return }
                // Protocol/device errors are log + toast only.
                switch onEnum(of: event) {
                case .deviceError(let e):
                    print("HTP-1 device error: \(e.payload ?? "")")
                    self.show(toast: "Processor reported an error")
                case .protocolError(let e):
                    print("HTP-1 protocol error [\(e.verb)]: \(e.reason)")
                case .patchFailures(let e):
                    print("HTP-1 patch failures: \(e.failures)")
                case .unknownVerb:
                    break
                }
            }
        }
    }

    private func startTakeoverCountdown() {
        takeoverTimer?.cancel()
        takeoverTimer = Task { [weak self] in
            try? await Task.sleep(for: .seconds(5))
            guard !Task.isCancelled, let self else { return }
            if !(self.phase is ConnectionPhaseOpen) { self.takeoverReached = true }
            // Completed timers must not block future countdowns.
            self.takeoverTimer = nil
        }
    }

    /// "Retry now" on the takeover screen — restart the dial loop immediately.
    func retryNow() {
        guard let host else { return }
        takeoverReached = false
        takeoverTimer?.cancel()
        stack.connect(host: host)
        startTakeoverCountdown()
    }
}
