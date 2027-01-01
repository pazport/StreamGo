' Plex helpers shared by every component: headers, URLs, formatting and the
' "which episode does Play start" rule. Functions that take a server or token as an
' argument are pure, so tests can run them without a Roku.

function appVersionString() as string
    return CreateObject("roAppInfo").GetVersion()
end function

function plexHeaders(clientId as string, token = "" as string) as object
    di = CreateObject("roDeviceInfo")
    h = {
        "Accept": "application/json"
        "X-Plex-Product": "StreamGo"
        "X-Plex-Version": appVersionString()
        "X-Plex-Client-Identifier": clientId
        "X-Plex-Platform": "Roku"
        "X-Plex-Platform-Version": di.GetOSVersion().major + "." + di.GetOSVersion().minor
        "X-Plex-Device": "Roku"
        "X-Plex-Device-Name": "StreamGo (" + di.GetModelDisplayName() + ")"
    }
    if token <> "" then h["X-Plex-Token"] = token
    return h
end function

function urlEscape(s as string) as string
    return s.EncodeUriComponent()
end function

' Builds "base?key=value&..." from [[key, value], ...] pairs (values escaped). Pairs rather
' than an associative array, because those don't keep the case of their keys when looped over,
' and Plex parameter names such as maxVideoBitrate are case-sensitive.
function withQuery(base as string, pairs as object) as string
    parts = []
    for each kv in pairs
        if kv[1] <> invalid then parts.Push(kv[0] + "=" + urlEscape(anyToStr(kv[1])))
    end for
    if parts.Count() = 0 then return base
    sep = "?"
    if Instr(1, base, "?") > 0 then sep = "&"
    return base + sep + parts.Join("&")
end function

function anyToStr(v as dynamic) as string
    t = type(v)
    if t = "String" or t = "roString" then return v
    if t = "Boolean" or t = "roBoolean"
        if v then return "1"
        return "0"
    end if
    ' roInteger: what a whole number from JSON is called once it has come back from a Task in
    ' some Rokus and emulators (season and episode numbers, years).
    if t = "Integer" or t = "roInt" or t = "roInteger" or t = "LongInteger" or t = "roLongInteger" then return v.ToStr()
    if t = "Float" or t = "roFloat" or t = "Double" or t = "roDouble" then return Str(v).Trim()
    return ""
end function

' Number from JSON that may be missing.
' True only for a real boolean true (comparing a missing value to true is a runtime error).
function isTrue(v as dynamic) as boolean
    t = type(v)
    if t = "Boolean" or t = "roBoolean" then return v
    return false
end function

function isNumber(v as dynamic) as boolean
    t = type(v)
    return t = "Integer" or t = "roInt" or t = "roInteger" or t = "LongInteger" or t = "roLongInteger" or t = "Float" or t = "roFloat" or t = "Double" or t = "roDouble"
end function

' Plex answers can hold the same name twice with different capitals: "rating" (a number) and
' "Rating" (a list of ratings), "guid" (plex://…) and "Guid" (a list of IMDb/TMDB IDs).
' BrightScript ignores capitals in names, so the list would replace the value: rename the lists
' before reading the answer.
function fixCaseClashes(text as string) as string
    q = Chr(34)
    for each name in ["Rating", "Guid"]
        for each gap in ["", " "]
            text = text.Replace(q + name + q + ":" + gap + "[", q + name + "List" + q + ":" + gap + "[")
        end for
    end for
    return text
end function

function numOr(v as dynamic, fallback as dynamic) as dynamic
    if v = invalid then return fallback
    return v
end function

function strOr(v as dynamic, fallback as string) as string
    if v = invalid then return fallback
    return anyToStr(v)
end function

' ---- Images --------------------------------------------------------------------------------

' A Jellyfin or Emby server (see Jellyfin.brs), rather than Plex.
function isJfServer(server as dynamic) as boolean
    if type(server) <> "roAssociativeArray" then return false
    k = strOr(server.kind, "")
    return k = "jellyfin" or k = "emby"
end function

' The sign-in details both servers want: Jellyfin reads "Authorization", Emby
' "X-Emby-Authorization"; both are sent, with the token as X-Emby-Token.
function jfHeaders(clientId as string, token = "" as string) as object
    di = CreateObject("roDeviceInfo")
    device = di.GetModelDisplayName().Replace(Chr(34), "")
    value = "MediaBrowser Client=" + Chr(34) + "StreamGo" + Chr(34) + ", Device=" + Chr(34) + device + Chr(34) + ", DeviceId=" + Chr(34) + clientId + Chr(34) + ", Version=" + Chr(34) + appVersionString() + Chr(34)
    if token <> "" then value = value + ", Token=" + Chr(34) + token + Chr(34)
    h = { "Accept": "application/json", "Authorization": value, "X-Emby-Authorization": value }
    if token <> "" then h["X-Emby-Token"] = token
    return h
end function

' A Jellyfin/Emby address as typed: no trailing slash, http:// when no scheme was typed, and
' Jellyfin and Emby's usual port 8096 when none was.
function jfBase(typed as string) as string
    u = typed.Trim()
    while Len(u) > 0 and Right(u, 1) = "/"
        u = Left(u, Len(u) - 1)
    end while
    if u = "" then return ""
    hasScheme = Instr(1, LCase(u), "://") > 0
    if not hasScheme
        if Instr(1, u, ":") = 0 and Instr(1, u, "/") = 0 then u = u + ":8096"
        u = "http://" + u
    end if
    return u
end function

' A Jellyfin/Emby path with the sign-in token: Emby reads "api_key", newer Jellyfin "ApiKey".
function jfUrl(server as object, path as string, pairs = invalid as dynamic) as string
    all = []
    if pairs <> invalid
        for each kv in pairs
            all.Push(kv)
        end for
    end if
    all.Push(["api_key", server.token])
    all.Push(["ApiKey", server.token])
    return withQuery(server.uri + path, all)
end function

' A file on the server (a subtitle file kept next to a video), with the token.
function serverFileUrl(server as object, path as string) as string
    if Left(path, 8) = "/Videos/" then return jfUrl(server, path)
    return withQuery(server.uri + path, [["X-Plex-Token", server.token]])
end function

' Server-resized artwork. [path] is a Plex path such as /library/metadata/1/thumb/123, or a
' Jellyfin/Emby one (/Items/...).
function plexImageUrl(server as object, path as dynamic, w as integer, h as integer) as string
    if path = invalid or path = "" then return ""
    if Left(path, 7) = "/Items/" then return jfUrl(server, path, [["maxWidth", w], ["maxHeight", h], ["quality", 85]])
    return withQuery(server.uri + "/photo/:/transcode", [
        ["width", w], ["height", h], ["minSize", 1], ["upscale", 1], ["url", path], ["X-Plex-Token", server.token]
    ])
end function

' The original image, when the resizer fails.
function plexDirectImageUrl(server as object, path as dynamic) as string
    if path = invalid or path = "" then return ""
    if Left(path, 4) = "http" then return path
    if Left(path, 7) = "/Items/" then return jfUrl(server, path)
    return withQuery(server.uri + path, [["X-Plex-Token", server.token]])
end function

' Poster path and the Plex ID it belongs to (for the online artwork fallback).
function posterOf(item as object) as object
    t = strOr(item.type, "")
    if t = "episode"
        p = item.grandparentThumb
        if p = invalid then p = item.parentThumb
        if p = invalid then p = item.thumb
        g = item.grandparentGuid
        if g = invalid then g = item.guid
        return { path: p, guid: g, backdrop: false }
    else if t = "season"
        p = item.thumb
        if p = invalid then p = item.parentThumb
        g = item.parentGuid
        if item.thumb <> invalid or g = invalid then g = item.guid
        return { path: p, guid: g, backdrop: false }
    end if
    return { path: item.thumb, guid: item.guid, backdrop: false }
end function

' Wide 16:9 artwork: an episode's own still, else the backdrop.
function wideOf(item as object) as object
    if strOr(item.type, "") = "episode" and item.thumb <> invalid then return { path: item.thumb, guid: item.guid, backdrop: true }
    p = item.art
    if p = invalid then p = item.grandparentArt
    g = item.guid
    if strOr(item.type, "") = "episode" and item.grandparentGuid <> invalid then g = item.grandparentGuid
    return { path: p, guid: g, backdrop: true }
end function

function backdropOf(item as object) as object
    p = item.art
    if p = invalid then p = item.grandparentArt
    g = item.guid
    t = strOr(item.type, "")
    if (t = "episode" or t = "season") and item.grandparentGuid <> invalid then g = item.grandparentGuid
    if t = "season" and item.parentGuid <> invalid then g = item.parentGuid
    return { path: p, guid: g, backdrop: true }
end function

