import SwiftUI
import AVFoundation
import CoreImage.CIFilterBuiltins
import StreamGoKit

/// StreamGo for Apple TV. Shares the iPhone app's state (AppModel), artwork loading, themes and
/// player logic; the screens here are made for the Siri Remote: focus, big type, rows.
@main
struct StreamGoTVApp: App {
    @StateObject private var app = AppModel()

    init() {
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            TVRootView().environmentObject(app)
        }
    }
}

struct TVRootView: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        Group {
            switch app.phase {
            case .signedOut: TVSignInView()
            case .pickServer: TVServerPickerView()
            case .ready: TVMainView()
            }
        }
        .overlay(alignment: .bottomLeading) {
            if ProcessInfo.processInfo.arguments.contains("-StreamGoFrameMonitor") {
                FrameProbe().frame(width: 4, height: 4).allowsHitTesting(false)
            }
        }
        .id(app.themeId)
        .preferredColorScheme(Theme.current.dark ? .dark : .light)
        .tint(Theme.accent)
        .task { await app.checkForUpdate() }
        .fullScreenCover(item: $app.playing) { request in
            TVPlayerScreen(request: request, app: app).environmentObject(app)
        }
    }
}

struct TVMainView: View {
    var body: some View {
        TabView {
            TVHomeView().tabItem { Label("Home", systemImage: "house.fill") }
            TVLibrariesView().tabItem { Label("Library", systemImage: "rectangle.stack.fill") }
            SearchView().tabItem { Label("Search", systemImage: "magnifyingglass") }
            TVSettingsView().tabItem { Label("Settings", systemImage: "gearshape.fill") }
        }
    }
}

/// A QR code for [text], sharp at any size.
struct QRCode: View {
    let text: String
    var body: some View {
        if let image = Self.make(text) {
            Image(uiImage: image).interpolation(.none).resizable().scaledToFit()
        }
    }

    static func make(_ text: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage?.transformed(by: CGAffineTransform(scaleX: 12, y: 12)),
              let cg = CIContext().createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: cg)
    }
}

/// The plex.tv/link code, and a QR code that signs in from a phone.
struct TVSignInView: View {
    @EnvironmentObject var app: AppModel
    @State private var pin: Pin?
    @State private var error: String?
    @State private var attempt = 0

    var body: some View {
        ZStack {
            AppBackground()
            HStack(spacing: 120) {
                VStack(alignment: .leading, spacing: 28) {
                    Logo(size: 76)
                    Text("Sign in with your Plex account").font(.title2.weight(.bold))
                    if let pin {
                        Text("On your phone or computer, go to").foregroundStyle(.secondary)
                        Text("plex.tv/link").font(.title.weight(.bold)).foregroundStyle(Theme.accent)
                        Text("and enter this code:").foregroundStyle(.secondary)
                        Text(pin.code)
                            .font(.system(size: 110, weight: .heavy, design: .rounded))
                            .kerning(10)
                            .accessibilityIdentifier("pinCode")
                        Text("Waiting for you to sign in…").foregroundStyle(.secondary)
                    } else if let error {
                        Text(error).foregroundStyle(.secondary)
                        Button("Try again") { attempt += 1 }
                    } else {
                        ProgressView()
                    }
                }
                if let pin {
                    VStack(spacing: 18) {
                        QRCode(text: app.client.authURL(pin).absoluteString)
                            .frame(width: 360, height: 360)
                            .padding(20)
                            .background(Color.white, in: RoundedRectangle(cornerRadius: 24))
                        Text("Or scan to sign in on your phone").foregroundStyle(.secondary)
                    }
                }
            }
            .padding(80)
        }
        .task(id: attempt) { await signIn() }
    }

    private func signIn() async {
        error = nil
        pin = nil
        do {
            let created = try await app.client.createPin()
            pin = created
            for _ in 0..<450 {
                try await Task.sleep(nanoseconds: 2_000_000_000)
                if let token = try await app.client.checkPin(created.id).authToken {
                    app.signedIn(token: token)
                    return
                }
            }
            pin = nil
            error = "The code has expired."
        } catch is CancellationError {
        } catch {
            pin = nil
            self.error = "Couldn't reach plex.tv: \(error.localizedDescription)"
        }
    }
}

struct TVServerPickerView: View {
    @EnvironmentObject var app: AppModel
    @State private var servers: [PlexResource] = []
    @State private var loading = true
    @State private var connecting: String?
    @State private var error: String?

    var body: some View {
        NavigationStack {
            List {
                if loading { ProgressView() }
                ForEach(servers) { s in
                    Button {
                        Task { await connect(s) }
                    } label: {
                        HStack(spacing: 24) {
                            Image(systemName: "server.rack").foregroundStyle(Theme.accent)
                            VStack(alignment: .leading) {
                                Text(s.name).font(.headline)
                                Text(s.owned ? "Your server" : "Shared with you").font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if connecting == s.id { ProgressView() }
                        }
                    }
                }
                if let error { Text(error).foregroundStyle(.red) }
                Button("Sign out") { app.signOut() }
            }
            .navigationTitle("Choose a server")
            .background(AppBackground())
            .task { await load() }
        }
    }

    private func load() async {
        guard let token = app.userToken else { return }
        loading = true
        defer { loading = false }
        do {
            servers = try await app.client.servers(userToken: token)
            if servers.count == 1 { await connect(servers[0]) }
        } catch {
            self.error = "Couldn't load your servers: \(error.localizedDescription)"
        }
    }

    private func connect(_ s: PlexResource) async {
        guard let userToken = app.userToken else { return }
        connecting = s.id
        defer { connecting = nil }
        if let uri = await app.client.pickConnection(s) {
            app.choose(PlexServer(uri: uri, token: s.accessToken ?? userToken, clientId: app.client.clientId, name: s.name, id: s.clientIdentifier))
        } else {
            error = "\(s.name) didn't answer on any of its addresses. Is it running?"
        }
    }
}
