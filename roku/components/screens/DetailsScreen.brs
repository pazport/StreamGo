' A movie, show, season or episode: artwork, facts, summary and Play. Shows and seasons get a
' Play button for the right episode (see nextUp), plus their seasons or episodes below.
sub start()
    t = currentTheme()
    m.shade = m.top.findNode("shade")
    m.shade.uri = themeImage(t, "shade.png")
    m.backdrop = m.top.findNode("backdrop")
    m.poster = m.top.findNode("poster")
    m.info = m.top.findNode("info")
    m.buttons = m.top.findNode("buttons")
    m.buttons.observeField("selected", "onButton")
    m.seasons = m.top.findNode("seasons")
    m.seasons.rowLabelColor = t.text
    m.seasons.rowLabelFont = sysFont(30, true)
    m.seasons.observeField("rowItemSelected", "onSeason")
    m.episodes = m.top.findNode("episodes")
    m.episodes.observeField("itemSelected", "onEpisode")
    m.focusBelow = false

    m.title = addLabel(m.info, "", 0, 0, 60, t.text, true, 1380)
    m.subLabel = addLabel(m.info, "", 0, 84, 30, t.muted, false, 1380)
    m.facts = addLabel(m.info, "", 0, 130, 26, t.muted, false, 1380)
    m.tagline = addLabel(m.info, "", 0, 186, 30, t.primary, true, 1380)
    m.summary = addLabel(m.info, "", 0, 236, 26, t.text, false, 1380)
    m.summary.wrap = true
    m.summary.maxLines = 5
    m.summary.height = 190

    m.ratingKey = m.top.params.ratingKey
    known = m.top.params.item
    if known <> invalid then show(known)
    load()
end sub

sub focusDefault()
    if m.focusBelow then focusLower() else m.buttons.setFocus(true)
end sub

sub refreshScreen()
    load()
end sub

sub load()
    startRequest(serverRequest("/library/metadata/" + m.ratingKey), "onMetadata")
end sub

sub onMetadata(event as object)
    items = metadataOf(event.getData())
    if items.Count() = 0
        if m.item = invalid then m.title.text = "Couldn't load this item."
        return
    end if
    show(items[0])
    t = strOr(m.item.type, "")
    if t = "show" or t = "season"
        startRequest(serverRequest("/library/metadata/" + m.ratingKey + "/allLeaves"), "onLeaves")
        startRequest(serverRequest("/library/metadata/" + m.ratingKey + "/children"), "onChildren")
    end if
end sub

sub show(item as object)
    m.item = item
    m.title.text = displayTitle(item)
    t = strOr(item.type, "")
    if t = "episode" or t = "season" then m.subLabel.text = subtitleOf(item) else m.subLabel.text = ""
    facts = []
    if item.year <> invalid then facts.Push(item.year.ToStr())
    d = formatDuration(item.duration)
    if d <> "" and t <> "show" and t <> "season" then facts.Push(d)
    if item.contentRating <> invalid then facts.Push(item.contentRating)
    if item.Media <> invalid and item.Media.Count() > 0
        md = item.Media[0]
        if md.videoResolution <> invalid
            r = UCase(anyToStr(md.videoResolution))
            if r = "4K" or r = "2160"
                r = "4K"
            else if Val(r) > 0
                r = r + "p"
            end if
            facts.Push(r)
        end if
        if md.audioCodec <> invalid then facts.Push(UCase(rokuAudioCodec(md.audioCodec)))
    end if
    if item.leafCount <> invalid and (t = "show" or t = "season") then facts.Push(item.leafCount.ToStr() + " episodes")
    m.facts.text = facts.Join("  ·  ")
    m.tagline.text = strOr(item.tagline, "")
    if m.tagline.text = ""
        m.summary.translation = [0, 186]
    else
        m.summary.translation = [0, 236]
    end if
    m.summary.text = strOr(item.summary, "")

    if m.shownArt <> true
        m.shownArt = true
        p = itemNode(item, "poster")
        p.kind = "art"
        m.poster.itemContent = p
        m.backdrop.itemContent = itemNode(item, "backdrop")
    end if
    if t = "movie" or t = "episode" or t = "clip" then playButtons(item, false, "")
end sub

' Buttons: Play/Resume, From start, and Mark watched for single items.
sub playButtons(target as object, isNext as boolean, code as string)
    m.playTarget = target
    resume = progressOf(target) > 0
    label = "Play"
    if resume then label = "Resume"
    if code <> "" then label = label + " " + code
    m.actions = ["play"]
    list = [{ text: label, primary: true }]
    if resume
        list.Push({ text: "From start" })
        m.actions.Push("start")
    end if
    if not isNext
        if numOr(target.viewCount, 0) > 0
            list.Push({ text: "Mark unwatched" })
            m.actions.Push("unwatched")
        else
            list.Push({ text: "Mark watched" })
            m.actions.Push("watched")
        end if
    end if
    keep = m.buttons.focusIndex
    m.buttons.buttons = list
    if keep < list.Count() then m.buttons.focusIndex = keep
end sub

sub onLeaves(event as object)
    pick = nextUp(metadataOf(event.getData()))
    if pick = invalid then return
    playButtons(pick.episode, true, episodeCode(pick.episode))
    m.nextTitle = pick.episode.title
end sub

sub onChildren(event as object)
    kids = metadataOf(event.getData())
    t = currentTheme()
    itype = strOr(m.item.type, "")
    if itype = "show"
        root = CreateObject("roSGNode", "ContentNode")
        row = root.createChild("ContentNode")
        row.title = "Seasons"
        for each s in kids
            row.appendChild(itemNode(s, "poster"))
        end for
        m.seasons.content = root
        m.seasons.visible = kids.Count() > 0
    else if itype = "season"
        root = CreateObject("roSGNode", "ContentNode")
        for each e in kids
            n = itemNode(e, "wide")
            root.appendChild(n)
        end for
        m.episodes.content = root
        m.episodes.visible = kids.Count() > 0
    end if
end sub

sub onButton()
    a = m.actions[m.buttons.selected]
    target = m.playTarget
    if a = "play"
        navigate({ to: "player", ratingKey: target.ratingKey, fromStart: false })
    else if a = "start"
        navigate({ to: "player", ratingKey: target.ratingKey, fromStart: true })
    else if a = "watched" or a = "unwatched"
        path = "/:/scrobble"
        if a = "unwatched" then path = "/:/unscrobble"
        startRequest(serverRequest(path, [["identifier", "com.plexapp.plugins.library"], ["key", target.ratingKey]]), "onMarked")
    end if
end sub

sub onMarked()
    load()
end sub

sub onSeason()
    sel = m.seasons.rowItemSelected
    node = m.seasons.content.getChild(sel[0]).getChild(sel[1])
    navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
end sub

sub onEpisode()
    node = m.episodes.content.getChild(m.episodes.itemSelected)
    navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
end sub

sub focusLower()
    if m.seasons.visible
        m.seasons.setFocus(true)
    else if m.episodes.visible
        m.episodes.setFocus(true)
    else
        m.focusBelow = false
        m.buttons.setFocus(true)
    end if
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "down" and not m.focusBelow and (m.seasons.visible or m.episodes.visible)
        m.focusBelow = true
        focusLower()
        return true
    else if key = "up" and m.focusBelow
        m.focusBelow = false
        m.buttons.setFocus(true)
        return true
    end if
    return false
end function
