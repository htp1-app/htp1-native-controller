import SwiftUI
import Shared

/// Searchable BEQ catalog picker (native pattern, one screen).
struct BeqPickerView: View {
    @Environment(AppModel.self) private var model
    @Environment(BeqCatalogModel.self) private var beqCatalog
    @Environment(\.dismiss) private var dismiss

    @State private var query = ""
    @State private var contentType: String?
    @State private var year: String?
    @State private var source: String?
    @State private var language: String?
    @State private var results: [BeqCatalogEntry] = []
    @State private var hasSearched = false
    @State private var path: [BeqCatalogEntry] = []

    /// One value covering every search input, so `.task(id:)` restarts (and
    /// cancels the in-flight search) whenever any of them changes.
    private struct SearchKey: Hashable {
        let query: String
        let contentType: String?
        let year: String?
        let source: String?
        let language: String?
    }

    /// The full catalog sorts to thousands of rows; keep the List light.
    private static let maxVisible = 300

    var body: some View {
        NavigationStack(path: $path) {
            VStack(spacing: 0) {
                header
                searchField
                Group {
                    if let catalog = beqCatalog.catalog {
                        list(catalog)
                    } else {
                        ProgressView("Loading catalog…")
                            .tint(Theme.textMid)
                            .frame(maxHeight: .infinity)
                    }
                }
            }
            .background(Theme.bg.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: BeqCatalogEntry.self) { entry in
                BeqDetailView(entry: entry)
            }
        }
        .preferredColorScheme(.dark)
        .onAppear {
            // Opened from the active-BEQ chip: land on that entry's detail,
            // with the search results behind it populated for its title.
            if let digest = model.beqPickerInitialDigest {
                model.beqPickerInitialDigest = nil
                if let entry = beqCatalog.entry(forActive: digest) {
                    query = entry.title
                    path = [entry]
                }
            }
        }
    }

    /// Bespoke header: the stock nav bar's search drawer was eating Close
    /// taps (focus handling wins the first touch), and it was the last
    /// stock-styled surface in the app.
    private var header: some View {
        HStack(spacing: 12) {
            Text("Bass EQ catalog")
                .font(Theme.title)
                .foregroundStyle(Theme.textHi)
            Spacer()
            Button {
                Task { model.show(toast: await beqCatalog.refresh()) }
            } label: {
                Group {
                    if beqCatalog.refreshing {
                        ProgressView().tint(Theme.textMid)
                    } else {
                        Image(systemName: "arrow.triangle.2.circlepath")
                            .font(.body.weight(.medium))
                            .foregroundStyle(Theme.textControl)
                    }
                }
                .frame(width: 44, height: 44)
                .background(Theme.surface2, in: Circle())
            }
            .buttonStyle(.pressable)
            .disabled(beqCatalog.refreshing)
            .accessibilityLabel("Update catalog")
            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Theme.textControl)
                    .frame(width: 44, height: 44)
                    .background(Theme.surface2, in: Circle())
                    .contentShape(Circle())
            }
            .buttonStyle(.pressable)
            .accessibilityLabel("Close")
        }
        .padding(.horizontal, Theme.pageGutter)
        .padding(.top, 18)
        .padding(.bottom, 10)
    }

    private var searchField: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .font(.subheadline)
                .foregroundStyle(Theme.textLow)
            TextField("Search titles", text: $query)
                .font(Theme.control)
                .foregroundStyle(Theme.textHi)
                .autocorrectionDisabled()
                .submitLabel(.search)
            if !query.isEmpty {
                Button {
                    query = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(Theme.textLow)
                        .frame(width: 32, height: 32)
                }
                .buttonStyle(.pressable)
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 44)
        .background(Theme.surfaceInset, in: RoundedRectangle(cornerRadius: Theme.radiusTile))
        .padding(.horizontal, Theme.pageGutter)
        .padding(.bottom, 4)
    }

    private func list(_ catalog: BeqCatalog) -> some View {
        List {
            Section {
                filterBar(catalog)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                    .listRowSeparator(.hidden)
            }
            Section {
                ForEach(results.prefix(Self.maxVisible), id: \.digest) { entry in
                    NavigationLink(value: entry) {
                        BeqRow(entry: entry)
                    }
                    .listRowBackground(Theme.surface1)
                    .listRowSeparatorTint(Theme.surfaceInset)
                }
            } footer: {
                Text(
                    results.count > Self.maxVisible
                        ? "\(results.count) titles · showing first \(Self.maxVisible) — refine your search"
                        : "\(results.count) titles"
                )
                .font(Theme.controlLabel)
                .foregroundStyle(Theme.textLow)
            }
        }
        .scrollContentBackground(.hidden)
        .task(id: SearchKey(
            query: query, contentType: contentType, year: year,
            source: source, language: language
        )) {
            // Debounce keystrokes; the Kotlin search (full scan + sort over
            // thousands of entries) runs off the main actor so typing never
            // blocks. `.task(id:)` cancels superseded searches.
            if hasSearched {
                try? await Task.sleep(for: .milliseconds(250))
                guard !Task.isCancelled else { return }
            }
            let filters = BeqSearchFilters(
                query: query, contentType: contentType, year: year,
                source: source, language: language
            )
            results = await Task.detached(priority: .userInitiated) {
                catalog.search(filters: filters)
            }.value
            hasSearched = true
        }
    }

    private func filterBar(_ catalog: BeqCatalog) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                FilterMenu(title: "Type", selection: $contentType, options: ["film", "TV"]) {
                    $0 == "film" ? "Movies" : "TV"
                }
                FilterMenu(title: "Year", selection: $year, options: catalog.uniqueYears()) { $0 }
                FilterMenu(title: "Source", selection: $source, options: catalog.uniqueSources()) { $0 }
                FilterMenu(title: "Language", selection: $language, options: catalog.uniqueLanguages()) { $0 }
            }
            .padding(.vertical, 6)
        }
    }
}

