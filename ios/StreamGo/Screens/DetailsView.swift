import SwiftUI
import StreamGoKit

/// A title's page: artwork, facts, play/resume, watched, and its seasons, episodes or contents.
struct DetailsView: View {
    @EnvironmentObject var app: AppModel
    let item: Metadata
    @State private var full: Metadata?
    @State private var children: [Metadata] = []
    @State private var error: String?
    @State private var expanded = false

    private var shown: Metadata { full ?? item }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                header
                VStack(alignment: .leading, spacing: 16) {
                    buttons
                    if let tagline = shown.tagline, !tagline.isEmpty {
                        Text(tagline).font(.headline).foregroundStyle(.secondary)
                    }
                    if let summary = shown.summary, !summary.isEmpty {
                        Text(summary)
                            .lineLimit(expanded ? nil : 4)
                            .onTapGesture { withAnimation { expanded.toggle() } }
                            .accessibilityIdentifier("summary")
                    }
                    credits
                    if let error { Text(error).foregroundStyle(.red) }
                    contents
                }
                .padding(.horizontal)
            }
            .padding(.bottom, 32)
        }
        .background(AppBackground())
        .navigationTitle(shown.type == "episode" ? (shown.grandparentTitle ?? "") : "")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: app.watchVersion) { await load() }
    }

    // MARK: Parts

    private var header: some View {
        ZStack(alignment: .bottomLeading) {
            Color.clear
                .frame(height: 230)
                .overlay(RemoteImage(url: app.imageURL(shown.backdropPath ?? shown.thumb, width: 1280, height: 720)))
                .clipped()
                .overlay(LinearGradient(colors: [.clear, Theme.background.opacity(0.65), Theme.background], startPoint: .top, endPoint: .bottom))
            HStack(alignment: .bottom, spacing: 14) {
                Color.clear
                    .frame(width: 104, height: 156)
                    .overlay(RemoteImage(url: app.imageURL(shown.posterPath, width: 300, height: 450)))
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .shadow(radius: 8)
                VStack(alignment: .leading, spacing: 4) {
                    Text(shown.type == "episode" ? shown.title : shown.displayTitle)
                        .font(.title2.weight(.bold))
                        .lineLimit(3)
                        .accessibilityIdentifier("detailsTitle")
                    if shown.type == "episode" || shown.type == "season", let sub = shown.subtitle {
                        Text(shown.type == "season" ? (shown.parentTitle ?? "") + " · " + sub : sub)
                            .font(.subheadline).foregroundStyle(.secondary)
                    }
                    Text(shown.facts).font(.caption).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal)
        }
    }

    @ViewBuilder private var buttons: some View {
        HStack(spacing: 12) {
            if shown.isPlayable {
                Button {
                    app.play(shown, fromStart: false)
                } label: {
                    Label(shown.progress == nil ? "Play" : "Resume", systemImage: "play.fill").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .accessibilityIdentifier("playButton")
                if shown.progress != nil {
                    Button {
                        app.play(shown, fromStart: true)
                    } label: {
                        Image(systemName: "arrow.counterclockwise")
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.large)
                    .accessibilityLabel("Play from the start")
                }
            } else if let next = nextEpisode {
                Button {
                    app.play(next, fromStart: false)
                } label: {
                    Label("Play \(next.subtitle?.components(separatedBy: " — ").first ?? "next")", systemImage: "play.fill").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .accessibilityIdentifier("playButton")
            }
            if shown.type != "collection" {
                Button {
                    Task { await toggleWatched() }
                } label: {
                    Image(systemName: shown.isWatched ? "checkmark.circle.fill" : "checkmark.circle")
                }
                .buttonStyle(.bordered)
                .controlSize(.large)
                .accessibilityLabel(shown.isWatched ? "Mark as unwatched" : "Mark as watched")
                .accessibilityIdentifier("watchedButton")
            }
        }
    }

    @ViewBuilder private var credits: some View {
        VStack(alignment: .leading, spacing: 4) {
            if !shown.genres.isEmpty { fact("Genre", shown.genres.map(\.tag).joined(separator: ", ")) }
            if !shown.directors.isEmpty { fact("Director", shown.directors.map(\.tag).joined(separator: ", ")) }
            if !shown.roles.isEmpty { fact("Cast", shown.roles.prefix(8).map(\.tag).joined(separator: ", ")) }
            if let studio = shown.studio { fact("Studio", studio) }
        }
        .font(.caption)
    }

    private func fact(_ name: String, _ value: String) -> some View {
        (Text(name + "  ").foregroundColor(.secondary) + Text(value)).lineLimit(2)
    }

    @ViewBuilder private var contents: some View {
        switch shown.type {
        case "show":
            if !children.isEmpty {
                Text("Seasons").font(.title3.weight(.bold)).padding(.top, 6)
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: 12) {
                        ForEach(children) { season in
                            NavigationLink(value: Route.item(season)) { PosterCard(item: season, width: 110) }
                                .buttonStyle(.plain)
                                .accessibilityIdentifier("item-\(season.ratingKey)")
                        }
                    }
                }
            }
        case "season":
            if !children.isEmpty {
                Text("Episodes").font(.title3.weight(.bold)).padding(.top, 6)
                LazyVStack(spacing: 14) {
                    ForEach(children) { ep in EpisodeRow(episode: ep) }
                }
            }
        case "collection":
            LazyVGrid(columns: LibraryGridView.columns, alignment: .leading, spacing: 18) {
                ForEach(children) { m in
                    NavigationLink(value: Route.item(m)) { PosterCard(item: m) }.buttonStyle(.plain)
                }
            }
        default:
            EmptyView()
        }
    }

    /// A show or season's first episode not yet watched (or part-watched).
    private var nextEpisode: Metadata? {
        guard shown.type == "season" else { return nil }
        return children.first { $0.progress != nil } ?? children.first { !$0.isWatched }
    }

    // MARK: Loading

    private func load() async {
        guard let server = app.server else { return }
        do {
            if let m = try await app.client.metadata(server, ratingKey: item.ratingKey) { full = m }
            switch (full ?? item).type {
            case "show", "season": children = try await app.client.children(server, ratingKey: item.ratingKey)
            case "collection": children = try await app.client.collectionItems(server, ratingKey: item.ratingKey)
            default: children = []
            }
            error = nil
        } catch {
            self.error = "Couldn't load this title: \(error.localizedDescription)"
        }
    }

    private func toggleWatched() async {
        guard let server = app.server else { return }
        do {
            try await app.client.scrobble(server, ratingKey: shown.ratingKey, watched: !shown.isWatched)
            app.watchChanged()
        } catch {
            self.error = "Couldn't update watched status: \(error.localizedDescription)"
        }
    }
}

/// An episode in a season: picture, number and name, length, summary; tap to play.
struct EpisodeRow: View {
    @EnvironmentObject var app: AppModel
    let episode: Metadata

    var body: some View {
        Button {
            app.play(episode)
        } label: {
            HStack(alignment: .top, spacing: 12) {
                Color.clear
                    .frame(width: 150, height: 84)
                    .overlay(RemoteImage(url: app.imageURL(episode.thumb, width: 300, height: 169)))
                    .overlay(alignment: .bottom) { if let p = episode.progress { ProgressStrip(value: p) } }
                    .overlay(alignment: .topTrailing) { if episode.isWatched { WatchedTick().padding(4) } }
                    .overlay(Image(systemName: "play.circle.fill").font(.title).foregroundStyle(.white.opacity(0.85)))
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                VStack(alignment: .leading, spacing: 3) {
                    Text("\(episode.index.map { "\($0). " } ?? "")\(episode.title)").font(.subheadline.weight(.semibold)).lineLimit(2)
                    if let r = episode.runtime { Text(r).font(.caption).foregroundStyle(.secondary) }
                    if let s = episode.summary { Text(s).font(.caption).foregroundStyle(.secondary).lineLimit(2) }
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("episode-\(episode.ratingKey)")
    }
}
