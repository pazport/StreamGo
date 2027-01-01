' Plays a Plex item. The original file when this Roku can decode it; otherwise the server
' converts the audio (video kept, 4K/HDR included) or the video too. If playback fails it
' steps to the next of those by itself. Position is reported to the server every 10 s.
'
' Our own controls (match the Android app's PlayerControls): previous episode, back 10 s,
' play/pause, forward 30 s, next episode, stop; then audio, subtitles, playback settings
' (quality, audio, subtitles, auto play) and playback info. A progress line above them.
sub start()
    t = currentTheme()
    m.t = t
    m.video = m.top.findNode("video")
    allowHttps(m.video)
    m.stats = m.top.findNode("stats")
    setFont(m.stats, "font", 24)
    m.stats.color = "0xFFFFFFFF"
    m.video.observeField("state", "onState")
    m.video.observeField("position", "onPosition")
    m.video.observeField("availableAudioTracks", "onAudioTracks")
    m.video.observeField("availableSubtitleTracks", "onSubtitleTracks")
    m.video.observeField("bufferingStatus", "onBuffering")
    m.loading = m.top.findNode("loading")
    m.top.findNode("loadingArc").blendColor = t.primary
    m.loadingPercent = m.top.findNode("loadingPercent")
    setFont(m.loadingPercent, "font", 40, true)
    m.loadingPercent.color = "0xFFFFFFFF"
    m.loadingText = m.top.findNode("loadingText")
    setFont(m.loadingText, "font", 20)
    m.loadingText.color = "0xFFFFFFB3"
    m.loadingText.text = "Loading"
    m.spin = m.top.findNode("spin")
    m.timer = CreateObject("roSGNode", "Timer")
    m.timer.repeat = true
    m.timer.duration = 10
    m.timer.observeField("fire", "onTick")
    m.top.appendChild(m.timer)
    ' Watches the loading circle: if it stops moving, tries the next way of playing.
    m.watch = CreateObject("roSGNode", "Timer")
    m.watch.repeat = true
    m.watch.duration = 1
    m.watch.observeField("fire", "onWatch")
    m.top.appendChild(m.watch)
    m.clock = CreateObject("roTimespan")

    m.osd = m.top.findNode("osd")
    m.titleLabel = m.top.findNode("title")
    setFont(m.titleLabel, "font", 44, true)
    m.titleLabel.color = "0xFFFFFFFF"
    m.subLabel = m.top.findNode("subtitle")
    setFont(m.subLabel, "font", 28)
    m.subLabel.color = "0xFFFFFFB3"
    m.played = m.top.findNode("played")
    m.played.color = t.primary
    m.knob = m.top.findNode("knob")
    m.track = m.top.findNode("track")
    m.elapsed = m.top.findNode("elapsed")
    m.remaining = m.top.findNode("remaining")
    for each l in [m.elapsed, m.remaining]
        setFont(l, "font", 26)
        l.color = "0xFFFFFFFF"
    end for
    m.loaded = m.top.findNode("loaded")
    m.netInfo = m.top.findNode("netInfo")
    setFont(m.netInfo, "font", 28, true)
    m.netInfo.color = "0xFFFFFFFF"
    m.videoInfo = m.top.findNode("videoInfo")
    m.audioInfo = m.top.findNode("audioInfo")
    m.midInfo = m.top.findNode("midInfo")
    for each l in [m.videoInfo, m.audioInfo, m.midInfo]
        setFont(l, "font", 24)
        l.color = "0xFFFFFFB3"
    end for
    m.segStart = 0
    m.video.observeField("streamingSegment", "onSegment")
    m.hint = m.top.findNode("hint")
    setFont(m.hint, "font", 22)
    m.hint.color = "0xFFFFFF99"
    m.hideTimer = m.top.findNode("hideTimer")
    m.hideTimer.observeField("fire", "onHideTimer")

    m.panel = m.top.findNode("panel")
    m.panelTitle = m.top.findNode("panelTitle")
    setFont(m.panelTitle, "font", 34, true)
    m.panelTitle.color = "0xFFFFFFFF"
    m.panelList = m.top.findNode("panelList")
    m.panelList.color = "0xFFFFFFFF"
    m.panelList.focusedColor = t.onPrimary
    setFont(m.panelList, "font", 28)
    setFont(m.panelList, "focusedFont", 28, true)
    m.panelList.focusBitmapUri = themeImage(t, "btn_focus.9.png")
    m.panelList.observeField("itemSelected", "onPanelPick")

    buildButtons()
    ' Settings: "Always play the original file" beats the quality setting (a quality picked in
    ' the player still counts); "Keep original audio" copies the audio when the server converts.
    m.forceOriginal = regRead("forceOriginal", "0") = "1"
    m.keepAudio = regRead("keepAudio", "0") = "1"
    m.quality = m.global.quality
    if m.forceOriginal then m.quality = 0
    ' 4K this Roku can't play: 1080p from the server, even with the original file forced.
    m.convertTooBig = regRead("convertTooBig", "1") = "1"
    m.quickStart = regRead("quickStart", "1") = "1"
    m.autoPlay = regRead("autoPlay", "1") = "1"
    loadItem(m.top.params.ratingKey, isTrue(m.top.params.fromStart), m.top.params.item)
