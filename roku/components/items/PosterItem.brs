sub init()
    m.card = m.top.findNode("card")
    m.frame = m.top.findNode("frame")
    m.circle = invalid
    m.shownDim = -1
    m.placeholder = m.top.findNode("placeholder")
    m.placeholderText = m.top.findNode("placeholderText")
    m.art = m.top.findNode("art")
    allowHttps(m.art)
    m.gloss = m.top.findNode("gloss")
    m.progressBg = m.top.findNode("progressBg")
    m.progress = m.top.findNode("progress")
    m.dim = m.top.findNode("dim")
    m.menuLabel = m.top.findNode("menuLabel")
    m.tick = m.top.findNode("tick")
    m.info = m.top.findNode("info")
    m.infoShade = m.top.findNode("infoShade")
    m.infoFacts = m.top.findNode("infoFacts")
    m.infoText = m.top.findNode("infoText")
    m.infoFacts.color = "0xFFFFFFFF"
    setFont(m.infoFacts, "font", 20, true)
    m.infoText.color = "0xFFFFFFDD"
    setFont(m.infoText, "font", 18)
    m.infoTimer = invalid
    m.hasInfo = false
    m.title = m.top.findNode("title")
    m.subtitle = m.top.findNode("subtitle")
    ' Which library it's in (search results only), under the subtitle.
    m.library = m.top.findNode("library")

    t = currentTheme()
    m.placeholder.color = t.surfaceHigh
    m.placeholderText.color = t.muted
    setFont(m.placeholderText, "font", 22)
    m.gloss.uri = themeImage(t, "gloss.png")
    m.title.color = t.text
    setFont(m.title, "font", 24, true)
    m.subtitle.color = t.muted
    setFont(m.subtitle, "font", 20)
    m.library.color = t.muted
    m.library.opacity = 0.75
    setFont(m.library, "font", 18)
    m.libH = 0
    m.menuLabel.color = t.text
    setFont(m.menuLabel, "font", 28, true)
    m.progressBg.color = "0x00000099"
    m.progress.color = t.primary
    m.art.observeField("loadStatus", "onLoadStatus")
    m.urls = []
    m.urlIndex = 0
    m.isMenu = false
    m.isArt = false
    m.isPerson = false
    m.guid = ""
    m.backdrop = false
    layout()
end sub

sub showContent()
    c = m.top.itemContent
    if c = invalid then return
    kind = c.kind
    m.isMenu = kind = "menu"
    ' "art": artwork only, no labels or focus ring (details page poster and backdrop).
    m.isArt = kind = "art"
    ' "person": round photo with initials underneath, name and role below (cast and crew).
    m.isPerson = kind = "person"
    useCircle(m.isPerson)
    m.menuLabel.visible = m.isMenu
    m.title.visible = not m.isMenu and not m.isArt
    m.subtitle.visible = m.title.visible
    lib = ""
    if c.library <> invalid then lib = c.library
    m.library.text = lib
    m.library.visible = m.title.visible and lib <> ""
    ' Room for the line whenever the list has one (search), so posters stay the same size.
    m.libH = 0
    if c.library <> invalid and m.title.visible and not m.isPerson then m.libH = 26
    m.art.visible = not m.isMenu
    m.gloss.visible = not m.isMenu and not m.isPerson and not (m.isArt and isTrue(c.backdrop))
    if m.isMenu
        m.menuLabel.text = c.title
        m.placeholderText.text = ""
        m.art.uri = ""
    else
        m.title.text = c.title
        m.subtitle.text = c.subtitle
        m.placeholderText.text = c.title
        if m.isPerson then m.placeholderText.text = initialsOf(c.title)
        m.guid = c.artGuid
        m.backdrop = isTrue(c.backdrop)
        startImage(c.artPath)
    end if
    ' The tick on something watched (posters, wide tiles and episode stills).
    raw0 = c.raw
    m.tick.visible = type(raw0) = "roAssociativeArray" and (kind = "poster" or kind = "wide" or isTrue(c.showTick)) and isWatched(raw0)
    ' The description for the overlay.
    m.hasInfo = false
    m.info.visible = false
    raw = c.raw
    if (kind = "poster" or kind = "wide") and type(raw) = "roAssociativeArray"
        m.infoFacts.text = posterFacts(raw)
        m.infoText.text = strOr(raw.summary, "").Trim()
        m.hasInfo = m.infoFacts.text <> "" or m.infoText.text <> ""
    end if
    p = c.progress
    m.progressBg.visible = p <> invalid and p >= 0 and not m.isMenu
    m.progress.visible = m.progressBg.visible
    layout()
    onFocusPercent()
end sub