' Picks poster or backdrop from Plex's online metadata answer (MediaContainer.Metadata[0]).
function pickOnlineArt(json as dynamic) as object
    out = { poster: "", backdrop: "" }
    if json = invalid or json.MediaContainer = invalid or json.MediaContainer.Metadata = invalid then return out
    if json.MediaContainer.Metadata.Count() = 0 then return out
    md = json.MediaContainer.Metadata[0]
    if md.thumb <> invalid and Left(md.thumb, 4) = "http" then out.poster = md.thumb
    if md.art <> invalid and Left(md.art, 4) = "http" then out.backdrop = md.art
    if md.Image <> invalid
        for each im in md.Image
            if out.poster = "" and (im.type = "coverPoster" or im.type = "snapshot") then out.poster = im.url
            if out.backdrop = "" and im.type = "background" then out.backdrop = im.url
        end for
    end if
    return out
end function

' ---- Playback URLs -------------------------------------------------------------------------

function directPlayUrl(server as object, part as object) as string
    if Left(strOr(part.key, ""), 8) = "/Videos/" then return jfUrl(server, part.key)
    return withQuery(server.uri + part.key, [["X-Plex-Token", server.token]])
end function

' HLS from the server's transcoder. opts: maxKbps, copyVideo, copyAudio, maxResolution, burnSubtitles.
' Plex picks what Roku can play from its Roku profile (X-Plex-Platform=Roku).
function transcodeUrl(server as object, clientId as string, ratingKey as string, opts as object) as string
    if isJfServer(server) then return jfTranscodeUrl(server, clientId, ratingKey, opts)
    copyVideo = not (opts.copyVideo <> invalid and not isTrue(opts.copyVideo))
    copyAudio = not (opts.copyAudio <> invalid and not isTrue(opts.copyAudio))
    params = [
        ["path", "/library/metadata/" + ratingKey]
        ["mediaIndex", 0]
        ["partIndex", 0]
        ["protocol", "hls"]
        ["fastSeek", 1]
        ["directPlay", 0]
        ["directStream", copyVideo]
        ["directStreamAudio", copyAudio]
        ["videoQuality", 100]
        ["maxVideoBitrate", numOr(opts.maxKbps, 200000)]
        ["session", CreateObject("roDeviceInfo").GetRandomUUID()]
        ["X-Plex-Client-Identifier", clientId]
        ["X-Plex-Product", "StreamGo"]
        ["X-Plex-Platform", "Roku"]
        ["X-Plex-Device", "Roku"]
        ["X-Plex-Token", server.token]
    ]
    if opts.maxResolution <> invalid then params.Push(["videoResolution", opts.maxResolution])
    ' "Keep original audio": let the stream carry the file's own audio codec, so the server copies it.
    kept = LCase(strOr(opts.keepAudioCodec, ""))
    if kept <> ""
        profile = "add-transcode-target-audio-codec(type=videoProfile&context=streaming&protocol=hls&audioCodec=" + kept + ")"
        profile = profile + "+add-limitation(scope=videoAudioCodec&scopeName=" + kept + "&type=upperBound&name=audio.channels&value=8)"
        params.Push(["X-Plex-Client-Profile-Extra", profile])
    end if
    ' The subtitles picked for this user, drawn into the picture (opts.burnSubtitles).
    if isTrue(opts.burnSubtitles) then params.Push(["subtitles", "burn"]) else params.Push(["subtitles", "none"])
    return withQuery(server.uri + "/video/:/transcode/universal/start.m3u8", params)
end function

' The same from a Jellyfin or Emby server: video copied when allowed (H.264/HEVC), audio copied
' or made AAC/AC3, at most opts.maxKbps and opts.maxResolution. opts.audioIndex picks the audio
' track, opts.subtitleIndex draws those subtitles into the picture.
function jfTranscodeUrl(server as object, clientId as string, ratingKey as string, opts as object) as string
    copyVideo = not (opts.copyVideo <> invalid and not isTrue(opts.copyVideo))
    copyAudio = not (opts.copyAudio <> invalid and not isTrue(opts.copyAudio))
    audio = "aac,ac3,eac3"
    kept = LCase(strOr(opts.keepAudioCodec, ""))
    if kept <> "" then audio = kept + "," + audio
    video = "h264,hevc"
    if not copyVideo then video = "h264"
    params = [
        ["MediaSourceId", ratingKey]
        ["PlaySessionId", CreateObject("roDeviceInfo").GetRandomUUID()]
        ["DeviceId", clientId]
        ["VideoCodec", video]
        ["AudioCodec", audio]
        ["MaxStreamingBitrate", numOr(opts.maxKbps, 120000) * 1000]
        ["TranscodingMaxAudioChannels", 6]
        ["SegmentContainer", "ts"]
        ["BreakOnNonKeyFrames", "true"]
    ]
    ' Converting: the bitrate to aim for too, or Jellyfin shrinks the picture to suit the file's own.
    if not copyVideo
        params.Push(["AllowVideoStreamCopy", "false"])
        params.Push(["VideoBitrate", numOr(opts.maxKbps, 120000) * 1000])
    end if
    if not copyAudio then params.Push(["AllowAudioStreamCopy", "false"])
    res = strOr(opts.maxResolution, "")
    x = Instr(1, res, "x")
    if x > 1
        params.Push(["MaxWidth", Left(res, x - 1)])
        params.Push(["MaxHeight", Mid(res, x + 1)])
    end if
    if opts.audioIndex <> invalid then params.Push(["AudioStreamIndex", opts.audioIndex])
    if opts.subtitleIndex <> invalid and isTrue(opts.burnSubtitles)
        params.Push(["SubtitleStreamIndex", opts.subtitleIndex])
        params.Push(["SubtitleMethod", "Encode"])
    end if
    return jfUrl(server, "/Videos/" + ratingKey + "/master.m3u8", params)
end function

' Watched, for the tick on its tile: a movie or episode played to the end (and not part-way
' through again), or a show or season with every episode watched.
function isWatched(item as object) as boolean
    t = strOr(item.type, "")
    if t = "show" or t = "season"
        leaves = numOr(item.leafCount, 0)
        return leaves > 0 and numOr(item.viewedLeafCount, -1) = leaves
    end if
    if t = "movie" or t = "episode" or t = "clip"
        return numOr(item.viewCount, 0) > 0 and numOr(item.viewOffset, 0) <= 0
    end if
    return false
end function

' Stopped in the last 10% of the video: counts as watched, as Plex itself does.
function watchFinished(timeMs as dynamic, durationMs as dynamic) as boolean
    if timeMs = invalid or durationMs = invalid or durationMs <= 0 then return false
    return timeMs >= durationMs * 0.9
end function

function timelineUrl(server as object, ratingKey as string, state as string, timeMs as integer, durationMs as integer) as string
    return withQuery(server.uri + "/:/timeline", [
        ["ratingKey", ratingKey], ["key", "/library/metadata/" + ratingKey], ["state", state],
        ["time", timeMs], ["duration", durationMs], ["X-Plex-Token", server.token]
    ])
end function

' Roku stream format for a container, or "" when Roku can't open the file directly.
function streamFormatFor(container as dynamic) as string
    c = LCase(strOr(container, ""))
    if c = "mkv" or c = "webm" then return "mkv"
    if c = "mp4" or c = "m4v" or c = "mov" then return "mp4"
    return ""
end function

' Plex codec name -> Roku codec name for CanDecodeVideo / CanDecodeAudio.
function rokuVideoCodec(c as dynamic) as string
    c = LCase(strOr(c, ""))
    if c = "h264" then return "mpeg4 avc"
    if c = "hevc" or c = "h265" then return "hevc"
    if c = "mpeg2video" then return "mpeg2"
    return c
end function

function rokuAudioCodec(c as dynamic) as string
    c = LCase(strOr(c, ""))
    if c = "dca" or c = "dts-hd ma" then return "dts"
    return c
end function

' ---- Text ----------------------------------------------------------------------------------

function formatDuration(ms as dynamic) as string
    if ms = invalid or ms <= 0 then return ""
    mins = Int(ms / 60000)
    if mins < 60 then return mins.ToStr() + " min"
    return Int(mins / 60).ToStr() + "h " + (mins mod 60).ToStr() + "m"
end function

' "2019 · PG-13 · 2h 10m · ★ 7.8", shown over a selected poster with its plot.
function posterFacts(item as object) as string
    parts = []
    t = strOr(item.type, "")
    if t <> "episode" and item.year <> invalid then parts.Push(strOr(item.year, ""))
    cr = strOr(item.contentRating, "")
    if cr <> "" then parts.Push(cr)
    if t = "movie" or t = "episode"
        d = formatDuration(item.duration)
        if d <> "" then parts.Push(d)
    end if
    score = item.audienceRating
    if score = invalid then score = item.rating
    if score <> invalid
        n = Int(Val(anyToStr(score)) * 10 + 0.5)
        if n > 0 then parts.Push("★ " + Int(n / 10).ToStr() + "." + (n mod 10).ToStr())
    end if
    text = ""
    for each p in parts
        if text <> "" then text = text + " · "
        text = text + p
    end for
    return text
end function

function episodeCode(ep as object) as string
    return "S" + strOr(ep.parentIndex, "0") + " · E" + strOr(ep.index, "0")
end function

function displayTitle(item as object) as string
    if strOr(item.type, "") = "episode" and item.grandparentTitle <> invalid then return item.grandparentTitle
    return strOr(item.title, "")
end function

