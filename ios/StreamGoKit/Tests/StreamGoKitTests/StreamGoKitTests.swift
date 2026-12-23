import XCTest
@testable import StreamGoKit

final class DecodingTests: XCTestCase {
    func testHubsAndMixedTypes() throws {
        let json = """
        {"MediaContainer":{"size":2,"Hub":[
          {"title":"Continue Watching","hubIdentifier":"home.continue","Metadata":[
            {"ratingKey":1,"type":"movie","title":"Alien","year":"1979","duration":6000000,"viewOffset":"1200000"}]},
          {"title":"Recently Added TV","hubIdentifier":"tv.recent","Metadata":[
            {"ratingKey":"101","type":"episode","title":"Pilot","grandparentTitle":"Lost","parentIndex":1,"index":1,"viewCount":1}]},
          {"title":"Broken","Metadata":[{"ratingKey":{"odd":true},"type":"movie"}]}]}}
        """
        let c = try JSONDecoder().decode(ContainerResponse.self, from: Data(json.utf8)).container
        XCTAssertEqual(c.hubs.count, 3)
        let alien = c.hubs[0].items[0]
        XCTAssertEqual(alien.ratingKey, "1")
        XCTAssertEqual(alien.year, 1979)
        XCTAssertEqual(alien.progress!, 0.2, accuracy: 0.001)
        XCTAssertEqual(alien.subtitle, "1979")
        let pilot = c.hubs[1].items[0]
        XCTAssertEqual(pilot.displayTitle, "Lost")
        XCTAssertEqual(pilot.subtitle, "S1 · E1 — Pilot")
        XCTAssertTrue(pilot.isWatched)
        // An entry with a field of the wrong shape still loads, with that field empty.
        XCTAssertEqual(c.hubs[2].items.count, 1)
        XCTAssertEqual(c.hubs[2].items[0].ratingKey, "")
    }

    func testMediaAndStreams() throws {
        let json = """
        {"MediaContainer":{"Metadata":[{"ratingKey":"5","type":"movie","title":"Dune","Media":[
          {"id":9,"container":"mkv","videoCodec":"hevc","audioCodec":"truehd","width":3840,"height":2160,"bitrate":60000,
           "Part":[{"id":10,"key":"/library/parts/10/file.mkv","container":"mkv","Stream":[
             {"id":1,"streamType":1,"codec":"hevc"},
             {"id":2,"streamType":2,"codec":"truehd","default":"1"},
             {"id":3,"streamType":2,"codec":"eac3","selected":true}]}]}]}]}}
        """
        let item = try JSONDecoder().decode(ContainerResponse.self, from: Data(json.utf8)).container.metadata[0]
        XCTAssertEqual(item.media[0].parts[0].streams.count, 3)
        XCTAssertEqual(PlaybackDecision.chosenAudio(item)?.codec, "eac3")
        XCTAssertEqual(Format.resolution(item.media[0]), "4K")
        XCTAssertTrue(item.facts.contains("4K"))
    }

    func testResources() throws {
        let json = """
        [{"name":"Home","clientIdentifier":"abc","provides":"server","accessToken":"t","owned":true,"connections":[
          {"uri":"http://192.168.1.5:32400","local":true,"relay":false},
          {"uri":"https://1-2-3-4.abc.plex.direct:32400","local":false,"relay":false},
          {"uri":"https://relay.plex.direct:8443","local":false,"relay":true},
          {"uri":"https://192-168-1-5.abc.plex.direct:32400","local":true,"relay":false}]},
         {"name":"Phone","clientIdentifier":"p","provides":"player","connections":[]}]
        """
        let all = try JSONDecoder().decode([Lenient<PlexResource>].self, from: Data(json.utf8)).compactMap(\.value)
        XCTAssertEqual(all.filter(\.isServer).count, 1)
        let order = PlexClient.preferred(all[0].connections).map(\.uri)
        XCTAssertEqual(order, [
            "https://192-168-1-5.abc.plex.direct:32400", "https://1-2-3-4.abc.plex.direct:32400",
            "http://192.168.1.5:32400", "https://relay.plex.direct:8443",
        ])
    }
}