/// Poster-led catalog row: the artwork is already in the slim catalog —
/// use it (best-in-class peers lead with imagery, not text).
private struct BeqRow: View {
    let entry: BeqCatalogEntry

    var body: some View {
        HStack(spacing: 12) {
            AsyncImage(url: entry.images.first.flatMap(URL.init)) { image in
                image.resizable().aspectRatio(contentMode: .fill)
            } placeholder: {
                ZStack {
                    RoundedRectangle(cornerRadius: 6).fill(Theme.surfaceInset)
                    Image(systemName: "film")
                        .font(.caption)
                        .foregroundStyle(Theme.textDisabled)
                }
            }
            .frame(width: 42, height: 60)
            .clipShape(RoundedRectangle(cornerRadius: 6))

            VStack(alignment: .leading, spacing: 3) {
                Text(entry.displayTitle)
                    .font(Theme.control.weight(.medium))
                    .foregroundStyle(Theme.textHi)
                    .lineLimit(2)
                Text(subtitle)
                    .font(Theme.controlLabel)
                    .foregroundStyle(Theme.textMid)
                    .lineLimit(1)
            }
        }
        .padding(.vertical, 2)
    }

    private var subtitle: String {
        var parts: [String] = []
        if let source = entry.source { parts.append(source) }
        if !entry.audioTypes.isEmpty { parts.append(entry.audioTypes.joined(separator: ", ")) }
        return parts.joined(separator: " · ")
    }
}

private struct FilterMenu: View {
    let title: String
    @Binding var selection: String?
    let options: [String]
    let label: (String) -> String

    var body: some View {
        Menu {
            Button("Any") { selection = nil }
            ForEach(options, id: \.self) { option in
                Button(label(option)) { selection = option }
            }
        } label: {
            HStack(spacing: 4) {
                Text(selection.map(label) ?? title)
                    .font(Theme.controlLabel.weight(.medium))
                Image(systemName: "chevron.down").font(.caption2)
            }
            .foregroundStyle(selection == nil ? Theme.textMid : Theme.accentText)
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(
                selection == nil ? Theme.surface2 : Theme.selectedFill,
                in: Capsule()
            )
        }
    }
}

// MARK: - Detail + apply flow

struct BeqDetailView: View {
    @Environment(AppModel.self) private var model
    @Environment(BeqCatalogModel.self) private var beqCatalog
    @Environment(\.dismiss) private var dismiss

    let entry: BeqCatalogEntry

    @State private var confirmBandsAtRisk = false
    @State private var alertMessage: String?

    private var allowBeq: Bool { model.mso?.peq.allowBeq ?? false }
    private var isActiveEntry: Bool { model.mso?.peq.beqActive == entry.digest }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(entry.displayTitle)
                    .font(.title2.weight(.bold))
                    .foregroundStyle(Theme.textHi)