function subtitleOf(item as object) as string
    t = strOr(item.type, "")
    if t = "episode" then return episodeCode(item) + " — " + strOr(item.title, "")
    if t = "season" then return strOr(item.parentTitle, "")
    if t = "collection" then return collectionCount(item)
    if t = "playlist" then return "Playlist · " + itemCountText(item.leafCount)
    if t = "folder" then return "Folder"
    return strOr(item.year, "")
end function

' 0..1 watched fraction, or -1 when not started.
function progressOf(item as object) as float
    d = numOr(item.duration, 0)
    o = numOr(item.viewOffset, 0)
    if d <= 0 or o <= 0 then return -1
    p = o / d
    if p > 1 then p = 1
    return p
end function

' ---- Next episode --------------------------------------------------------------------------

' Which episode the Play button on a show or season starts:
'  - the episode played most recently, resumed, if it isn't finished;
'  - otherwise the one after it;
'  - nothing watched yet: the first episode;
'  - finished the last one: the first unwatched episode, else from the start.
' Specials (season 0) only when resuming one, or when there is nothing else.
' Returns { episode, resume } or invalid.
function nextUp(all as object) as dynamic
    episodes = []
    for each e in all
        if strOr(e.type, "") = "episode" then episodes.Push(e)
    end for
    if episodes.Count() = 0 then return invalid

    regular = []
    for each e in episodes
        if numOr(e.parentIndex, 1) <> 0 then regular.Push(e)
    end for
    if regular.Count() = 0 then regular = episodes
    regular = sortEpisodes(regular)

    last = invalid
    for each e in episodes
        if epPlayed(e)
            if last = invalid or epAfter(e, last) then last = e
        end if
    end for
    if last = invalid then return { episode: regular[0], resume: false }
    if epInProgress(last) then return { episode: last, resume: true }

    i = -1
    for j = 0 to regular.Count() - 1
        if regular[j].ratingKey = last.ratingKey then i = j
    end for
    if i >= 0 and i + 1 < regular.Count()
        n = regular[i + 1]
        return { episode: n, resume: epInProgress(n) }
    end if
    for each e in regular
        if numOr(e.viewCount, 0) = 0 then return { episode: e, resume: epInProgress(e) }
    end for
    return { episode: regular[0], resume: false }
end function

function epInProgress(e as object) as boolean
    return numOr(e.viewOffset, 0) > 0
end function

function epPlayed(e as object) as boolean
    return epInProgress(e) or numOr(e.viewCount, 0) > 0
end function

' True when [a] was played after [b]; without times, the one further along wins.
function epAfter(a as object, b as object) as boolean
    ta = numOr(a.lastViewedAt, 0)
    tb = numOr(b.lastViewedAt, 0)
    if ta <> tb then return ta > tb
    return epOrderKey(a) > epOrderKey(b)
end function

function epOrderKey(e as object) as integer
    return numOr(e.parentIndex, 0) * 10000 + numOr(e.index, 0)
end function

function sortEpisodes(list as object) as object
    ' Insertion sort: lists are short and the order is usually right already.
    out = []
    for each e in list
        k = epOrderKey(e)
        at = out.Count()
        while at > 0 and epOrderKey(out[at - 1]) > k
            at = at - 1
        end while
        out.Push(invalid)
        j = out.Count() - 1
        while j > at
            out[j] = out[j - 1]
            j = j - 1
        end while
        out[at] = e
    end for
    return out
end function

' Episode list for the hubs: keeps one entry per title (Plex returns some hubs twice).
function dedupeHubs(hubs as object) as object
    seen = {}
    out = []
    for each h in hubs
        title = strOr(h.title, "")
        if title <> "" and not seen.DoesExist(title) and h.Metadata <> invalid and h.Metadata.Count() > 0
            seen[title] = true
            out.Push(h)
        end if
    end for
    return out
end function

' ---- Details page extras (match the Android app's DetailsInfo) -----------------------------

' Cast first (with the character they play), then director, writers and producers, one entry
' per name. Each: { name, id, kind, label, thumb }; kind is the library filter (actor etc.).
function peopleOf(item as object) as object
    out = []
    index = {}
    groups = [[item.Role, "actor", ""], [item.Director, "director", "Director"], [item.Writer, "writer", "Writer"], [item.Producer, "producer", "Producer"]]
    for each g in groups
        if g[0] <> invalid
            for each tg in g[0]
                nm = strOr(tg.tag, "").Trim()
                if nm <> ""
                    th = strOr(tg.thumb, "")
                    if index.DoesExist(nm)
                        known = out[index[nm]]
                        if known.thumb = "" then known.thumb = th
                    else
                        what = g[2]
                        if g[1] = "actor" then what = strOr(tg.role, "").Trim()
                        index[nm] = out.Count()
                        out.Push({ name: nm, id: strOr(tg.id, ""), kind: g[1], label: what, thumb: th })
                    end if
                end if
            end for
        end if
    end for
    return out
end function

' "SR" for Sam Rockwell, "M" for Madonna.
function initialsOf(nm as string) as string
    words = []
    for each w in nm.Replace("-", " ").Split(" ")
        c = Left(w, 1)
        if c <> "" and LCase(c) <> UCase(c) then words.Push(UCase(c))
    end for
    if words.Count() = 0 then return UCase(Left(nm, 1))
    if words.Count() = 1 then return words[0]
    return words[0] + words[words.Count() - 1]
end function

' 7.84 -> "7.8", 7 -> "7.0".
function oneDecimal(v as dynamic) as string
    n = Int(v * 10 + 0.5)
    return Int(n / 10).ToStr() + "." + (n mod 10).ToStr()
end function

function describeRating(v as dynamic, image as dynamic, audience as boolean) as string
    ' Only a number: see fixCaseClashes (details saved before that fix can hold a list here).
    if not isNumber(v) then return ""
    if v <= 0 then return ""
    src = LCase(strOr(image, ""))
    if src = ""
        if audience then return ""
        return "★ " + oneDecimal(v)
    end if
    if Left(src, 14) = "rottentomatoes"
        if audience then return "Audience " + Int(v * 10 + 0.5).ToStr() + "%"
        return "Rotten Tomatoes " + Int(v * 10 + 0.5).ToStr() + "%"
    end if
    if Left(src, 4) = "imdb" then return "IMDb " + oneDecimal(v)
    if Left(src, 10) = "themoviedb" then return "TMDB " + oneDecimal(v)
    return "★ " + oneDecimal(v)
end function

' Ratings with their source, e.g. ["Rotten Tomatoes 94%", "Audience 89%"].
function ratingsOf(item as object) as object
    out = []
    a = describeRating(item.rating, item.ratingImage, false)
    if a <> "" then out.Push(a)
    b = describeRating(item.audienceRating, item.audienceRatingImage, true)
    if b <> "" and b <> a then out.Push(b)
    return out
end function

function tagNames(tags as dynamic, max = 0 as integer) as string
    names = []
    if tags = invalid then return ""
    for each tg in tags
        if max = 0 or names.Count() < max then names.Push(strOr(tg.tag, ""))
    end for
    return names.Join(", ")
end function

' "Comedy, Family".
function genresOf(item as object) as string
    return tagNames(item.Genre, 3)
end function

' "17 December 1975" from "1975-12-17".
function releaseDateOf(iso as dynamic) as string
    s = strOr(iso, "")
    if Len(s) < 10 then return ""
    parts = Left(s, 10).Split("-")
    if parts.Count() <> 3 then return ""
    mo = Int(Val(parts[1]))
    d = Int(Val(parts[2]))
    if mo < 1 or mo > 12 or d < 1 then return ""
    months = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]
    return d.ToStr() + " " + months[mo - 1] + " " + parts[0]
end function