sub layout()
    w = m.top.width
    h = m.top.height
    if w <= 0 or h <= 0 then return
    t = currentTheme()
    artH = h
    if not m.isMenu and not m.isArt then artH = h - 68 - m.libH
    if m.isPerson then artH = w
    m.artW = w
    m.artH = artH
    for each n in [m.placeholder, m.art, m.gloss, m.dim]
        n.width = w
        n.height = artH
    end for
    m.placeholderText.width = w - 20
    m.placeholderText.height = artH
    m.placeholderText.translation = [10, 0]
    m.menuLabel.width = w
    m.menuLabel.height = artH
    if m.circle <> invalid then m.circle.maskSize = [w, artH]
    m.progressBg.width = w
    m.progressBg.height = 6
    m.progressBg.translation = [0, artH - 6]
    c = m.top.itemContent
    if c <> invalid and c.progress <> invalid and c.progress >= 0
        m.progress.width = Int(w * c.progress)
    end if
    m.progress.height = 6
    m.progress.translation = [0, artH - 6]
    ' Overlay: darkened from a third of the way down (a fifth on wide cards), text below that.
    m.infoShade.width = w
    m.infoShade.height = artH
    top = Int(artH * 0.33)
    if w > artH then top = Int(artH * 0.15)
    m.infoFacts.translation = [12, top]
    m.infoFacts.width = w - 24
    factsH = 0
    if m.infoFacts.text <> "" then factsH = 36
    if m.infoFacts.text <> "" and Len(m.infoFacts.text) * 11 > w - 24 then factsH = 70
    m.infoText.translation = [12, top + factsH]
    m.infoText.width = w - 24
    ' Lines are 30 pixels apart at this size.
    m.infoText.maxLines = Int((artH - top - factsH - 10) / 30)
    if m.infoText.maxLines < 1 then m.infoText.maxLines = 1
    m.tick.translation = [w - 50, 10]
    m.title.translation = [0, artH + 10]
    m.title.width = w
    m.subtitle.translation = [0, artH + 40]
    m.subtitle.width = w
    m.library.translation = [0, artH + 66]
    m.library.width = w
    if m.isPerson
        setFont(m.placeholderText, "font", Int(w / 3), true)
        m.placeholderText.color = t.text
        m.title.horizAlign = "center"
        m.subtitle.horizAlign = "center"
        setFont(m.title, "font", 22, true)
    end if
    ' Images are requested at the size shown, so the server resizes once and caches.
    if m.pendingPath <> invalid then startImage(m.pendingPath)
end sub

sub onFocusPercent()
    ' The list draws the focus ring (useFocusRing) just outside the card; the other cards in the
    ' list that has focus are dimmed.
    updateInfo()
    d = 1
    if not m.isArt then d = focusDim()
    if d = m.shownDim then return
    m.shownDim = d
    m.dim.opacity = 1 - d
    m.dim.visible = d < 1
    m.title.opacity = d
    m.subtitle.opacity = d
    m.library.opacity = 0.75 * d
end sub

' The description shows once the poster has stayed selected for a moment, and goes as soon as
' it isn't selected.
sub updateInfo()
    selected = m.hasInfo and isTrue(m.global.posterInfo) and listHasFocusNow() and m.top.focusPercent >= 1
    if not selected
        if m.infoTimer <> invalid then m.infoTimer.control = "stop"
        m.info.visible = false
        return
    end if
    if m.info.visible then return
    if m.infoTimer = invalid
        m.infoTimer = CreateObject("roSGNode", "Timer")
        m.infoTimer.duration = 0.7
        m.infoTimer.observeField("fire", "onInfoTimer")
        m.top.appendChild(m.infoTimer)
    end if
    if m.infoTimer.control <> "start" then m.infoTimer.control = "start"
end sub

sub onInfoTimer()
    if m.hasInfo and isTrue(m.global.posterInfo) and listHasFocusNow() and m.top.focusPercent >= 1 then m.info.visible = true
end sub

' People's photos are round: only they get a MaskGroup, as masks are slow to draw in lists.
sub useCircle(on as boolean)
    if on and m.circle = invalid
        m.circle = CreateObject("roSGNode", "MaskGroup")
        m.circle.maskUri = "pkg:/images/mask_circle.png"
        m.card.removeChild(m.frame)
        m.circle.appendChild(m.frame)
        m.card.insertChild(m.circle, 0)
    else if not on and m.circle <> invalid
        m.circle.removeChild(m.frame)
        m.card.removeChild(m.circle)
        m.card.insertChild(m.frame, 0)
        m.circle = invalid
    end if
end sub

' ---- Artwork with fallbacks -----------------------------------------------------------------

