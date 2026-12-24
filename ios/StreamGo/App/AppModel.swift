import SwiftUI
import AVFoundation
import VideoToolbox
import StreamGoKit

/// What to play, opened full screen over the app.
struct PlayRequest: Identifiable {
    let id = UUID()
    let item: Metadata
    let fromStart: Bool
}

/// The app's state: who's signed in, which server, settings, and what's playing.
@MainActor
final class AppModel: ObservableObject {
    enum Phase { case signedOut, pickServer, ready }

    @Published var phase: Phase = .signedOut
    @Published private(set) var server: PlexServer?
    @Published private(set) var userToken: String?
    /// Bumped after playback or marking watched: screens reload their progress and ticks.
    @Published var watchVersion = 0
    @Published var playing: PlayRequest?
    /// The quality picked in Settings: 0 = original.
    @Published var maxKbps: Int { didSet { UserDefaults.standard.set(maxKbps, forKey: "maxKbps") } }
    /// Shows playback details (mode, position, dropped frames) over the video.
    @Published var showPlaybackInfo: Bool { didSet { UserDefaults.standard.set(showPlaybackInfo, forKey: "playbackInfo") } }
    @Published var autoPlayNext: Bool { didSet { UserDefaults.standard.set(autoPlayNext, forKey: "autoPlayNext") } }
    /// The look picked in Settings (see Themes).
    @Published var themeId: String {
        didSet {
            UserDefaults.standard.set(themeId, forKey: "theme")
            Theme.current = Themes.byId(themeId)
        }
    }
    /// A newer iPhone version that's out, from the AltStore source on the latest release.
    @Published var update: AltStoreSource.Version?
    @Published var updateChecked: Date?
    @Published var updateError: String?

    /// Connections used at once for original files (1 = the player fetches them itself).
    @Published var connections: Int { didSet { UserDefaults.standard.set(connections, forKey: "connections") } }
    /// Size of each piece fetched, and most bytes handed to the player per request (the tests
    /// make these small, to exercise many pieces and requests).
    let chunkSize: Int64
    let loaderCap: Int64

    let client: PlexClient
    /// Started by the UI tests against the fake server (see ios/TestServer).
    let isUITest: Bool

    init() {
        let defaults = UserDefaults.standard
        let clientId: String
        if let saved = defaults.string(forKey: "clientId") {
            clientId = saved
        } else {
            clientId = UUID().uuidString
            defaults.set(clientId, forKey: "clientId")
        }
        client = PlexClient(clientId: clientId)
        client.version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
        client.platformVersion = UIDevice.current.systemVersion
        client.device = UIDevice.current.model
        #if os(tvOS)
        client.platform = "tvOS"
        #endif
        maxKbps = defaults.integer(forKey: "maxKbps")
        showPlaybackInfo = defaults.bool(forKey: "playbackInfo")
        autoPlayNext = defaults.object(forKey: "autoPlayNext") as? Bool ?? true
        connections = defaults.object(forKey: "connections") as? Int ?? 4
        let savedTheme = defaults.string(forKey: "theme") ?? Themes.glass.id
        themeId = savedTheme
        Theme.current = Themes.byId(savedTheme)
        let launch = ProcessInfo.processInfo.arguments
        func number(_ name: String) -> Int64? {
            guard let i = launch.firstIndex(of: name), i + 1 < launch.count else { return nil }
            return Int64(launch[i + 1])
        }
        chunkSize = number("-StreamGoChunkSize") ?? 2 * 1024 * 1024
        loaderCap = number("-StreamGoLoaderCap") ?? 48 * 1024 * 1024

        let args = ProcessInfo.processInfo.arguments
        if let i = args.firstIndex(of: "-StreamGoTestServer"), i + 1 < args.count {
            isUITest = true
            server = PlexServer(uri: args[i + 1], token: "faketoken", clientId: clientId, name: "Test server", id: "test-server")
            userToken = "faketoken"
            showPlaybackInfo = true
            maxKbps = 0
            connections = number("-StreamGoConnections").map { Int($0) } ?? 4
            phase = .ready
            return
        }
        isUITest = false
        userToken = Keychain.read("userToken")
        if let json = Keychain.read("server"), let s = try? JSONDecoder().decode(PlexServer.self, from: Data(json.utf8)) {
            server = s
        }
        phase = userToken == nil ? .signedOut : (server == nil ? .pickServer : .ready)
    }

    func signedIn(token: String) {
        userToken = token
        Keychain.write("userToken", token)
        phase = .pickServer
    }

    func choose(_ server: PlexServer) {
        self.server = server
        if let data = try? JSONEncoder().encode(server) { Keychain.write("server", String(decoding: data, as: UTF8.self)) }
        phase = .ready
    }

    func changeServer() { phase = .pickServer }

    func signOut() {
        Keychain.write("userToken", nil)
        Keychain.write("server", nil)
        userToken = nil
        server = nil
        phase = .signedOut
    }

    func play(_ item: Metadata, fromStart: Bool = false) {
        playing = PlayRequest(item: item, fromStart: fromStart)
    }

    func watchChanged() { watchVersion += 1 }

    // MARK: Updates

    static let sourceURL = URL(string: "https://github.com/pazport/StreamGo/releases/latest/download/altstore.json")!
    static var version: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0" }
    static var build: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "0" }

    /// Asks the latest release whether a newer iPhone version is out (not under the tests).
    func checkForUpdate() async {
        guard !isUITest else { return }
        do {
            update = try await AppVersion.check(sourceURL: Self.sourceURL, bundleId: Bundle.main.bundleIdentifier ?? "app.streamgo.ios",
                                                current: Self.version, currentBuild: Self.build)
            updateError = nil
        } catch {
            updateError = error.localizedDescription
        }
        updateChecked = Date()
    }

    /// Adds StreamGo's source to AltStore (or SideStore), which then installs updates itself.
    static var altStoreAddSource: URL {
        URL(string: "altstore://source?url=" + Query.encode(sourceURL.absoluteString))!
    }
    static var sideStoreAddSource: URL {
        URL(string: "sidestore://source?url=" + Query.encode(sourceURL.absoluteString))!
    }

    /// A picture from the server at the size it's shown (in points, doubled for the screen).
    func imageURL(_ path: String?, width: Int, height: Int) -> URL? {
        guard let server else { return nil }
        return client.imageURL(server, path: path, width: width, height: height)
    }

    /// What this device decodes in hardware.
    static let caps: DeviceCaps = {
        #if targetEnvironment(simulator)
        return DeviceCaps(hevc: false, av1: false, uhd: false)
        #else
        return DeviceCaps(hevc: VTIsHardwareDecodeSupported(kCMVideoCodecType_HEVC), av1: false, uhd: true)
        #endif
    }()
}

/// Keeps the sign-in in the Keychain rather than in plain settings.
enum Keychain {
    private static func query(_ key: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "StreamGo", kSecAttrAccount as String: key]
    }

    static func read(_ key: String) -> String? {
        var q = query(key)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func write(_ key: String, _ value: String?) {
        SecItemDelete(query(key) as CFDictionary)
        guard let value else { return }
        var q = query(key)
        q[kSecValueData as String] = Data(value.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
        SecItemAdd(q as CFDictionary, nil)
    }
}
