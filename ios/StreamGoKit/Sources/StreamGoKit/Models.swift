import Foundation

/// Plex's answers are wrapped in {"MediaContainer": {...}}.
public struct ContainerResponse: Decodable {
    public let container: MediaContainer
    enum CodingKeys: String, CodingKey { case container = "MediaContainer" }
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        container = (try? c.decode(MediaContainer.self, forKey: .container)) ?? MediaContainer()
    }
}

public struct MediaContainer: Decodable {
    public var size: Int?
    public var totalSize: Int?
    public var title: String?
    public var librarySectionTitle: String?
    public var metadata: [Metadata] = []
    public var directories: [Directory] = []
    public var hubs: [Hub] = []
    public var searchResults: [SearchResult] = []
    public var machineIdentifier: String?

    enum CodingKeys: String, CodingKey {
        case size, totalSize, title1, librarySectionTitle, machineIdentifier
        case metadata = "Metadata", directories = "Directory", hubs = "Hub", searchResults = "SearchResult"
    }

    public init() {}

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        size = c.flexInt(.size)
        totalSize = c.flexInt(.totalSize)
        title = c.flexString(.title1)
        librarySectionTitle = c.flexString(.librarySectionTitle)
        machineIdentifier = c.flexString(.machineIdentifier)
        metadata = c.list(Metadata.self, .metadata)
        directories = c.list(Directory.self, .directories)
        hubs = c.list(Hub.self, .hubs)
        searchResults = c.list(SearchResult.self, .searchResults)
    }
}

public struct SearchResult: Decodable {
    public var metadata: Metadata?
    public var directory: Metadata?
    enum CodingKeys: String, CodingKey { case metadata = "Metadata", directory = "Directory" }
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        metadata = try? c.decodeIfPresent(Metadata.self, forKey: .metadata)
        directory = try? c.decodeIfPresent(Metadata.self, forKey: .directory)
    }
}

/// A row of titles: "Continue Watching", "Recently Added Movies"…
public struct Hub: Decodable, Identifiable, Hashable {
    public var title: String
    public var hubIdentifier: String
    public var key: String?
    public var type: String?
    public var size: Int?
    public var items: [Metadata]
    public var id: String { hubIdentifier.isEmpty ? title : hubIdentifier }

    enum CodingKeys: String, CodingKey {
        case title, hubIdentifier, key, type, size
        case metadata = "Metadata", directory = "Directory"
    }

    public init(title: String, hubIdentifier: String = "", key: String? = nil, type: String? = nil, items: [Metadata]) {
        self.title = title; self.hubIdentifier = hubIdentifier; self.key = key; self.type = type; self.items = items; size = items.count
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        title = c.flexString(.title) ?? ""
        hubIdentifier = c.flexString(.hubIdentifier) ?? ""
        key = c.flexString(.key)
        type = c.flexString(.type)
        size = c.flexInt(.size)
        // Collections can come as Directory entries.
        items = c.list(Metadata.self, .metadata) + c.list(Metadata.self, .directory)
    }
}

/// A library (Movies, TV Shows) or another folder-like entry.
public struct Directory: Decodable, Identifiable, Hashable {
    public var key: String
    public var title: String
    public var type: String
    public var thumb: String?
    public var art: String?
    public var id: String { key }

    enum CodingKeys: String, CodingKey { case key, title, type, thumb, art }

    public init(key: String, title: String, type: String) { self.key = key; self.title = title; self.type = type }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        key = c.flexString(.key) ?? ""
        title = c.flexString(.title) ?? ""
        type = c.flexString(.type) ?? ""
        thumb = c.flexString(.thumb)
        art = c.flexString(.art)
    }
}

public struct Tag: Decodable, Hashable {
    public var tag: String
    public var role: String?
    public var thumb: String?
    enum CodingKeys: String, CodingKey { case tag, role, thumb }
    public init(tag: String) { self.tag = tag }
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        tag = c.flexString(.tag) ?? ""
        role = c.flexString(.role)
        thumb = c.flexString(.thumb)
    }
}

/// A movie, show, season, episode or collection.
public struct Metadata: Decodable, Identifiable, Hashable {
    public var ratingKey: String
    public var key: String
    public var type: String
    public var title: String
    public var grandparentTitle: String?
    public var parentTitle: String?
    public var grandparentRatingKey: String?
    public var parentRatingKey: String?
    public var summary: String?
    public var tagline: String?
    public var year: Int?
    public var thumb: String?
    public var art: String?
    public var parentThumb: String?
    public var grandparentThumb: String?
    public var grandparentArt: String?
    public var duration: Int?
    public var viewOffset: Int?
    public var viewCount: Int?
    public var lastViewedAt: Int?
    public var index: Int?
    public var parentIndex: Int?
    public var leafCount: Int?
    public var viewedLeafCount: Int?
    public var childCount: Int?
    public var contentRating: String?
    public var rating: Double?
    public var audienceRating: Double?
    public var studio: String?
    public var originallyAvailableAt: String?
    public var librarySectionID: Int?
    public var librarySectionTitle: String?
    public var media: [Media] = []
    public var genres: [Tag] = []
    public var directors: [Tag] = []
    public var roles: [Tag] = []

