' A movie, show, season or episode: artwork, facts, summary and Play. Shows and seasons get a
' Play button for the right episode (see nextUp), plus their seasons or episodes below.
' Below the buttons, as in the Android app: Cast & Crew, the collection, "More with" the lead
' actor, Plex's related titles and a Details panel. Moving down into them slides the page up.
sub start()
    t = currentTheme()
    m.shade = m.top.findNode("shade")
    m.shade.uri = themeImage(t, "shade.png")
    m.backdrop = m.top.findNode("backdrop")
    m.poster = m.top.findNode("poster")
    m.info = m.top.findNode("info")
    m.buttons = m.top.findNode("buttons")
    m.buttons.observeField("selected", "onButton")
    m.page = m.top.findNode("page")
    m.rows = m.top.findNode("rows")
    useFocusRing(m.rows)
    m.rows.rowLabelColor = t.text
    setFont(m.rows, "rowLabelFont", 30, true)
    m.rows.observeField("rowItemSelected", "onRowItem")
    ' Row contents by slot, shown in this order once they arrive.
    m.slots = { seasons: invalid, cast: invalid, collection: invalid, moreWith: invalid, related: [], facts: invalid }
    m.extrasAsked = false
    m.episodes = m.top.findNode("episodes")
    m.episodes.observeField("itemSelected", "onEpisode")
    m.focusBelow = false

    m.title = addLabel(m.info, "", 0, 0, 60, t.text, true, 1380)
    m.subLabel = addLabel(m.info, "", 0, 84, 30, t.muted, false, 1380)
    m.facts = addLabel(m.info, "", 0, 130, 26, t.muted, false, 1380)
    m.ratings = addLabel(m.info, "", 0, 176, 26, t.primary, true, 1380)
    m.tagline = addLabel(m.info, "", 0, 186, 30, t.primary, true, 1380)
    m.summary = addLabel(m.info, "", 0, 236, 26, t.text, false, 1380)
    m.summary.wrap = true
    ' Says so when a show's seasons (or a season's episodes) can't be loaded.
    m.kidsNote = addLabel(m.page, "", 90, 700, 30, t.muted, false, 1740)
    m.kidsNote.wrap = true
    m.kidsTries = 0
    ' Quality, audio format and language, beside the buttons; and the audio picker.
    m.fileInfo = addLabel(m.page, "", 0, 560, 26, t.text, false, 900)
    m.fileInfo.height = 72
    m.fileInfo.vertAlign = "center"
    m.fileInfo.wrap = true
    m.fileInfo.maxLines = 2
    m.buttons.observeField("width", "placeFileInfo")
    m.audioPicker = m.top.findNode("audioPicker")
    m.top.findNode("audioPanel").color = t.surface
    m.audioTitle = addLabel(m.audioPicker, "Audio", 510, 280, 40, t.text, true, 900)
    m.audioList = m.top.findNode("audioList")
    m.audioList.color = t.text
    m.audioList.focusedColor = t.onPrimary
    setFont(m.audioList, "font", 30)
    setFont(m.audioList, "focusedFont", 30, true)
    m.audioList.focusBitmapUri = themeImage(t, "btn_focus.9.png")
    m.audioList.observeField("itemSelected", "onAudioPicked")
    m.audioNote = addLabel(m.audioPicker, "", 510, 790, 24, t.muted, false, 900)

    m.ratingKey = m.top.params.ratingKey
    known = m.top.params.item
    if known <> invalid then show(known)
    load()
end sub

sub focusDefault()
    if m.focusBelow then focusLower() else focusButtons()
end sub

sub refreshScreen()
    load()
end sub

sub load()
    m.kidsAsked = false
    ' First time this page opens: show it as saved last time while the server answers.
    if m.loadedOnce <> true
        m.loadedOnce = true
        saved = readSaved("details-" + m.ratingKey)
        if type(saved) = "roAssociativeArray" and saved.ratingKey <> invalid then show(saved)
    end if
    ' Seasons and episodes load alongside the rest when we already know this is a show or season.
    if m.item <> invalid then askKids()
    startRequest(serverRequest("/library/metadata/" + m.ratingKey), "onMetadata")
end sub

sub onMetadata(event as object)
    items = metadataOf(event.getData())
    if items.Count() = 0
        if m.item = invalid then m.title.text = "Couldn't load this item."
        return
    end if
    writeSaved("details-" + m.ratingKey, items[0])
    show(items[0])
    t = strOr(m.item.type, "")
    askKids()
    if t <> "season" then loadExtras(m.item)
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
    extra = ratingsOf(item)
    g = genresOf(item)
    if g <> "" then extra.Push(g)
    m.ratings.text = extra.Join("  ·  ")
    m.tagline.text = strOr(item.tagline, "")
    ' Stack the lines that have text; the summary gets what's left above the buttons.
    y = 84
    for each l in [m.subLabel, m.facts, m.ratings, m.tagline]
        l.visible = l.text <> ""
        if l.visible
            l.translation = [0, y]
            y = y + 46
        end if
    end for
    y = y + 6
    m.summary.translation = [0, y]
    m.summary.height = 420 - y
    m.summary.maxLines = Int((420 - y) / 36)
    m.summary.text = strOr(item.summary, "")

    if m.shownArt <> true
        m.shownArt = true
        p = itemNode(item, "poster")
        p.kind = "art"
        m.poster.itemContent = p
        m.backdrop.itemContent = itemNode(item, "backdrop")
    end if
    if t = "movie" or t = "episode" or t = "clip"
        setInfoItem(item)
        playButtons(item, false, "")
    end if
end sub

' The title whose file the labels and the audio button describe: this one, or for a show or
' season the episode Play would start. A language picked for the show is shown as chosen.
sub setInfoItem(item as object)
    m.infoItem = item
    key = showKeyOf(item)
    if key <> ""
        pref = preferLanguageOf(item, regRead("audioLang-" + key))
        if pref <> invalid then selectAudioIn(item, pref.id)
    end if
    updateFileInfo()
end sub

sub updateFileInfo()
    it = m.infoItem
    if it = invalid then return
    parts = []
    q = qualityOf(it)
    if q <> "" then parts.Push(q)
    a = chosenAudioOf(it)
    if a <> invalid
        parts.Push(audioFormatOf(a))
        ' With several tracks, the language is on the Audio button instead.
        if audioStreamsOf(it).Count() < 2 and languageOf(a) <> "" then parts.Push(languageOf(a))
    else
        f = mediaAudioFormat(it)
        if f <> "" then parts.Push(f)
    end if
    m.fileInfo.text = parts.Join("  ·  ")
    placeFileInfo()
end sub

sub placeFileInfo()
    x = 440 + m.buttons.width + 30
    m.fileInfo.translation = [x, 560]
    m.fileInfo.width = 1830 - x
end sub

' Buttons: Play/Resume, From start, and Mark watched for single items.
sub playButtons(target as object, isNext as boolean, code as string)
    m.playTarget = target
    m.playIsNext = isNext
    m.playCode = code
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
    if m.infoItem <> invalid and audioStreamsOf(m.infoItem).Count() > 1
        a = chosenAudioOf(m.infoItem)
        lang = "Audio"
        if a <> invalid then lang = languageOf(a)
        list.Push({ text: "Audio: " + lang })
        m.actions.Push("audio")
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
    ' The episode's track list, for the labels and the audio button.
    m.infoItem = invalid
    startRequest(serverRequest("/library/metadata/" + pick.episode.ratingKey), "onNextEpisode")
end sub

' Asks for the seasons (of a show) or episodes (of a season), once per load.
sub askKids()
    t = strOr(m.item.type, "")
    if m.kidsAsked = true or (t <> "show" and t <> "season") then return
    m.kidsAsked = true
    startRequest(serverRequest("/library/metadata/" + m.ratingKey + "/allLeaves"), "onLeaves")
    startRequest(serverRequest("/library/metadata/" + m.ratingKey + "/children"), "onChildren")
end sub

sub onChildren(event as object)
    resp = event.getData()
    kids = []
    if resp <> invalid then kids = listItemsOf(resp.json)
    itype = strOr(m.item.type, "")
    if kids.Count() = 0
        if resp = invalid or not isTrue(resp.ok)
            ' Try once more by itself, then say what went wrong.
            if m.kidsTries < 1
                m.kidsTries = m.kidsTries + 1
                startRequest(serverRequest("/library/metadata/" + m.ratingKey + "/children"), "onChildren")
                return
            end if
            why = "no answer"
            if resp <> invalid and numOr(resp.code, 0) > 0 then why = "HTTP " + resp.code.ToStr()
            what = "seasons"
            if itype = "season" then what = "episodes"
            m.kidsNote.text = "Couldn't load the " + what + " (" + why + "). Press Replay to try again."
            return
        end if
        ' A show with no seasons listed: show its episodes instead.
        if itype = "show" and m.askedLeavesForKids <> true
            m.askedLeavesForKids = true
            startRequest(serverRequest("/library/metadata/" + m.ratingKey + "/allLeaves"), "onChildren")
            return
        end if
    end if
    m.kidsNote.text = ""
    if kids.Count() = 0
        if itype = "show" then m.kidsNote.text = "No seasons found for this show." else m.kidsNote.text = "No episodes found in this season."
        return
    end if
    if itype = "show"
        seasons = seasonsOf(kids)
        if seasons.Count() > 0
            m.slots.seasons = { title: "Seasons", items: seasons }
        else
            m.slots.seasons = { title: "Episodes", items: kids }
        end if
        showRows()
    else if itype = "season"
        root = CreateObject("roSGNode", "ContentNode")
        for each e in kids
            n = itemNode(e, "wide")
            root.appendChild(n)
        end for
        m.episodes.content = root
        m.episodes.visible = true
    end if
end sub

sub onNextEpisode(event as object)
    items = metadataOf(event.getData())
    if items.Count() = 0 then return
    setInfoItem(items[0])
    playButtons(m.playTarget, m.playIsNext, m.playCode)
end sub

sub openAudioPicker()
    it = m.infoItem
    if it = invalid then return
    m.audioTracks = audioStreamsOf(it)
    root = CreateObject("roSGNode", "ContentNode")
    cur = chosenAudioOf(it)
    focus = 0
    for i = 0 to m.audioTracks.Count() - 1
        s = m.audioTracks[i]
        n = root.createChild("ContentNode")
        n.title = trackLabelOf(s)
        if cur <> invalid and anyToStr(s.id) = anyToStr(cur.id)
            n.title = n.title + "   (current)"
            focus = i
        end if
    end for
    m.audioList.content = root
    m.audioList.jumpToItem = focus
    if showKeyOf(it) <> "" then m.audioNote.text = "Used for every episode of this show." else m.audioNote.text = ""
    m.audioPicker.visible = true
    m.audioList.setFocus(true)
end sub

sub closeAudioPicker()
    m.audioPicker.visible = false
    focusButtons()
end sub

' Saves the pick on the server (other Plex apps and server conversion use it too) and, for an
' episode, remembers the language for the whole show.
sub onAudioPicked()
    s = m.audioTracks[m.audioList.itemSelected]
    it = m.infoItem
    selectAudioIn(it, s.id)
    p = firstPartOf(it)
    if p <> invalid
        req = serverRequest("/library/parts/" + anyToStr(p.id), [["audioStreamID", anyToStr(s.id)], ["allParts", "1"]])
        req.method = "PUT"
        req.parse = ""
        startRequest(req, "ignoreAnswer")
    end if
    key = showKeyOf(it)
    if key <> "" and languageKeyOf(s) <> "" then regWrite("audioLang-" + key, languageKeyOf(s))
    closeAudioPicker()
    updateFileInfo()
    playButtons(m.playTarget, m.playIsNext, m.playCode)
end sub

sub ignoreAnswer()
end sub

sub onButton()
    a = m.actions[m.buttons.selected]
    if a = "audio"
        openAudioPicker()
        return
    end if
    target = m.playTarget
    ' The details already loaded go with it, so the player can start without asking again.
    if a = "play"
        navigate({ to: "player", ratingKey: target.ratingKey, fromStart: false, item: target })
    else if a = "start"
        navigate({ to: "player", ratingKey: target.ratingKey, fromStart: true, item: target })
    else if a = "watched" or a = "unwatched"
        path = "/:/scrobble"
        if a = "unwatched" then path = "/:/unscrobble"
        startRequest(serverRequest(path, [["identifier", "com.plexapp.plugins.library"], ["key", target.ratingKey]]), "onMarked")
    end if
end sub

sub onMarked()
    load()
end sub

sub onRowItem()
    sel = m.rows.rowItemSelected
    node = m.rows.content.getChild(sel[0]).getChild(sel[1])
    if node.kind = "person"
        p = node.person
        if p.id <> "" then navigate({ to: "person", kind: p.kind, id: p.id, name: p.name, thumb: p.thumb })
    else if node.kind <> "facts"
        navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
    end if
end sub

' ---- Rows below the buttons ----------------------------------------------------------------

' Cast and Details straight from the item; collection, "More with" and related from the server.
sub loadExtras(item as object)
    ppl = peopleOf(item)
    if ppl.Count() > 0 then m.slots.cast = ppl
    m.slots.facts = factsOf(item)
    showRows()
    if m.extrasAsked then return
    m.extrasAsked = true
    m.lead = invalid
    for each p in ppl
        if p.kind = "actor" and p.id <> ""
            m.lead = p
            exit for
        end if
    end for
    leadName = ""
    if m.lead <> invalid
        leadName = m.lead.name
        findWithPerson("actor", m.lead.id)
    end if
    m.leadName = leadName
    startRequest(serverRequest("/library/metadata/" + m.ratingKey + "/related"), "onRelated")
    sid = strOr(item.librarySectionID, "")
    if sid <> "" and item.Collection <> invalid and item.Collection.Count() > 0
        m.collectionName = strOr(item.Collection[0].tag, "")
        startRequest(serverRequest("/library/sections/" + sid + "/collections"), "onCollections")
    end if
end sub

sub onPersonResults(items as object)
    keep = newItems(items, {}, m.ratingKey)
    if keep.Count() > 0
        m.slots.moreWith = { title: "More with " + m.lead.name, items: keep }
        showRows()
    end if
end sub

sub onRelated(event as object)
    m.slots.related = relatedRows(hubsOf(event.getData()), m.ratingKey, m.leadName)
    showRows()
end sub

sub onCollections(event as object)
    want = LCase(m.collectionName)
    for each c in metadataOf(event.getData())
        if LCase(strOr(c.title, "")) = want
            m.collectionTitle = strOr(c.title, "")
            startRequest(serverRequest("/library/collections/" + strOr(c.ratingKey, "") + "/children"), "onCollectionItems")
            return
        end if
    end for
end sub

sub onCollectionItems(event as object)
    items = metadataOf(event.getData())
    if items.Count() > 1
        m.slots.collection = { title: m.collectionTitle, items: sortByRelease(items) }
        showRows()
    end if
end sub

' Rebuilds the rows from the slots, keeping focus on the same row when it's still there.
sub showRows()
    root = CreateObject("roSGNode", "ContentNode")
    sizes = []
    heights = []
    lists = []
    if m.slots.seasons <> invalid then lists.Push(m.slots.seasons)
    for each x in [m.slots.collection, m.slots.moreWith]
        if x <> invalid then lists.Push(x)
    end for
    for each x in m.slots.related
        lists.Push(x)
    end for

    ' Seasons first, then Cast & Crew, then the title rows.
    first = 0
    if m.slots.seasons <> invalid then first = 1
    for i = 0 to lists.Count() - 1
        if i = first and m.slots.cast <> invalid then addCastRow(root, sizes, heights)
        x = lists[i]
        row = root.createChild("ContentNode")
        row.title = x.title
        for each it in x.items
            row.appendChild(itemNode(it, "poster"))
        end for
        sizes.Push([180, 338])
        heights.Push(420)
    end for
    if lists.Count() <= first and m.slots.cast <> invalid then addCastRow(root, sizes, heights)
    f = m.slots.facts
    if f <> invalid and f.Count() > 0
        row = root.createChild("ContentNode")
        row.title = "Details"
        n = row.createChild("ContentNode")
        n.addFields({ kind: "facts", facts: f })
        lines = Int((f.Count() + 1) / 2)
        sizes.Push([1740, lines * 44 + 40])
        heights.Push(lines * 44 + 110)
    end if

    keepTitle = ""
    keepCol = 0
    if m.rows.content <> invalid and m.rows.isInFocusChain()
        sel = m.rows.rowItemFocused
        if m.rows.content <> invalid and isRowItem(sel, m.rows.content.getChildCount())
            keepTitle = m.rows.content.getChild(sel[0]).title
            keepCol = sel[1]
        end if
    end if
    m.rows.rowItemSize = sizes
    m.rows.rowHeights = heights
    m.rows.content = root
    m.rows.visible = root.getChildCount() > 0
    if keepTitle <> ""
        for r = 0 to root.getChildCount() - 1
            if root.getChild(r).title = keepTitle
                c = keepCol
                if c >= root.getChild(r).getChildCount() then c = 0
                m.rows.jumpToRowItem = [r, c]
            end if
        end for
    end if
end sub

sub addCastRow(root as object, sizes as object, heights as object)
    row = root.createChild("ContentNode")
    row.title = "Cast & Crew"
    for each p in m.slots.cast
        row.appendChild(personNode(p))
    end for
    sizes.Push([170, 238])
    heights.Push(320)
end sub

sub onEpisode()
    node = m.episodes.content.getChild(m.episodes.itemSelected)
    navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
end sub

sub focusLower()
    if m.episodes.visible
        m.episodes.setFocus(true)
    else if m.rows.visible
        m.page.translation = [0, -560]
        m.rows.setFocus(true)
    else
        focusButtons()
    end if
end sub

sub focusButtons()
    m.focusBelow = false
    m.page.translation = [0, 0]
    m.buttons.setFocus(true)
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if m.audioPicker.visible
        if key = "back"
            closeAudioPicker()
            return true
        end if
        return false
    end if
    if key = "replay" and m.kidsNote.text <> "" and m.item <> invalid
        m.kidsNote.text = ""
        m.kidsTries = 0
        m.askedLeavesForKids = false
        m.kidsAsked = false
        askKids()
        return true
    end if
    if key = "down" and not m.focusBelow and (m.rows.visible or m.episodes.visible)
        m.focusBelow = true
        focusLower()
        return true
    else if key = "up" and m.focusBelow
        focusButtons()
        return true
    end if
    return false
end function
