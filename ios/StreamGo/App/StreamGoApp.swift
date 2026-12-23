import SwiftUI
import AVFoundation

@main
struct StreamGoApp: App {
    @StateObject private var app = AppModel()

    init() {
        // Sound plays with the ring/silent switch on silent, like any video app.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
        }
    }
}

struct RootView: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        Group {
            switch app.phase {
            case .signedOut: SignInView()
            case .pickServer: ServerPickerView()
            case .ready: MainTabView()
            }
        }
        .overlay(alignment: .bottomLeading) {
            if ProcessInfo.processInfo.arguments.contains("-StreamGoFrameMonitor") {
                FrameProbe().frame(width: 4, height: 4).allowsHitTesting(false)
            }
        }
        // A new theme redraws everything in its colours.
        .id(app.themeId)
        .preferredColorScheme(Theme.current.dark ? .dark : .light)
        .tint(Theme.accent)
        .task { await app.checkForUpdate() }
        .fullScreenCover(item: $app.playing) { request in
            PlayerScreen(request: request, app: app)
                .environmentObject(app)
        }
    }
}

struct MainTabView: View {
    var body: some View {
        TabView {
            HomeView().tabItem { Label("Home", systemImage: "house.fill") }
            LibrariesView().tabItem { Label("Library", systemImage: "rectangle.stack.fill") }
            SearchView().tabItem { Label("Search", systemImage: "magnifyingglass") }
            SettingsView().tabItem { Label("Settings", systemImage: "gearshape.fill") }
        }
    }
}
