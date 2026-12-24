import AVKit
import SwiftUI
import StreamGoKit

/// A title's page: artwork behind, facts, Play/Resume, watched, and seasons or episodes.
/// (Named as on iPhone, so the shared routes open it.)
struct DetailsView: View {
    @EnvironmentObject var app: AppModel
    let item: Metadata
    @State private var full: Metadata?
    @State private var children: [Metadata] = []
    @State private var error: String?

    private var shown: Metadata { full ?? item }

    var body: some View {
        ZStack {
            AppBackground()
            Color.clear
                .overlay(RemoteImage(url: app.imageURL(shown.backdropPath ?? shown.thumb, width: 1920, height: 1080)))
                .overlay(LinearGradient(colors: [Theme.background.opacity(0.35), Theme.background.opacity(0.85), Theme.background],
                                        startPoint: .top, endPoint: .bottom))
                .ignoresSafeArea()
            ScrollView {
                VStack(alignment: .leading, spacing: 30) {
                    HStack(alignment: .top, spacing: 50) {
                        Color.clear
                            .frame(width: 300, height: 450)
                            .overlay(RemoteImage(url: app.imageURL(shown.posterPath, width: 600, height: 900)))
                            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        VStack(alignment: .leading, spacing: 18) {
                            Text(shown.type == "episode" ? (shown.grandparentTitle ?? shown.title) : shown.displayTitle)
                                .font(.title.weight(.bold))
                                .accessibilityIdentifier("detailsTitle")
                            if shown.type == "episode" || shown.type == "season", let sub = shown.subtitle {
                                Text(sub).font(.headline).foregroundStyle(.secondary)
                            }
                            Text(shown.facts).foregroundStyle(.secondary)
                            if let summary = shown.summary, !summary.isEmpty {
                                Text(summary).lineLimit(5).frame(maxWidth: 1100, alignment: .leading)
                            }
                            buttons
                            if !shown.genres.isEmpty || !shown.roles.isEmpty {
                                Text((shown.genres.map(\.tag) + shown.roles.prefix(6).map(\.tag)).joined(separator: " · "))
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                            if let error { Text(error).foregroundStyle(.red) }
                        }
                    }
                    .padding(.horizontal, 80)
                    .padding(.top, 40)
                    contents
                }
                .padding(.bottom, 60)
            }
        }
        .task(id: app.watchVersion) { await load() }
    }

    @ViewBuilder private var buttons: some View {
        HStack(spacing: 30) {
            if shown.isPlayable {
                Button { app.play(shown) } label: {
                    Label(shown.progress == nil ? "Play" : "Resume", systemImage: "play.fill")
                }
                .accessibilityIdentifier("playButton")
                if shown.progress != nil {
                    Button { app.play(shown, fromStart: true) } label: { Label("From the start", systemImage: "arrow.counterclockwise") }
                }
            } else if let next = nextEpisode {
                Button { app.play(next) } label: {
                    Label("Play \(next.subtitle?.components(separatedBy: " — ").first ?? "next")", systemImage: "play.fill")
                }
                .accessibilityIdentifier("playButton")
            }
            if shown.type != "collection" {
                Button {
                    Task { await toggleWatched() }
                } label: {
                    Label(shown.isWatched ? "Watched" : "Mark watched", systemImage: shown.isWatched ? "checkmark.circle.fill" : "checkmark.circle")
                }
                .accessibilityIdentifier("watchedButton")
            }
        }
    }

    @ViewBuilder private var contents: some View {
        switch shown.type {
        case "show":
            if !children.isEmpty {
                TVShelf("Seasons") { ForEach(children) { TVPoster(item: $0, width: 200) } }
            }
        case "season":
            if !children.isEmpty {
                TVShelf("Episodes") {
                    ForEach(children) { ep in TVWideCard(item: ep, width: 400) { app.play(ep) } }
                }
            }
        case "collection":
            LazyVGrid(columns: LibraryGridView.columns, alignment: .leading, spacing: 50) {
                ForEach(children) { TVPoster(item: $0) }
            }
            .padding(.horizontal, 80)
        default:
            EmptyView()
        }
    }

    private var nextEpisode: Metadata? {
        guard shown.type == "season" else { return nil }
        return children.first { $0.progress != nil } ?? children.first { !$0.isWatched }
    }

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
        try? await app.client.scrobble(server, ratingKey: shown.ratingKey, watched: !shown.isWatched)
        app.watchChanged()
    }
}

/// Apple TV's own player (swipe and click to scrub, audio and subtitles in its menus) around
/// StreamGo's player logic: the same choices, fallbacks, resume and reporting as on iPhone.
struct TVPlayerScreen: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    @StateObject private var model: PlayerModel

    init(request: PlayRequest, app: AppModel) {
        _model = StateObject(wrappedValue: PlayerModel(app: app, request: request))
    }

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Color.black.ignoresSafeArea()
            SystemPlayer(model: model).ignoresSafeArea()
            if app.showPlaybackInfo && !model.stats.isEmpty {
                Text(model.stats)
                    .font(.caption2.monospaced())
                    .foregroundStyle(.white)
                    .padding(16)
                    .background(Color.black.opacity(0.6), in: RoundedRectangle(cornerRadius: 12))
                    .padding(60)
                    .allowsHitTesting(false)
            }
            if app.isUITest {
                PlaybackProbe().frame(width: 4, height: 4).allowsHitTesting(false)
            }
            if let error = model.error {
                VStack(spacing: 30) {
                    Text(error).multilineTextAlignment(.center).foregroundStyle(.white)
                    Button("Close") { close() }
                }
                .padding(60)
                .background(Color.black.opacity(0.85), in: RoundedRectangle(cornerRadius: 24))
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .task { await model.start() }
        .onChange(of: model.finished) { done in if done { close() } }
        .onExitCommand { close() }
        .onDisappear { model.stop() }
    }

    private func close() {
        model.stop()
        dismiss()
    }
}

/// AVPlayerViewController showing the model's player, with "Next episode" when there is one.
struct SystemPlayer: UIViewControllerRepresentable {
    @ObservedObject var model: PlayerModel

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let controller = AVPlayerViewController()
        controller.player = model.player
        controller.showsPlaybackControls = true
        return controller
    }

    func updateUIViewController(_ controller: AVPlayerViewController, context: Context) {
        if controller.player !== model.player { controller.player = model.player }
        var info: [AVMetadataItem] = []
        func add(_ id: AVMetadataIdentifier, _ value: String) {
            let item = AVMutableMetadataItem()
            item.identifier = id
            item.value = value as NSString
            item.extendedLanguageTag = "und"
            info.append(item)
        }
        add(.commonIdentifierTitle, model.item.displayTitle)
        if let sub = model.item.subtitle { add(.iTunesMetadataTrackSubTitle, sub) }
        model.player.currentItem?.externalMetadata = info
        if let next = model.next {
            let action = UIAction(title: "Next episode", image: UIImage(systemName: "forward.end.fill")) { _ in
                model.switchTo(next)
            }
            controller.contextualActions = [action]
        } else {
            controller.contextualActions = []
        }
    }
}