final class PlaybackTests: XCTestCase {
    func item(container: String, video: String, audio: String, height: Int = 1080, bitrate: Int = 8000) -> Metadata {
        var m = Metadata(ratingKey: "1", type: "movie", title: "T")
        var media = Media(container: container, videoCodec: video, audioCodec: audio, width: height * 16 / 9, height: height,
                          parts: [Part(id: 1, key: "/library/parts/1/file", container: container,
                                       streams: [MediaStream(id: 2, streamType: 2, codec: audio, selected: true)])])
        media.bitrate = bitrate
        m.media = [media]
        return m
    }

    func testModes() {
        let caps = DeviceCaps()
        XCTAssertEqual(PlaybackDecision.mode(for: item(container: "mp4", video: "h264", audio: "aac"), caps: caps, maxKbps: 0), .direct)
        XCTAssertEqual(PlaybackDecision.mode(for: item(container: "mp4", video: "hevc", audio: "eac3", height: 2160), caps: caps, maxKbps: 0), .direct)
        // MKV, or audio Apple can't play: the server repackages it (video copied).
        XCTAssertEqual(PlaybackDecision.mode(for: item(container: "mkv", video: "hevc", audio: "eac3"), caps: caps, maxKbps: 0), .remux)
        XCTAssertEqual(PlaybackDecision.mode(for: item(container: "mp4", video: "h264", audio: "dts"), caps: caps, maxKbps: 0), .remux)
        // Video codecs Apple can't play: converted at 1080p.
        XCTAssertEqual(PlaybackDecision.mode(for: item(container: "mkv", video: "mpeg2video", audio: "ac3"), caps: caps, maxKbps: 0),
                       .convert(maxKbps: 20_000, limit1080: true))
        XCTAssertEqual(PlaybackDecision.mode(for: item(container: "mkv", video: "hevc", audio: "aac", height: 2160), caps: DeviceCaps(uhd: false), maxKbps: 0),
                       .convert(maxKbps: 20_000, limit1080: true))
        // A quality picked below the file's bitrate.
        XCTAssertEqual(PlaybackDecision.mode(for: item(container: "mp4", video: "h264", audio: "aac", bitrate: 30_000), caps: caps, maxKbps: 8_000),
                       .convert(maxKbps: 8_000, limit1080: false))
    }

    func testFallbacks() {
        XCTAssertEqual(PlaybackDecision.next(after: .direct, maxKbps: 0), .remux)
        XCTAssertEqual(PlaybackDecision.next(after: .remux, maxKbps: 0), .convert(maxKbps: 20_000, limit1080: true))
        XCTAssertNil(PlaybackDecision.next(after: .convert(maxKbps: 20_000, limit1080: true), maxKbps: 0))
    }

    func testWatched() {
        XCTAssertTrue(Watch.finished(timeMs: 91, durationMs: 100))
        XCTAssertFalse(Watch.finished(timeMs: 50, durationMs: 100))
        XCTAssertFalse(Watch.finished(timeMs: 0, durationMs: 0))
    }
}

final class AddressTests: XCTestCase {
    let server = PlexServer(uri: "https://plex.example.com:443/", token: "tok+en", clientId: "c1", name: "S", id: "abc")

    func testImageURL() {
        let url = PlexClient(clientId: "c1").imageURL(server, path: "/library/metadata/1/thumb/2", width: 300, height: 450)!.absoluteString
        XCTAssertEqual(url, "https://plex.example.com:443/photo/:/transcode?width=300&height=450&minSize=1&upscale=1&url=%2Flibrary%2Fmetadata%2F1%2Fthumb%2F2&X-Plex-Token=tok%2Ben")
    }

