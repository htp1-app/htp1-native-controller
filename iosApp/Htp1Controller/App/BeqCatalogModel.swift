import SwiftUI
import Shared

/// Owns the on-phone BEQ catalog: instant load from cache/bundle, manual
/// upstream refresh. Failures never lose the current catalog.
@MainActor
@Observable
final class BeqCatalogModel {
    private let repository = createIosBeqCatalogRepository()

    private(set) var catalog: BeqCatalog?
    private(set) var refreshing = false

    func loadIfNeeded() async {
        guard catalog == nil else { return }
        let repository = self.repository
        // ~17 MB JSON parse — keep it off the main actor.
        catalog = await Task.detached(priority: .userInitiated) {
            repository.load()
        }.value
    }

    /// User-triggered upstream pull; returns a toast-ready description.
    func refresh() async -> String {
        guard !refreshing else { return "Update already running" }
        refreshing = true
        defer { refreshing = false }
        do {
            let result = try await repository.refresh()
            switch onEnum(of: result) {
            case .updated(let r):
                let repository = self.repository
                catalog = await Task.detached(priority: .userInitiated) {
                    repository.load()
                }.value
                return "Catalog updated (\(r.entryCount) titles)"
            case .notModified:
                return "Catalog already up to date"
            case .failed(let r):
                return "Update failed: \(r.reason)"
            }
        } catch {
            return "Update failed"
        }
    }

    /// Resolves a `beqActive` digest to a display title. Before the catalog
    /// finishes parsing there is nothing to resolve against — show an
    /// ellipsis, not the raw digest hash. Once loaded, an unknown digest
    /// falls back to the raw value (it may be a human label written by
    /// another controller).
    func title(forActive active: String) -> String {
        guard let catalog else { return "…" }
        return catalog.lookup(digest: active)?.displayTitle ?? active
    }

    func entry(forActive active: String) -> BeqCatalogEntry? {
        catalog?.lookup(digest: active)
    }
}