' "MKV · 58.3 GB · 62 Mbps".
function fileLineOf(md as dynamic) as string
    if md = invalid then return ""
    out = []
    pt = invalid
    if md.Part <> invalid and md.Part.Count() > 0 then pt = md.Part[0]
    cont = invalid
    if pt <> invalid then cont = pt.container
    if cont = invalid then cont = md.container
    if cont <> invalid then out.Push(UCase(strOr(cont, "")))
    if pt <> invalid and pt.size <> invalid
        if pt.size > 0 then out.Push(oneDecimal(pt.size / 1000000000#) + " GB")
    end if
    br = numOr(md.bitrate, 0)
    if br >= 1000
        out.Push(Int(br / 1000).ToStr() + " Mbps")
    else if br > 0
        out.Push(br.ToStr() + " kbps")
    end if
    return out.Join(" · ")
end function

function listingOf(values as object, max as integer) as string
    shown = []
    for each v in values
        if shown.Count() < max then shown.Push(v)
    end for
    s = shown.Join(", ")
    if values.Count() > max then s = s + " +" + (values.Count() - max).ToStr() + " more"
    return s
end function

function channelsName(n as dynamic) as string
    if n = invalid then return ""
    if n = 1 then return "mono"
    if n = 2 then return "stereo"
    if n = 6 then return "5.1"
    if n = 8 then return "7.1"
    return n.ToStr() + "ch"
end function

' Label and value pairs for the "Details" section, skipping anything not known.
function factsOf(item as object) as object
    out = []
    rd = releaseDateOf(item.originallyAvailableAt)
    if rd <> "" then out.Push(["Released", rd])
    st = strOr(item.studio, "")
    if st <> "" then out.Push(["Studio", st])
    if item.Country <> invalid and item.Country.Count() > 0 then out.Push(["Country", tagNames(item.Country)])
    if item.Director <> invalid and item.Director.Count() > 0
        lbl = "Director"
        if item.Director.Count() > 1 then lbl = "Directors"
        out.Push([lbl, tagNames(item.Director)])
    end if
    if item.Writer <> invalid and item.Writer.Count() > 0
        lbl = "Writer"
        if item.Writer.Count() > 1 then lbl = "Writers"
        out.Push([lbl, tagNames(item.Writer, 4)])
    end if
    md = invalid
    if item.Media <> invalid and item.Media.Count() > 0 then md = item.Media[0]
    streams = []
    if md <> invalid and md.Part <> invalid and md.Part.Count() > 0 and md.Part[0].Stream <> invalid then streams = md.Part[0].Stream
    video = ""
    audio = []
    subs = []
    seenSubs = {}
    for each s in streams
        k = numOr(s.streamType, 0)
        if k = 1 and video = ""
            video = strOr(s.displayTitle, UCase(strOr(s.codec, "")))
        else if k = 2
            a = strOr(s.displayTitle, strOr(s.extendedDisplayTitle, ""))
            if a <> "" then audio.Push(a)
        else if k = 3
            lang = strOr(s.language, strOr(s.displayTitle, ""))
            if lang <> "" and not seenSubs.DoesExist(lang)
                seenSubs[lang] = true
                subs.Push(lang)
            end if
        end if
    end for
    if video <> "" then out.Push(["Video", video])
    if audio.Count() > 0 then out.Push(["Audio", listingOf(audio, 3)])
    if subs.Count() > 0 then out.Push(["Subtitles", listingOf(subs, 6)])
    if streams.Count() = 0 and md <> invalid
        vparts = []
        if md.videoResolution <> invalid
            r = anyToStr(md.videoResolution)
            if isDigits(r) then r = r + "p" else r = UCase(r)
            vparts.Push(r)
        end if
        if md.videoCodec <> invalid then vparts.Push(UCase(strOr(md.videoCodec, "")))
        if vparts.Count() > 0 then out.Push(["Video", vparts.Join(" ")])
        if md.audioCodec <> invalid
            au = UCase(strOr(md.audioCodec, ""))
            ch = channelsName(md.audioChannels)
            if ch <> "" then au = au + " " + ch
            out.Push(["Audio", au])
        end if
    end if
    fl = fileLineOf(md)
    if fl <> "" then out.Push(["File", fl])
    return out
end function

' Newest first, by year.
function sortByYearDesc(list as object) as object
    return insertionSort(list, "year")
end function

' Release order: by date, then year (a collection's films).
function sortByRelease(list as object) as object
    return insertionSort(list, "release")
end function

function sortKeyOf(it as object, how as string) as string
    if how = "year" then return Right("0000" + strOr(it.year, "0"), 4)
    d = strOr(it.originallyAvailableAt, "")
    if d = "" then d = strOr(it.year, "9999")
    return d
end function

function insertionSort(list as object, how as string) as object
    out = []
    for each it in list
        k = sortKeyOf(it, how)
        at = out.Count()
        if how = "year"
            while at > 0 and sortKeyOf(out[at - 1], how) < k
                at = at - 1
            end while
        else
            while at > 0 and sortKeyOf(out[at - 1], how) > k
                at = at - 1
            end while
        end if
        out.Push(invalid)
        j = out.Count() - 1
        while j > at
            out[j] = out[j - 1]
            j = j - 1
        end while
        out[at] = it
    end for
    return out
end function

' Plex's related hubs without the current item, without empty hubs and without the hub about
' [lead] (our own "More with" row covers it). Each: { title, items }.
function relatedRows(hubs as object, currentKey as string, lead as string) as object
    out = []
    for each h in hubs
        title = strOr(h.title, "")
        skip = title = "" or (lead <> "" and Instr(1, LCase(title), LCase(lead)) > 0)
        if not skip and h.Metadata <> invalid
            keep = []
            for each it in h.Metadata
                if strOr(it.ratingKey, "") <> currentKey then keep.Push(it)
            end for
            if keep.Count() > 0 then out.Push({ title: title, items: keep })
        end if
    end for
    return out
end function

' Items not already in [seen] (ratingKey -> true), which is updated, and not [skipKey].
function newItems(items as object, seen as object, skipKey = "" as string) as object
    out = []
    for each it in items
        k = strOr(it.ratingKey, "")
        if k <> "" and k <> skipKey and not seen.DoesExist(k)
            seen[k] = true
            out.Push(it)
        end if
    end for
    return out
end function

function isDigits(s as string) as boolean
    if s = "" then return false
    for i = 1 to Len(s)
        c = Mid(s, i, 1)
        if c < "0" or c > "9" then return false
    end for
    return true
end function

' ---- Versions and What's new ---------------------------------------------------------------

' "1.0.28": the manifest's version (GetVersion pads the build number, e.g. "1.0.00028").
function appVersionName() as string
    a = CreateObject("roAppInfo")
    return a.GetValue("major_version") + "." + a.GetValue("minor_version") + "." + Int(Val(a.GetValue("build_version"))).ToStr()
end function

' -1, 0 or 1, comparing "1.0.9" with "1.0.10" by number. Missing parts count as 0.
function compareVersions(a as dynamic, b as dynamic) as integer
    pa = strOr(a, "").Replace("v", "").Split(".")
    pb = strOr(b, "").Replace("v", "").Split(".")
    n = pa.Count()
    if pb.Count() > n then n = pb.Count()
    for i = 0 to n - 1
        x = 0
        y = 0
        if i < pa.Count() then x = Int(Val(pa[i]))
        if i < pb.Count() then y = Int(Val(pb[i]))
        if x < y then return -1
        if x > y then return 1
    end for
    return 0
end function

' Releases newer than [lastSeen], up to [current], that changed something; newest first.
' [all] is whats_new.json: [{ version, changes: [{ title, details }] }].
function notesSince(all as dynamic, lastSeen as string, current as string) as object
    out = []
    if type(all) <> "roArray" then return out
    for each r in all
        v = strOr(r.version, "")
        if compareVersions(v, lastSeen) > 0 and compareVersions(v, current) <= 0 and r.changes <> invalid and r.changes.Count() > 0
            out.Push(r)
        end if
    end for
    return out
end function

' Text for the What's new dialog: each release's changes as bullets, with the version as a
' heading when there's more than one.
function whatsNewText(releasesList as object) as string
    lines = []
    for each r in releasesList
        if releasesList.Count() > 1
            if lines.Count() > 0 then lines.Push("")
            lines.Push("Version " + strOr(r.version, ""))
        end if
        for each c in r.changes
            lines.Push("•  " + strOr(c.title, ""))
            d = strOr(c.details, "")
            ' Not indented: wrapped lines wouldn't keep the indent.
            if d <> "" then lines.Push(d.Replace(Chr(10) + Chr(10), Chr(10)))
        end for
    end for
    return lines.Join(Chr(10))
end function

' ---- Server connections --------------------------------------------------------------------

' Lower is better: HTTPS (the server's own domain or its plex.direct address) before plain HTTP,
' the local network before the internet, Plex's relay last. Plain HTTP is only used when no
' HTTPS address answers.
function connectionRank(c as object) as integer
    rank = 0
    if LCase(Left(strOr(c.uri, ""), 8)) <> "https://" and LCase(strOr(c.protocol, "")) <> "https" then rank = rank + 4
    if not isTrue(c.local) then rank = rank + 2
    if isTrue(c.relay) then rank = rank + 8
    ' Your own domain before Plex's automatic plex.direct address.
    if Instr(1, LCase(strOr(c.uri, "")), ".plex.direct") > 0 then rank = rank + 1
    return rank
end function

' Only worth looking for the server's custom access URLs when a better address could exist.
' Fine already: HTTPS on the local network, or HTTPS on your own domain.
function couldDoBetter(c as object) as boolean
    https = LCase(Left(strOr(c.uri, ""), 8)) = "https://" or LCase(strOr(c.protocol, "")) = "https"
    plexDirect = Instr(1, LCase(strOr(c.uri, "")), ".plex.direct") > 0
    return not (https and (isTrue(c.local) or not plexDirect))
end function

' Puts the token in the address too (as Plex's own web app does) for requests to a Plex
' server: a reverse proxy in front of it (e.g. for your own domain) may drop the X-Plex-Token
' header, and the server then answers 401. Not for plex.tv.
function withTokenInUrl(url as string, token as dynamic) as string
    if type(token) <> "roString" and type(token) <> "String" then return url
    if token = "" or Instr(1, url, "X-Plex-Token=") > 0 then return url
    host = LCase(url)
    p = Instr(1, host, "://")
    if p > 0 then host = Mid(host, p + 3)
    for each sepChar in ["/", "?", ":"]
        q = Instr(1, host, sepChar)
        if q > 0 then host = Left(host, q - 1)
    end for
    if host = "plex.tv" or Right(host, 8) = ".plex.tv" then return url
    return withQuery(url, [["X-Plex-Token", token]])
