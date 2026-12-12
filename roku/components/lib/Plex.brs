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
        "X-Plex-Product": "FlixGoPlxy"
        "X-Plex-Version": appVersionString()
        "X-Plex-Client-Identifier": clientId
        "X-Plex-Platform": "Roku"
        "X-Plex-Platform-Version": di.GetOSVersion().major + "." + di.GetOSVersion().minor
        "X-Plex-Device": "Roku"
        "X-Plex-Device-Name": "FlixGoPlxy (" + di.GetModelDisplayName() + ")"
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
    if t = "Integer" or t = "roInt" or t = "LongInteger" or t = "roLongInteger" then return v.ToStr()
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

function numOr(v as dynamic, fallback as dynamic) as dynamic
    if v = invalid then return fallback
    return v
end function

function strOr(v as dynamic, fallback as string) as string
    if v = invalid then return fallback
    return anyToStr(v)
end function

' ---- Images --------------------------------------------------------------------------------

' Server-resized artwork. [path] is a Plex path such as /library/metadata/1/thumb/123.
function plexImageUrl(server as object, path as dynamic, w as integer, h as integer) as string
    if path = invalid or path = "" then return ""
    return withQuery(server.uri + "/photo/:/transcode", [
        ["width", w], ["height", h], ["minSize", 1], ["upscale", 1], ["url", path], ["X-Plex-Token", server.token]
    ])
end function

' The original image, when the resizer fails.
function plexDirectImageUrl(server as object, path as dynamic) as string
    if path = invalid or path = "" then return ""
    if Left(path, 4) = "http" then return path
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
    return withQuery(server.uri + part.key, [["X-Plex-Token", server.token]])
end function

' HLS from the server's transcoder. opts: maxKbps, copyVideo, copyAudio, maxResolution.
' Plex picks what Roku can play from its Roku profile (X-Plex-Platform=Roku).
function transcodeUrl(server as object, clientId as string, ratingKey as string, opts as object) as string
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
        ["X-Plex-Product", "FlixGoPlxy"]
        ["X-Plex-Platform", "Roku"]
        ["X-Plex-Device", "Roku"]
        ["X-Plex-Token", server.token]
    ]
    if opts.maxResolution <> invalid then params.Push(["videoResolution", opts.maxResolution])
    return withQuery(server.uri + "/video/:/transcode/universal/start.m3u8", params)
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
