import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// A server this app talks to: its chosen address, the token for it, and this app's ID.
public struct PlexServer: Codable, Equatable, Hashable {
    public var uri: String
    public var token: String
    public var clientId: String
    public var name: String
    public var id: String
    public init(uri: String, token: String, clientId: String, name: String, id: String) {
        self.uri = uri.hasSuffix("/") ? String(uri.dropLast()) : uri
        self.token = token; self.clientId = clientId; self.name = name; self.id = id
    }
}

public enum PlexError: Error, LocalizedError {
    case http(Int, String)
    case badURL(String)
    case noServer

    public var errorDescription: String? {
        switch self {
        case .http(let code, let url): return "The server answered \(code) (\(url))"
        case .badURL(let s): return "Bad address: \(s)"
        case .noServer: return "None of the server's addresses answered"
        }
    }
}

/// Builds query strings the way Plex expects: everything but letters, digits and -._~ escaped
/// (a "+" inside a value must arrive as %2B).
public enum Query {
    static let allowed: CharacterSet = {
        var s = CharacterSet.alphanumerics
        s.insert(charactersIn: "-._~")
        return s
    }()

    public static func encode(_ value: String) -> String {
        value.addingPercentEncoding(withAllowedCharacters: allowed) ?? value
    }

    public static func string(_ pairs: [(String, String)]) -> String {
        pairs.map { "\(encode($0.0))=\(encode($0.1))" }.joined(separator: "&")
    }

    public static func url(_ base: String, _ pairs: [(String, String)]) -> URL? {
        URL(string: pairs.isEmpty ? base : base + (base.contains("?") ? "&" : "?") + string(pairs))
    }
}

/// Talks to plex.tv and to Plex Media Servers.
public final class PlexClient {
    public let clientId: String
    public var product = "StreamGo"
    public var version = "1.0"
    public var platform = "iOS"
    public var platformVersion = ""
    public var device = "iPhone"
    let session: URLSession
    let decoder = JSONDecoder()

    public init(clientId: String, session: URLSession? = nil) {
        self.clientId = clientId
        if let session { self.session = session } else {
            let config = URLSessionConfiguration.default
            config.timeoutIntervalForRequest = 20
            config.httpMaximumConnectionsPerHost = 8
            self.session = URLSession(configuration: config)
        }
    }

    public func headers(token: String?) -> [String: String] {
        var h = [
            "Accept": "application/json",
            "X-Plex-Product": product,
            "X-Plex-Version": version,
            "X-Plex-Client-Identifier": clientId,
            "X-Plex-Platform": platform,
            "X-Plex-Platform-Version": platformVersion,
            "X-Plex-Device": device,
            "X-Plex-Device-Name": "\(product) (\(device))",
        ]
        if let token { h["X-Plex-Token"] = token }
        return h
    }

    func request(_ url: URL, token: String?, method: String = "GET", timeout: TimeInterval? = nil) -> URLRequest {
        var r = URLRequest(url: url)
        r.httpMethod = method
        if let timeout { r.timeoutInterval = timeout }
        headers(token: token).forEach { r.setValue($0.value, forHTTPHeaderField: $0.key) }
        return r
    }

