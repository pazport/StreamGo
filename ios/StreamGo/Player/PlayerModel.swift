import AVFoundation
import SwiftUI
import StreamGoKit

/// Plays one title: picks how (original file, repackaged or converted), moves on to the next
/// way if one fails or never starts, resumes where you left off, and keeps the server told.
@MainActor
final class PlayerModel: ObservableObject {
    let app: AppModel
    let player = AVPlayer()

    @Published var item: Metadata
    @Published private(set) var mode: PlaybackMode = .direct
    @Published private(set) var loading = true
    @Published private(set) var paused = false
    @Published var position: Double = 0
    @Published private(set) var duration: Double = 0
    @Published private(set) var buffered: Double = 0
    @Published var scrubbing = false
    @Published private(set) var error: String?
    @Published private(set) var stats = ""
    @Published private(set) var audioOptions: [AVMediaSelectionOption] = []
    @Published private(set) var subtitleOptions: [AVMediaSelectionOption] = []
    @Published private(set) var next: Metadata?
    /// Set when playback has ended and there's nothing to play next: the screen closes.
    @Published private(set) var finished = false

    private let fromStart: Bool
    private var session = UUID().uuidString
    private var startAtMs = 0
    private var statusObservation: NSKeyValueObservation?
    private var timeObserver: Any?
    private var endObserver: NSObjectProtocol?
    private var lastReport = Date.distantPast
    private var loadingSince = Date()
    private var stopped = false
    private var audioGroup: AVMediaSelectionGroup?
    private var subtitleGroup: AVMediaSelectionGroup?
    /// Downloads original files over several connections (Settings > Connections).
    private var loader: ParallelLoader?
    /// The parallel download didn't work for this title: the player fetches the file itself.
    private var parallelFailed = false
    private var speedBytes: Int64 = 0
    private var speedAt = Date()
    private var speedMbps = 0.0