end sub

sub focusDefault()
    if m.panel.visible then m.panelList.setFocus(true) else m.top.setFocus(true)
end sub

' Starts [ratingKey] in this screen: the first title, or the previous or next episode.
sub loadItem(ratingKey as string, fromStart as boolean, given = invalid as dynamic)
    if m.item <> invalid
        report("stopped")
        m.video.control = "stop"
    end if
    m.ratingKey = ratingKey
    m.fromStart = fromStart
    showLoading(0)
    m.item = invalid
    m.position = 0
    m.lastReport = -100
    m.around = { previous: invalid, next: invalid }
    m.titleLabel.text = ""
    m.subLabel.text = ""
    m.stats.text = ""
    m.timer.control = "stop"
    updateButtons()
    showOsd()
    ' How long starting takes: StreamGo's part (details, choices) and the Roku player's.
    m.startedAt = m.clock.TotalMilliseconds()
    m.playAt = invalid
    m.startup = ""
    ' The details page's details are used as they are when complete: one server request fewer.
    if hasPlaybackDetails(given) and strOr(given.ratingKey, "") = ratingKey
        useItem(given)
        return
    end if
    startRequest(serverRequest("/library/metadata/" + m.ratingKey), "onMetadata")
end sub

sub onMetadata(event as object)
    r = event.getData()
    items = metadataOf(r)
    if items.Count() = 0 or items[0].Media = invalid or items[0].Media.Count() = 0
        m.stats.visible = true
        m.stats.text = "Couldn't load this item. Press Back."
        return
    end if
    useItem(items[0])
end sub

sub useItem(item as object)
    m.item = item
    m.media = m.item.Media[0]
    m.part = m.media.Part[0]
    m.titleLabel.text = displayTitle(m.item)
    if strOr(m.item.type, "") = "episode"
        m.subLabel.text = "S" + strOr(m.item.parentIndex, "0") + " E" + strOr(m.item.index, "0") + " · " + strOr(m.item.title, "")
        show = strOr(m.item.grandparentRatingKey, "")
        if show <> "" then startRequest(serverRequest("/library/metadata/" + show + "/allLeaves", [["X-Plex-Container-Start", 0], ["X-Plex-Container-Size", 2000]]), "onEpisodes")
    else
        m.subLabel.text = strOr(m.item.year, "")
    end if
    ' An episode plays in the language picked for its show, when it has a track in it. The
    ' server is told first, so a converted stream carries that track too.
    key = showKeyOf(m.item)
    if key <> ""
        pref = preferLanguageOf(m.item, regRead("audioLang-" + key))
        if pref <> invalid
            selectAudioIn(m.item, pref.id)
            ' Playing the original file, the Roku picks the track itself: no need to wait for the
            ' server. A converted stream needs the server to know first.
            if chooseMode() = "direct"
                putPart([["audioStreamID", anyToStr(pref.id)], ["allParts", "1"]], "ignore")
            else
                putPart([["audioStreamID", anyToStr(pref.id)], ["allParts", "1"]], "beginPlayback")
                return
            end if
        end if
    end if
    beginPlayback()
end sub

sub onEpisodes(event as object)
    if m.item = invalid then return
    m.around = episodesAround(listItemsOf(event.getData().json), m.ratingKey)
    updateButtons()
end sub

' Tells the server about an audio or subtitle choice, then calls [callback].
sub putPart(params as object, callback as string)
    req = serverRequest("/library/parts/" + anyToStr(m.part.id), params)
    req.method = "PUT"
    req.parse = ""
    req.timeout = 5000
    startRequest(req, callback)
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
    if m.quality > 0 then return "quality"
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
    m.quickStarted = false
    if fmt <> "" and videoOk and audioOk
        if quickStartFor(strOr(m.part.container, strOr(m.media.container, "")), chosenSubtitleOf(m.item) <> invalid, m.quickStart)
            m.quickStarted = true
            m.why = "quick start: picture and sound unchanged"
            return "copy"
        end if
        return "direct"
    end if
    if m.forceOriginal
        if not videoOk and m.convertTooBig and isAbove1080(m.media)
            m.why = "4K this Roku can't play, so 1080p from the server"
            return "all"
        end if
        m.why = "original file kept by your settings"
        return "direct"
    end if
    ' Audio Roku can't play, but it must stay as it is: try the original file anyway.
    if m.keepAudio and videoOk and fmt <> "" and not audioOk
        m.why = UCase(rokuAudioCodec(m.audioCodec)) + " audio kept by your settings"
        return "direct"
    end if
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