    func data(_ request: URLRequest) async throws -> Data {
        let (data, response) = try await session.data(for: request)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw PlexError.http(http.statusCode, request.url?.path ?? "")
        }
        return data
    }

    func get<T: Decodable>(_ type: T.Type, _ url: URL, token: String?, timeout: TimeInterval? = nil) async throws -> T {
        try decoder.decode(T.self, from: try await data(request(url, token: token, timeout: timeout)))
    }

    // MARK: plex.tv sign-in

    /// A new 4-character code for plex.tv/link.
    public func createPin() async throws -> Pin {
        let url = URL(string: "https://plex.tv/api/v2/pins")!
        return try decoder.decode(Pin.self, from: try await data(request(url, token: nil, method: "POST")))
    }

    /// The same code, with authToken set once it has been entered at plex.tv/link.
    public func checkPin(_ id: Int) async throws -> Pin {
        try await get(Pin.self, URL(string: "https://plex.tv/api/v2/pins/\(id)")!, token: nil)
    }

    /// Plex's sign-in page for [pin], to open in the browser on this device.
    public func authURL(_ pin: Pin) -> URL {
        URL(string: "https://app.plex.tv/auth#?clientID=\(Query.encode(clientId))&code=\(Query.encode(pin.code))&context%5Bdevice%5D%5Bproduct%5D=\(Query.encode(product))")!
    }

    /// The servers on the account.
    public func servers(userToken: String) async throws -> [PlexResource] {
        let url = URL(string: "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1")!
        return try await get([Lenient<PlexResource>].self, url, token: userToken).compactMap(\.value).filter(\.isServer)
    }

    /// Members of the account's Plex Home (empty if it isn't one).
    public func homeUsers(userToken: String) async throws -> [HomeUser] {
        try await get(HomeUsersResponse.self, URL(string: "https://plex.tv/api/v2/home/users")!, token: userToken).users
    }

    /// The token for [user], after their PIN if they have one.
    public func switchUser(_ user: HomeUser, pin: String?, userToken: String) async throws -> String {
        var pairs: [(String, String)] = []
        if let pin, !pin.isEmpty { pairs.append(("pin", pin)) }
        let url = Query.url("https://plex.tv/api/v2/home/users/\(Query.encode(user.uuid ?? user.id))/switch", pairs)!
        struct Answer: Decodable { let authToken: String? }
        let answer = try decoder.decode(Answer.self, from: try await data(request(url, token: userToken, method: "POST")))
        guard let token = answer.authToken else { throw PlexError.http(401, "switch") }
        return token
    }

    // MARK: Connecting

    /// Best first: local HTTPS, remote HTTPS, local HTTP, remote HTTP, then Plex's relay.
    public static func preferred(_ connections: [PlexConnection]) -> [PlexConnection] {
        func rank(_ c: PlexConnection) -> Int {
            if c.relay { return 4 }
            switch (c.isHTTPS, c.local) {
            case (true, true): return 0
            case (true, false): return 1
            case (false, true): return 2
            case (false, false): return 3
            }
        }
        return connections.enumerated().sorted { (rank($0.element), $0.offset) < (rank($1.element), $1.offset) }.map(\.element)
    }

    /// Whether [uri] answers as this server.
    public func answers(_ uri: String, token: String?, serverId: String, timeout: TimeInterval = 4) async -> Bool {
        guard let url = URL(string: uri + "/identity") else { return false }
        guard let body = try? await data(request(url, token: token, timeout: timeout)) else { return false }
        guard let id = (try? decoder.decode(ContainerResponse.self, from: body))?.container.machineIdentifier else { return true }
        return serverId.isEmpty || id == serverId
    }

    /// The best address of [resource] that answers, checking them all at once.
    public func pickConnection(_ resource: PlexResource) async -> String? {
        let ordered = Self.preferred(resource.connections)
        let results = await withTaskGroup(of: (Int, Bool).self) { group -> [Int: Bool] in
            for (i, c) in ordered.enumerated() {
                group.addTask { (i, await self.answers(c.uri, token: resource.accessToken, serverId: resource.clientIdentifier)) }
            }
            var out: [Int: Bool] = [:]
            for await (i, ok) in group { out[i] = ok }
            return out
        }
        return ordered.indices.first { results[$0] == true }.map { ordered[$0].uri }
    }

    // MARK: Library

    func url(_ server: PlexServer, _ path: String, _ pairs: [(String, String)] = []) -> URL {
        Query.url(server.uri + path, pairs) ?? URL(string: server.uri)!
    }

    func container(_ server: PlexServer, _ path: String, _ pairs: [(String, String)] = []) async throws -> MediaContainer {
        try await get(ContainerResponse.self, url(server, path, pairs), token: server.token).container
    }

    /// Movie and TV libraries.
    public func sections(_ server: PlexServer) async throws -> [Directory] {
        try await container(server, "/library/sections").directories.filter { $0.type == "movie" || $0.type == "show" }
    }

    public func continueWatching(_ server: PlexServer) async throws -> [Metadata] {
        let c = try await container(server, "/hubs/continueWatching", [("count", "20")])
        return c.hubs.flatMap(\.items) + c.metadata
    }

    /// Home rows: recently added and the like, for every library.
    public func homeHubs(_ server: PlexServer) async throws -> [Hub] {
        try await container(server, "/hubs", [("count", "20")]).hubs.filter { !$0.items.isEmpty }
    }

    /// One page of a library, and how many titles it has in all.
    public func sectionItems(_ server: PlexServer, section: String, sort: String = "titleSort", start: Int, size: Int) async throws -> (total: Int, items: [Metadata]) {
        let c = try await container(server, "/library/sections/\(section)/all", [
            ("sort", sort), ("X-Plex-Container-Start", String(start)), ("X-Plex-Container-Size", String(size)),
        ])
        return (c.totalSize ?? c.size ?? c.metadata.count, c.metadata)
    }

    public func metadata(_ server: PlexServer, ratingKey: String) async throws -> Metadata? {
        try await container(server, "/library/metadata/\(ratingKey)", [("includeExtras", "0")]).metadata.first
    }

    /// Seasons of a show, episodes of a season, titles in a collection.
    public func children(_ server: PlexServer, ratingKey: String) async throws -> [Metadata] {
        try await container(server, "/library/metadata/\(ratingKey)/children").metadata
    }

    public func collectionItems(_ server: PlexServer, ratingKey: String) async throws -> [Metadata] {
        try await container(server, "/library/collections/\(ratingKey)/children").metadata
    }

    /// Movies, shows, episodes and collections matching [query].
    public func search(_ server: PlexServer, query: String) async throws -> [Metadata] {
        let wanted: Set<String> = ["movie", "show", "episode", "collection"]
        let hub = try? await container(server, "/hubs/search", [("query", query), ("limit", "30"), ("includeCollections", "1")])
        var items = hub?.hubs.flatMap(\.items) ?? []
        if items.isEmpty {
            let lib = try await container(server, "/library/search", [
                ("query", query), ("limit", "50"), ("searchTypes", "movies,tv"), ("includeCollections", "1"), ("includeMetadata", "1"),
            ])
            items = lib.searchResults.compactMap { $0.metadata ?? $0.directory } + lib.metadata
        }
        var seen = Set<String>()
        return items.filter { wanted.contains($0.type) && !$0.ratingKey.isEmpty && seen.insert($0.ratingKey).inserted }
    }

    // MARK: Watching

    /// Tells the server where playback is: it keeps the resume point and "now playing".
    public func timeline(_ server: PlexServer, item: Metadata, state: String, timeMs: Int, durationMs: Int) async {
        let u = url(server, "/:/timeline", [
            ("ratingKey", item.ratingKey), ("key", "/library/metadata/\(item.ratingKey)"),
            ("state", state), ("time", String(timeMs)), ("duration", String(durationMs)),
        ])
        _ = try? await data(request(u, token: server.token))
        if state == "stopped", Watch.finished(timeMs: timeMs, durationMs: durationMs) {
            try? await scrobble(server, ratingKey: item.ratingKey, watched: true)
        }
    }

    /// Marks a title (or a whole show or season) watched or unwatched.
    public func scrobble(_ server: PlexServer, ratingKey: String, watched: Bool) async throws {
        let u = url(server, watched ? "/:/scrobble" : "/:/unscrobble", [("identifier", "com.plexapp.plugins.library"), ("key", ratingKey)])
        _ = try await data(request(u, token: server.token))
    }

    /// Makes [streamId] the audio track for this user (0 for subtitles turns them off).
    public func selectStreams(_ server: PlexServer, partId: Int, audio: Int? = nil, subtitle: Int? = nil) async throws {
        var pairs: [(String, String)] = [("allParts", "1")]
        if let audio { pairs.append(("audioStreamID", String(audio))) }
        if let subtitle { pairs.append(("subtitleStreamID", String(subtitle))) }
        _ = try await data(request(url(server, "/library/parts/\(partId)", pairs), token: server.token, method: "PUT"))
    }

    // MARK: Addresses

    /// A picture at the size it's shown, resized (and cached) by the server.
    public func imageURL(_ server: PlexServer, path: String?, width: Int, height: Int) -> URL? {
        guard let path, !path.isEmpty else { return nil }
        return url(server, "/photo/:/transcode", [
            ("width", String(width)), ("height", String(height)), ("minSize", "1"), ("upscale", "1"),
            ("url", path), ("X-Plex-Token", server.token),
        ])
    }

    /// The original file, for direct play.
    public func directURL(_ server: PlexServer, part: Part) -> URL? {
        guard let key = part.key else { return nil }
        return url(server, key, [("X-Plex-Token", server.token)])
    }

    /// The server's HLS stream for [item] from [offsetMs]. [mode] says what may be copied.
    public func streamURL(_ server: PlexServer, item: Metadata, mode: PlaybackMode, offsetMs: Int, session: String) -> URL {
        let copy: Bool
        var maxKbps = 200_000
        var resolution: String? = nil
        switch mode {
        case .direct, .remux: copy = true
        case .convert(let kbps, let limit):
            copy = false
            maxKbps = kbps
            if limit { resolution = "1920x1080" }
        }
        // Let HLS carry HEVC and surround audio, so the server copies them rather than
        // converting to H.264 stereo.
        let profile = [
            "add-transcode-target-codec(type=videoProfile&context=streaming&protocol=hls&videoCodec=hevc)",
            "add-transcode-target-audio-codec(type=videoProfile&context=streaming&protocol=hls&audioCodec=eac3)",
            "add-transcode-target-audio-codec(type=videoProfile&context=streaming&protocol=hls&audioCodec=ac3)",
            "add-limitation(scope=videoAudioCodec&scopeName=eac3&type=upperBound&name=audio.channels&value=8)",
        ].joined(separator: "+")
        var pairs: [(String, String)] = [
            ("path", "/library/metadata/\(item.ratingKey)"), ("mediaIndex", "0"), ("partIndex", "0"),
            ("protocol", "hls"), ("fastSeek", "1"), ("directPlay", "0"),
            ("directStream", copy ? "1" : "0"), ("directStreamAudio", "1"),
            ("videoQuality", "100"), ("maxVideoBitrate", String(maxKbps)),
        ]
        if let resolution { pairs.append(("videoResolution", resolution)) }
        pairs += [
            ("audioBoost", "100"), ("subtitles", "auto"), ("offset", String(offsetMs / 1000)), ("session", session),
            ("X-Plex-Client-Identifier", clientId), ("X-Plex-Product", product), ("X-Plex-Platform", platform),
            ("X-Plex-Client-Profile-Extra", profile), ("X-Plex-Token", server.token),
        ]
        return url(server, "/video/:/transcode/universal/start.m3u8", pairs)
    }

    /// Tells the server to stop converting for [session].
    public func stopStream(_ server: PlexServer, session: String) async {
        _ = try? await data(request(url(server, "/video/:/transcode/universal/stop", [("session", session)]), token: server.token))
    }
}