    init(app: AppModel, request: PlayRequest) {
        self.app = app
        item = request.item
        fromStart = request.fromStart
        player.allowsExternalPlayback = true
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 2), queue: .main) { [weak self] _ in
            Task { @MainActor in self?.tick() }
        }
    }

    var server: PlexServer? { app.server }

    // MARK: Starting

    func start() async {
        guard let server else { return }
        if let full = try? await app.client.metadata(server, ratingKey: item.ratingKey) { item = full }
        startAtMs = fromStart ? 0 : (item.viewOffset ?? 0)
        if let d = item.duration { duration = Double(d) / 1000 }
        mode = PlaybackDecision.mode(for: item, caps: AppModel.caps, maxKbps: app.maxKbps)
        play(at: startAtMs)
        await findNext()
    }

    private func url(for mode: PlaybackMode) -> URL? {
        guard let server else { return nil }
        switch mode {
        case .direct:
            guard let part = item.media.first?.parts.first else { return nil }
            return app.client.directURL(server, part: part)
        case .remux, .convert:
            return app.client.streamURL(server, item: item, mode: mode, offsetMs: 0, session: session)
        }
    }

    private func play(at ms: Int) {
        error = nil
        guard let url = url(for: mode) else { return fallBack(reason: "no file to play") }
        loading = true
        loadingSince = Date()
        loader?.cancelAll()
        loader = nil
        let asset: AVURLAsset
        if case .direct = mode, app.connections > 1, !parallelFailed, let custom = ParallelLoader.playerURL(for: url) {
            let parallel = ParallelLoader(url: url, connections: app.connections, chunkSize: app.chunkSize, perRequest: app.loaderCap)
            asset = AVURLAsset(url: custom)
            asset.resourceLoader.setDelegate(parallel, queue: parallel.queue)
            loader = parallel
            speedBytes = 0
            speedAt = Date()
        } else {
            asset = AVURLAsset(url: url)
        }
        let playerItem = AVPlayerItem(asset: asset)
        // Load well ahead: smoother on Wi-Fi that comes and goes.
        playerItem.preferredForwardBufferDuration = 60
        statusObservation = playerItem.observe(\.status, options: [.new]) { [weak self] observed, _ in
            let status = observed.status
            Task { @MainActor in self?.statusChanged(status, item: observed, seekTo: ms) }
        }
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        endObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: playerItem, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.ended() }
        }
        player.replaceCurrentItem(with: playerItem)
        player.play()
    }

    private func statusChanged(_ status: AVPlayerItem.Status, item playerItem: AVPlayerItem, seekTo ms: Int) {
        switch status {
        case .readyToPlay:
            if ms > 0 {
                player.seek(to: CMTime(value: CMTimeValue(ms), timescale: 1000), toleranceBefore: .zero, toleranceAfter: .zero)
            }
            let seconds = playerItem.duration.seconds
            if seconds.isFinite && seconds > 0 { duration = seconds }
            Task { await loadOptions(playerItem) }
        case .failed:
            let reason = playerItem.error?.localizedDescription ?? "couldn't play"
            fallBack(reason: reason)
        default:
            break
        }
    }

    /// The next way to play it, from where it got to.
    private func fallBack(reason: String) {
        let at = Int(max(position, Double(startAtMs) / 1000) * 1000)
        // The parallel download failed: first the same file, fetched by the player itself.
        if case .direct = mode, loader != nil, !parallelFailed {
            parallelFailed = true
            return play(at: at)
        }
        if let next = PlaybackDecision.next(after: mode, maxKbps: app.maxKbps) {
            if case .direct = mode {} else if let server { let old = session; Task { await app.client.stopStream(server, session: old) } }
            session = UUID().uuidString
            mode = next
            play(at: at)
        } else {
            loading = false
            error = "This video can't be played (\(reason))."
        }
    }

    // MARK: While playing

    private func tick() {
        guard let current = player.currentItem else { return }
        let waiting = player.timeControlStatus == .waitingToPlayAtSpecifiedRate
        let playing = player.timeControlStatus == .playing
        paused = player.timeControlStatus == .paused
        if playing { loading = false }
        else if waiting { if !loading { loadingSince = Date() }; loading = true }
        // Never started in 25 s (a file this device chokes on): the next way.
        if loading && position < 1 && Date().timeIntervalSince(loadingSince) > 25 && current.status != .failed {
            return fallBack(reason: "didn't start")
        }
        if !scrubbing {
            let t = player.currentTime().seconds
            if t.isFinite { position = t }
        }
        if let range = current.loadedTimeRanges.last?.timeRangeValue {
            buffered = max(0, range.end.seconds - position)
        }
        updateStats(current)
        if Date().timeIntervalSince(lastReport) >= 10, !loading {
            lastReport = Date()
            report(paused ? "paused" : "playing")
        }
    }

    private func updateStats(_ current: AVPlayerItem) {
        guard app.showPlaybackInfo else { return }
        let event = current.accessLog()?.events.last
        let dropped = max(0, event?.numberOfDroppedVideoFrames ?? 0)
        let kbps = Int((event?.indicatedBitrate ?? 0) / 1000)
        let speed = Int((event?.observedBitrate ?? 0) / 1000)
        let size = current.presentationSize
        var lines = [
            mode.label,
            "Position \(Format.clock(seconds: position)) of \(Format.clock(seconds: duration)) · buffered \(Int(buffered))s",
            "Dropped frames: \(dropped)",
        ]
        if size.width > 0 { lines.append("\(Int(size.width))×\(Int(size.height))" + (kbps > 0 ? " · \(kbps) kbps" : "")) }
        if let loader {
            // Download speed over the last few seconds, from the parallel reader.
            let now = Date()
            if now.timeIntervalSince(speedAt) >= 2 {
                let bytes = loader.reader.bytesReceived
                speedMbps = Double(bytes - speedBytes) * 8 / now.timeIntervalSince(speedAt) / 1_000_000
                speedBytes = bytes
                speedAt = now
            }
            lines.append("Connections: \(loader.reader.connections) parallel (\(loader.reader.busyConnections) busy) · " + String(format: "%.1f Mbps", speedMbps))
        } else if case .direct = mode {
            lines.append("Connections: 1 (the player's own)")
        }
        if speed > 0 { lines.append("Download \(speed / 1000) Mbps") }
        lines.append(loading ? "Loading" : (paused ? "Paused" : "Playing"))
        // For the UI tests: the numbers, easy to read back.
        lines.append("pos=\(Int(position)) dropped=\(dropped) state=\(loading ? "loading" : (paused ? "paused" : "playing"))")
        stats = lines.joined(separator: "\n")
        PlaybackStatsStore.latest = stats
    }

    private func report(_ state: String) {
        guard let server else { return }
        let item = self.item
        let time = Int(position * 1000)
        let total = Int(duration * 1000)
        Task { await app.client.timeline(server, item: item, state: state, timeMs: time, durationMs: total) }
    }

    private func loadOptions(_ playerItem: AVPlayerItem) async {
        let asset = playerItem.asset
        audioGroup = try? await asset.loadMediaSelectionGroup(for: .audible)
        subtitleGroup = try? await asset.loadMediaSelectionGroup(for: .legible)
        audioOptions = audioGroup?.options ?? []
        subtitleOptions = subtitleGroup?.options ?? []
    }

    private func findNext() async {
        guard item.type == "episode", let server, let season = item.parentRatingKey,
              let episodes = try? await app.client.children(server, ratingKey: season),
              let i = episodes.firstIndex(where: { $0.ratingKey == item.ratingKey }), i + 1 < episodes.count else { return }
        next = episodes[i + 1]
    }

    private func ended() {
        report("stopped")
        app.watchChanged()
        if app.autoPlayNext, let next {
            switchTo(next)
        } else {
            finished = true
        }
    }

    // MARK: Controls

    func togglePause() {
        if player.timeControlStatus == .paused { player.play() } else { player.pause() }
    }

    func skip(_ seconds: Double) {
        seek(to: position + seconds)
    }

    func seek(to seconds: Double) {
        let target = min(max(0, seconds), max(0, duration - 1))
        position = target
        player.seek(to: CMTime(seconds: target, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
    }

    func select(_ option: AVMediaSelectionOption?, audio: Bool) {
        guard let current = player.currentItem, let group = audio ? audioGroup : subtitleGroup else { return }
        current.select(option, in: group)
        objectWillChange.send()
    }

    func selected(audio: Bool) -> AVMediaSelectionOption? {
        guard let current = player.currentItem, let group = audio ? audioGroup : subtitleGroup else { return nil }
        return current.currentMediaSelection.selectedMediaOption(in: group)
    }

    /// Plays [episode] in this same player.
    func switchTo(_ episode: Metadata) {
        report("stopped")
        if case .direct = mode {} else if let server { let old = session; Task { await app.client.stopStream(server, session: old) } }
        session = UUID().uuidString
        item = episode
        next = nil
        position = 0
        parallelFailed = false
        Task {
            guard let server else { return }
            if let full = try? await app.client.metadata(server, ratingKey: episode.ratingKey) { item = full }
            startAtMs = 0
            if let d = item.duration { duration = Double(d) / 1000 }
            mode = PlaybackDecision.mode(for: item, caps: AppModel.caps, maxKbps: app.maxKbps)
            play(at: 0)
            await findNext()
        }
    }

    /// Leaving the player: tell the server where it stopped and stop any conversion.
    func stop() {
        guard !stopped else { return }
        stopped = true
        report("stopped")
        player.pause()
        loader?.cancelAll()
        if case .direct = mode {} else if let server { let s = session; Task { await app.client.stopStream(server, session: s) } }
        if let timeObserver { player.removeTimeObserver(timeObserver) }
        timeObserver = nil
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        statusObservation = nil
        player.replaceCurrentItem(with: nil)
        app.watchChanged()
    }
}
