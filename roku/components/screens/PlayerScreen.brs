' Plays a Plex item. The original file when this Roku can decode it; otherwise the server
' converts the audio (video kept, 4K/HDR included) or the video too. If playback fails it
' steps to the next of those by itself. Position is reported to the server every 10 s.
sub start()
    m.video = m.top.findNode("video")
    allowHttps(m.video)
    m.stats = m.top.findNode("stats")
    setFont(m.stats, "font", 26)
    m.stats.color = "0xFFFFFFFF"
    m.video.observeField("state", "onState")
    m.video.observeField("position", "onPosition")
    m.video.observeField("availableAudioTracks", "onAudioTracks")
    m.position = 0
    m.lastReport = -100
    m.ratingKey = m.top.params.ratingKey
    m.fromStart = isTrue(m.top.params.fromStart)
    m.timer = CreateObject("roSGNode", "Timer")
    m.timer.repeat = true
    m.timer.duration = 10
    m.timer.observeField("fire", "onTick")
    m.top.appendChild(m.timer)
    startRequest(serverRequest("/library/metadata/" + m.ratingKey), "onMetadata")
end sub

sub focusDefault()
    m.video.setFocus(true)
end sub

sub onMetadata(event as object)
    items = metadataOf(event.getData())
    if items.Count() = 0 or items[0].Media = invalid or items[0].Media.Count() = 0
        m.stats.visible = true
        m.stats.text = "Couldn't load this item. Press Back."
        return
    end if
    m.item = items[0]
    m.media = m.item.Media[0]
    m.part = m.media.Part[0]
    ' An episode plays in the language picked for its show, when it has a track in it. The
    ' server is told first, so a converted stream carries that track too.
    key = showKeyOf(m.item)
    if key <> ""
        pref = preferLanguageOf(m.item, regRead("audioLang-" + key))
        if pref <> invalid
            selectAudioIn(m.item, pref.id)
            req = serverRequest("/library/parts/" + anyToStr(m.part.id), [["audioStreamID", anyToStr(pref.id)], ["allParts", "1"]])
            req.method = "PUT"
            req.parse = ""
            req.timeout = 5000
            startRequest(req, "beginPlayback")
            return
        end if
    end if
    beginPlayback()
end sub

sub beginPlayback()
    m.mode = chooseMode()
    resume = 0
    if not m.fromStart then resume = Int(numOr(m.item.viewOffset, 0) / 1000)
    play(resume)
    m.timer.control = "start"
end sub

' "direct", "audio" (server converts audio), "all" (server converts video too) or "quality".
function chooseMode() as string
    if m.global.quality > 0 then return "quality"
    fmt = streamFormatFor(strOr(m.part.container, strOr(m.media.container, "")))
    di = CreateObject("roDeviceInfo")
    vq = { Codec: rokuVideoCodec(m.media.videoCodec) }
    if fmt <> "" then vq.Container = fmt
    videoOk = di.CanDecodeVideo(vq).result = true
    ' The audio track that will play (picked on the details page), else the file's main one.
    m.audioCodec = m.media.audioCodec
    ch = m.media.audioChannels
    a = chosenAudioOf(m.item)
    if a <> invalid and a.codec <> invalid
        m.audioCodec = a.codec
        if a.channels <> invalid then ch = a.channels
    end if
    aq = { Codec: rokuAudioCodec(m.audioCodec) }
    if ch <> invalid then aq.ChCnt = ch
    audioOk = di.CanDecodeAudio(aq).result = true
    m.why = ""
    if fmt <> "" and videoOk and audioOk then return "direct"
    if videoOk
        if not audioOk
            m.why = UCase(rokuAudioCodec(m.audioCodec)) + " audio isn't supported here"
        else
            m.why = "this file type isn't supported here"
        end if
        return "audio"
    end if
    m.why = UCase(strOr(m.media.videoCodec, "this")) + " video isn't supported here"
    return "all"
end function