sub startImage(path as string)
    if m.artW = invalid
        m.pendingPath = path
        return
    end if
    m.pendingPath = invalid
    m.urls = []
    m.urlIndex = 0
    m.onlineAsked = false
    m.saveAs = invalid
    srv = mediaServer()
    if path <> "" and srv.uri <> invalid
        if Left(path, 4) = "http"
            first = path
            key = path
            if Instr(1, path, "X-Plex-Token=") > 0 then key = Left(path, Instr(1, path, "X-Plex-Token=") - 1)
            saved = savedImagePath(key + "|" + Int(m.artW).ToStr() + "x" + Int(m.artH).ToStr())
        else
            job = posterImageJob(srv, path, Int(m.artW), Int(m.artH))
            first = job.url
            saved = job.file
        end if
        ' Seen before at this size: load it from the Roku's storage. Otherwise the server's copy,
        ' saved for next time. (A real Roku lets only tasks use the file system, so the cache
        ' task lists what it has saved.)
        if savedImages().DoesExist(saved)
            m.urls.Push(saved)
        else
            m.saveAs = { url: first, file: saved }
        end if
        m.urls.Push(first)
        if Left(path, 4) <> "http"
            ' Over the local network didn't work: the usual address.
            main = currentServer()
            if main.uri <> srv.uri then m.urls.Push(plexImageUrl(main, path, Int(m.artW * 1.25), Int(m.artH * 1.25)))
            m.urls.Push(plexDirectImageUrl(srv, path))
        end if
    end if
    ' The server keeps answering 404: go online first when the item has a Plex ID.
    if m.global.artFails >= 3 and Left(m.guid, 7) = "plex://"
        askOnline()
    end if
    nextUrl()
    ' Not shown after a moment (the server is slow, or not answering): look it up online
    ' meanwhile, and show whichever comes first.
    if Left(m.guid, 7) = "plex://" and not isTrue(m.onlineAsked)
        if m.slowTimer = invalid
            m.slowTimer = CreateObject("roSGNode", "Timer")
            m.slowTimer.duration = 2.5
            m.slowTimer.observeField("fire", "onSlowImage")
            m.top.appendChild(m.slowTimer)
        end if
        m.slowTimer.control = "stop"
        m.slowTimer.control = "start"
    end if
end sub

' The cache task's list of saved pictures. Reading it copies the whole list, so each card keeps
' its own copy and refreshes it at most every 20 seconds rather than for every poster it shows.
function savedImages() as object
    if m.savedClock = invalid then m.savedClock = CreateObject("roTimespan")
    if m.savedList = invalid or m.savedClock.TotalMilliseconds() > 20000
        m.savedList = {}
        if m.global.imgCache <> invalid
            have = m.global.imgCache.saved
            if type(have) = "roAssociativeArray" then m.savedList = have
        end if
        m.savedClock.Mark()
    end if
    return m.savedList
end function

sub nextUrl()
    if m.urlIndex < m.urls.Count()
        m.art.uri = m.urls[m.urlIndex]
        m.urlIndex = m.urlIndex + 1
    else
        m.art.uri = ""
        askOnline()
    end if
end sub

sub onLoadStatus()
    st = m.art.loadStatus
    m.placeholderText.visible = st <> "ready"
    ' Shown from the server: keep a copy for next time.
    if st = "ready" and m.saveAs <> invalid and m.art.uri = m.saveAs.url and m.global.imgCache <> invalid
        m.global.imgCache.request = m.saveAs
        m.saveAs = invalid
    end if
    if st = "failed" and Left(m.art.uri, 8) = "cachefs:"
        ' A saved copy that won't load: use the server, and save its copy in place of it.
        if m.urlIndex < m.urls.Count() then m.saveAs = { url: m.urls[m.urlIndex], file: m.art.uri, replace: true }
        nextUrl()
        return
    end if
    if st = "failed"
        if m.urlIndex = m.urls.Count() and m.urls.Count() > 0 then m.global.artFails = m.global.artFails + 1
        nextUrl()
    end if
end sub

sub onSlowImage()
    if m.art.loadStatus <> "ready" then askOnline()
end sub

sub askOnline()
    if isTrue(m.onlineAsked) or Left(m.guid, 7) <> "plex://" then return
    m.onlineAsked = true
    m.global.art.observeFieldScoped("result", "onOnlineArt")
    m.global.art.request = { guid: m.guid }
end sub

sub onOnlineArt(event as object)
    r = event.getData()
    if r = invalid or r.guid <> m.guid then return
    m.global.art.unobserveFieldScoped("result")
    url = r.poster
    if m.backdrop or url = "" then url = r.backdrop
    if url = "" then url = r.poster
    if url <> "" and (m.art.loadStatus <> "ready" or m.art.uri = "")
        m.urls = [url]
        m.urlIndex = 0
        nextUrl()
    end if
end sub