                if !entry.images.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            ForEach(entry.images, id: \.self) { url in
                                AsyncImage(url: URL(string: url)) { image in
                                    image.resizable().aspectRatio(contentMode: .fit)
                                } placeholder: {
                                    RoundedRectangle(cornerRadius: 8).fill(Theme.surface2)
                                }
                                .frame(height: 180)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                            }
                        }
                    }
                }

                if let warning = entry.warning, !warning.isEmpty {
                    Text(warning)
                        .font(Theme.controlLabel)
                        .foregroundStyle(Theme.warnText)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Theme.warnSurface, in: RoundedRectangle(cornerRadius: 8))
                }

                if let overview = entry.overview, !overview.isEmpty {
                    Text(overview)
                        .font(Theme.label)
                        .foregroundStyle(Theme.textMid)
                }

                metadata

                if !allowBeq {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("BEQ is locked because PEQ is set to post. Switch PEQ to pre in the web UI.")
                            .font(Theme.controlLabel.italic())
                            .foregroundStyle(Theme.warnText)
                        if let host = model.host, let url = URL(string: "http://\(host)/#/peq") {
                            AccentLink(title: "Open web UI", url: url)
                        }
                    }
                }

                if isActiveEntry {
                    Button {
                        UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
                        Task {
                            _ = try? await model.controller.clearBeq()
                            model.show(toast: "Bass EQ cleared")
                            model.beqPickerShown = false
                        }
                    } label: {
                        Text("Clear Bass EQ")
                            .font(Theme.rowTitle)
                            .foregroundStyle(Theme.errorText)
                            .frame(maxWidth: .infinity, minHeight: 50)
                            .background(Theme.surface2, in: RoundedRectangle(cornerRadius: Theme.radiusTile))
                            .overlay(
                                RoundedRectangle(cornerRadius: Theme.radiusTile)
                                    .strokeBorder(Theme.errorText.opacity(0.35), lineWidth: 1)
                            )
                    }
                    .buttonStyle(.pressable)
                    .accessibilityIdentifier("beq-detail-clear")
                } else {
                    Button(action: applyTapped) {
                        Text("Apply")
                            .font(Theme.rowTitle)
                            .foregroundStyle(Theme.onAccent)
                            .frame(maxWidth: .infinity, minHeight: 50)
                            .background(
                                allowBeq ? AnyShapeStyle(Theme.accentFill) : AnyShapeStyle(Theme.textDisabled),
                                in: RoundedRectangle(cornerRadius: Theme.radiusTile)
                            )
                    }
                    .buttonStyle(.pressable)
                    .disabled(!allowBeq)
                }
            }
            .padding(Theme.pageGutter)
            .frame(maxWidth: 700)
            .frame(maxWidth: .infinity)
        }
        .background(Theme.bg)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(Theme.bg, for: .navigationBar)
        .toolbarBackground(.visible, for: .navigationBar)
        .confirmationDialog(
            "Loading a Bass EQ uses PEQ bands 1–10 on your subwoofer channels. Your existing filters there will be replaced. Bands 11–16 are never touched.",
            isPresented: $confirmBandsAtRisk, titleVisibility: .visible
        ) {
            Button("Load Bass EQ") {
                model.beqBandsWarningShown = true
                Task { await apply() }
            }
            Button("Cancel", role: .cancel) {}
        }
        .alert("Bass EQ", isPresented: Binding(
            get: { alertMessage != nil },
            set: { if !$0 { alertMessage = nil } }
        )) {
            Button("OK") {}
        } message: {
            Text(alertMessage ?? "")
        }
    }

    private var metadata: some View {
        VStack(alignment: .leading, spacing: 6) {
            metaLine("Audio", entry.audioTypes.joined(separator: ", "))
            metaLine("Source", entry.source)
            metaLine("Language", entry.language)
            metaLine("Master volume", entry.mv)
            if let author = entry.author {
                HStack(alignment: .firstTextBaseline) {
                    Text("BEQ by")
                        .font(Theme.controlLabel)
                        .foregroundStyle(Theme.textLow)
                        .frame(width: 100, alignment: .leading)
                    if let urlString = entry.catalogueUrl, let url = URL(string: urlString) {
                        AccentLink(title: author, url: url)
                    } else {
                        Text(author)
                            .font(Theme.controlLabel)
                            .foregroundStyle(Theme.accentText)
                    }
                }
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.surface1, in: RoundedRectangle(cornerRadius: Theme.radiusCard))
    }

    @ViewBuilder
    private func metaLine(_ label: String, _ value: String?) -> some View {
        if let value, !value.isEmpty {
            HStack(alignment: .firstTextBaseline) {
                Text(label)
                    .font(Theme.controlLabel)
                    .foregroundStyle(Theme.textLow)
                    .frame(width: 100, alignment: .leading)
                Text(value)
                    .font(Theme.controlLabel)
                    .foregroundStyle(Theme.textMid)
            }
        }
    }

    // MARK: Apply flow

    private func applyTapped() {
        guard allowBeq else { return }
        if !model.beqBandsWarningShown && !model.controller.beqUserBandsAtRisk().isEmpty {
            confirmBandsAtRisk = true
            return
        }
        Task { await apply() }
    }

    private func apply() async {
        guard let filters = entry.toBeqFilters() else {
            alertMessage = "This entry has an unsupported filter and can't be applied."
            return
        }
        do {
            let result = try await model.controller.applyBeq(digest: entry.digest, filters: filters)
            switch onEnum(of: result) {
            case .applied:
                UINotificationFeedbackGenerator().notificationOccurred(.success)
                if entry.totalPositiveShelfGain() > 6 {
                    model.show(toast: "Large bass boost — consider lowering the master volume for headroom")
                }
                // Close the whole picker, not just this detail page.
                model.beqPickerShown = false
            case .locked:
                alertMessage = "BEQ is locked because PEQ is set to post. Switch PEQ to pre in the web UI."
            case .tooManyFilters(let r):
                alertMessage = "This entry needs \(r.needed) filters but the processor holds \(r.capacity)."
            case .notConnected:
                alertMessage = "Not connected to the processor."
            case .cleared:
                break
            }
        } catch {
            alertMessage = "Couldn't apply — connection interrupted."
        }
    }
}
