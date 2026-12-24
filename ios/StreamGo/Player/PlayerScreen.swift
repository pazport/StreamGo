import AVFoundation
import AVKit
import SwiftUI
import StreamGoKit

/// The video, full screen, with StreamGo's controls: tap to show them; they hide after 3 s.
struct PlayerScreen: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    @StateObject private var model: PlayerModel
    @State private var controlsShown = true
    @State private var poke = 0

    init(request: PlayRequest, app: AppModel) {
        _model = StateObject(wrappedValue: PlayerModel(app: app, request: request))
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VideoSurface(player: model.player)
                .ignoresSafeArea()
                .accessibilityIdentifier("videoSurface")
            if model.loading && model.error == nil {
                ProgressView().controlSize(.large).tint(.white)
            }
            Color.clear
                .contentShape(Rectangle())
                .ignoresSafeArea()
                .onTapGesture { withAnimation(.easeInOut(duration: 0.2)) { controlsShown.toggle() }; poke += 1 }
            if controlsShown {
                PlayerControls(model: model, close: close, poke: { poke += 1 })
                    .transition(.opacity)
            }
            if app.showPlaybackInfo && !model.stats.isEmpty {
                VStack {
                    HStack {
                        Spacer()
                        Text(model.stats)
                            .font(.caption2.monospaced())
                            .foregroundStyle(.white)
                            .padding(8)
                            .background(Color.black.opacity(0.6), in: RoundedRectangle(cornerRadius: 8))
                            .accessibilityIdentifier("playbackStats")
                    }
                    Spacer()
                }
                .padding(.top, 70)
                .padding(.trailing, 12)
                .allowsHitTesting(false)
            }
            if app.isUITest {
                PlaybackProbe().frame(width: 4, height: 4).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                    .allowsHitTesting(false)
            }
            if let error = model.error {
                VStack(spacing: 16) {
                    Text(error).multilineTextAlignment(.center).foregroundStyle(.white)
                    Button("Close", action: close).buttonStyle(.borderedProminent)
                }
                .padding(24)
                .background(Color.black.opacity(0.8), in: RoundedRectangle(cornerRadius: 16))
            }
        }
        .statusBarHidden(!controlsShown)
        .persistentSystemOverlays(.hidden)
        .task { await model.start() }
        // Hide the controls 3 s after the last touch, unless paused or something is open.
        .task(id: HideKey(poke: poke, shown: controlsShown, paused: model.paused, scrubbing: model.scrubbing)) {
            guard controlsShown, !model.paused, !model.scrubbing else { return }
            // Kept up for VoiceOver (buttons shouldn't vanish while you find them) and for the
            // UI tests, whose taps are slower than 3 s.
            guard !UIAccessibility.isVoiceOverRunning, !app.isUITest else { return }
            do { try await Task.sleep(nanoseconds: 3_000_000_000) } catch { return }
            withAnimation(.easeInOut(duration: 0.3)) { controlsShown = false }
        }
        .onChange(of: model.finished) { done in if done { close() } }
        .onDisappear { model.stop() }
    }

    private func close() {
        model.stop()
        dismiss()
    }

    private struct HideKey: Equatable {
        let poke: Int, shown: Bool, paused: Bool, scrubbing: Bool
    }
}

struct PlayerControls: View {
    @ObservedObject var model: PlayerModel
    let close: () -> Void
    let poke: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            // Top: close, title, tracks.
            HStack(alignment: .top, spacing: 14) {
                Button(action: close) {
                    Image(systemName: "xmark").font(.title3.weight(.semibold)).frame(width: 44, height: 44)
                }
                .accessibilityLabel("Close")
                .accessibilityIdentifier("closePlayer")
                VStack(alignment: .leading, spacing: 2) {
                    Text(model.item.displayTitle).font(.headline).lineLimit(1)
                    if model.item.type == "episode", let sub = model.item.subtitle {
                        Text(sub).font(.caption).foregroundStyle(.white.opacity(0.75)).lineLimit(1)
                    }
                }
                .padding(.top, 10)
                Spacer()
                tracksMenu
            }
            .padding(.horizontal)
            .padding(.top, 8)
            .background(LinearGradient(colors: [.black.opacity(0.75), .clear], startPoint: .top, endPoint: .bottom).ignoresSafeArea())