sub play(startSeconds as integer)
    srv = currentServer()
    c = CreateObject("roSGNode", "ContentNode")
    title = displayTitle(m.item)
    if strOr(m.item.type, "") = "episode" then title = title + " · " + episodeCode(m.item) + " · " + strOr(m.item.title, "")
    c.title = title
    if m.mode = "direct"
        c.url = directPlayUrl(srv, m.part)
        c.streamFormat = streamFormatFor(strOr(m.part.container, strOr(m.media.container, "")))
    else
        opts = { copyVideo: true, copyAudio: true }
        if m.mode = "audio" then opts.copyAudio = false
        if m.mode = "all"
            opts = { copyVideo: false, copyAudio: false, maxKbps: 20000, maxResolution: "1920x1080" }
        else if m.mode = "quality"
            opts.maxKbps = m.global.quality
        end if
        c.url = transcodeUrl(srv, appClientId(), m.ratingKey, opts)
        c.streamFormat = "hls"
    end if
    c.PlayStart = startSeconds
    m.audioDone = false
    m.video.content = c
    m.video.control = "play"
    updateStats()
end sub

sub onState()
    st = m.video.state
    if st = "playing"
        report("playing")
    else if st = "paused"
        report("paused")
    else if st = "finished"
        report("stopped")
        navigate({ to: "back" })
    else if st = "error"
        nextMode = ""
        if m.mode = "direct"
            nextMode = "audio"
        else if m.mode = "audio"
            nextMode = "all"
        end if
        if nextMode <> ""
            m.why = "playback failed (" + strOr(m.video.errorMsg, "error") + ")"
            m.mode = nextMode
            play(Int(m.position))
        else
            m.stats.visible = true
            m.stats.text = "Couldn't play this: " + strOr(m.video.errorMsg, "unknown error") + Chr(10) + "Press Back."
        end if
    end if
    updateStats()
end sub

' The original file has every audio track: play the one picked on the details page. (A
' converted stream has only that one.)
sub onAudioTracks()
    if m.audioDone = true or m.mode <> "direct" or m.item = invalid then return
    tracks = m.video.availableAudioTracks
    if tracks = invalid or tracks.Count() < 2 then return
    m.audioDone = true
    a = chosenAudioOf(m.item)
    if a = invalid then return
    want = languageKeyOf(a)
    ord = audioOrdinalOf(m.item, a)
    pick = invalid
    if ord >= 0 and ord < tracks.Count() and tracks.Count() = audioStreamsOf(m.item).Count()
        l = iso3(tracks[ord].Language)
        if l = "" or want = "" or l = want then pick = tracks[ord]
    end if
    if pick = invalid and want <> ""
        for each t in tracks
            if iso3(t.Language) = want
                pick = t
                exit for
            end if
        end for
    end if
    if pick <> invalid and strOr(m.video.currentAudioTrack, "") <> strOr(pick.Track, "") then m.video.audioTrack = pick.Track
end sub

sub onPosition()
    m.position = m.video.position
end sub

sub onTick()
    if m.video.state = "playing" then report("playing")
    updateStats()
end sub

sub report(state as string)
    if m.item = invalid then return
    dur = numOr(m.item.duration, 0)
    startRequest({ url: timelineUrl(currentServer(), m.ratingKey, state, Int(m.position * 1000), dur), headers: serverHeaders() }, "ignore")
end sub

sub ignore()
end sub

sub updateStats()
    if not m.stats.visible or m.item = invalid then return
    labels = { direct: "Original file", audio: "Server converting audio (video kept)", all: "Server converting video", quality: "Server converting (quality setting)" }
    text = "Playing: " + labels[m.mode]
    if m.why <> invalid and m.why <> "" then text = text + " — " + m.why
    text = text + Chr(10) + "Video: " + UCase(strOr(m.media.videoCodec, "?")) + " " + strOr(m.media.videoResolution, "")
    text = text + "   Audio: " + UCase(rokuAudioCodec(strOr(m.audioCodec, strOr(m.media.audioCodec, "")))) + " " + strOr(m.media.audioChannels, "") + "ch"
    if m.video.streamInfo <> invalid and m.video.streamInfo.measuredBitrate <> invalid
        text = text + Chr(10) + "Connection: " + Int(m.video.streamInfo.measuredBitrate / 1000).ToStr() + " kbps"
    end if
    if m.video.bufferingStatus <> invalid then text = text + Chr(10) + "Buffering: " + strOr(m.video.bufferingStatus.percentage, "0") + "%"
    m.stats.text = text
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if press and key = "options"
        m.stats.visible = not m.stats.visible
        updateStats()
        return true
    end if
    return false
end function

sub closeScreen()
    if m.timer <> invalid then m.timer.control = "stop"
    if m.video <> invalid
        report("stopped")
        m.video.control = "stop"
    end if
end sub
