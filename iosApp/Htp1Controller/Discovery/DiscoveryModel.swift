import Foundation
import Network
import dnssd

/// Continuous Bonjour discovery of the HTP-1's `_htp1._tcp` responder
/// (entitlement-free). The browser stays open while the connect
/// screen is visible and streams results in as they arrive — critically, that
/// means the first-run local-network permission prompt can't race a timeout:
/// once the user accepts, the still-open browse starts delivering. A denied
/// prompt surfaces as [permissionDenied] so the UI can route to Settings.
@MainActor
@Observable
final class DiscoveryModel {
    struct Device: Identifiable, Hashable {
        let host: String
        /// TXT `name` — the owner's unit name. The Bonjour instance name is a
        /// unique-but-ugly identifier (e.g. "HTP-1-4edc0f"); never show it.
        let unitName: String?
        /// TXT `model`, e.g. "HTP-1".
        let model: String?
        /// TXT `swVer`, when advertised — lets the UI pre-warn about old firmware.
        let swVer: String?

        var id: String { host }

        var displayName: String { unitName?.nonBlank ?? model?.nonBlank ?? "HTP-1" }
    }

    private(set) var devices: [Device] = []
    /// iOS refused local-network access — only Settings can re-enable it.
    private(set) var permissionDenied = false

    private var browser: NWBrowser?
    private var resolvingEndpoints = Set<String>()
    private var emptyBrowseRestarts = 0

    func start() {
        // Screenshot hook: render an idealized found card (generic RFC1918
        // address, friendly name) with no real network details.
        if ProcessInfo.processInfo.environment["HTP1_FAKE_DISCOVERY"] == "1" {
            devices = [Device(host: "192.168.1.40", unitName: "Living Room", model: "HTP-1", swVer: nil)]
            return
        }
        guard browser == nil else { return }
        launchBrowser()
    }

    /// "Scan again": tears the browser down and starts fresh.
    func restart() {
        browser?.cancel()
        browser = nil
        devices = []
        resolvingEndpoints = []
        permissionDenied = false
        emptyBrowseRestarts = 0
        launchBrowser()
    }

    func stop() {
        browser?.cancel()
        browser = nil
        resolvingEndpoints = []
    }

    private func launchBrowser() {
        let browser = NWBrowser(
            for: .bonjourWithTXTRecord(type: "_htp1._tcp", domain: nil),
            using: NWParameters()
        )
        self.browser = browser
        browser.stateUpdateHandler = { [weak self] state in
            Task { @MainActor [weak self] in
                guard let self, self.browser === browser else { return }
                switch state {
                case .ready:
                    self.permissionDenied = false
                case .waiting(let error):
                    self.notePolicyDenial(error)
                case .failed(let error):
                    self.notePolicyDenial(error)
                    // A dead browser can't recover — relaunch it quietly.
                    browser.cancel()
                    try? await Task.sleep(for: .seconds(1))
                    if self.browser === browser { self.launchBrowser() }
                default:
                    break
                }
            }
        }
        browser.browseResultsChangedHandler = { [weak self] results, _ in
            Task { @MainActor [weak self] in
                guard let self, self.browser === browser else { return }
                self.resolve(results: results)
            }
        }
        browser.start(queue: .main)
        // Cold mDNS stacks occasionally deliver nothing on the first browse
        // (observed on fresh installs); a teardown/relaunch recovers. Watchdog
        // a few times before trusting an empty result.
        Task { [weak self] in
            try? await Task.sleep(for: .seconds(4))
            guard let self, self.browser === browser,
                  self.devices.isEmpty, self.emptyBrowseRestarts < 3 else { return }
            self.emptyBrowseRestarts += 1
            browser.cancel()
            self.launchBrowser()
        }
    }

    private func notePolicyDenial(_ error: NWError) {
        if case .dns(let code) = error, Int(code) == kDNSServiceErr_PolicyDenied {
            permissionDenied = true
        }
    }

    private func resolve(results: Set<NWBrowser.Result>) {
        for result in results {
            guard case .service = result.endpoint else { continue }
            let key = "\(result.endpoint)"
            guard !resolvingEndpoints.contains(key) else { continue }
            resolvingEndpoints.insert(key)
            let unitName = txtValue("name", of: result)
            let model = txtValue("model", of: result)
            let swVer = txtValue("swVer", of: result)
            Task { [weak self] in
                // Resolution fails transiently (cold network stack) and
                // Bonjour may never fire another results change to retry on —
                // so this loop owns retrying until the browse is torn down.
                while true {
                    guard let self, self.browser != nil, self.resolvingEndpoints.contains(key) else { return }
                    if let host = await Self.resolveHost(of: result.endpoint) {
                        if !self.devices.contains(where: { $0.host == host }) {
                            self.devices.append(Device(host: host, unitName: unitName, model: model, swVer: swVer))
                        }
                        return
                    }
                    try? await Task.sleep(for: .seconds(1.5))
                }
            }
        }
    }

    private func txtValue(_ key: String, of result: NWBrowser.Result) -> String? {
        guard case let .bonjour(txt) = result.metadata else { return nil }
        return txt.dictionary[key]
    }

    /// Resolves a Bonjour endpoint to a dotted IPv4 host by opening a brief
    /// TCP connection (the responder listens on the advertised port anyway).
    private static func resolveHost(of endpoint: NWEndpoint) async -> String? {
        let connection = NWConnection(to: endpoint, using: .tcp)
        defer { connection.cancel() }
        return await withCheckedContinuation { continuation in
            let state = ResolveState(continuation: continuation)
            connection.stateUpdateHandler = { update in
                switch update {
                case .ready:
                    if case let .hostPort(host, _)? = connection.currentPath?.remoteEndpoint {
                        // "192.168.1.40%en0" → "192.168.1.40"
                        let text = "\(host)".split(separator: "%").first.map(String.init)
                        state.finish(with: text)
                    } else {
                        state.finish(with: nil)
                    }
                case .failed, .cancelled:
                    state.finish(with: nil)
                default:
                    break
                }
            }
            connection.start(queue: .global(qos: .userInitiated))
            Task {
                try? await Task.sleep(for: .seconds(4))
                state.finish(with: nil)
            }
        }
    }

    /// Single-resume guard around CheckedContinuation (handlers can fire
    /// multiple times and race the timeout).
    private final class ResolveState: @unchecked Sendable {
        private let lock = NSLock()
        private var continuation: CheckedContinuation<String?, Never>?

        init(continuation: CheckedContinuation<String?, Never>) {
            self.continuation = continuation
        }

        func finish(with host: String?) {
            lock.lock()
            let continuation = self.continuation
            self.continuation = nil
            lock.unlock()
            continuation?.resume(returning: host)
        }
    }
}

extension String {
    var nonBlank: String? {
        let trimmed = trimmingCharacters(in: .whitespaces)
        return trimmed.isEmpty ? nil : trimmed
    }
}