    func testStreamURL() {
        let client = PlexClient(clientId: "c1")
        let item = Metadata(ratingKey: "42", type: "movie", title: "T")
        let remux = client.streamURL(server, item: item, mode: .remux, offsetMs: 61_000, session: "s1").absoluteString
        XCTAssertTrue(remux.hasPrefix("https://plex.example.com:443/video/:/transcode/universal/start.m3u8?path=%2Flibrary%2Fmetadata%2F42"))
        XCTAssertTrue(remux.contains("directStream=1"))
        XCTAssertTrue(remux.contains("offset=61"))
        XCTAssertFalse(remux.contains("videoResolution"))
        // The profile's "+" separators must arrive as %2B.
        XCTAssertTrue(remux.contains("videoCodec%3Dhevc%29%2Badd-transcode-target-audio-codec"))
        let convert = client.streamURL(server, item: item, mode: .convert(maxKbps: 8000, limit1080: true), offsetMs: 0, session: "s1").absoluteString
        XCTAssertTrue(convert.contains("directStream=0"))
        XCTAssertTrue(convert.contains("maxVideoBitrate=8000"))
        XCTAssertTrue(convert.contains("videoResolution=1920x1080"))
    }

    func testDirectURL() {
        let url = PlexClient(clientId: "c1").directURL(server, part: Part(key: "/library/parts/7/1/file.mp4"))!.absoluteString
        XCTAssertEqual(url, "https://plex.example.com:443/library/parts/7/1/file.mp4?X-Plex-Token=tok%2Ben")
    }
}

/// Against the fake server (ios/TestServer/server.py), when STREAMGO_TEST_SERVER is set.
final class LiveServerTests: XCTestCase {
    func server() throws -> PlexServer {
        guard let uri = ProcessInfo.processInfo.environment["STREAMGO_TEST_SERVER"] else { throw XCTSkip("no test server") }
        return PlexServer(uri: uri, token: "faketoken", clientId: "test", name: "Test", id: "test-server")
    }

    func testBrowse() async throws {
        let s = try server()
        let client = PlexClient(clientId: "test")
        let ours = await client.answers(s.uri, token: s.token, serverId: "test-server")
        let other = await client.answers(s.uri, token: s.token, serverId: "another-server")
        XCTAssertTrue(ours)
        XCTAssertFalse(other)
        let sections = try await client.sections(s)
        XCTAssertEqual(sections.map(\.title), ["Movies", "TV Shows"])
        let cw = try await client.continueWatching(s)
        XCTAssertEqual(cw.count, 4)
        let hubs = try await client.homeHubs(s)
        XCTAssertGreaterThan(hubs.count, 2)
        let page = try await client.sectionItems(s, section: "1", start: 60, size: 60)
        XCTAssertEqual(page.total, 300)
        XCTAssertEqual(page.items.first?.title, "Test Movie 61")
        let item = try await client.metadata(s, ratingKey: "1")
        XCTAssertEqual(PlaybackDecision.mode(for: item!, caps: DeviceCaps(), maxKbps: 0), .direct)
        let mkv = try await client.metadata(s, ratingKey: "2")
        XCTAssertEqual(PlaybackDecision.mode(for: mkv!, caps: DeviceCaps(), maxKbps: 0), .remux)
        let seasons = try await client.children(s, ratingKey: "1000")
        XCTAssertEqual(seasons.count, 2)
        let eps = try await client.children(s, ratingKey: seasons[0].ratingKey)
        XCTAssertEqual(eps[2].subtitle, "S1 · E3 — Episode 3")
        let found = try await client.search(s, query: "santa")
        XCTAssertEqual(found.map(\.title), ["The Santa Clause"])
        await client.timeline(s, item: item!, state: "stopped", timeMs: 29_000, durationMs: 30_000)
    }
}

