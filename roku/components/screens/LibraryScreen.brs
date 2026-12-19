' A library, in four tabs as on Android: Recommended (Plex's rows for it), Library (everything,
' with a filter, what to list and the sort above the grid), Collections, and Categories (genres).
' Left/Right on the tabs switches; Up from the top of a list goes back to the bar or the tabs.
sub start()
    t = currentTheme()
    m.t = t
    m.section = m.top.params.section
    if m.section.type = invalid then m.section.type = "movie"
    addLabel(m.top, strOr(m.section.title, "Library"), 90, 34, 40, t.text, true, 560)
    addLabel(m.top, strOr(currentServer().name, ""), 90, 88, 22, t.muted, false, 560)
    m.status = addLabel(m.top, "Loading…", 90, 240, 30, t.muted, false, 1700)

    m.rows = m.top.findNode("rows")
    useFocusRing(m.rows)
    m.rows.rowLabelColor = t.text
    setFont(m.rows, "rowLabelFont", 32, true)
    m.rows.observeField("rowItemSelected", "onRowSelected")
    m.grid = m.top.findNode("grid")
    useFocusRing(m.grid)
    m.grid.observeField("itemSelected", "onGridSelected")
    m.grid.observeField("itemFocused", "onGridFocused")
    m.colGrid = m.top.findNode("colGrid")
    useFocusRing(m.colGrid)
    m.colGrid.observeField("itemSelected", "onColSelected")
    m.catGrid = m.top.findNode("catGrid")
    useFocusRing(m.catGrid)
    m.catGrid.observeField("itemSelected", "onCatSelected")

    m.kinds = libraryKinds(m.section.type)
    m.kindIndex = 0
    m.sorts = fallbackSorts()
    m.sortKey = "titleSort"
    m.desc = false
    m.filters = []
    m.applied = { label: "All", query: "" }
    m.folders = []
    m.loaded = {}
    m.total = -1
    m.area = "content"
    m.tab = 0

    setupTabs(t)
    setupBar(t)
    setupMenu(t)
    ' The tab on screen loads first; the other three straight after, so switching to one finds
    ' it ready without holding up what you're looking at.
    showTab(0)
    m.preload = CreateObject("roSGNode", "Timer")
    m.preload.duration = 0.6
    m.preload.observeField("fire", "preloadTabs")
    m.top.appendChild(m.preload)
    m.preload.control = "start"
end sub

sub preloadTabs()
    loadLibrary()
    loadCollections()
    loadCategories()
end sub

sub focusDefault()
    if m.area = "menu"
        m.menuList.setFocus(true)
    else if m.area = "bar"
        focusBar()
    else if m.area = "content"
        focusContent()
    else
        focusTabs()
    end if
end sub

' ---- Tabs --------------------------------------------------------------------------------------

sub setupTabs(t as object)
    m.tabsGroup = m.top.findNode("tabs")
    m.tabNames = ["Recommended", "Library", "Collections", "Categories"]
    m.tabHighlight = CreateObject("roSGNode", "Poster")
    m.tabHighlight.uri = themeImage(t, "btn_focus.9.png")
    m.tabHighlight.visible = false
    m.tabsGroup.appendChild(m.tabHighlight)
    m.tabUnderline = addRect(m.tabsGroup, 0, 92, 10, 4, t.primary)
    m.tabLabels = []
    x = 760
    for each name in m.tabNames
        l = addLabel(m.tabsGroup, name, x, 46, 28, t.muted, true)
        w = Int(l.boundingRect().width)
        if w <= 0 then w = Len(name) * 15
        m.tabLabels.Push({ label: l, x: x, w: w })
        x = x + w + 64
    end for
end sub

sub drawTabs()
    t = m.t
    focused = m.area = "tabs"
    for i = 0 to m.tabLabels.Count() - 1
        tl = m.tabLabels[i]
        c = t.muted
        if i = m.tab then c = t.primary
        if i = m.tab and focused then c = t.onPrimary
        tl.label.color = c
    end for
    cur = m.tabLabels[m.tab]
    m.tabUnderline.translation = [cur.x, 92]
    m.tabUnderline.width = cur.w
    m.tabUnderline.visible = not focused
    m.tabHighlight.visible = focused
    m.tabHighlight.translation = [cur.x - 20, 36]
    m.tabHighlight.width = cur.w + 40
    m.tabHighlight.height = 56
end sub

sub focusTabs()
    m.area = "tabs"
    drawTabs()
    drawBar()
    m.tabsGroup.setFocus(true)
end sub

sub showTab(i as integer)
    m.tab = i
    m.rows.visible = i = 0
    m.grid.visible = i = 1
    m.bar.visible = i = 1
    m.colGrid.visible = i = 2
    m.catGrid.visible = i = 3
    m.status.translation = [90, 240]
    if i = 1 then m.status.translation = [90, 300]
    if m.tabStatus = invalid then m.tabStatus = ["", "", "", ""]
    m.status.text = m.tabStatus[i]
    if i = 0 then loadRecommended()
    if i = 1 then loadLibrary()
    if i = 2 then loadCollections()
    if i = 3 then loadCategories()
    drawTabs()
    drawBar()
    if m.area = "content" then focusContent()
end sub

function contentNode() as object
    if m.tab = 0 then return m.rows
    if m.tab = 1 then return m.grid
    if m.tab = 2 then return m.colGrid
    return m.catGrid
end function

' The current tab's list, once it has something in it; the bar or the tabs until then.
sub focusContent()
    n = contentNode()
    if n.content <> invalid and n.content.getChildCount() > 0
        m.area = "content"
        drawTabs()
        drawBar()
        n.setFocus(true)
    else if m.tab = 1
        focusBar()
    else
        focusTabs()
    end if
end sub

' ---- The Library tab's bar: filter, what to list, sort, and the count ---------------------------

sub setupBar(t as object)
    m.bar = m.top.findNode("bar")
    m.chips = []
    for i = 0 to 2
        bg = CreateObject("roSGNode", "Poster")
        bg.uri = themeImage(t, "btn.9.png")
        m.bar.appendChild(bg)
        l = addLabel(m.bar, "", 0, 152, 26, t.text, true)
        m.chips.Push({ bg: bg, label: l })
    end for
    m.countBg = addRect(m.bar, 0, 146, 10, 46, t.surfaceHigh)
    m.countLabel = addLabel(m.bar, "", 0, 154, 24, t.text, true)
    m.folderLabel = addLabel(m.bar, "", 0, 156, 24, t.muted, false, 900)
    m.barIndex = 0
end sub

' The chips shown: folders have no filter or sort.
function barChips() as object
    if m.kinds[m.kindIndex].type = 0 then return ["kind"]
    return ["filter", "kind", "sort"]
end function

sub drawBar()
    t = m.t
    ids = barChips()
    if m.barIndex >= ids.Count() then m.barIndex = ids.Count() - 1
    x = 90
    for i = 0 to 2
        c = m.chips[i]
        if i >= ids.Count()
            c.bg.visible = false
            c.label.visible = false
        else
            id = ids[i]
            if id = "filter"
                text = m.applied.label
            else if id = "kind"
                text = m.kinds[m.kindIndex].title
            else
                text = "By " + currentSort().title
                if m.desc then text = text + "  ↓" else text = text + "  ↑"
            end if
            c.label.text = text
            w = Int(c.label.boundingRect().width)
            if w <= 0 then w = Len(text) * 14
            focused = m.area = "bar" and i = m.barIndex
            c.bg.uri = themeImage(t, "btn2.9.png")
            c.label.color = t.text
            if focused
                c.bg.uri = themeImage(t, "btn_focus.9.png")
                c.label.color = t.onPrimary
            end if
            c.bg.translation = [x, 142]
            c.bg.width = w + 40
            c.bg.height = 54
            c.label.translation = [x + 20, 152]
            c.bg.visible = true
            c.label.visible = true
            x = x + w + 56
        end if
    end for
    m.countLabel.visible = m.total >= 0
    m.countBg.visible = m.countLabel.visible
    if m.countLabel.visible
        m.countLabel.text = countText(m.total)
        cw = Int(m.countLabel.boundingRect().width)
        if cw <= 0 then cw = Len(m.countLabel.text) * 13
        m.countBg.translation = [x, 146]
        m.countBg.width = cw + 24
        m.countLabel.translation = [x + 12, 154]
        x = x + cw + 24
    end if
    m.folderLabel.visible = m.folders.Count() > 0
    if m.folderLabel.visible
        names = []
        for each f in m.folders
            names.Push(f.title)
        end for
        m.folderLabel.translation = [x + 30, 156]
        m.folderLabel.text = names.Join(" / ") + "   (Back to go up)"
    end if
end sub

sub focusBar()
    m.area = "bar"
    drawTabs()
    drawBar()
    m.bar.setFocus(true)
end sub

function currentSort() as object
    for each s in m.sorts
        if s.key = m.sortKey then return s
    end for
    return m.sorts[0]
end function

' ---- Library tab: loading ------------------------------------------------------------------------

sub loadLibrary()
    if m.loaded.library = true then return
    m.loaded.library = true
    askChoices()
    reloadGrid()
end sub

' This kind's sorts and filters, as the server lists them.
sub askChoices()
    kind = m.kinds[m.kindIndex]
    m.filters = []
    if kind.type = 0 then return
    startRequest(serverRequest("/library/sections/" + m.section.key + "/sorts", [["type", kind.type]]), "onSorts")
    startRequest(serverRequest("/library/sections/" + m.section.key + "/filters", [["type", kind.type]]), "onFilters")
end sub

sub onSorts(event as object)
    r = event.getData()
    if r.ok then m.sorts = librarySorts(directoriesOf(r)) else m.sorts = fallbackSorts()
    drawBar()
end sub

sub onFilters(event as object)
    r = event.getData()
    if r.ok then m.filters = libraryFilters(directoriesOf(r))
end sub

sub reloadGrid()
    kind = m.kinds[m.kindIndex]
    folder = ""
    if m.folders.Count() > 0 then folder = m.folders[m.folders.Count() - 1].key
    m.path = libraryListPath(m.section.key, kind, sortParamOf(currentSort(), m.desc), m.applied.query, folder)
    m.content = CreateObject("roSGNode", "ContentNode")
    m.grid.content = m.content
    m.count = 0
    m.total = -1
    m.loading = false
    m.pathSeq = numOr(m.pathSeq, 0) + 1
    setStatus(1, "Loading…")
    ' The first page as it was last time, straight away; replaced when the server answers.
    m.savedName = "library-" + md5Of(m.path)
    m.showingSaved = false
    saved = readSaved(m.savedName)
    if type(saved) = "roArray" and saved.Count() > 0
        for each it in saved
            m.content.appendChild(itemNode(it, "poster"))
        end for
        m.showingSaved = true
        setStatus(1, "")
    end if
    drawBar()
    loadMore()
end sub

sub loadMore()
    if m.loading or (m.total >= 0 and m.count >= m.total) then return
    m.loading = true
    m.askedFor = m.pathSeq
    ' The first page a little over a screenful, so it's in quickly; then bigger pages.
    size = 120
    if m.count = 0 then size = 35
    ' Only what a poster needs: leaves out each title's files, cast and tags, so the answer is a
    ' fraction of the size and much quicker for the Roku to read.
    startRequest(serverRequest(m.path, [["X-Plex-Container-Start", m.count], ["X-Plex-Container-Size", size], ["excludeElements", "Media,Genre,Country,Director,Writer,Role,Producer,Collection,Label,Guid,Image,UltraBlurColors,Field,Mood,Similar"], ["excludeFields", "file"]]), "onPage")
end sub

sub onPage(event as object)
    r = event.getData()
    if m.askedFor <> m.pathSeq then return ' an answer for a list that's since changed
    m.loading = false
    if not r.ok or r.json = invalid
        if m.showingSaved then return
        setStatus(1, "Couldn't load this library (" + r.code.ToStr() + ").")
        return
    end if
    mc = r.json.MediaContainer
    items = libraryItemsOf(r.json)
    total = m.count + items.Count()
    if mc <> invalid then total = numOr(mc.totalSize, total)
    m.total = total
    prefetchPosters(items, 228, 342)
    if m.count = 0
        writeSaved(m.savedName, trimItems(items))
        if m.showingSaved
            ' Swap the saved page for the fresh one, keeping the place.
            focused = m.grid.itemFocused
            m.content = CreateObject("roSGNode", "ContentNode")
            for each it in items
                m.content.appendChild(itemNode(it, "poster"))
            end for
            m.grid.content = m.content
            m.showingSaved = false
            if focused > 0 and focused < items.Count() then m.grid.jumpToItem = focused
            m.count = items.Count()
            pageDone(items.Count())
            return
        end if
    end if
    for each it in items
        m.content.appendChild(itemNode(it, "poster"))
    end for
    m.count = m.count + items.Count()
    pageDone(items.Count())
end sub

sub pageDone(got as integer)
    if got = 0 then m.total = m.count
    ' The quick first page is in: the next one straight away.
    if m.count > 0 and m.count <= 35 and m.count < m.total then loadMore()
    if m.count > 0
        setStatus(1, "")
    else if m.applied.query <> ""
        setStatus(1, "Nothing matches this filter.")
    else
        setStatus(1, "Nothing here yet.")
    end if
    drawBar()
end sub

sub onGridFocused()
    if m.showingSaved = true then return
    if m.grid.itemFocused > m.count - 30 then loadMore()
end sub

sub onGridSelected()
    node = m.grid.content.getChild(m.grid.itemSelected)
    if node = invalid then return
    if node.itemType = "folder"
        markPicked()
        m.folders.Push({ key: strOr(node.raw.key, ""), title: node.title })
        reloadGrid()
        return
    end if
    openNode(node)
end sub

sub openNode(node as object)
    if node = invalid then return
    t = node.itemType
    if t = "collection" or t = "playlist"
        navigate({ to: "collection", ratingKey: node.ratingKey, title: node.title, playlist: t = "playlist" })
    else
        navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
    end if
end sub

' ---- Menus for the bar ----------------------------------------------------------------------------

sub setupMenu(t as object)
    m.menu = m.top.findNode("menu")
    m.menuPanel = m.top.findNode("menuPanel")
    m.menuPanel.color = t.surface
    m.menuTitle = m.top.findNode("menuTitle")
    setFont(m.menuTitle, "font", 24, true)
    m.menuTitle.color = t.muted
    m.menuList = m.top.findNode("menuList")
    m.menuList.color = t.text
    m.menuList.focusedColor = t.onPrimary
    setFont(m.menuList, "font", 28)
    setFont(m.menuList, "focusedFont", 28, true)
    m.menuList.focusBitmapUri = themeImage(t, "btn_focus.9.png")
    m.menuList.observeField("itemSelected", "onMenuPick")
end sub

' [items]: { title, on (ticked) }. Shown under chip [at].
sub showMenu(kind as string, title as string, items as object, at as integer)
    m.menuKind = kind
    content = CreateObject("roSGNode", "ContentNode")
    first = 0
    for i = 0 to items.Count() - 1
        n = content.createChild("ContentNode")
        prefix = "    "
        if items[i].on = true
            prefix = "•  "
            first = i
        end if
        n.title = prefix + items[i].title
    end for
    rows = items.Count()
    if rows > 12 then rows = 12
    if rows < 1 then rows = 1
    x = m.chips[at].bg.translation[0]
    m.menuPanel.translation = [x, 206]
    m.menuPanel.height = 76 + rows * 62
    m.menuTitle.translation = [x + 24, 220]
    m.menuTitle.text = title
    m.menuList.translation = [x + 20, 262]
    m.menuList.numRows = rows
    m.menuList.content = content
    m.menuList.jumpToItem = first
    m.menu.visible = true
    m.area = "menu"
    m.menuList.setFocus(true)
end sub

sub closeMenu()
    m.menu.visible = false
    focusBar()
end sub

sub openChip()
    id = barChips()[m.barIndex]
    if id = "filter"
        openFilterMenu()
    else if id = "kind"
        items = []
        for i = 0 to m.kinds.Count() - 1
            items.Push({ title: m.kinds[i].title, on: i = m.kindIndex })
        end for
        showMenu("kind", "Show", items, m.barIndex)
    else
        items = []
        cur = currentSort().key
        for each s in m.sorts
            title = s.title
            ticked = s.key = cur
            if ticked and m.desc then title = title + "  ↓"
            if ticked and not m.desc then title = title + "  ↑"
            items.Push({ title: title, on: ticked })
        end for
        showMenu("sort", "Sort by (pick it again to reverse)", items, m.barIndex)
    end if
end sub

' All and the on/off filters (Unwatched, HDR, …), then those with values (Genre, Year, …).
sub openFilterMenu()
    m.filterEntries = [invalid]
    items = [{ title: "All", on: m.applied.query = "" }]
    for each f in m.filters
        if f.boolean
            m.filterEntries.Push(f)
            items.Push({ title: f.title, on: m.applied.query = f.name + "=1" })
        end if
    end for
    for each f in m.filters
        if not f.boolean
            m.filterEntries.Push(f)
            items.Push({ title: f.title + "  →", on: Left(m.applied.label, Len(f.title) + 1) = f.title + ":" })
        end if
    end for
    showMenu("filter", "Filter", items, 0)
end sub

' The OK that picks something in a list can also reach onKeyEvent, once focus has moved on (to
' the bar, say): it's not a new press.
sub markPicked()
    if m.clock = invalid then m.clock = CreateObject("roTimespan")
    m.pickedAt = m.clock.TotalMilliseconds()
end sub

function justPicked() as boolean
    return m.pickedAt <> invalid and m.clock.TotalMilliseconds() - m.pickedAt < 400
end function

sub onMenuPick()
    markPicked()
    i = m.menuList.itemSelected
    k = m.menuKind
    if k = "kind"
        m.menu.visible = false
        if i <> m.kindIndex
            m.kindIndex = i
            m.applied = { label: "All", query: "" }
            m.folders = []
            m.barIndex = 0
            askChoices()
            reloadGrid()
        end if
        focusBar()
    else if k = "sort"
        m.menu.visible = false
        s = m.sorts[i]
        if s.key = currentSort().key
            m.desc = not m.desc
        else
            m.sortKey = s.key
            m.desc = s.desc
        end if
        reloadGrid()
        focusBar()
    else if k = "filter"
        f = m.filterEntries[i]
        if f = invalid
            applyFilter({ label: "All", query: "" })
        else if f.boolean
            applyFilter({ label: f.title, query: f.name + "=1" })
        else
            ' Its values, in the same menu.
            m.drill = f
            m.menuTitle.text = f.title + ": loading…"
            startRequest(serverRequest(f.key, [["X-Plex-Container-Start", 0], ["X-Plex-Container-Size", 2000]]), "onFilterValues")
        end if
    else if k = "values"
        if i = 0
            openFilterMenu()
        else
            v = m.values[i - 1]
            applyFilter({ label: m.drill.title + ": " + strOr(v.title, ""), query: filterValueQuery(m.drill, v) })
        end if
    end if
end sub

sub onFilterValues(event as object)
    r = event.getData()
    if not m.menu.visible or m.menuKind <> "filter" then return
    if not r.ok
        m.menuTitle.text = m.drill.title + ": couldn't load"
        return
    end if
    m.values = directoriesOf(r)
    items = [{ title: "←  " + m.drill.title, on: false }]
    picked = false
    for each v in m.values
        ticked = m.applied.query = filterValueQuery(m.drill, v)
        if ticked then picked = true
        items.Push({ title: strOr(v.title, ""), on: ticked })
    end for
    showMenu("values", m.drill.title, items, 0)
    if not picked and items.Count() > 1 then m.menuList.jumpToItem = 1
end sub

sub applyFilter(a as object)
    m.menu.visible = false
    m.applied = a
    reloadGrid()
    focusBar()
end sub

' ---- Status line, per tab ------------------------------------------------------------------------

' Each tab keeps its own line ("Loading…", "Nothing here yet."), shown while it's the current one.
sub setStatus(which as integer, text as string)
    if m.tabStatus = invalid then m.tabStatus = ["", "", "", ""]
    m.tabStatus[which] = text
    if m.tab = which then m.status.text = text
end sub

' Back on this screen (from a title or the player): the Recommended rows again, for what's
' been watched since (Continue watching, progress bars).
sub refreshScreen()
    if m.loaded <> invalid and m.loaded.rec = true and m.section <> invalid
        startRequest(serverRequest("/hubs/sections/" + m.section.key, [["count", 20], ["includeLibraryPlaylists", 1]]), "onRecHubs")
    end if
end sub

' ---- Recommended --------------------------------------------------------------------------------

sub loadRecommended()
    if m.loaded.rec = true then return
    m.loaded.rec = true
    saved = readSaved("libhubs-" + m.section.key)
    if type(saved) = "roArray" and saved.Count() > 0
        m.recHubs = saved
        buildRows()
    else
        setStatus(0, "Loading…")
    end if
    startRequest(serverRequest("/hubs/sections/" + m.section.key, [["count", 20], ["includeLibraryPlaylists", 1]]), "onRecHubs")
end sub

sub onRecHubs(event as object)
    r = event.getData()
    if not r.ok
        if m.recHubs = invalid then setStatus(0, "Couldn't load the recommendations (" + r.code.ToStr() + ").")
        return
    end if
    m.newHubs = hubsOf(r)
    ' Rows listed without their items: shown once they're in, without holding up the others.
    m.pendingHubs = 0
    for i = 0 to m.newHubs.Count() - 1
        h = m.newHubs[i]
        if (type(h.Metadata) <> "roArray" or h.Metadata.Count() = 0) and strOr(h.key, "") <> ""
            m.pendingHubs = m.pendingHubs + 1
            t = startRequest(serverRequest(h.key, [["X-Plex-Container-Start", 0], ["X-Plex-Container-Size", 20]]), "onRecFilled")
            t.addFields({ hubIndex: i })
        end if
    end for
    recDone(m.pendingHubs = 0)
end sub

sub onRecFilled(event as object)
    r = event.getData()
    i = event.getRoSGNode().hubIndex
    if r.ok and i <> invalid and i < m.newHubs.Count() then m.newHubs[i].Metadata = metadataOf(r)
    m.pendingHubs = m.pendingHubs - 1
    recDone(m.pendingHubs <= 0)
end sub

' Shows the rows in so far; saves them once all are in.
sub recDone(complete as boolean)
    hubs = []
    for each h in m.newHubs
        if type(h.Metadata) = "roArray" and h.Metadata.Count() > 0
            hubs.Push({ title: strOr(h.title, ""), hubIdentifier: strOr(h.hubIdentifier, ""), Metadata: trimItems(h.Metadata) })
        end if
    end for
    ' Until all are in, keep a saved copy on screen rather than fewer rows.
    if not complete and m.recHubs <> invalid and m.recHubs.Count() > hubs.Count() then return
    if complete then writeSaved("libhubs-" + m.section.key, hubs)
    m.recHubs = hubs
    buildRows()
end sub

sub buildRows()
    keep = m.rows.rowItemFocused
    root = CreateObject("roSGNode", "ContentNode")
    sizes = []
    heights = []
    for each h in m.recHubs
        row = root.createChild("ContentNode")
        row.title = strOr(h.title, "")
        for each it in h.Metadata
            t = strOr(it.type, "")
            if t = "movie" or t = "show" or t = "episode" or t = "season" or t = "collection" or t = "playlist" then row.appendChild(itemNode(it, "poster"))
        end for
        if row.getChildCount() = 0
            root.removeChild(row)
        else
            sizes.Push([240, 428])
            heights.Push(520)
        end if
    end for
    m.rows.rowItemSize = sizes
    m.rows.rowHeights = heights
    m.rows.content = root
    if isRowItem(keep, root.getChildCount()) then m.rows.jumpToRowItem = keep
    if root.getChildCount() = 0 then setStatus(0, "Nothing recommended here yet.") else setStatus(0, "")
    if m.tab = 0 and (m.area = "content" or m.area = "tabs") then focusContent()
end sub

sub onRowSelected()
    sel = m.rows.rowItemSelected
    openNode(m.rows.content.getChild(sel[0]).getChild(sel[1]))
end sub

' ---- Collections --------------------------------------------------------------------------------

' The saved list straight away; then the server's, the first screenful first and the rest after.
sub loadCollections()
    if m.loaded.cols = true then return
    m.loaded.cols = true
    saved = readSaved("libcols-" + m.section.key)
    if type(saved) = "roArray" and saved.Count() > 0
        showCollections(saved)
    else
        setStatus(2, "Loading…")
    end if
    m.colItems = []
    askCollections(0, 42)
end sub

sub askCollections(offset as integer, size as integer)
    startRequest(serverRequest("/library/sections/" + m.section.key + "/collections", [["X-Plex-Container-Start", offset], ["X-Plex-Container-Size", size]]), "onCollections")
end sub

sub onCollections(event as object)
    r = event.getData()
    if not r.ok
        if m.colGrid.content = invalid then setStatus(2, "Couldn't load the collections (" + r.code.ToStr() + ").")
        m.loaded.cols = false
        return
    end if
    got = metadataOf(r)
    first = m.colItems.Count() = 0
    for each it in got
        m.colItems.Push(it)
    end for
    total = m.colItems.Count()
    mc = r.json.MediaContainer
    if mc <> invalid then total = numOr(mc.totalSize, total)
    more = got.Count() > 0 and m.colItems.Count() < total
    if more and first then askCollections(m.colItems.Count(), 5000)
    ' A saved full list stays until the fresh one is complete.
    have = 0
    if m.colGrid.content <> invalid then have = m.colGrid.content.getChildCount()
    if not more or have < m.colItems.Count()
        prefetchPosters(got, 228, 342)
        showCollections(m.colItems)
    end if
    if not more then writeSaved("libcols-" + m.section.key, trimItems(m.colItems))
end sub

sub showCollections(items as object)
    focused = m.colGrid.itemFocused
    root = CreateObject("roSGNode", "ContentNode")
    for each it in items
        n = itemNode(it, "poster")
        n.subtitle = itemCountText(it.childCount)
        root.appendChild(n)
    end for
    m.colGrid.content = root
    if focused > 0 and focused < items.Count() then m.colGrid.jumpToItem = focused
    if items.Count() = 0 then setStatus(2, "No collections in this library.") else setStatus(2, "")
    if m.tab = 2 and m.area = "tabs" then drawTabs()
end sub

sub onColSelected()
    openNode(m.colGrid.content.getChild(m.colGrid.itemSelected))
end sub

' ---- Categories ---------------------------------------------------------------------------------

sub loadCategories()
    if m.loaded.cats = true then return
    m.loaded.cats = true
    saved = readSaved("libgenres-" + m.section.key)
    if type(saved) = "roArray" and saved.Count() > 0
        showGenres(saved)
    else
        setStatus(3, "Loading…")
    end if
    startRequest(serverRequest("/library/sections/" + m.section.key + "/genre", [["type", m.kinds[0].type]]), "onGenres")
end sub

sub onGenres(event as object)
    r = event.getData()
    if not r.ok
        if m.genres = invalid then setStatus(3, "Couldn't load the categories (" + r.code.ToStr() + ").")
        m.loaded.cats = false
        return
    end if
    fresh = directoriesOf(r)
    ' Keep the pictures found last time for genres still there.
    art = {}
    if m.genres <> invalid
        for each g in m.genres
            if strOr(g.artPath, "") <> "" then art[strOr(g.key, "")] = g.artPath
        end for
    end if
    list = []
    for each g in fresh
        k = strOr(g.key, "")
        list.Push({ key: k, title: strOr(g.title, ""), fastKey: strOr(g.fastKey, ""), artPath: strOr(art[k], "") })
    end for
    showGenres(list)
    ' A picture for each, from its most played title: a few requests at a time.
    m.artNext = 0
    m.artLeft = list.Count()
    if m.artLeft > 80 then m.artLeft = 80
    for i = 1 to 6
        nextGenreArt()
    end for
    if m.artLeft = 0 then writeSaved("libgenres-" + m.section.key, m.genres)
end sub

sub showGenres(list as object)
    m.genres = list
    root = CreateObject("roSGNode", "ContentNode")
    srv = mediaServer()
    for i = 0 to list.Count() - 1
        n = root.createChild("ContentNode")
        n.title = strOr(list[i].title, "")
        url = ""
        if strOr(list[i].artPath, "") <> "" then url = plexImageUrl(srv, list[i].artPath, 324, 182)
        n.addFields({ color: categoryColor(i), artUrl: url })
    end for
    m.catGrid.content = root
    if list.Count() = 0 then setStatus(3, "No categories in this library.") else setStatus(3, "")
end sub

sub nextGenreArt()
    if m.artNext >= m.genres.Count() or m.artNext >= 80 then return
    i = m.artNext
    m.artNext = i + 1
    q = filterValueQuery({ name: "genre" }, m.genres[i])
    path = "/library/sections/" + m.section.key + "/all?type=" + m.kinds[0].type.ToStr() + "&" + q
    t = startRequest(serverRequest(path, [["sort", "viewCount:desc"], ["X-Plex-Container-Start", 0], ["X-Plex-Container-Size", 1]]), "onGenreArt")
    t.addFields({ genreIndex: i })
end sub

sub onGenreArt(event as object)
    r = event.getData()
    i = event.getRoSGNode().genreIndex
    items = metadataOf(r)
    if r.ok and items.Count() > 0 and i <> invalid and i < m.genres.Count()
        it = items[0]
        path = strOr(it.art, strOr(it.thumb, ""))
        n = m.catGrid.content.getChild(i)
        if path <> ""
            m.genres[i].artPath = path
            url = plexImageUrl(mediaServer(), path, 324, 182)
            if n <> invalid and n.artUrl <> url then n.artUrl = url
        end if
    end if
    m.artLeft = m.artLeft - 1
    if m.artLeft = 0 then writeSaved("libgenres-" + m.section.key, m.genres)
    nextGenreArt()
end sub

' A category opens the Library tab filtered to it.
sub onCatSelected()
    markPicked()
    i = m.catGrid.itemSelected
    if i < 0 or i >= m.genres.Count() then return
    g = m.genres[i]
    if m.kindIndex <> 0
        m.kindIndex = 0
        m.loaded.library = false
    end if
    m.folders = []
    m.applied = { label: "Genre: " + strOr(g.title, ""), query: filterValueQuery({ name: "genre" }, g) }
    if m.loaded.library = true
        reloadGrid()
    else
        m.loaded.library = true
        askChoices()
        reloadGrid()
    end if
    m.area = "content"
    showTab(1)
end sub

' ---- Keys ---------------------------------------------------------------------------------------

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "OK" and m.area <> "menu" and justPicked() then return true
    if m.area = "menu"
        if key = "back" or key = "left"
            if m.menuKind = "values" then openFilterMenu() else closeMenu()
            return true
        end if
        return false
    end if
    if m.area = "tabs"
        if key = "left" and m.tab > 0
            showTab(m.tab - 1)
        else if key = "right" and m.tab < 3
            showTab(m.tab + 1)
        else if key = "down" or key = "OK"
            if m.tab = 1 then focusBar() else focusContent()
        else if key = "back"
            return false
        end if
        return true
    end if
    if m.area = "bar"
        n = barChips().Count()
        if key = "left" and m.barIndex > 0
            m.barIndex = m.barIndex - 1
            drawBar()
        else if key = "right" and m.barIndex < n - 1
            m.barIndex = m.barIndex + 1
            drawBar()
        else if key = "OK"
            openChip()
        else if key = "back" and m.folders.Count() > 0
            m.folders.Pop()
            reloadGrid()
        else if key = "up" or key = "back"
            focusTabs()
        else if key = "down"
            if m.grid.content <> invalid and m.grid.content.getChildCount() > 0
                m.area = "content"
                drawBar()
                m.grid.setFocus(true)
            end if
        end if
        return true
    end if
    ' In a list: Up from its top goes to the bar or the tabs, and so does Back (inside a
    ' folder, Back goes up a folder first).
    if key = "up"
        if m.tab = 1 then focusBar() else focusTabs()
        return true
    else if key = "back"
        if m.tab = 1 and m.folders.Count() > 0
            m.folders.Pop()
            reloadGrid()
        else
            focusTabs()
        end if
        return true
    else if key = "options" and m.tab = 1
        focusBar()
        openChip()
        return true
    end if
    return false
end function
