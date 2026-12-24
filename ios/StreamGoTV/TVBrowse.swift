import SwiftUI
import StreamGoKit

/// A poster that lifts when focused (Apple TV's card style), with its title underneath.
struct TVPoster: View {
    @EnvironmentObject var app: AppModel
    let item: Metadata
    var width: CGFloat = 220
    var showLibrary = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            NavigationLink(value: Route.item(item)) {
                Color.clear
                    .frame(width: width, height: width * 1.5)
                    .overlay(RemoteImage(url: app.imageURL(item.posterPath, width: 440, height: 660)))
                    .overlay(alignment: .bottom) { if let p = item.progress { ProgressStrip(value: p) } }
                    .overlay(alignment: .topTrailing) {
                        Group {
                            if let left = item.unwatchedCount { CountBadge(count: left) }
                            else if item.isWatched { WatchedTick() }
                        }
                        .padding(10)
                    }
                    .overlay { if Theme.current.gloss > 0 { Theme.cardGloss } }
            }
            .buttonStyle(.card)
            .accessibilityIdentifier("item-\(item.ratingKey)")
            Text(item.displayTitle).font(.caption.weight(.semibold)).lineLimit(1)
            if let sub = item.subtitle { Text(sub).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
            if showLibrary, let lib = item.librarySectionTitle { Text(lib).font(.caption2).foregroundStyle(.tertiary).lineLimit(1) }
        }
        .frame(width: width)
    }
}

/// A wide picture with its title: Continue Watching and episodes.
struct TVWideCard: View {
    @EnvironmentObject var app: AppModel
    let item: Metadata
    var width: CGFloat = 420
    var action: (() -> Void)? = nil

    var picture: String? { item.type == "episode" ? (item.thumb ?? item.art) : (item.art ?? item.thumb) }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let action {
                Button(action: action) { image }
                    .buttonStyle(.card)
                    .accessibilityIdentifier("episode-\(item.ratingKey)")
            } else {
                NavigationLink(value: Route.item(item)) { image }
                    .buttonStyle(.card)
                    .accessibilityIdentifier("item-\(item.ratingKey)")
            }
            Text(item.displayTitle).font(.caption.weight(.semibold)).lineLimit(1)
            if let sub = item.subtitle { Text(sub).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
        }
        .frame(width: width)
    }

    private var image: some View {
        Color.clear
            .frame(width: width, height: width * 9 / 16)
            .overlay(RemoteImage(url: app.imageURL(picture, width: 840, height: 472)))
            .overlay(alignment: .bottom) { if let p = item.progress { ProgressStrip(value: p) } }
            .overlay(alignment: .topTrailing) { if item.isWatched { WatchedTick().padding(10) } }
    }
}

struct TVShelf<Content: View>: View {
    let title: String
    let content: Content
    init(_ title: String, @ViewBuilder content: () -> Content) { self.title = title; self.content = content() }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(title).font(.title3.weight(.bold)).padding(.horizontal, 80)
            ScrollView(.horizontal) {
                LazyHStack(alignment: .top, spacing: 44) { content }
                    .padding(.horizontal, 80)
                    .padding(.vertical, 30)
            }
        }
    }
}

struct TVHomeView: View {
    @EnvironmentObject var app: AppModel
    @State private var continueItems: [Metadata] = []
    @State private var hubs: [Hub] = []
    @State private var loaded = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 30) {
                    if let update = app.update {
                        Text("StreamGo \(update.version) is available. Settings → Updates says what's new.")
                            .foregroundStyle(.secondary).padding(.horizontal, 80)
                    }
                    if !continueItems.isEmpty {
                        TVShelf("Continue Watching") {
                            ForEach(continueItems) { m in TVWideCard(item: m) }
                        }
                    }
                    ForEach(hubs) { hub in
                        TVShelf(hub.title) {
                            ForEach(hub.items) { m in
                                if m.type == "episode" { TVWideCard(item: m, width: 380) } else { TVPoster(item: m) }
                            }
                        }
                    }
                    if !loaded { ProgressView().frame(maxWidth: .infinity).padding(.top, 200) }
                    if let error { ErrorBox(message: error) { Task { await load() } } }
                }
                .padding(.vertical, 30)
            }
            .background(AppBackground())
            .withRoutes()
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
            let shown: Set<String> = ["movie", "show", "season", "episode", "collection"]
            hubs = (h ?? [])
                .filter { !$0.hubIdentifier.contains("continue") && !$0.hubIdentifier.contains("ondeck") }
                .map { hub in
                    var hub = hub
                    var seen = Set<String>()
                    hub.items = hub.items.filter { shown.contains($0.type) && seen.insert($0.ratingKey).inserted }
                    return hub
                }
                .filter { !$0.items.isEmpty }
        }
        loaded = true
    }
}

struct TVLibrariesView: View {
    @EnvironmentObject var app: AppModel
    @State private var sections: [Directory] = []
    @State private var error: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                HStack(spacing: 60) {
                    ForEach(sections) { s in
                        NavigationLink(value: Route.library(s)) {
                            VStack(spacing: 20) {
                                Image(systemName: s.type == "show" ? "tv" : "film").font(.system(size: 80))
                                Text(s.title).font(.title3.weight(.semibold))
                            }
                            .frame(width: 400, height: 260)
                        }
                        .buttonStyle(.card)
                        .accessibilityIdentifier("library-\(s.title)")
                    }
                }
                .padding(80)
                if let error { Text(error).foregroundStyle(.red) }
            }
            .background(AppBackground())
            .withRoutes()
            .task {
                guard sections.isEmpty, let server = app.server else { return }
                do { sections = try await app.client.sections(server) } catch { self.error = error.localizedDescription }
            }
        }
    }
}