    public var id: String { ratingKey }

    enum CodingKeys: String, CodingKey {
        case ratingKey, key, type, title, grandparentTitle, parentTitle, grandparentRatingKey, parentRatingKey
        case summary, tagline, year, thumb, art, parentThumb, grandparentThumb, grandparentArt
        case duration, viewOffset, viewCount, lastViewedAt, index, parentIndex, leafCount, viewedLeafCount, childCount
        case contentRating, rating, audienceRating, studio, originallyAvailableAt, librarySectionID, librarySectionTitle
        case media = "Media", genres = "Genre", directors = "Director", roles = "Role"
    }

    public init(ratingKey: String, type: String, title: String) {
        self.ratingKey = ratingKey; self.key = "/library/metadata/\(ratingKey)"; self.type = type; self.title = title
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        ratingKey = c.flexString(.ratingKey) ?? ""
        key = c.flexString(.key) ?? ""
        type = c.flexString(.type) ?? ""
        title = c.flexString(.title) ?? ""
        grandparentTitle = c.flexString(.grandparentTitle)
        parentTitle = c.flexString(.parentTitle)
        grandparentRatingKey = c.flexString(.grandparentRatingKey)
        parentRatingKey = c.flexString(.parentRatingKey)
        summary = c.flexString(.summary)
        tagline = c.flexString(.tagline)
        year = c.flexInt(.year)
        thumb = c.flexString(.thumb)
        art = c.flexString(.art)
        parentThumb = c.flexString(.parentThumb)
        grandparentThumb = c.flexString(.grandparentThumb)
        grandparentArt = c.flexString(.grandparentArt)
        duration = c.flexInt(.duration)
        viewOffset = c.flexInt(.viewOffset)
        viewCount = c.flexInt(.viewCount)
        lastViewedAt = c.flexInt(.lastViewedAt)
        index = c.flexInt(.index)
        parentIndex = c.flexInt(.parentIndex)
        leafCount = c.flexInt(.leafCount)
        viewedLeafCount = c.flexInt(.viewedLeafCount)
        childCount = c.flexInt(.childCount)
        contentRating = c.flexString(.contentRating)
        rating = c.flexDouble(.rating)
        audienceRating = c.flexDouble(.audienceRating)
        studio = c.flexString(.studio)
        originallyAvailableAt = c.flexString(.originallyAvailableAt)
        librarySectionID = c.flexInt(.librarySectionID)
        librarySectionTitle = c.flexString(.librarySectionTitle)
        media = c.list(Media.self, .media)
        genres = c.list(Tag.self, .genres)
        directors = c.list(Tag.self, .directors)
        roles = c.list(Tag.self, .roles)
    }
}

public struct Media: Decodable, Hashable {
    public var id: Int?
    public var duration: Int?
    public var bitrate: Int?
    public var width: Int?
    public var height: Int?
    public var container: String?
    public var videoCodec: String?
    public var audioCodec: String?
    public var audioChannels: Int?
    public var videoResolution: String?
    public var videoProfile: String?
    public var parts: [Part] = []

    enum CodingKeys: String, CodingKey {
        case id, duration, bitrate, width, height, container, videoCodec, audioCodec, audioChannels, videoResolution, videoProfile
        case parts = "Part"
    }

    public init(container: String?, videoCodec: String?, audioCodec: String?, width: Int? = nil, height: Int? = nil, parts: [Part] = []) {
        self.container = container; self.videoCodec = videoCodec; self.audioCodec = audioCodec
        self.width = width; self.height = height; self.parts = parts
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = c.flexInt(.id)
        duration = c.flexInt(.duration)
        bitrate = c.flexInt(.bitrate)
        width = c.flexInt(.width)
        height = c.flexInt(.height)
        container = c.flexString(.container)
        videoCodec = c.flexString(.videoCodec)
        audioCodec = c.flexString(.audioCodec)
        audioChannels = c.flexInt(.audioChannels)
        videoResolution = c.flexString(.videoResolution)
        videoProfile = c.flexString(.videoProfile)
        parts = c.list(Part.self, .parts)
    }
}

public struct Part: Decodable, Hashable {
    public var id: Int?
    public var key: String?
    public var duration: Int?
    public var size: Int?
    public var container: String?
    public var streams: [MediaStream] = []

    enum CodingKeys: String, CodingKey { case id, key, duration, size, container, streams = "Stream" }

