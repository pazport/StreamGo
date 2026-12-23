import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Each release publishes an AltStore "source" (altstore.json) describing the newest iPhone
/// build. AltStore and SideStore read it to update StreamGo by themselves; the app reads it too,
/// to say when a newer version is out.
public struct AltStoreSource: Decodable {
    public struct App: Decodable {
        public var bundleIdentifier: String
        public var versions: [Version]
    }

    public struct Version: Decodable, Equatable {
        public var version: String
        public var buildVersion: String?
        public var date: String?
        public var localizedDescription: String?
        public var downloadURL: String
        public var size: Int?
    }

    public var apps: [App]

    /// The newest build of [bundleId] listed.
    public func latest(for bundleId: String) -> Version? {
        apps.first { $0.bundleIdentifier == bundleId }?.versions.first
    }
}

public enum AppVersion {
    /// "1.0.91" + build "57" newer than "1.0.91" + "52"? Numbers compared part by part.
    public static func isNewer(_ version: String, build: String?, than current: String, currentBuild: String?) -> Bool {
        let a = parts(version), b = parts(current)
        for i in 0..<max(a.count, b.count) {
            let x = i < a.count ? a[i] : 0, y = i < b.count ? b[i] : 0
            if x != y { return x > y }
        }
        return (Int(build ?? "") ?? 0) > (Int(currentBuild ?? "") ?? 0)
    }

    static func parts(_ v: String) -> [Int] {
        v.split(separator: ".").map { Int($0.filter(\.isNumber)) ?? 0 }
    }

    /// The source's newest build, if it's newer than the one running.
    public static func check(sourceURL: URL, bundleId: String, current: String, currentBuild: String?,
                             session: URLSession = .shared) async throws -> AltStoreSource.Version? {
        var request = URLRequest(url: sourceURL)
        request.cachePolicy = .reloadIgnoringLocalCacheData
        let (data, response) = try await session.data(for: request)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw PlexError.http(http.statusCode, sourceURL.path)
        }
        let source = try JSONDecoder().decode(AltStoreSource.self, from: data)
        guard let newest = source.latest(for: bundleId),
              isNewer(newest.version, build: newest.buildVersion, than: current, currentBuild: currentBuild) else { return nil }
        return newest
    }
}