/// Every title in a library, a page at a time. (Named as on iPhone, so the shared routes open it.)
struct LibraryGridView: View {
    @EnvironmentObject var app: AppModel
    let section: Directory
    @State private var items: [Metadata] = []
    @State private var total = -1
    @State private var loading = false
    @State private var error: String?

    static let columns = [GridItem(.adaptive(minimum: 220, maximum: 260), spacing: 48, alignment: .top)]

    var body: some View {
        ScrollView {
            Text(section.title).font(.title2.weight(.bold)).frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 80)
            LazyVGrid(columns: Self.columns, alignment: .leading, spacing: 50) {
                ForEach(items) { m in
                    TVPoster(item: m)
                        .onAppear {
                            if let i = items.firstIndex(where: { $0.ratingKey == m.ratingKey }), i >= items.count - 18 { Task { await loadMore() } }
                        }
                }
            }
            .padding(80)
            if loading { ProgressView() }
            if let error { ErrorBox(message: error) { Task { await loadMore() } } }
        }
        .accessibilityIdentifier("libraryGrid")
        .background(AppBackground())
        .task { if items.isEmpty { await loadMore() } }
    }

    private func loadMore() async {
        guard !loading, total < 0 || items.count < total, let server = app.server else { return }
        loading = true
        defer { loading = false }
        do {
            let page = try await app.client.sectionItems(server, section: section.key, start: items.count, size: 60)
            total = page.total
            let known = Set(items.map(\.ratingKey))
            items += page.items.filter { !known.contains($0.ratingKey) }
            error = nil
        } catch {
            self.error = "Couldn't load \(section.title): \(error.localizedDescription)"
        }
    }
}

/// Search with the Apple TV keyboard (or dictation). (Named as on iPhone.)
struct SearchView: View {
    @EnvironmentObject var app: AppModel
    @State private var query = ""
    @State private var results: [Metadata] = []
    @State private var error: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVGrid(columns: LibraryGridView.columns, alignment: .leading, spacing: 50) {
                    ForEach(results) { m in TVPoster(item: m, showLibrary: true) }
                }
                .padding(80)
                if let error { Text(error).foregroundStyle(.red) }
            }
            .searchable(text: $query, prompt: "Movies, shows, episodes")
            .background(AppBackground())
            .withRoutes()
            .task(id: query) {
                do { try await Task.sleep(nanoseconds: 400_000_000) } catch { return }
                let text = query.trimmingCharacters(in: .whitespaces)
                guard text.count >= 2, let server = app.server else { results = []; return }
                do { results = try await app.client.search(server, query: text); error = nil }
                catch { self.error = error.localizedDescription }
            }
        }
    }
}

struct TVSettingsView: View {
    @EnvironmentObject var app: AppModel
    static let qualities = [(0, "Original"), (20_000, "20 Mbps"), (12_000, "12 Mbps"), (8_000, "8 Mbps"), (4_000, "4 Mbps"), (2_000, "2 Mbps")]

    var body: some View {
        NavigationStack {
            List {
                Section("Theme") {
                    ScrollView(.horizontal) {
                        HStack(spacing: 40) {
                            ForEach(Themes.all) { palette in
                                Button { app.themeId = palette.id } label: {
                                    ThemeSwatch(palette: palette, selected: app.themeId == palette.id).padding(10)
                                }
                                .buttonStyle(.card)
                                .accessibilityIdentifier("theme-\(palette.id)")
                            }
                        }
                        .padding(30)
                    }
                }
                Section("Playback") {
                    Picker("Quality", selection: $app.maxKbps) {
                        ForEach(Self.qualities, id: \.0) { Text($0.1).tag($0.0) }
                    }
                    Picker("Connections", selection: $app.connections) {
                        ForEach([1, 2, 4, 6, 8], id: \.self) { Text($0 == 1 ? "1 (off)" : "\($0) at once").tag($0) }
                    }
                    Toggle("Play next episode automatically", isOn: $app.autoPlayNext)
                    Toggle("Playback info", isOn: $app.showPlaybackInfo)
                }
                Section("Server") {
                    Text(app.server?.name ?? "—")
                    Button("Change server") { app.changeServer() }
                    Button("Sign out") { app.signOut() }
                }
                Section("Updates") {
                    if let update = app.update {
                        Text("Version \(update.version) (\(update.buildVersion ?? "")) is available.")
                        if let notes = update.localizedDescription { Text(notes).font(.caption).foregroundStyle(.secondary) }
                        Text("Install it the same way as before, from the newest release.").font(.caption).foregroundStyle(.secondary)
                    } else if app.updateChecked != nil {
                        Text(app.updateError == nil ? "Up to date." : "Couldn't check: \(app.updateError ?? "")").foregroundStyle(.secondary)
                    }
                    Button("Check for updates") { Task { await app.checkForUpdate() } }
                }
                Section("About") {
                    Text("StreamGo \(AppModel.version) (\(AppModel.build))")
                    Text("An independent app, not made by or affiliated with Plex Inc.").font(.caption).foregroundStyle(.secondary)
                }
            }
            .background(AppBackground())
        }
    }
}