            Spacer()

            // Middle: back 10 s, play/pause, on 30 s.
            HStack(spacing: 56) {
                Button { model.skip(-10); poke() } label: { Image(systemName: "gobackward.10").font(.system(size: 30)) }
                    .accessibilityLabel("Back 10 seconds")
                Button { model.togglePause(); poke() } label: {
                    Image(systemName: model.paused ? "play.fill" : "pause.fill").font(.system(size: 46))
                }
                .accessibilityLabel(model.paused ? "Play" : "Pause")
                .accessibilityIdentifier("playPause")
                Button { model.skip(30); poke() } label: { Image(systemName: "goforward.30").font(.system(size: 30)) }
                    .accessibilityLabel("On 30 seconds")
            }

            Spacer()

            // Bottom: progress, times, next episode.
            VStack(spacing: 6) {
                Slider(value: $model.position, in: 0...max(model.duration, 1), onEditingChanged: { editing in
                    model.scrubbing = editing
                    if !editing { model.seek(to: model.position) }
                    poke()
                })
                .accessibilityIdentifier("scrubber")
                HStack {
                    Text(Format.clock(seconds: model.position))
                    Spacer()
                    if let next = model.next {
                        Button { model.switchTo(next) } label: {
                            Label("Next episode", systemImage: "forward.end.fill").font(.caption.weight(.semibold))
                        }
                        .accessibilityIdentifier("nextEpisode")
                    }
                    Spacer()
                    Text("-" + Format.clock(seconds: max(0, model.duration - model.position)))
                }
                .font(.caption.monospacedDigit())
            }
            .padding(.horizontal)
            .padding(.bottom, 10)
            .background(LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .top, endPoint: .bottom).ignoresSafeArea())
        }
        .foregroundStyle(.white)
        .buttonStyle(.plain)
    }

    @ViewBuilder private var tracksMenu: some View {
        if model.audioOptions.count > 1 || !model.subtitleOptions.isEmpty {
            Menu {
                if model.audioOptions.count > 1 {
                    Section("Audio") {
                        ForEach(model.audioOptions, id: \.self) { opt in
                            Button { model.select(opt, audio: true) } label: {
                                if model.selected(audio: true) == opt { Label(opt.displayName, systemImage: "checkmark") } else { Text(opt.displayName) }
                            }
                        }
                    }
                }
                if !model.subtitleOptions.isEmpty {
                    Section("Subtitles") {
                        Button { model.select(nil, audio: false) } label: {
                            if model.selected(audio: false) == nil { Label("Off", systemImage: "checkmark") } else { Text("Off") }
                        }
                        ForEach(model.subtitleOptions, id: \.self) { opt in
                            Button { model.select(opt, audio: false) } label: {
                                if model.selected(audio: false) == opt { Label(opt.displayName, systemImage: "checkmark") } else { Text(opt.displayName) }
                            }
                        }
                    }
                }
            } label: {
                Image(systemName: "captions.bubble").font(.title3).frame(width: 44, height: 44)
            }
            .accessibilityLabel("Audio and subtitles")
        }
    }
}

/// Draws the video: a plain AVPlayerLayer (with Picture in Picture-free, battery-friendly output).
struct VideoSurface: UIViewRepresentable {
    let player: AVPlayer

    final class LayerView: UIView {
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
    }

    func makeUIView(context: Context) -> LayerView {
        let view = LayerView()
        view.backgroundColor = .black
        view.playerLayer.videoGravity = .resizeAspect
        view.playerLayer.player = player
        return view
    }

    func updateUIView(_ view: LayerView, context: Context) {
        if view.playerLayer.player !== player { view.playerLayer.player = player }
    }
}
