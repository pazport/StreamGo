import SwiftUI
import StreamGoKit

/// Continue Watching, then the server's rows: recently added and the like.
struct HomeView: View {
    @EnvironmentObject var app: AppModel
    @State private var continueItems: [Metadata] = []
    @State private var hubs: [Hub] = []
    @State private var loaded = false
    @State private var error: String?

    static let shown: Set<String> = ["movie", "show", "season", "episode", "collection"]

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 26) {
                    UpdateBanner()
                    if !continueItems.isEmpty {
                        ShelfRow("Continue Watching") {
                            ForEach(continueItems) { m in
                                NavigationLink(value: Route.item(m)) { WideCard(item: m) }
                                    .buttonStyle(.plain)
                                    .accessibilityIdentifier("continue-\(m.ratingKey)")
                            }
                        }
                    }
                    ForEach(hubs) { hub in
                        ShelfRow(hub.title) {
                            ForEach(hub.items) { m in
                                NavigationLink(value: Route.item(m)) {
                                    if m.type == "episode" { WideCard(item: m, width: 220) } else { PosterCard(item: m, width: 118) }
                                }
                                .buttonStyle(.plain)
                                .accessibilityIdentifier("item-\(m.ratingKey)")
                            }
                        }
                    }
                    if !loaded { ProgressView().frame(maxWidth: .infinity).padding(.top, 120) }
                    if let error { ErrorBox(message: error) { Task { await load() } } }
                }
                .padding(.vertical, 12)
            }
            .accessibilityIdentifier("homeScroll")
            .background(AppBackground())
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .principal) { Logo(size: 22) } }
            .withRoutes()
            .refreshable { await load() }
            .task(id: app.watchVersion) { await load() }
        }
    }

    private func load() async {
        guard let server = app.server else { return }
        async let cw = try? app.client.continueWatching(server)
        async let rows = try? app.client.homeHubs(server)
        let (c, h) = await (cw, rows)
        if c == nil && h == nil {
            error = "Couldn't reach \(server.name)."
        } else {
            error = nil
            continueItems = c ?? []
            // Continue Watching has its own row; playlists and the like aren't shown here.
            hubs = (h ?? [])
                .filter { !$0.hubIdentifier.contains("continue") && !$0.hubIdentifier.contains("ondeck") }
                .map { hub in
                    var hub = hub
                    var seen = Set<String>()
                    hub.items = hub.items.filter { Self.shown.contains($0.type) && seen.insert($0.ratingKey).inserted }
                    return hub
                }
                .filter { !$0.items.isEmpty }
        }
        loaded = true
    }
}

/// The server's movie and TV libraries.
struct LibrariesView: View {
    @EnvironmentObject var app: AppModel
    @State private var sections: [Directory] = []
    @State private var error: String?
    @State private var loaded = false

    var body: some View {
        NavigationStack {
            List {
                ForEach(sections) { s in
                    NavigationLink(value: Route.library(s)) {
                        Label(s.title, systemImage: s.type == "show" ? "tv" : "film")
                            .font(.title3)
                            .padding(.vertical, 8)
                    }
                    .accessibilityIdentifier("library-\(s.title)")
                }
                if !loaded { HStack { Spacer(); ProgressView(); Spacer() } }
                if let error { Text(error).foregroundStyle(.red) }
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .navigationTitle("Library")
            .withRoutes()
            .refreshable { await load() }
            .task { if sections.isEmpty { await load() } }
        }
    }

    private func load() async {
        guard let server = app.server else { return }
        do {
            sections = try await app.client.sections(server)
            error = nil
        } catch {
            self.error = "Couldn't load the libraries: \(error.localizedDescription)"
        }
        loaded = true
    }
}

/// Every title in a library, loaded a page at a time as you scroll.
struct LibraryGridView: View {
    @EnvironmentObject var app: AppModel
    let section: Directory
    @State private var items: [Metadata] = []
    @State private var total = -1
    @State private var loading = false
    @State private var error: String?
    @State private var sort = "titleSort"

    static let columns = [GridItem(.adaptive(minimum: 104, maximum: 170), spacing: 12, alignment: .top)]
    static let sorts = [("titleSort", "Title"), ("addedAt:desc", "Recently added"), ("year:desc", "Newest"), ("rating:desc", "Rating")]

