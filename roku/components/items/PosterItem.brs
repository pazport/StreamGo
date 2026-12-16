sub init()
    m.card = m.top.findNode("card")
    m.mask = m.top.findNode("mask")
    m.placeholder = m.top.findNode("placeholder")
    m.placeholderText = m.top.findNode("placeholderText")
    m.art = m.top.findNode("art")
    allowHttps(m.art)
    m.gloss = m.top.findNode("gloss")
    m.progressBg = m.top.findNode("progressBg")
    m.progress = m.top.findNode("progress")
    m.ring = m.top.findNode("ring")
    m.dim = m.top.findNode("dim")
    m.menuLabel = m.top.findNode("menuLabel")
    m.title = m.top.findNode("title")
    m.subtitle = m.top.findNode("subtitle")

    t = currentTheme()
    m.placeholder.color = t.surfaceHigh
    m.placeholderText.color = t.muted
    setFont(m.placeholderText, "font", 22)
    m.ring.uri = themeImage(t, "focus.9.png")
    m.gloss.uri = themeImage(t, "gloss.png")
    m.title.color = t.text
    setFont(m.title, "font", 24, true)
    m.subtitle.color = t.muted
    setFont(m.subtitle, "font", 20)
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
    m.menuLabel.visible = m.isMenu
    m.title.visible = not m.isMenu and not m.isArt
    m.subtitle.visible = m.title.visible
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
    if not m.isMenu and not m.isArt then artH = h - 68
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
    m.ring.width = w + 12
    m.ring.height = artH + 12
    m.ring.translation = [-6, -6]
    if m.isPerson
        m.mask.maskUri = "pkg:/images/mask_circle.png"
    else if w > h
        m.mask.maskUri = themeImage(t, "mask_wide.png")
    else
        m.mask.maskUri = themeImage(t, "mask_poster.png")
    end if
    m.mask.maskSize = [w, artH]
    m.progressBg.width = w
    m.progressBg.height = 6
    m.progressBg.translation = [0, artH - 6]
    c = m.top.itemContent
    if c <> invalid and c.progress <> invalid and c.progress >= 0
        m.progress.width = Int(w * c.progress)
    end if
    m.progress.height = 6
    m.progress.translation = [0, artH - 6]
    m.title.translation = [0, artH + 10]
    m.title.width = w
    m.subtitle.translation = [0, artH + 40]
    m.subtitle.width = w
    if m.isPerson
        setFont(m.placeholderText, "font", Int(w / 3), true)
        m.placeholderText.color = t.text
        m.title.horizAlign = "center"
        m.subtitle.horizAlign = "center"
        setFont(m.title, "font", 22, true)
    end if
    m.card.scaleRotateCenter = [w / 2, artH / 2]
    ' Images are requested at the size shown, so the server resizes once and caches.
    if m.pendingPath <> invalid then startImage(m.pendingPath)
end sub

sub onFocusPercent()
    f = shownFocus()
    m.ring.opacity = 0 ' the list draws the focus ring (useFocusRing)
    s = 1 + 0.05 * f
    if m.isPerson
        ' The ring is a rounded rectangle; a circle just grows.
        m.ring.opacity = 0
        s = 1 + 0.12 * f
    end if
    m.card.scale = [s, s]
    d = 1
    if not m.isArt then d = focusDim()
    m.dim.opacity = 1 - d
    m.title.opacity = d
    m.subtitle.opacity = d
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
    srv = currentServer()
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
        have = invalid
        if m.global.imgCache <> invalid then have = m.global.imgCache.saved
        if type(have) = "roAssociativeArray" and have.DoesExist(saved)
            m.urls.Push(saved)
        else
            m.saveAs = { url: first, file: saved }
        end if
        m.urls.Push(first)
        if Left(path, 4) <> "http" then m.urls.Push(plexDirectImageUrl(srv, path))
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