' The address films stream from: the server's local-network address when it has one (and the
' setting is on), as it's much faster than going out to your domain and back in; else the usual one.
function streamServer() as object
    srv = currentServer()
    addr = strOr(m.global.localBase, "")
    if addr = "" or addr = srv.uri or isTrue(m.localFailed) then return srv
    m.streamingLocal = true
    return { uri: addr, token: srv.token, name: srv.name, id: srv.id, kind: srv.kind, userId: srv.userId }
end function

sub play(startSeconds as integer)
    m.hasPlayed = false
    m.stops = []
    m.streamingLocal = false
    srv = streamServer()
    c = CreateObject("roSGNode", "ContentNode")
    title = displayTitle(m.item)
    if strOr(m.item.type, "") = "episode" then title = title + " · " + episodeCode(m.item) + " · " + strOr(m.item.title, "")
    c.title = title
    chosenSub = chosenSubtitleOf(m.item)
    m.subtitleUrl = ""
    if m.mode = "direct"
        c.url = directPlayUrl(srv, m.part)
        c.streamFormat = streamFormatFor(strOr(m.part.container, strOr(m.media.container, "")))
        ' Subtitles kept next to the file: Roku downloads and shows SRT and WebVTT itself.
        if chosenSub <> invalid and isRokuSubtitleFile(chosenSub)
            m.subtitleUrl = serverFileUrl(srv, chosenSub.key)
            c.SubtitleTracks = [{ Language: iso3(strOr(chosenSub.languageCode, strOr(chosenSub.languageTag, ""))), Description: subtitleLabelOf(chosenSub), TrackName: m.subtitleUrl }]
        end if
    else
        opts = { copyVideo: true, copyAudio: true, burnSubtitles: chosenSub <> invalid }
        if m.mode = "audio" then opts.copyAudio = false
        if m.mode = "all"
            opts = { copyVideo: false, copyAudio: false, maxKbps: 20000, maxResolution: "1920x1080", burnSubtitles: chosenSub <> invalid }
        else if m.mode = "quality"
            opts.maxKbps = m.quality
        end if
        if m.keepAudio
            opts.copyAudio = true
            opts.keepAudioCodec = strOr(m.audioCodec, strOr(m.media.audioCodec, ""))
        end if
        ' Jellyfin/Emby: the tracks picked here go with the stream (Plex was told beforehand).
        chosenAudio = chosenAudioOf(m.item)
        if chosenAudio <> invalid and chosenAudio.index <> invalid then opts.audioIndex = chosenAudio.index
        if chosenSub <> invalid and chosenSub.index <> invalid then opts.subtitleIndex = chosenSub.index
        c.url = transcodeUrl(srv, appClientId(), m.ratingKey, opts)
        c.streamFormat = "hls"
    end if
    c.PlayStart = startSeconds
    m.segStart = 0
    m.lastPct = -1
    m.lastPctAt = m.clock.TotalSeconds()
    m.watch.control = "start"
    showLoading(0)
    m.position = startSeconds
    m.audioDone = false
    m.subtitleDone = false
    m.video.content = c
    if m.playAt = invalid then m.playAt = m.clock.TotalMilliseconds()
    m.video.control = "play"
    applySubtitles()
    updateStats()
    updateProgress()
end sub

' ---- Loading circle --------------------------------------------------------------------------

sub showLoading(pct as integer)
    if pct < 0 then pct = 0
    if pct > 99 then pct = 99
    m.loadingPercent.text = pct.ToStr() + "%"
    if not m.loading.visible
        m.loading.visible = true
        m.spin.control = "start"
    end if
end sub

' Loading that stops moving for 15 s (a 4K file the Roku can't keep up with, or audio it
' can't play) moves on: the original file -> the server repackaging it as a stream (video and
' audio untouched) -> the server converting the audio -> the server converting the video.
sub onWatch()
    if not m.loading.visible or m.item = invalid then return
    st = m.video.state
    if st = "paused" or st = "error" or st = "finished" then return
    if m.clock.TotalSeconds() - m.lastPctAt < 15 then return
    nextMode = ""
    if m.mode = "direct"
        nextMode = "copy"
    else if m.mode = "copy" and not m.forceOriginal
        nextMode = "audio"
    else if m.mode = "audio" and not m.forceOriginal
        nextMode = "all"
    end if
    if tooBigToKeep() then nextMode = "all"
    if m.quickStarted = true and m.mode = "copy"
        m.quickStarted = false
        nextMode = "direct"
    end if
    pct = m.lastPct
    if pct < 0 then pct = 0
    recordError("Playback " + displayTitle(m.item), "Loading stopped at " + pct.ToStr() + "% (" + m.mode + ")")
    if nextMode = ""
        m.watch.control = "stop"
        m.lastPctAt = m.clock.TotalSeconds()
        hideLoading()
        m.stats.visible = true
        m.stats.text = "This stopped loading at " + pct.ToStr() + "%." + Chr(10) + playHelp()
        return
    end if
    m.why = "loading stopped at " + pct.ToStr() + "%"
    m.mode = nextMode
    m.loadingText.text = "Trying another way"
    play(Int(m.position))
end sub

sub hideLoading()
    if not m.loading.visible then return
    m.loading.visible = false
    m.spin.control = "stop"
    m.loadingText.text = "Loading"
end sub

' Playback that keeps running dry (3 times in 2 minutes, not counting skips): the connection
' is slower than the video, so the server sends a lower quality from the same place.
sub checkRebuffering()
    if m.hasPlayed <> true or m.item = invalid then return
    now = m.clock.TotalSeconds()
    if m.seekAt <> invalid and now - m.seekAt < 5 then return
    if m.stops = invalid then m.stops = []
    if not rebufferedTooOften(m.stops, now) then return
    m.stops = []
    fileKbps = 0
    if m.media <> invalid then fileKbps = Int(numOr(m.media.bitrate, 0))
    kbps = lowerQualityFor(m.quality, fileKbps)
    recordError("Playback " + displayTitle(m.item), "Kept buffering (" + m.mode + "), lowered to " + qualityName(kbps))
    if kbps = 0 or m.forceOriginal then return
    m.quality = kbps
    m.mode = chooseMode()
    m.why = "kept buffering"
    m.loadingText.text = "Lowering quality"
    play(Int(m.position))
end sub

' The original file is forced, but it's 4K this Roku isn't managing: 1080p from the server
' is allowed (Settings: "4K this Roku can't play: convert to 1080p").
function tooBigToKeep() as boolean
    return m.forceOriginal and m.convertTooBig = true and (m.mode = "direct" or m.mode = "copy") and isAbove1080(m.media)
end function

' Roku counts the buffer up to the start (and after running dry) in bufferingStatus.
sub onBuffering()
    b = m.video.bufferingStatus
    if b = invalid or type(b) <> "roAssociativeArray" then return
    if not m.loading.visible then return
    pct = Int(numOr(b.percentage, 0))
    if pct <> m.lastPct
        m.lastPct = pct
        m.lastPctAt = m.clock.TotalSeconds()
    end if
    showLoading(pct)
end sub

sub onState()
    st = m.video.state
    if st = "buffering"
        showLoading(0)
        onBuffering()
        checkRebuffering()
    else if st = "playing" or st = "paused" or st = "error" or st = "finished"
        hideLoading()
    end if
    if st = "playing"
        if m.startup = "" and m.playAt <> invalid
            now = m.clock.TotalMilliseconds()
            m.startup = "Started in " + seconds1(now - m.startedAt) + " s (StreamGo " + seconds1(m.playAt - m.startedAt) + " s, Roku player " + seconds1(now - m.playAt) + " s)"
        end if
        m.hasPlayed = true
        report("playing")
    else if st = "paused"
        report("paused")
        showOsd()
    else if st = "finished"
        report("stopped")
        if m.autoPlay and m.around.next <> invalid
            loadItem(strOr(m.around.next.ratingKey, ""), true)
        else
            navigate({ to: "back" })
        end if
    else if st = "error" and isTrue(m.streamingLocal)
        ' The local address didn't work (e.g. away from home): the usual address, same mode.
        recordError("Playback", "Local address failed (" + strOr(m.video.errorMsg, "error") + "), using " + errorHostOf(currentServer().uri))
        m.localFailed = true
        play(Int(m.position))
        return
    else if st = "error"
        recordError("Playback " + displayTitle(m.item), strOr(m.video.errorMsg, "error") + " (" + strOr(m.mode, "") + ")")
        nextMode = ""
        if m.forceOriginal and m.mode = "direct"
            ' Kept as the original by the settings: say so rather than asking the server.
        else if m.mode = "direct"
            nextMode = "copy"
        else if m.mode = "copy"
            nextMode = "audio"
        else if m.mode = "audio"
            nextMode = "all"
        end if
        if tooBigToKeep() then nextMode = "all"
        if m.quickStarted = true and m.mode = "copy"
            m.quickStarted = false
            nextMode = "direct"
        end if
        if nextMode <> ""
            m.why = "playback failed (" + strOr(m.video.errorMsg, "error") + ")"
            m.mode = nextMode
            play(Int(m.position))
        else
            m.stats.visible = true
            m.stats.text = "Couldn't play this: " + strOr(m.video.errorMsg, "unknown error") + Chr(10) + playHelp()
        end if
    end if
    updateButtons()
    updateStats()
end sub

' The original file has every audio track: play the one picked. (A converted stream has only
' that one.)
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

sub onSubtitleTracks()
    applySubtitles()
end sub

' Shows the chosen subtitles, or none. In the original file: a kept-alongside file (added in
' play), else the file's own track in that language; if Roku has no such track, the server
' draws them into the picture instead. A converted stream already has them drawn in.
sub applySubtitles()
    if m.item = invalid then return
    chosenSub = chosenSubtitleOf(m.item)
    if chosenSub = invalid or m.mode <> "direct"
        m.video.subtitleTrack = ""
        if chosenSub = invalid then m.video.globalCaptionMode = "Off"
        return
    end if
    if m.subtitleUrl <> ""
        m.video.subtitleTrack = m.subtitleUrl
        m.video.globalCaptionMode = "On"
        return
    end if
    tracks = m.video.availableSubtitleTracks
    if tracks = invalid or tracks.Count() = 0 then return
    if m.subtitleDone = true then return
    m.subtitleDone = true
    want = iso3(strOr(chosenSub.languageCode, strOr(chosenSub.languageTag, "")))
    for each t in tracks
        if want <> "" and iso3(strOr(t.Language, "")) = want
            m.video.subtitleTrack = t.TrackName
            m.video.globalCaptionMode = "On"
            return
        end if
    end for
    if m.forceOriginal then return ' the server would have to convert to draw them in
    m.why = "subtitles drawn by the server"
    m.mode = "all"
    play(Int(m.position))
end sub

' What to do after a failed play, given the settings.
function playHelp() as string
    if m.forceOriginal and m.mode = "direct" then return "Turn off ""Always play the original file"" in Settings to let the server convert it. Press Back."
    if m.keepAudio then return "Turn off ""Keep original audio"" in Settings to let the server convert the audio. Press Back."
    return "Press Back."
end function

sub onPosition()
    m.position = m.video.position
    updateProgress()
end sub

sub onTick()
    if m.video.state = "playing" then report("playing")
    updateStats()
end sub

sub report(state as string)
    if m.item = invalid then return
    dur = numOr(m.item.duration, 0)
    atMs = Int(m.position * 1000)
    startRequest(timelineRequest(m.ratingKey, state, atMs, dur), "ignore")
    ' Stopped in the last 10% (or played to the end): make sure Plex counts it as watched.
    if state = "stopped" and (m.video.state = "finished" or watchFinished(atMs, dur))
        startRequest(serverRequest("/:/scrobble", [["identifier", "com.plexapp.plugins.library"], ["key", m.ratingKey]]), "ignore")
    end if
end sub

sub ignore()
end sub

sub updateStats()
    if not m.stats.visible or m.item = invalid then return
    labels = { direct: "Original file", copy: "Server repackaging (video and audio kept)", audio: "Server converting audio (video kept)", all: "Server converting video", quality: "Server converting (quality setting)" }
    text = "Playing: " + labels[m.mode]
    if m.why <> invalid and m.why <> "" then text = text + " — " + m.why
    text = text + Chr(10) + "Video: " + UCase(strOr(m.media.videoCodec, "?")) + " " + strOr(m.media.videoResolution, "")
    text = text + "   Audio: " + UCase(rokuAudioCodec(strOr(m.audioCodec, strOr(m.media.audioCodec, "")))) + " " + strOr(m.media.audioChannels, "") + "ch"
    if m.video.streamInfo <> invalid and m.video.streamInfo.measuredBitrate <> invalid
        text = text + Chr(10) + "Connection: " + Int(m.video.streamInfo.measuredBitrate / 1000).ToStr() + " kbps"
    end if
    if isTrue(m.streamingLocal) then text = text + Chr(10) + "Streaming over your local network" else text = text + Chr(10) + "Streaming from " + currentServer().uri
    if m.video.bufferingStatus <> invalid then text = text + Chr(10) + "Buffering: " + strOr(m.video.bufferingStatus.percentage, "0") + "%"
    if m.startup <> "" then text = text + Chr(10) + m.startup
    m.stats.text = text
end sub

' ---- Controls ------------------------------------------------------------------------------

' Left group from x 90, right group ending at x 1830. Each button: a circle behind (shown when
' focused, and always faintly for Play) and the icon.
sub buildButtons()
    m.buttonSpecs = [
        { id: "prev", x: 90 }, { id: "back10", x: 186 }, { id: "play", x: 282, big: true }, { id: "fwd30", x: 398 },
        { id: "next", x: 494 }, { id: "stop", x: 590 },
        { id: "audio", x: 1478 }, { id: "subtitles", x: 1574 }, { id: "settings", x: 1670 }, { id: "info", x: 1766 }
    ]
    m.buttonNodes = []
    holder = m.top.findNode("buttons")
    for each b in m.buttonSpecs
        size = 76
        if b.big = true then size = 92
        g = holder.createChild("Group")
        g.translation = [b.x, 38 - size / 2]
        ring = g.createChild("Poster")
        ring.uri = "pkg:/images/player/circle.png"
        ring.width = size
        ring.height = size
        icon = g.createChild("Poster")
        isz = Int(size * 0.6)
        icon.uri = "pkg:/images/player/" + b.id + ".png"
        icon.width = isz
        icon.height = isz
        icon.translation = [(size - isz) / 2, (size - isz) / 2]
        m.buttonNodes.Push({ group: g, ring: ring, icon: icon, spec: b })
    end for
    m.focusIndex = 2
    m.onSeekBar = false
    updateButtons()
end sub

function buttonEnabled(i as integer) as boolean
    id = m.buttonSpecs[i].id
    if id = "prev" then return m.around <> invalid and m.around.previous <> invalid
    if id = "next" then return m.around <> invalid and m.around.next <> invalid
    return true
end function

sub updateButtons()
    if m.buttonNodes = invalid then return
    playing = m.video.state = "playing" or m.video.state = "buffering"
    for i = 0 to m.buttonNodes.Count() - 1
        b = m.buttonNodes[i]
        focused = (not m.onSeekBar) and i = m.focusIndex
        if b.spec.id = "play"
            if playing then b.icon.uri = "pkg:/images/player/pause.png" else b.icon.uri = "pkg:/images/player/play.png"
        end if
        if focused
            b.ring.visible = true
            b.ring.blendColor = m.t.primary
            b.ring.opacity = 1
        else if b.spec.big = true
            b.ring.visible = true
            b.ring.blendColor = "0xFFFFFFFF"
            b.ring.opacity = 0.18
        else
            b.ring.visible = false
        end if
        if not buttonEnabled(i)
            b.icon.opacity = 0.3
        else if b.spec.id = "info" and m.stats.visible and not focused
            b.icon.opacity = 1
            b.icon.blendColor = m.t.primary
        else
            b.icon.opacity = 1
            b.icon.blendColor = "0xFFFFFFFF"
        end if
    end for
    if m.onSeekBar
        m.knob.width = 30
        m.knob.height = 30
        m.track.height = 12
        m.played.height = 12
    else
        m.knob.width = 24
        m.knob.height = 24
        m.track.height = 8
        m.played.height = 8
    end if
    updateProgress()
    m.hint.text = labelOf(m.buttonSpecs[m.focusIndex].id)
    if m.onSeekBar then m.hint.text = "Left: back 10 s    Right: on 30 s"
end sub

function labelOf(id as string) as string
    names = { prev: "Previous episode", back10: "Back 10 seconds", play: "Play / pause", fwd30: "Forward 30 seconds", next: "Next episode", stop: "Stop", audio: "Audio", subtitles: "Subtitles", settings: "Playback settings", info: "Playback info" }
    return names[id]
end function

function durationSeconds() as float
    d = m.video.duration
    if d = invalid or d <= 0
        if m.item <> invalid then d = numOr(m.item.duration, 0) / 1000 else d = 0
    end if
    return d
end function

'' A converted (HLS) stream says which part it's downloading: that's how far it has loaded.
sub onSegment()
    seg = m.video.streamingSegment
    if seg <> invalid and type(seg) = "roAssociativeArray" then m.segStart = numOr(seg.segStartTime, 0)
end sub

' The top right and the line under the progress bar, while the controls are up.
sub updateOsdInfo()
    if m.item = invalid or m.media = invalid then return
    bps = invalid
    si = m.video.streamInfo
    if si <> invalid and type(si) = "roAssociativeArray" then bps = si.measuredBitrate
    ' Roku's own player streams over a single connection.
    if bps <> invalid then m.netInfo.text = "↓ " + speedText(bps) + "  ·  1 connection" else m.netInfo.text = "1 connection"
    v = videoHowOf(m.mode, m.media.videoCodec, m.video.videoFormat, m.media.bitrate, m.quality)
    if m.media.videoCodec <> invalid then v = v + " · " + UCase(strOr(m.media.videoCodec, ""))
    res = strOr(m.media.videoResolution, "")
    if res <> ""
        if Val(res, 10) > 0 and Right(LCase(res), 1) <> "k" then res = res + "p" else res = UCase(res)
        v = v + " · " + res
    end if
    m.videoInfo.text = "Video: " + v
    src = strOr(m.audioCodec, strOr(m.media.audioCodec, ""))
    a = audioHowOf(m.mode, src, m.video.audioFormat)
    if Left(a, 9) <> "Transcode" and src <> "" then a = a + " · " + UCase(sameCodecName(src))
    m.audioInfo.text = "Audio: " + a
end sub

sub updateProgress()
    if m.played = invalid then return
    d = durationSeconds()
    at = m.position
    if at = invalid then at = 0
    frac = 0
    if d > 0 then frac = at / d
    if frac > 1 then frac = 1
    if frac < 0 then frac = 0
    w = Int(1740 * frac)
    m.played.width = w
    m.knob.translation = [90 + w - m.knob.width / 2, 880 - m.knob.height / 2]
    ' Loaded ahead: known for converted streams (see onSegment).
    ahead = 0
    if m.mode <> "direct" and m.segStart > at then ahead = m.segStart - at
    lw = 0
    if d > 0 then lw = Int(1740 * (at + ahead) / d)
    if lw > 1740 then lw = 1740
    m.loaded.width = lw
    mid = "Speed 1×"
    if ahead > 0 then mid = mid + "  ·  " + clockOf(ahead) + " loaded ahead"
    m.midInfo.text = mid
    if m.osd.visible then updateOsdInfo()
    m.elapsed.text = clockOf(at)
    if d > 0 then m.remaining.text = "-" + clockOf(d - at) else m.remaining.text = ""
end sub

sub showOsd()
    if not m.osd.visible
        m.osd.visible = true
        updateOsdInfo()
        m.focusIndex = 2
        m.onSeekBar = false
        updateButtons()
    end if
    m.hideTimer.control = "stop"
    m.hideTimer.control = "start"
end sub

sub hideOsd()
    m.osd.visible = false
end sub

' 3 seconds without a button press: the controls go, also while the video loads or buffers.
' They stay while paused (or the video stopped) and while a menu is open.
sub onHideTimer()
    ' A menu is open: check again later, so the controls still go once it's closed.
    if m.panel.visible
        m.hideTimer.control = "start"
        return
    end if
    st = m.video.state
    if st = "paused" or st = "finished" or st = "error" or st = "stopped" then return
    hideOsd()
end sub

sub togglePause()
    if m.video.state = "playing" or m.video.state = "buffering"
        m.video.control = "pause"
    else if m.video.state = "paused"
        m.video.control = "resume"
    else if m.item <> invalid
        play(Int(m.position))
    end if
end sub

sub seekBy(seconds as integer)
    d = durationSeconds()
    target = m.position + seconds
    if target < 0 then target = 0
    if d > 0 and target > d - 1 then target = d - 1
    m.position = target
    m.video.seek = target
    ' Loading after a skip is expected: not the connection falling behind.
    m.seekAt = m.clock.TotalSeconds()
    updateProgress()
end sub

sub activate(id as string)
    if not buttonEnabled(m.focusIndex) then return
    if id = "prev"
        loadItem(strOr(m.around.previous.ratingKey, ""), false)
    else if id = "next"
        loadItem(strOr(m.around.next.ratingKey, ""), false)
    else if id = "back10"
        seekBy(-10)
    else if id = "fwd30"
        seekBy(30)
    else if id = "play"
        togglePause()
    else if id = "stop"
        navigate({ to: "back" })
    else if id = "audio"
        openPanel("audio")
    else if id = "subtitles"
        openPanel("subtitles")
    else if id = "settings"
        openPanel("settings")
    else if id = "info"
        m.stats.visible = not m.stats.visible
        updateStats()
    end if
    updateButtons()
end sub

' ---- Side menu -----------------------------------------------------------------------------

sub openPanel(kind as string)
    if m.item = invalid then return
    m.panelKind = kind
    m.panelIds = []
    titles = { audio: "Audio", subtitles: "Subtitles", settings: "Playback settings", quality: "Quality" }
    m.panelTitle.text = titles[kind]
    root = CreateObject("roSGNode", "ContentNode")
    focus = 0
    if kind = "audio"
        cur = chosenAudioOf(m.item)
        for each s in audioStreamsOf(m.item)
            text = trackLabelOf(s)
            if cur <> invalid and anyToStr(s.id) = anyToStr(cur.id)
                text = text + "  (current)"
                focus = m.panelIds.Count()
            end if
            addPanelRow(root, anyToStr(s.id), text)
        end for
    else if kind = "subtitles"
        cur = chosenSubtitleOf(m.item)
        text = "Off"
        if cur = invalid then text = "Off  (current)"
        addPanelRow(root, "0", text)
        for each s in subtitleStreamsOf(m.item)
            text = subtitleLabelOf(s)
            if cur <> invalid and anyToStr(s.id) = anyToStr(cur.id)
                text = text + "  (current)"
                focus = m.panelIds.Count()
            end if
            addPanelRow(root, anyToStr(s.id), text)
        end for
    else if kind = "settings"
        addPanelRow(root, "quality", "Quality: " + qualityName(m.quality))
        a = chosenAudioOf(m.item)
        an = "—"
        if a <> invalid then an = languageOf(a)
        addPanelRow(root, "audio", "Audio: " + an)
        sname = "Off"
        sb = chosenSubtitleOf(m.item)
        if sb <> invalid then sname = languageOf(sb)
        addPanelRow(root, "subtitles", "Subtitles: " + sname)
        onOff = "Off"
        if m.autoPlay then onOff = "On"
        addPanelRow(root, "autoplay", "Auto play next episode: " + onOff)
    else if kind = "quality"
        for each q in qualityChoices()
            text = q[1]
            if q[0] = m.quality
                text = text + "  (current)"
                focus = m.panelIds.Count()
            end if
            addPanelRow(root, q[0].ToStr(), text)
        end for
    end if
    m.panelList.content = root
    m.panelList.jumpToItem = focus
    m.panel.visible = true
    m.panelList.setFocus(true)
    showOsd()
end sub

sub addPanelRow(root as object, id as string, text as string)
    n = root.createChild("ContentNode")
    n.title = text
    m.panelIds.Push(id)
end sub

sub closePanel()
    m.panel.visible = false
    m.top.setFocus(true)
    showOsd()
end sub

function qualityChoices() as object
    return [[0, "Original"], [20000, "20 Mbps"], [12000, "12 Mbps"], [8000, "8 Mbps"], [4000, "4 Mbps"], [2000, "2 Mbps"]]
end function

function qualityName(kbps as integer) as string
    for each q in qualityChoices()
        if q[0] = kbps then return q[1]
    end for
    return Int(kbps / 1000).ToStr() + " Mbps"
end function

sub onPanelPick()
    id = m.panelIds[m.panelList.itemSelected]
    kind = m.panelKind
    if kind = "settings"
        if id = "autoplay"
            m.autoPlay = not m.autoPlay
            if m.autoPlay then regWrite("autoPlay", "1") else regWrite("autoPlay", "0")
            openPanel("settings")
            m.panelList.jumpToItem = 3
        else
            openPanel(id)
        end if
        return
    end if
    closePanel()
    if kind = "audio" then pickAudio(id)
    if kind = "subtitles" then pickSubtitle(id)
    if kind = "quality" then pickQuality(Val(id, 10))
end sub

' Saves the pick on the server (other Plex apps and server conversion use it too) and, for an
' episode, remembers the language for the whole show. The original file switches track here;
' a converted stream starts again with the new one.
sub pickAudio(id as string)
    cur = chosenAudioOf(m.item)
    if cur <> invalid and anyToStr(cur.id) = id then return
    selectAudioIn(m.item, id)
    a = chosenAudioOf(m.item)
    key = showKeyOf(m.item)
    if key <> "" and a <> invalid then regWrite("audioLang-" + key, languageKeyOf(a))
    if m.mode = "direct"
        putPart([["audioStreamID", id], ["allParts", "1"]], "ignore")
        m.audioDone = false
        onAudioTracks()
    else
        putPart([["audioStreamID", id], ["allParts", "1"]], "restartHere")
    end if
end sub

sub pickSubtitle(id as string)
    cur = chosenSubtitleOf(m.item)
    curId = "0"
    if cur <> invalid then curId = anyToStr(cur.id)
    if curId = id then return
    selectSubtitleIn(m.item, id)
    now = chosenSubtitleOf(m.item)
    ' A converted stream has them drawn in, and a kept-alongside file is added when playback
    ' starts: both start again. The file's own tracks switch here.
    again = m.mode <> "direct" or (now <> invalid and isRokuSubtitleFile(now)) or (cur <> invalid and isRokuSubtitleFile(cur))
    if again
        putPart([["subtitleStreamID", id], ["allParts", "1"]], "restartHere")
    else
        putPart([["subtitleStreamID", id], ["allParts", "1"]], "ignore")
        m.subtitleDone = false
        applySubtitles()
    end if
end sub

sub pickQuality(kbps as integer)
    if kbps = m.quality then return
    m.quality = kbps
    m.mode = chooseMode()
    play(Int(m.position))
end sub

sub restartHere()
    m.mode = chooseMode()
    play(Int(m.position))
end sub

' ---- Remote --------------------------------------------------------------------------------

' Controls hidden: OK, Up or Down bring them up; Left/Right skip back 10 s and on 30 s.
' Controls up: Left/Right move between buttons (or skip, on the progress line), Up/Down move
' between the buttons and the progress line. * opens playback settings. Back closes the menu,
' then the controls, then the player.
function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if m.panel.visible
        if key = "back" or key = "left"
            if m.panelKind = "quality" or ((m.panelKind = "audio" or m.panelKind = "subtitles") and m.fromSettings = true)
                m.fromSettings = false
                openPanel("settings")
            else
                closePanel()
            end if
            return true
        end if
        showOsd()
        return true
    end if
    if key = "play"
        togglePause()
        showOsd()
        return true
    else if key = "rewind" or key = "instantreplay"
        seekBy(-10)
        showOsd()
        return true
    else if key = "fastforward"
        seekBy(30)
        showOsd()
        return true
    else if key = "options"
        m.fromSettings = true
        openPanel("settings")
        return true
    end if
    if not m.osd.visible
        if key = "OK" or key = "up" or key = "down"
            showOsd()
            return true
        else if key = "left"
            seekBy(-10)
            showOsd()
            return true
        else if key = "right"
            seekBy(30)
            showOsd()
            return true
        end if
        return false
    end if
    showOsd()
    if key = "back"
        if m.video.state = "playing"
            hideOsd()
            return true
        end if
        return false
    end if
    if m.onSeekBar
        if key = "left"
            seekBy(-10)
        else if key = "right"
            seekBy(30)
        else if key = "down"
            m.onSeekBar = false
        else if key = "OK"
            togglePause()
        end if
        updateButtons()
        return true
    end if
    if key = "left" or key = "right"
        stepFocus(key = "right")
    else if key = "up"
        m.onSeekBar = true
    else if key = "OK"
        id = m.buttonSpecs[m.focusIndex].id
        m.fromSettings = false
        if id = "settings" then m.fromSettings = true
        activate(id)
        if id = "settings" then m.fromSettings = true
    end if
    updateButtons()
    return true
end function

' The next button along that can be pressed.
sub stepFocus(forward as boolean)
    i = m.focusIndex
    n = m.buttonSpecs.Count()
    for k = 1 to n
        if forward then i = i + 1 else i = i - 1
        if i < 0 or i >= n then return
        if buttonEnabled(i)
            m.focusIndex = i
            return
        end if
    end for
end sub

sub closeScreen()
    if m.timer <> invalid then m.timer.control = "stop"
    if m.watch <> invalid then m.watch.control = "stop"
    if m.hideTimer <> invalid then m.hideTimer.control = "stop"
    if m.video <> invalid
        report("stopped")
        m.video.control = "stop"
    end if
end sub

' 1234 ms -> "1.2".
function seconds1(ms as integer) as string
    tenths = Int((ms + 50) / 100)
    return Int(tenths / 10).ToStr() + "." + (tenths mod 10).ToStr()
end function