    var body: some View {
        ScrollView {
            LazyVGrid(columns: Self.columns, alignment: .leading, spacing: 18) {
                ForEach(items) { m in
                    NavigationLink(value: Route.item(m)) { PosterCard(item: m) }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("item-\(m.ratingKey)")
                        .onAppear {
                            // Near the end: the next page.
                            if let i = items.firstIndex(of: m), i >= items.count - 18 { Task { await loadMore() } }
                        }
                }
            }
            .padding()
            if loading { ProgressView().padding() }
            if let error { ErrorBox(message: error) { Task { await loadMore() } } }
        }
        .accessibilityIdentifier("libraryGrid")
        .background(AppBackground())
        .navigationTitle(section.title)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Menu {
                    Picker("Sort", selection: $sort) {
                        ForEach(Self.sorts, id: \.0) { Text($0.1).tag($0.0) }
                    }
                } label: { Image(systemName: "arrow.up.arrow.down") }
            }
        }
        .task(id: sort) {
            items = []
            total = -1
            await loadMore()
        }
        .onChange(of: app.watchVersion) { _ in Task { await refreshLoaded() } }
    }

    private func loadMore() async {
        guard !loading, total < 0 || items.count < total, let server = app.server else { return }
        loading = true
        defer { loading = false }
        do {
            let page = try await app.client.sectionItems(server, section: section.key, sort: sort, start: items.count, size: 60)
            total = page.total
            let known = Set(items.map(\.ratingKey))
            items += page.items.filter { !known.contains($0.ratingKey) }
            error = nil
        } catch {
            self.error = "Couldn't load \(section.title): \(error.localizedDescription)"
        }
    }

    /// After watching something: the loaded titles again, for progress and ticks.
    private func refreshLoaded() async {
        guard let server = app.server, !items.isEmpty else { return }
        if let page = try? await app.client.sectionItems(server, section: section.key, sort: sort, start: 0, size: items.count) {
            items = page.items
            total = page.total
        }
    }
}

/// Search every library as you type.
struct SearchView: View {
    @EnvironmentObject var app: AppModel
    @State private var query = ""
    @State private var results: [Metadata] = []
    @State private var searching = false
    @State private var error: String?
    @State private var libraryNames: [Int: String] = [:]

    var body: some View {
        NavigationStack {
            ScrollView {
                if query.count < 2 {
                    Text("Movies, shows, episodes and collections").foregroundStyle(.secondary).padding(.top, 60)
                } else if !searching && results.isEmpty && error == nil {
                    Text("Nothing found for \u{201C}\(query)\u{201D}").foregroundStyle(.secondary).padding(.top, 60)
                }
                if let error { Text(error).foregroundStyle(.red).padding() }
                LazyVGrid(columns: LibraryGridView.columns, alignment: .leading, spacing: 18) {
                    ForEach(results) { m in
                        NavigationLink(value: Route.item(m)) { PosterCard(item: m, showLibrary: true) }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("item-\(m.ratingKey)")
                    }
                }
                .padding()
            }
            .background(AppBackground())
            .navigationTitle("Search")
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search your libraries")
            .autocorrectionDisabled()
            .textInputAutocapitalization(.never)
            .withRoutes()
            .task(id: query) {
                do { try await Task.sleep(nanoseconds: 350_000_000) } catch { return }
                await search()
            }
        }
    }

    private func search() async {
        let text = query.trimmingCharacters(in: .whitespaces)
        guard text.count >= 2, let server = app.server else { results = []; return }
        searching = true
        defer { searching = false }
        if libraryNames.isEmpty, let sections = try? await app.client.sections(server) {
            libraryNames = Dictionary(sections.compactMap { s in Int(s.key).map { ($0, s.title) } }, uniquingKeysWith: { a, _ in a })
        }
        do {
            let found = try await app.client.search(server, query: text)
            guard text == query.trimmingCharacters(in: .whitespaces) else { return }
            // Which library each title is in, when the server's answer leaves it out.
            results = found.map { m in
                var m = m
                if m.librarySectionTitle == nil, let id = m.librarySectionID { m.librarySectionTitle = libraryNames[id] }
                return m
            }
            error = nil
        } catch {
            self.error = "Search failed: \(error.localizedDescription)"
        }
    }
}

struct SettingsView: View {
    @EnvironmentObject var app: AppModel
    static let qualities = [(0, "Original"), (20_000, "20 Mbps"), (12_000, "12 Mbps"), (8_000, "8 Mbps"), (4_000, "4 Mbps"), (2_000, "2 Mbps")]