end function

' Same address, ignoring a default port, a trailing slash and letter case.
function sameAddress(a as string, b as string) as boolean
    return normAddress(a) = normAddress(b)
end function

function normAddress(u as string) as string
    u = LCase(u.Trim())
    while Right(u, 1) = "/"
        u = Left(u, Len(u) - 1)
    end while
    if Left(u, 8) = "https://" and Right(u, 4) = ":443" then u = Left(u, Len(u) - 4)
    if Left(u, 7) = "http://" and Right(u, 3) = ":80" then u = Left(u, Len(u) - 3)
    return u
end function

' Plex's addresses plus custom ones not already among them (as remote addresses).
function withExtraConnections(conns as object, extra as object) as object
    out = []
    for each c in conns
        out.Push(c)
    end for
    for each e in extra
        dup = false
        for each c in out
            if sameAddress(strOr(c.uri, ""), e) then dup = true
        end for
        if not dup
            proto = "http"
            if LCase(Left(e, 8)) = "https://" then proto = "https"
            out.Push({ uri: e, local: false, relay: false, protocol: proto })
        end if
    end for
    return out
end function

' The server's "Custom server access URLs" (Settings > Network) from a /:/prefs answer.
function parseCustomConnections(json as dynamic) as object
    out = []
    if json = invalid or json.MediaContainer = invalid or type(json.MediaContainer.Setting) <> "roArray" then return out
    for each st in json.MediaContainer.Setting
        if strOr(st.id, "") = "customConnections"
            for each part in strOr(st.value, "").Split(",")
                u = part.Trim()
                while Right(u, 1) = "/"
                    u = Left(u, Len(u) - 1)
                end while
                lu = LCase(u)
                if Left(lu, 7) = "http://" or Left(lu, 8) = "https://" then out.Push(u)
            end for
        end if
    end for
    return out
end function

' ---- Search ------------------------------------------------------------------------------------

' Movies, shows, episodes and collections in a Plex search answer, whichever form it takes: /hubs/search
' (MediaContainer.Hub[].Metadata[]) or /library/search (MediaContainer.SearchResult[].Metadata,
' one item each). Each title once.
' "Collection · 12 titles" (or just "Collection").
function collectionCount(item as object) as string
    n = numOr(item.childCount, 0)
    if n = 1 then return "Collection · 1 title"
    if n > 1 then return "Collection · " + n.ToStr() + " titles"
    return "Collection"
end function

' Which search answer to use for one server, once one or both are in. [hub] and [library] are
' invalid while waiting, else { ok, items }. Returns { items, mode, error } or invalid to wait:
'  - hub search found something: use it (and keep asking hub search on this server);
'  - otherwise library search's answer, once in (and ask library search first next time).
function chooseSearch(hub as dynamic, library as dynamic) as dynamic
    if hub <> invalid and hub.ok and hub.items.Count() > 0 then return { items: hub.items, mode: "hub" }
    if hub = invalid or library = invalid then return invalid
    if library.ok and library.items.Count() > 0 then return { items: library.items, mode: "library" }
    if library.ok or hub.ok then return { items: [], mode: "" }
    return { items: [], mode: "", error: true }
end function

function searchItemsOf(json as dynamic) as object
    out = []
    if json = invalid or json.MediaContainer = invalid then return out
    mc = json.MediaContainer
    found = []
    if mc.Hub <> invalid
        for each h in mc.Hub
            addSearchItems(found, h.Metadata)
            addSearchItems(found, h.Directory) ' collections can come as Directory entries
        end for
    end if
    if mc.SearchResult <> invalid
        for each r in mc.SearchResult
            addSearchItems(found, r.Metadata)
            addSearchItems(found, r.Directory)
        end for
    end if
    addSearchItems(found, mc.Metadata)
    addSearchItems(found, mc.Directory)
    seen = {}
    for each it in found
        t = strOr(it.type, "")
        k = strOr(it.ratingKey, "")
        if (t = "movie" or t = "show" or t = "episode" or t = "collection") and k <> "" and not seen.DoesExist(k)
            seen[k] = true
            out.Push(it)
        end if
    end for
    return out
end function

sub addSearchItems(found as object, v as dynamic)
    if type(v) = "roArray"
        for each it in v
            if type(it) = "roAssociativeArray" then found.Push(it)
        end for
    else if type(v) = "roAssociativeArray"
        found.Push(v)
    end if
end sub

' The library a search result is in: the server's own name for it, or else its section ID
' looked up in [names] (section key -> library title). "" when neither is known.
function libraryNameOf(it as object, names as dynamic) as string
    n = strOr(it.librarySectionTitle, "")
    if n <> "" then return n
    if names = invalid or it.librarySectionID = invalid then return ""
    key = it.librarySectionID
    if type(key) <> "roString" and type(key) <> "String" then key = Int(numOr(key, 0)).ToStr()
    return strOr(names[key], "")
end function

' Collections first (they're few and easy to miss among episodes), then the rest, each once.
function mergeCollections(cols as object, items as object) as object
    out = []
    seen = {}
    addUnseen(out, seen, cols, true)
    addUnseen(out, seen, items, true)
    addUnseen(out, seen, items, false)
    return out
end function

' Adds the items of [list] that are (or, with collections false, aren't) collections and
' aren't in [seen] yet.
sub addUnseen(out as object, seen as object, list as object, collections as boolean)
    for each it in list
        k = strOr(it.ratingKey, "")
        if (strOr(it.type, "") = "collection") = collections and not seen.DoesExist(k)
            seen[k] = true
            out.Push(it)
        end if
    end for
end sub

' The item with its artwork as full addresses on [server], so it shows while another server is
' the selected one.
function withServerArt(item as object, server as object) as object
    out = {}
    out.Append(item)
    for each f in ["thumb", "art", "parentThumb", "grandparentThumb", "grandparentArt"]
        p = strOr(item[f], "")
        if Left(p, 1) = "/"
            sep = "?"
            if Instr(1, p, "?") > 0 then sep = "&"
            out[f] = server.uri + p + sep + "X-Plex-Token=" + urlEscape(strOr(server.token, ""))
        end if
    end for
    return out
end function

' Seasons or episodes in a list answer. Some servers list seasons as Directory entries rather
' than Metadata, so both count; entries without a ratingKey ("All episodes") are left out.
function listItemsOf(json as object) as object
    out = []
    if type(json) <> "roAssociativeArray" then return out
    mc = json.MediaContainer
    if type(mc) <> "roAssociativeArray" then return out
    seen = {}
    for each name in ["Metadata", "Directory"]
        list = mc[name]
        if type(list) = "roArray"
            for each it in list
                if type(it) = "roAssociativeArray"
                    k = strOr(it.ratingKey, "")
                    if k <> "" and not seen.DoesExist(k)
                        seen[k] = true
                        out.Push(it)
                    end if
                end if
            end for
        end if
    end for
    return out
end function

' Just the seasons in a show's children.
function seasonsOf(items as object) as object
    out = []
    for each it in items
        if strOr(it.type, "") = "season" then out.Push(it)
    end for
    return out
end function

' How many times an address that isn't local or plex.direct is asked which server it is: a
' domain that spreads requests over several servers gives itself away.
function identityChecks(c as object) as integer
    if isTrue(c.local) or Instr(1, LCase(strOr(c.uri, "")), ".plex.direct") > 0 then return 1
    return 5
end function

' The machineIdentifier in an /identity answer (JSON or XML), or "" if there is none.
function identityOf(body as dynamic) as string
    if type(body) <> "roString" and type(body) <> "String" then return ""
    at = Instr(1, body, "machineIdentifier")
    if at = 0 then return ""
    rest = Mid(body, at + 17)
    q = Instr(1, rest, Chr(34))
    if q = 0 then return ""
    sepPart = Left(rest, q - 1)
    ' "machineIdentifier":"x" (JSON) has the closing quote first; skip it.
    if sepPart = "" then
        rest = Mid(rest, 2)
        q = Instr(1, rest, Chr(34))
        if q = 0 then return ""
    end if
    rest = Mid(rest, q + 1)
    e = Instr(1, rest, Chr(34))
    if e = 0 then return ""
    return Left(rest, e - 1)
end function

' Given what each /identity check said (invalid = no answer, "" = answered without an ID): true
' when at least one answered and none named a server other than expected.
function sameServerIds(ids as object, expected as string) as boolean
    answered = false
    for each id in ids
        if id <> invalid
            answered = true
            if expected <> "" and id <> "" and id <> expected then return false
        end if
    end for
    return answered
end function

' ---- File details: quality, audio format, audio languages -------------------------------------

function firstPartOf(item as object) as dynamic
    if item = invalid or type(item.Media) <> "roArray" or item.Media.Count() = 0 then return invalid
    md = item.Media[0]
    if type(md.Part) <> "roArray" or md.Part.Count() = 0 then return invalid
    return md.Part[0]