/// The parallel reader against the fake server's sample video.
final class ParallelReaderTests: XCTestCase {
    func file() throws -> (URL, Data) {
        guard let uri = ProcessInfo.processInfo.environment["STREAMGO_TEST_SERVER"] else { throw XCTSkip("no test server") }
        let here = URL(fileURLWithPath: #filePath)
        let sample = here.deletingLastPathComponent().appendingPathComponent("../../../TestServer/media/sample.mp4").standardized
        return (URL(string: uri + "/library/parts/1/1/file.mp4?X-Plex-Token=faketoken")!, try Data(contentsOf: sample))
    }

    func readAll(_ reader: ParallelReader, from: Int64, to: Int64) async throws -> Data {
        var out = Data()
        for try await piece in reader.read(from: from, to: to) { out.append(piece) }
        return out
    }

    func testWholeFileInOrder() async throws {
        let (url, expected) = try file()
        let reader = ParallelReader(url: url, connections: 4, chunkSize: 64 * 1024)
        let info = try await reader.info()
        XCTAssertEqual(info.length, Int64(expected.count))
        XCTAssertEqual(info.contentType, "video/mp4")
        let all = try await readAll(reader, from: 0, to: info.length)
        XCTAssertEqual(all, expected)
        XCTAssertEqual(reader.busyConnections, 0)
    }

    func testRangesAcrossChunks() async throws {
        let (url, expected) = try file()
        let reader = ParallelReader(url: url, connections: 3, chunkSize: 50_000)
        for (a, b) in [(0, 2), (12_345, 160_001), (49_999, 50_001), (Int64(expected.count) - 777, Int64(expected.count))] as [(Int64, Int64)] {
            let got = try await readAll(reader, from: a, to: b)
            XCTAssertEqual(got, expected.subdata(in: Int(a)..<Int(b)), "range \(a)-\(b)")
        }
        // Asking past the end gives what there is.
        let tail = try await readAll(reader, from: Int64(expected.count) - 10, to: Int64(expected.count) + 5000)
        XCTAssertEqual(tail, expected.suffix(10))
    }

    func testDownloadsInParallel() async throws {
        let (url, expected) = try file()
        let reader = ParallelReader(url: url, connections: 4, chunkSize: 32 * 1024)
        var most = 0
        for try await _ in reader.read(from: 0, to: Int64(expected.count)) { most = max(most, reader.busyConnections) }
        XCTAssertGreaterThan(most, 1, "only one connection was used")
        XCTAssertGreaterThanOrEqual(reader.bytesReceived, Int64(expected.count))
    }
}

final class UpdateTests: XCTestCase {
    func testVersionOrder() {
        XCTAssertTrue(AppVersion.isNewer("1.0.92", build: "1", than: "1.0.91", currentBuild: "60"))
        XCTAssertTrue(AppVersion.isNewer("1.0.91", build: "61", than: "1.0.91", currentBuild: "60"))
        XCTAssertFalse(AppVersion.isNewer("1.0.91", build: "60", than: "1.0.91", currentBuild: "60"))
        XCTAssertFalse(AppVersion.isNewer("1.0.90", build: "99", than: "1.0.91", currentBuild: "1"))
        XCTAssertTrue(AppVersion.isNewer("1.1", build: nil, than: "1.0.99", currentBuild: nil))
    }

    func testSource() throws {
        let json = """
        {"name":"StreamGo","identifier":"app.streamgo.source","apps":[{"name":"StreamGo","bundleIdentifier":"app.streamgo.ios",
          "developerName":"pazport","versions":[{"version":"1.0.91","buildVersion":"61","date":"2026-12-23","localizedDescription":"Themes",
          "downloadURL":"https://example.com/StreamGo-iOS.ipa","size":495000,"minOSVersion":"16.0"}]}],"news":[]}
        """
        let source = try JSONDecoder().decode(AltStoreSource.self, from: Data(json.utf8))
        let v = source.latest(for: "app.streamgo.ios")
        XCTAssertEqual(v?.buildVersion, "61")
        XCTAssertEqual(v?.localizedDescription, "Themes")
        XCTAssertNil(source.latest(for: "other.app"))
    }
}