    public init(id: Int? = nil, key: String?, container: String? = nil, streams: [MediaStream] = []) {
        self.id = id; self.key = key; self.container = container; self.streams = streams
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = c.flexInt(.id)
        key = c.flexString(.key)
        duration = c.flexInt(.duration)
        size = c.flexInt(.size)
        container = c.flexString(.container)
        streams = c.list(MediaStream.self, .streams)
    }
}

/// A track in a file: 1 video, 2 audio, 3 subtitles.
public struct MediaStream: Decodable, Hashable {
    public var id: Int?
    public var streamType: Int
    public var codec: String?
    public var language: String?
    public var languageCode: String?
    public var displayTitle: String?
    public var extendedDisplayTitle: String?
    public var title: String?
    public var channels: Int?
    public var selected: Bool
    public var isDefault: Bool
    public var forced: Bool
    public var key: String?

    enum CodingKeys: String, CodingKey {
        case id, streamType, codec, language, languageCode, displayTitle, extendedDisplayTitle, title, channels, selected, forced, key
        case isDefault = "default"
    }

    public init(id: Int?, streamType: Int, codec: String?, language: String? = nil, selected: Bool = false) {
        self.id = id; self.streamType = streamType; self.codec = codec; self.language = language
        self.selected = selected; isDefault = false; forced = false
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = c.flexInt(.id)
        streamType = c.flexInt(.streamType) ?? 0
        codec = c.flexString(.codec)
        language = c.flexString(.language)
        languageCode = c.flexString(.languageCode)
        displayTitle = c.flexString(.displayTitle)
        extendedDisplayTitle = c.flexString(.extendedDisplayTitle)
        title = c.flexString(.title)
        channels = c.flexInt(.channels)
        selected = c.flexBool(.selected) ?? false
        isDefault = c.flexBool(.isDefault) ?? false
        forced = c.flexBool(.forced) ?? false
        key = c.flexString(.key)
    }
}

// MARK: - plex.tv

/// The 4-character code entered at plex.tv/link.
public struct Pin: Decodable {
    public var id: Int
    public var code: String
    public var authToken: String?
    enum CodingKeys: String, CodingKey { case id, code, authToken }
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = c.flexInt(.id) ?? 0
        code = c.flexString(.code) ?? ""
        authToken = c.flexString(.authToken).flatMap { $0.isEmpty ? nil : $0 }
    }
}

/// A server (or player) on the account, from plex.tv/api/v2/resources.
public struct PlexResource: Decodable, Identifiable, Hashable {
    public var name: String
    public var clientIdentifier: String
    public var provides: String
    public var accessToken: String?
    public var owned: Bool
    public var connections: [PlexConnection]
    public var id: String { clientIdentifier }
    public var isServer: Bool { provides.split(separator: ",").contains("server") }

    enum CodingKeys: String, CodingKey { case name, clientIdentifier, provides, accessToken, owned, connections }

    public init(name: String, clientIdentifier: String, provides: String = "server", accessToken: String?, connections: [PlexConnection]) {
        self.name = name; self.clientIdentifier = clientIdentifier; self.provides = provides
        self.accessToken = accessToken; owned = true; self.connections = connections
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = c.flexString(.name) ?? ""
        clientIdentifier = c.flexString(.clientIdentifier) ?? ""
        provides = c.flexString(.provides) ?? ""
        accessToken = c.flexString(.accessToken)
        owned = c.flexBool(.owned) ?? false
        connections = c.list(PlexConnection.self, .connections)
    }
}

public struct PlexConnection: Decodable, Hashable {
    public var uri: String
    public var local: Bool
    public var relay: Bool
    enum CodingKeys: String, CodingKey { case uri, local, relay }
    public init(uri: String, local: Bool = false, relay: Bool = false) { self.uri = uri; self.local = local; self.relay = relay }
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        uri = c.flexString(.uri) ?? ""
        local = c.flexBool(.local) ?? false
        relay = c.flexBool(.relay) ?? false
    }
    public var isHTTPS: Bool { uri.lowercased().hasPrefix("https://") }
}

/// A member of a Plex Home.
public struct HomeUser: Decodable, Identifiable, Hashable {
    public var id: String
    public var uuid: String?
    public var title: String
    public var thumb: String?
    public var protected: Bool
    public var admin: Bool
    enum CodingKeys: String, CodingKey { case id, uuid, title, thumb, protected, admin }
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = c.flexString(.id) ?? ""
        uuid = c.flexString(.uuid)
        title = c.flexString(.title) ?? ""
        thumb = c.flexString(.thumb)
        protected = c.flexBool(.protected) ?? false
        admin = c.flexBool(.admin) ?? false
    }
}

public struct HomeUsersResponse: Decodable {
    public var users: [HomeUser]
    enum CodingKeys: String, CodingKey { case users }
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        users = c.list(HomeUser.self, .users)
    }
}