end function

function streamsOfType(item as object, kind as integer) as object
    out = []
    p = firstPartOf(item)
    if p = invalid or type(p.Stream) <> "roArray" then return out
    for each s in p.Stream
        if numOr(s.streamType, 0) = kind then out.Push(s)
    end for
    return out
end function

function audioStreamsOf(item as object) as object
    return streamsOfType(item, 2)
end function

' The audio track that plays: picked for this user, else the file's default, else the first.
function chosenAudioOf(item as object) as dynamic
    all = audioStreamsOf(item)
    for each s in all
        if isTrue(s.selected) then return s
    end for
    for each s in all
        if isTrue(s.default) then return s
    end for
    if all.Count() > 0 then return all[0]
    return invalid
end function

' "4K Dolby Vision", "1080p HDR", "720p".
function qualityOf(item as object) as string
    if item = invalid or type(item.Media) <> "roArray" or item.Media.Count() = 0 then return ""
    r = LCase(anyToStr(item.Media[0].videoResolution))
    res = ""
    if r = "4k" or r = "2160"
        res = "4K"
    else if r <> "" and Val(r) > 0
        res = r + "p"
    else if r <> ""
        res = UCase(r)
    end if
    rng = ""
    vids = streamsOfType(item, 1)
    if vids.Count() > 0
        v = vids[0]
        dt = strOr(v.displayTitle, "")
        if isTrue(v.DOVIPresent) or Instr(1, LCase(dt), "dovi") > 0
            rng = "Dolby Vision"
        else if strOr(v.colorTrc, "") = "smpte2084" or Instr(1, UCase(dt), "HDR") > 0
            rng = "HDR"
        else if strOr(v.colorTrc, "") = "arib-std-b67"
            rng = "HLG"
        end if
    end if
    if res <> "" and rng <> "" then return res + " " + rng
    return res + rng
end function

function channelLabel(n as dynamic) as string
    c = numOr(n, 0)
    if c = 1 then return "Mono"
    if c = 2 then return "Stereo"
    if c = 3 then return "2.1"
    if c = 6 then return "5.1"
    if c = 7 then return "6.1"
    if c = 8 then return "7.1"
    if c > 0 then return c.ToStr() + "ch"
    return ""
end function

function codecName(codec as dynamic, text as string) as string
    c = LCase(strOr(codec, ""))
    t = LCase(text)
    if c = "" then return "Audio"
    if c = "aac" then return "AAC"
    if c = "ac3" then return "Dolby Digital"
    if c = "eac3" then return "Dolby Digital+"
    if c = "truehd" then return "TrueHD"
    if c = "dca-ma" or c = "dts-hd ma" then return "DTS-HD MA"
    if c = "dca" or c = "dts"
        if Instr(1, t, "dts-hd ma") > 0 or Instr(1, t, "dts-hd master") > 0 then return "DTS-HD MA"
        if Instr(1, t, "dts:x") > 0 then return "DTS:X"
        return "DTS"
    end if
    if c = "flac" then return "FLAC"
    if c = "opus" then return "Opus"
    if c = "mp3" then return "MP3"
    if c = "vorbis" then return "Vorbis"
    if c = "alac" then return "ALAC"
    if Left(c, 3) = "pcm" then return "PCM"
    return UCase(c)
end function

' "AAC 5.1", "TrueHD Atmos 7.1".
function audioFormatOf(s as object) as string
    text = strOr(s.displayTitle, "") + " " + strOr(s.extendedDisplayTitle, "") + " " + strOr(s.title, "")
    name = codecName(s.codec, text)
    if Instr(1, LCase(text), "atmos") > 0 and Instr(1, name, "Atmos") = 0 then name = name + " Atmos"
    ch = channelLabel(s.channels)
    if ch <> "" then return name + " " + ch
    return name
end function

' The file's main audio when there are no track details: "AAC Stereo".
function mediaAudioFormat(item as object) as string
    if item = invalid or type(item.Media) <> "roArray" or item.Media.Count() = 0 then return ""
    md = item.Media[0]
    if md.audioCodec = invalid then return ""
    name = codecName(md.audioCodec, "")
    ch = channelLabel(md.audioChannels)
    if ch <> "" then return name + " " + ch
    return name
end function

' Three-letter language code, whichever form it came in ("en", "eng", "fre", "fr" -> "fra").
function iso3(code as dynamic) as string
    c = LCase(strOr(code, ""))
    dash = Instr(1, c, "-")
    if dash > 0 then c = Left(c, dash - 1)
    if c = "" then return ""
    m3 = { fre: "fra", ger: "deu", dut: "nld", chi: "zho", cze: "ces", gre: "ell", per: "fas", rum: "ron", slo: "slk", ice: "isl", arm: "hye", baq: "eus", mac: "mkd", may: "msa", alb: "sqi", bur: "mya", geo: "kat", tib: "bod", wel: "cym" }
    if m3.DoesExist(c) then return m3[c]
    m2 = { en: "eng", fr: "fra", de: "deu", es: "spa", it: "ita", pt: "por", nl: "nld", sv: "swe", no: "nor", nb: "nob", da: "dan", fi: "fin", pl: "pol", ru: "rus", uk: "ukr", cs: "ces", el: "ell", tr: "tur", ar: "ara", he: "heb", hi: "hin", ja: "jpn", ko: "kor", zh: "zho", th: "tha", hu: "hun", ro: "ron", ga: "gle", cy: "cym", is: "isl" }
    if m2.DoesExist(c) then return m2[c]
    return c
end function

' "English", from the track's language name, or its code.
function languageOf(s as object) as string
    name = strOr(s.language, "")
    if name <> "" and LCase(name) <> "unknown" then return name
    code = iso3(strOr(s.languageCode, strOr(s.languageTag, "")))
    names = { eng: "English", fra: "French", deu: "German", spa: "Spanish", ita: "Italian", por: "Portuguese", nld: "Dutch", swe: "Swedish", nor: "Norwegian", dan: "Danish", fin: "Finnish", pol: "Polish", rus: "Russian", jpn: "Japanese", kor: "Korean", zho: "Chinese", hin: "Hindi", ara: "Arabic", tur: "Turkish" }
    if names.DoesExist(code) then return names[code]
    return UCase(code)
end function

' Each audio language once, in file order.
function audioLanguagesOf(item as object) as object
    out = []
    seen = {}
    for each s in audioStreamsOf(item)
        l = languageOf(s)
        if l <> "" and not seen.DoesExist(l)
            seen[l] = true
            out.Push(l)
        end if
    end for
    return out
end function

' One line per track in the audio picker: "English · Dolby Digital 5.1 · Commentary".
function trackLabelOf(s as object) as string
    lang = languageOf(s)
    if lang = "" then lang = "Unknown language"
    text = lang + " · " + audioFormatOf(s)
    t = strOr(s.title, "")
    if t <> "" and LCase(t) <> LCase(lang) then text = text + " · " + t
    return text
end function

function languageKeyOf(s as object) as string
    k = iso3(strOr(s.languageCode, strOr(s.languageTag, "")))
    if k = "" then k = LCase(strOr(s.language, ""))
    return k
end function

' The track in language [key] to play instead of the current one, or invalid to keep it: the
' main track in that language (most channels, not a commentary).
function preferLanguageOf(item as object, key as string) as dynamic
    if key = "" then return invalid
    cur = chosenAudioOf(item)
    if cur <> invalid and languageKeyOf(cur) = key then return invalid
    best = invalid
    bestScore = -1000
    for each s in audioStreamsOf(item)
        if languageKeyOf(s) = key
            score = numOr(s.channels, 0)
            if Instr(1, LCase(strOr(s.title, "")), "comment") > 0 then score = score - 100
            if score > bestScore
                best = s
                bestScore = score
            end if
        end if
    end for
    return best
end function

' Marks track [id] as the chosen audio of [item] (changes item).
sub selectAudioIn(item as object, id as dynamic)
    for each s in audioStreamsOf(item)
        s.selected = (anyToStr(s.id) = anyToStr(id))
    end for
end sub

' Position of [s] among the file's audio tracks, or -1.
function audioOrdinalOf(item as object, s as object) as integer
    all = audioStreamsOf(item)
    for i = 0 to all.Count() - 1
        if anyToStr(all[i].id) = anyToStr(s.id) then return i
    end for
    return -1
end function

' The show an episode or season belongs to, for remembering its audio language.
function showKeyOf(item as object) as string
    t = strOr(item.type, "")
    if t = "show" then return strOr(item.ratingKey, "")
    if t = "season" then return strOr(item.parentRatingKey, "")
    if t = "episode" then return strOr(item.grandparentRatingKey, "")
    return ""
end function

' ---- Home rows (match the Android app's HomeHubs) -------------------------------------------

