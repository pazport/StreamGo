import Foundation

/// What the app shows for a title: names, subtitles, artwork paths, progress and watched state.
public extension Metadata {
    var isPlayable: Bool { type == "movie" || type == "episode" || type == "clip" }

    /// The poster for rows: episodes show their show's poster.
    var posterPath: String? {
        switch type {
        case "episode": return grandparentThumb ?? parentThumb ?? thumb
        case "season": return thumb ?? parentThumb
        default: return thumb ?? parentThumb
        }
    }

    var backdropPath: String? { art ?? grandparentArt }

    /// Movies by name; episodes by their show's name.
    var displayTitle: String {
        if type == "episode", let show = grandparentTitle, !show.isEmpty { return show }
        return title
    }

    /// "2020"; "S2 · E3 — Episode title"; "Season 2"; "12 episodes".
    var subtitle: String? {
        switch type {
        case "episode":
            var parts: [String] = []
            if let s = parentIndex { parts.append("S\(s)") }
            if let e = index { parts.append("E\(e)") }
            let code = parts.joined(separator: " · ")
            if code.isEmpty { return title }
            return title.isEmpty ? code : "\(code) — \(title)"
        case "season":
            return leafCount.map { "\($0) episode\($0 == 1 ? "" : "s")" }
        case "show":
            if let y = year { return String(y) }
            return leafCount.map { "\($0) episodes" }
        case "collection":
            return childCount.map { "Collection · \($0) titles" } ?? "Collection"
        default:
            return year.map(String.init)
        }
    }

    /// 0…1 of the way through, while part-watched.
    var progress: Double? {
        guard let offset = viewOffset, let total = duration, total > 0, offset > 0 else { return nil }
        let p = Double(offset) / Double(total)
        return p > 0 && p < 0.98 ? p : nil
    }

    /// Watched (movies, episodes) or every episode watched (shows, seasons).
    var isWatched: Bool {
        switch type {
        case "show", "season":
            if let leaves = leafCount, let seen = viewedLeafCount, leaves > 0 { return seen >= leaves }
            return false
        default:
            return (viewCount ?? 0) > 0 && progress == nil
        }
    }

    /// Unwatched episodes of a show or season.
    var unwatchedCount: Int? {
        guard type == "show" || type == "season", let leaves = leafCount, let seen = viewedLeafCount else { return nil }
        let left = leaves - seen
        return left > 0 ? left : nil
    }

    /// "1 h 52 min" / "48 min".
    var runtime: String? { duration.map { Format.runtime(ms: $0) } }

    /// "2020 · 15 · 1 h 52 min · ★ 7.8" for the details page.
    var facts: String {
        var bits: [String] = []
        if let y = year { bits.append(String(y)) }
        if let r = contentRating, !r.isEmpty { bits.append(r) }
        if let t = runtime, isPlayable { bits.append(t) }
        if let a = audienceRating ?? rating { bits.append(String(format: "★ %.1f", a)) }
        if let m = media.first, let res = Format.resolution(m) { bits.append(res) }
        return bits.joined(separator: " · ")
    }
}

public enum Format {
    public static func runtime(ms: Int) -> String {
        let minutes = max(1, ms / 60_000)
        let h = minutes / 60, m = minutes % 60
        if h == 0 { return "\(m) min" }
        return m == 0 ? "\(h) h" : "\(h) h \(m) min"
    }

    /// "1:02:03" / "2:03".
    public static func clock(seconds: Double) -> String {
        let t = max(0, Int(seconds.isFinite ? seconds : 0))
        let h = t / 3600, m = (t % 3600) / 60, s = t % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }

    /// "4K", "1080p", "720p", "SD".
    public static func resolution(_ media: Media) -> String? {
        if let h = media.height ?? media.width.map({ $0 * 9 / 16 }) {
            if h >= 1600 { return "4K" }
            if h >= 1000 { return "1080p" }
            if h >= 700 { return "720p" }
            return "SD"
        }
        guard let r = media.videoResolution?.lowercased(), !r.isEmpty else { return nil }
        switch r {
        case "4k", "2160": return "4K"
        case "sd": return "SD"
        default: return r.hasSuffix("p") ? r : r + "p"
        }
    }
}

/// When a title counts as watched.
public enum Watch {
    /// Stopped in the last 10%: counts as watched.
    public static func finished(timeMs: Int, durationMs: Int) -> Bool {
        durationMs > 0 && Double(timeMs) >= Double(durationMs) * 0.9
    }
}
