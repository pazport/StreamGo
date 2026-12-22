import Foundation

/// How a video reaches Apple's player.
///  - direct: the original file (MP4/MOV with codecs iPhone plays).
///  - remux: the server repackages it as HLS with video and audio copied when Apple can play
///    them (an MKV with H.264/HEVC, say). Full quality, just a different container.
///  - convert: the server converts the video, up to `maxKbps`, at most 1080p if `limit1080`.
public enum PlaybackMode: Equatable {
    case direct
    case remux
    case convert(maxKbps: Int, limit1080: Bool)

    public var label: String {
        switch self {
        case .direct: return "Original file"
        case .remux: return "Original video and audio, repackaged by the server"
        case .convert(let kbps, _): return "Converted by the server (\(kbps / 1000) Mbps)"
        }
    }
}

/// What this iPhone or iPad can play itself.
public struct DeviceCaps: Equatable {
    public var hevc: Bool
    public var av1: Bool
    /// Hardware decoding above 1080p (every recent iPhone and iPad).
    public var uhd: Bool
    public init(hevc: Bool = true, av1: Bool = false, uhd: Bool = true) { self.hevc = hevc; self.av1 = av1; self.uhd = uhd }
}

public enum PlaybackDecision {
    /// Containers Apple's player opens as files.
    static let directContainers: Set<String> = ["mp4", "m4v", "mov"]
    /// Audio Apple's player plays (AC-3 and E-AC-3 too, including Atmos in E-AC-3).
    static let appleAudio: Set<String> = ["aac", "ac3", "eac3", "mp3", "alac", "flac", "opus"]

    public static func videoOK(_ codec: String?, caps: DeviceCaps) -> Bool {
        switch codec?.lowercased() {
        case "h264", "avc", "avc1": return true
        case "hevc", "h265", "hvc1", "hev1": return caps.hevc
        case "av1": return caps.av1
        default: return false
        }
    }

    public static func audioOK(_ codec: String?) -> Bool {
        guard let c = codec?.lowercased() else { return true } // no audio
        return appleAudio.contains(c)
    }

    /// The first mode to try for [item]: [maxKbps] is the quality picked (0 = original).
    public static func mode(for item: Metadata, caps: DeviceCaps, maxKbps: Int) -> PlaybackMode {
        guard let media = item.media.first else { return .remux }
        if maxKbps > 0, (media.bitrate ?? Int.max) > maxKbps { return .convert(maxKbps: maxKbps, limit1080: false) }
        let tall = (media.height ?? 0) > 1088 || (media.width ?? 0) > 1920
        if !videoOK(media.videoCodec, caps: caps) || (tall && !caps.uhd) {
            return .convert(maxKbps: maxKbps > 0 ? maxKbps : 20_000, limit1080: true)
        }
        let container = (media.parts.first?.container ?? media.container ?? "").lowercased()
        if directContainers.contains(container) && audioOK(chosenAudio(item)?.codec ?? media.audioCodec) && media.parts.count == 1 {
            return .direct
        }
        return .remux
    }

    /// What to try after [mode] fails: original → repackaged → converted at 1080p.
    public static func next(after mode: PlaybackMode, maxKbps: Int) -> PlaybackMode? {
        switch mode {
        case .direct: return .remux
        case .remux: return .convert(maxKbps: maxKbps > 0 ? maxKbps : 20_000, limit1080: true)
        case .convert: return nil
        }
    }

    /// The audio track picked for this user (the server remembers it), else the default one.
    public static func chosenAudio(_ item: Metadata) -> MediaStream? {
        let audio = item.media.first?.parts.first?.streams.filter { $0.streamType == 2 } ?? []
        return audio.first(where: \.selected) ?? audio.first(where: \.isDefault) ?? audio.first
    }
}