' Where a home row goes: Recently added TV, Recently added movies, Popular, then everything else
' in the server's order. Plex names these rows in several ways ("Recently Added TV",
' "home.television.recent", "tv.recentlyadded"...), so this reads the title and identifier together.
function homeHubRank(h as object) as integer
    s = LCase(strOr(h.title, "") + " " + strOr(h.hubIdentifier, "") + " " + strOr(h.type, ""))
    added = Instr(1, s, "recently added") > 0 or Instr(1, s, "recentlyadded") > 0 or Instr(1, s, ".recent ") > 0
    if added
        if Instr(1, s, "tv") > 0 or Instr(1, s, "television") > 0 or Instr(1, s, "show") > 0 or Instr(1, s, "episode") > 0 or Instr(1, s, "season") > 0 then return 1
        if Instr(1, s, "movie") > 0 or Instr(1, s, "film") > 0 then return 2
    end if
    if Instr(1, s, "popular") > 0 then return 3
    return 4
end function

' [hubs] in home order (see homeHubRank), keeping the server's order within each group.
function orderHomeHubs(hubs as object) as object
    out = []
    for rank = 1 to 4
        for each h in hubs
            if homeHubRank(h) = rank then out.Push(h)
        end for
    end for
    return out
end function

' True for a row this app shows on its own (Continue watching) or can't show.
function isContinueHub(h as object) as boolean
    s = LCase(strOr(h.hubIdentifier, "") + " " + strOr(h.title, ""))
    return Instr(1, s, "home.continue") > 0 or Instr(1, s, "continue watching") > 0
end function

' The rows a hub list answer holds, whether the server sent Hub[] or (for one hub's own
' address) the items straight in the container.
function hubItemsOf(json as dynamic) as object
    if type(json) <> "roAssociativeArray" or json.MediaContainer = invalid then return []
    mc = json.MediaContainer
    if type(mc.Metadata) = "roArray" then return mc.Metadata
    if type(mc.Hub) = "roArray"
        for each h in mc.Hub
            if type(h.Metadata) = "roArray" and h.Metadata.Count() > 0 then return h.Metadata
        end for
    end if
    return []
end function

' "Popular in your libraries": the most played titles across [items], most first, at most [limit].
function popularOf(items as object, limit = 20 as integer) as object
    played = []
    for each it in items
        if type(it) = "roAssociativeArray" and isNumber(it.viewCount)
            if it.viewCount > 0 then played.Push(it)
        end if
    end for
    played.SortBy("viewCount", "r")
    out = []
    for each it in played
        if out.Count() >= limit then exit for
        out.Push(it)
    end for
    return out
end function

' The ids of [sections] joined with commas, for /hubs/promoted.
function sectionIds(sections as object) as string
    ids = []
    for each s in sections
        ids.Push(strOr(s.key, ""))
    end for
    return ids.Join(",")
end function

' ---- Player menus (match the Android app's PlayerMenus) -------------------------------------

function subtitleStreamsOf(item as object) as object
    return streamsOfType(item, 3)
end function

' The subtitles this user has switched on, or invalid.
function chosenSubtitleOf(item as object) as dynamic
    for each s in subtitleStreamsOf(item)
        if isTrue(s.selected) then return s
    end for
    return invalid
end function

' Marks [id] as the chosen subtitles ("0" or 0: none).
sub selectSubtitleIn(item as object, id as dynamic)
    for each s in subtitleStreamsOf(item)
        s.selected = (anyToStr(s.id) = anyToStr(id))
    end for
end sub

' "English · SRT · Forced".
function subtitleLabelOf(s as object) as string
    lang = languageOf(s)
    if lang = "" then lang = "Unknown"
    parts = [lang]
    t = strOr(s.title, "")
    if t <> "" and LCase(t) <> LCase(lang) then parts.Push(t)
    c = strOr(s.codec, "")
    if c <> "" then parts.Push(UCase(c))
    if isTrue(s.forced) then parts.Push("Forced")
    return parts.Join(" · ")
end function

' Roku can show these kept-alongside subtitle files itself.
function isRokuSubtitleFile(s as object) as boolean
    c = LCase(strOr(s.codec, ""))
    return strOr(s.key, "") <> "" and (c = "srt" or c = "subrip" or c = "vtt" or c = "webvtt")
end function

' The episodes before and after [ratingKey] in [all], in season and episode order. Specials
' (season 0) only count when the current episode is one. { previous, next }, either invalid.
function episodesAround(all as object, ratingKey as string) as object
    out = { previous: invalid, next: invalid }
    current = invalid
    for each e in all
        if strOr(e.type, "") = "episode" and strOr(e.ratingKey, "") = ratingKey then current = e
    end for
    if current = invalid then return out
    special = numOr(current.parentIndex, 1) = 0
    list = []
    for each e in all
        if strOr(e.type, "") = "episode" and (special or numOr(e.parentIndex, 1) <> 0)
            e.sortKey = numOr(e.parentIndex, 0) * 100000 + numOr(e.index, 0)
            list.Push(e)
        end if
    end for
    list.SortBy("sortKey")
    for i = 0 to list.Count() - 1
        if strOr(list[i].ratingKey, "") = ratingKey
            if i > 0 then out.previous = list[i - 1]
            if i < list.Count() - 1 then out.next = list[i + 1]
            exit for
        end if
    end for
    return out
end function

' "1:02:03" or "4:05" for [seconds].
function clockOf(seconds as dynamic) as string
    t = Int(numOr(seconds, 0))
    if t < 0 then t = 0
    h = Int(t / 3600)
    mm = Int((t mod 3600) / 60)
    ss = t mod 60
    if h > 0 then return h.ToStr() + ":" + twoDigits(mm) + ":" + twoDigits(ss)
    return mm.ToStr() + ":" + twoDigits(ss)
end function

function twoDigits(n as integer) as string
    if n < 10 then return "0" + n.ToStr()
    return n.ToStr()
end function

' ---- Library order ------------------------------------------------------------------------

' [sections] in the user's order: those in [keys] first, in that order, then any others
' (libraries added since) in the server's order.
function orderSections(sections as object, keys as object) as object
    out = []
    used = {}
    for each k in keys
        for each s in sections
            sk = strOr(s.key, "")
            if sk = k and not used.DoesExist(sk)
                out.Push(s)
                used[sk] = true
            end if
        end for
    end for
    for each s in sections
        if not used.DoesExist(strOr(s.key, "")) then out.Push(s)
    end for
    return out
end function

' "1,4,2" -> ["1", "4", "2"]; "" -> [].
function splitKeys(text as string) as object
    out = []
    for each k in text.Split(",")
        if k <> "" then out.Push(k)
    end for
    return out
end function

function joinKeys(keys as object) as string
    text = ""
    for each k in keys
        if text <> "" then text = text + ","
        text = text + k
    end for
    return text
end function

' Moves item [from] to [dest] in a copy of [list].
function moveItem(list as object, from as integer, dest as integer) as object
    n = list.Count()
    if from < 0 or from >= n or dest < 0 or dest >= n or from = dest
        out = []
        for each x in list
            out.Push(x)
        end for
        return out
    end if
    rest = []
    for i = 0 to n - 1
        if i <> from then rest.Push(list[i])
    end for
    out = []
    for i = 0 to rest.Count() - 1
        if i = dest then out.Push(list[from])
        out.Push(rest[i])
    end for
    if dest = rest.Count() then out.Push(list[from])
    return out
end function

' ---- How the video and audio arrive ---------------------------------------------------------

' One name per codec, whatever the source calls it ("dca" -> "dts", "avc" -> "h264").
function sameCodecName(c as dynamic) as string
    n = LCase(strOr(c, ""))
    if n = "dca" or n = "dts-hd" or n = "dtshd" then return "dts"
    if n = "avc" or n = "h.264" or n = "mpeg4 avc" or n = "mpeg-4 avc" then return "h264"
    if n = "h.265" or n = "hevc main 10" or n = "h265" then return "hevc"
    if n = "mpeg2" then return "mpeg2video"
    if n = "eac3-joc" or n = "ec3" or n = "ec-3" then return "eac3"
    return n
end function

' "Direct play" (the original file), "Direct stream" (copied by the server) or "Transcode".
' mode: "direct", "audio" (server converts audio), "all" (converts video too) or "quality".
function videoHowOf(mode as string, src as dynamic, got as dynamic, srcKbps as dynamic, limitKbps as integer) as string
    if mode = "direct" then return "Direct play"
    if mode = "audio" then return "Direct stream"
    if mode = "all" then return "Transcode"
    g = sameCodecName(got)
    overLimit = limitKbps > 0 and (srcKbps = invalid or srcKbps > limitKbps)
    if g <> "" and g = sameCodecName(src) and not overLimit then return "Direct stream"
    return "Transcode"
end function

function audioHowOf(mode as string, src as dynamic, got as dynamic) as string
    if mode = "direct" then return "Direct play"
    g = sameCodecName(got)
    if g = ""
        if mode = "audio" then return "Transcode"
        return "…"
    end if
    s = sameCodecName(src)
    if s = "" or s = g then return "Direct stream"
    return "Transcode (" + UCase(s) + " → " + UCase(g) + ")"
end function