    var body: some View {
        NavigationStack {
            Form {
                Section("Server") {
                    LabeledContent("Name", value: app.server?.name ?? "—")
                    Text(app.server?.uri ?? "").font(.caption).foregroundStyle(.secondary).textSelection(.enabled)
                    Button("Change server") { app.changeServer() }
                    Button("Sign out", role: .destructive) { app.signOut() }
                }
                Section {
                    Picker("Quality", selection: $app.maxKbps) {
                        ForEach(Self.qualities, id: \.0) { Text($0.1).tag($0.0) }
                    }
                    Picker("Connections", selection: $app.connections) {
                        ForEach([1, 2, 4, 6, 8], id: \.self) { Text($0 == 1 ? "1 (off)" : "\($0) at once").tag($0) }
                    }
                    Toggle("Play next episode automatically", isOn: $app.autoPlayNext)
                    Toggle("Playback info", isOn: $app.showPlaybackInfo)
                } header: {
                    Text("Playback")
                } footer: {
                    Text("Original plays the file as it is when this device can; files it can't play are repackaged or converted by your server. A lower quality uses less data. Connections: original files download over this many connections at once, which helps on remote or slow links (4 to 8 is a good range). Playback info shows how a video is playing.")
                }
                Section {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 12) {
                            ForEach(Themes.all) { palette in
                                Button { app.themeId = palette.id } label: {
                                    ThemeSwatch(palette: palette, selected: app.themeId == palette.id)
                                }
                                .buttonStyle(.plain)
                                .accessibilityIdentifier("theme-\(palette.id)")
                            }
                        }
                        .padding(.vertical, 6)
                    }
                } header: {
                    Text("Theme")
                } footer: {
                    Text(Themes.byId(app.themeId).about)
                }
                UpdatesSection()
                Section("About") {
                    LabeledContent("Version", value: "\(AppModel.version) (\(AppModel.build))")
                    Link("Privacy policy", destination: URL(string: "https://pazport.github.io/StreamGo/privacy.html")!)
                    Text("StreamGo is an independent app, not made by or affiliated with Plex Inc.").font(.caption).foregroundStyle(.secondary)
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .navigationTitle("Settings")
        }
    }
}


/// Whether a newer version is out, and how to get it. iPhones don't let apps install their own
/// updates; AltStore and SideStore can, from StreamGo's source.
struct UpdatesSection: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.openURL) private var openURL
    @State private var checking = false

    var body: some View {
        Section {
            if let update = app.update {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Version \(update.version) (\(update.buildVersion ?? "")) is available").font(.headline)
                    if let notes = update.localizedDescription, !notes.isEmpty {
                        Text(notes).font(.caption).foregroundStyle(.secondary)
                    }
                }
                if let url = URL(string: update.downloadURL) {
                    Link("Download the new version (StreamGo-iOS.ipa)", destination: url)
                }
            } else if let checked = app.updateChecked {
                Text(app.updateError == nil ? "Up to date. Checked \(checked.formatted(date: .omitted, time: .shortened))."
                                            : "Couldn't check: \(app.updateError ?? "")")
                    .foregroundStyle(.secondary)
            }
            Button {
                checking = true
                Task { await app.checkForUpdate(); checking = false }
            } label: {
                HStack { Text("Check for updates"); if checking { Spacer(); ProgressView() } }
            }
            Button("Update automatically with AltStore") { openURL(AppModel.altStoreAddSource) }
            Button("Update automatically with SideStore") { openURL(AppModel.sideStoreAddSource) }
        } header: {
            Text("Updates")
        } footer: {
            Text("iPhones don't let apps update themselves. If StreamGo was installed with AltStore or SideStore, add StreamGo's source there (buttons above) and it installs new versions by itself. Installed with Sideloadly: download the new version and install it the same way; your settings stay.")
        }
    }
}

/// On Home when a newer version is out.
struct UpdateBanner: View {
    @EnvironmentObject var app: AppModel
    @State private var hidden = false

    var body: some View {
        if let update = app.update, !hidden {
            HStack(spacing: 12) {
                Image(systemName: "arrow.down.circle.fill").font(.title2).foregroundStyle(Theme.accent)
                VStack(alignment: .leading, spacing: 2) {
                    Text("StreamGo \(update.version) is available").font(.subheadline.weight(.semibold))
                    Text("Settings → Updates says how to get it.").font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Button { hidden = true } label: { Image(systemName: "xmark").foregroundStyle(.secondary) }
                    .accessibilityLabel("Hide")
            }
            .padding(12)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .padding(.horizontal)
        }
    }
}