' "48.6 Mbps", "850 kbps".
function speedText(bps as dynamic) as string
    b = numOr(bps, 0)
    if b >= 1000000
        tenths = Int(b / 100000 + 0.5)
        return Int(tenths / 10).ToStr() + "." + (tenths mod 10).ToStr() + " Mbps"
    end if
    return Int(b / 1000).ToStr() + " kbps"
end function

' ---- Library tabs (the same as the Android app's LibraryBrowse) ------------------------------

' What a library's grid can list: a Plex item type, or folders (type 0).
function libraryKinds(sectionType as dynamic) as object
    if strOr(sectionType, "") = "show"
        return [{ type: 2, title: "Shows" }, { type: 3, title: "Seasons" }, { type: 4, title: "Episodes" }, { type: 0, title: "Folders" }]
    end if
    return [{ type: 1, title: "Movies" }, { type: 0, title: "Folders" }]
end function

function fallbackSorts() as object
    list = []
    for each s in [["titleSort", "Title", false], ["year", "Year", true], ["originallyAvailableAt", "Release Date", true], ["rating", "Critic Rating", true], ["audienceRating", "Audience Rating", true], ["contentRating", "Content Rating", false], ["duration", "Duration", true], ["viewCount", "Plays", true], ["addedAt", "Date Added", true], ["lastViewedAt", "Date Viewed", true]]
        list.Push({ key: s[0], descKey: s[0] + ":desc", title: s[1], desc: s[2] })
    end for
    list.Push({ key: "random", descKey: "random", title: "Randomly", desc: false })
    return list
end function

' The server's sorts (/library/sections/N/sorts), or fallbackSorts().
function librarySorts(dirs as dynamic) as object
    list = []
    if type(dirs) = "roArray"
        for each d in dirs
            k = strOr(d.key, "")
            t = strOr(d.title, "")
            if k <> "" and t <> ""
                dk = strOr(d.descKey, "")
                if dk = "" then dk = k + ":desc"
                list.Push({ key: k, descKey: dk, title: t, desc: strOr(d.defaultDirection, "") = "desc" })
            end if
        end for
    end if
    if list.Count() = 0 then return fallbackSorts()
    return list
end function

function sortParamOf(s as object, desc as boolean) as string
    if desc then return s.descKey
    return s.key
end function

' The server's filters (/library/sections/N/filters): on/off ones (boolean) and ones with values.
function libraryFilters(dirs as dynamic) as object
    list = []
    if type(dirs) <> "roArray" then return list
    for each d in dirs
        n = strOr(d.filter, "")
        t = strOr(d.title, "")
        if n <> "" and t <> "" then list.Push({ name: n, title: t, boolean: strOr(d.filterType, "") = "boolean", key: strOr(d.key, "") })
    end for
    return list
end function

' A filter's value (e.g. one genre) as a listing query: its own listing link's, when given.
function filterValueQuery(f as object, value as object) as string
    fk = strOr(value.fastKey, "")
    q = Instr(1, fk, "?")
    if q > 0 and q < Len(fk) then return Mid(fk, q + 1)
    return f.name + "=" + urlEscape(strOr(value.key, ""))
end function

' One page's listing for a library: kind from libraryKinds, sort from sortParamOf, query a
' filter's ("" for all), folder a folder's key when inside one.
function libraryListPath(sectionKey as string, kind as object, sort as string, query as string, folder = "" as string) as string
    if kind.type = 0
        if folder <> "" then return folder
        return "/library/sections/" + sectionKey + "/folder"
    end if
    p = "/library/sections/" + sectionKey + "/all?type=" + kind.type.ToStr() + "&sort=" + sort
    if query <> "" then p = p + "&" + query
    return p
end function

' 13587 -> "13,587".
function countText(n as dynamic) as string
    s = Int(numOr(n, 0)).ToStr()
    out = ""
    while Len(s) > 3
        out = "," + Right(s, 3) + out
        s = Left(s, Len(s) - 3)
    end while
    return s + out
end function

' Category tile colours, by position, so neighbours differ.
function categoryColor(index as integer) as string
    c = ["0x2E8B94FF", "0xB0465EFF", "0x3F8F45FF", "0x8E4A9EFF", "0x6A3A78FF", "0x3A5A8CFF", "0xB0602EFF", "0x9C8A6AFF", "0xB08A2EFF", "0xB05A50FF", "0x8C2A22FF", "0x2E6B50FF", "0x4F9A6AFF", "0x7A7A20FF", "0x6A4FA0FF", "0x2A6F8CFF"]
    return c[index mod c.Count()]
end function

' A library listing's items: folders (as type "folder") then titles.
function libraryItemsOf(json as dynamic) as object
    out = []
    if json = invalid or json.MediaContainer = invalid then return out
    mc = json.MediaContainer
    if type(mc.Directory) = "roArray"
        for each d in mc.Directory
            out.Push({ type: "folder", ratingKey: "", key: strOr(d.key, ""), title: strOr(d.title, ""), thumb: d.thumb })
        end for
    end if
    if type(mc.Metadata) = "roArray"
        for each it in mc.Metadata
            out.Push(it)
        end for
    end if
    return out
end function

function itemCountText(n as dynamic) as string
    c = Int(numOr(n, 0))
    if c = 1 then return "1 item"
    return c.ToStr() + " items"
end function

' ---- Recent errors (Settings > Recent errors, as on Android) --------------------------------

' Adds to the list of recent errors, newest first, keeping 30. Safe from any thread.
sub recordError(what as string, detail as string)
    g = m.global
    if g = invalid then return
    if not g.hasField("errors") then return
    list = g.errors
    if type(list) <> "roArray" then list = []
    dt = CreateObject("roDateTime")
    dt.ToLocalTime()
    stamp = Right("0" + dt.GetHours().ToStr(), 2) + ":" + Right("0" + dt.GetMinutes().ToStr(), 2) + ":" + Right("0" + dt.GetSeconds().ToStr(), 2)
    list.Unshift({ time: stamp, what: what, detail: detail })
    while list.Count() > 30
        list.Pop()
    end while
    g.errors = list
end sub

' The path of an address, without the server or the query (which holds the token).
function errorPathOf(url as string) as string
    p = url
    i = Instr(1, p, "://")
    if i > 0
        p = Mid(p, i + 3)
        j = Instr(1, p, "/")
        if j > 0 then p = Mid(p, j) else p = "/"
    end if
    q = Instr(1, p, "?")
    if q > 0 then p = Left(p, q - 1)
    return p
end function

' The server or site of an address, e.g. "plex.example.com:443".
function errorHostOf(url as string) as string
    p = url
    i = Instr(1, p, "://")
    if i > 0 then p = Mid(p, i + 3)
    j = Instr(1, p, "/")
    if j > 0 then p = Left(p, j - 1)
    return p
end function

' Playback keeps running dry: the quality to drop to. [currentKbps] is the quality now (0 = the
' original file), [fileKbps] the file's own bitrate (0 if unknown). One step down from a picked
' quality; from the original, the highest that's at most half the file's bitrate. 0 when there's
' nothing lower.
function lowerQualityFor(currentKbps as integer, fileKbps as integer) as integer
    ladder = [20000, 12000, 8000, 4000, 2000]
    if currentKbps > 0
        for each q in ladder
            if q < currentKbps then return q
        end for
        return 0
    end if
    if fileKbps <= 0 then return 8000
    for each q in ladder
        if q <= fileKbps / 2 then return q
    end for
    return 2000
end function

' Counts playback running dry; true once it has happened [times] times within [windowS] seconds.
function rebufferedTooOften(stops as object, nowS as integer, times = 3 as integer, windowS = 120 as integer) as boolean
    stops.Push(nowS)
    while stops.Count() > 0 and nowS - stops[0] > windowS
        stops.Shift()
    end while
    return stops.Count() >= times
end function

' Whether the video is bigger than 1080p (4K), from Plex's media info.
function isAbove1080(media as dynamic) as boolean
    if media = invalid then return false
    h = Int(numOr(media.height, 0))
    if h > 1088 then return true
    r = LCase(strOr(media.videoResolution, ""))
    return r = "4k" or r = "2160" or r = "1440"
end function

' Whether [item] has the full details playback needs (its file and that file's tracks), so the
' player can use it as it is instead of asking the server again.
function hasPlaybackDetails(item as dynamic) as boolean
    if type(item) <> "roAssociativeArray" then return false
    if type(item.Media) <> "roArray" or item.Media.Count() = 0 then return false
    media = item.Media[0]
    if type(media.Part) <> "roArray" or media.Part.Count() = 0 then return false
    part = media.Part[0]
    return part.id <> invalid and type(part.Stream) = "roArray" and part.Stream.Count() > 0
end function

' Quick start: whether to have the server repackage a file the Roku could play as it is, so it
' starts in seconds. Roku opens big MKVs (and other non-MP4 files) slowly, reading their index
' first; a repackaged stream starts as soon as its first piece arrives, with the picture and
' sound copied unchanged. Not with subtitles on: the server would have to draw them in.
function quickStartFor(container as string, hasSubtitles as boolean, enabled as boolean) as boolean
    if not enabled or hasSubtitles then return false
    c = LCase(container)
    return c <> "" and c <> "mp4" and c <> "m4v" and c <> "mov"
end function
