' A library as a poster grid, loaded 120 at a time as you scroll. * changes the sort order.
sub start()
    t = currentTheme()
    m.section = m.top.params.section
    addLabel(m.top, m.section.title, 90, 60, 52, t.text, true)
    m.sortLabel = addLabel(m.top, "", 1030, 78, 26, t.muted, false, 800)
    m.sortLabel.horizAlign = "right"
    m.status = addLabel(m.top, "Loading…", 90, 200, 30, t.muted)
    m.grid = m.top.findNode("grid")
    m.grid.observeField("itemSelected", "onSelected")
    m.grid.observeField("itemFocused", "onFocused")
    m.sorts = [["titleSort", "Title"], ["addedAt:desc", "Recently added"], ["originallyAvailableAt:desc", "Release date"], ["rating:desc", "Rating"]]
    m.sortIndex = 0
    reload()
end sub

sub focusDefault()
    m.grid.setFocus(true)
end sub

sub reload()
    m.content = CreateObject("roSGNode", "ContentNode")
    m.grid.content = m.content
    m.loaded = 0
    m.total = -1
    m.loading = false
    m.sortLabel.text = "Sort: " + m.sorts[m.sortIndex][1] + "   (press * to change)"
    ' The first page as it was last time, straight away; replaced when the server answers.
    m.savedName = "library-" + strOr(m.section.key, "") + "-" + m.sorts[m.sortIndex][0]
    m.showingSaved = false
    saved = readSaved(m.savedName)
    if type(saved) = "roArray" and saved.Count() > 0
        for each it in saved
            m.content.appendChild(itemNode(it, "poster"))
        end for
        m.showingSaved = true
        m.status.text = ""
    end if
    loadMore()
end sub

sub loadMore()
    if m.loading or (m.total >= 0 and m.loaded >= m.total) then return
    m.loading = true
    path = "/library/sections/" + m.section.key + "/all"
    startRequest(serverRequest(path, [["sort", m.sorts[m.sortIndex][0]], ["X-Plex-Container-Start", m.loaded], ["X-Plex-Container-Size", 120]]), "onPage")
end sub

sub onPage(event as object)
    r = event.getData()
    m.loading = false
    if not r.ok
        if m.showingSaved then return ' keep what was saved
        m.status.text = "Couldn't load this library (" + r.code.ToStr() + ")."
        return
    end if
    mc = r.json.MediaContainer
    m.total = numOr(mc.totalSize, numOr(mc.size, 0))
    items = metadataOf(r)
    ' Grid posters are 228 x 342 (itemSize 228 x 410, less the title).
    prefetchPosters(items, 228, 342)
    if m.loaded = 0
        writeSaved(m.savedName, trimItems(items))
        if m.showingSaved
            ' Swap the saved page for the fresh one, keeping the place.
            focused = m.grid.itemFocused
            m.content = CreateObject("roSGNode", "ContentNode")
            m.grid.content = m.content
            m.showingSaved = false
            for each it in items
                m.content.appendChild(itemNode(it, "poster"))
            end for
            if focused > 0 and focused < items.Count() then m.grid.jumpToItem = focused
            m.loaded = items.Count()
            if items.Count() = 0 then m.total = 0
            if m.loaded = 0 then m.status.text = "Nothing here yet." else m.status.text = ""
            return
        end if
    end if
    for each it in items
        m.content.appendChild(itemNode(it, "poster"))
    end for
    m.loaded = m.loaded + items.Count()
    if items.Count() = 0 then m.total = m.loaded
    if m.loaded = 0 then m.status.text = "Nothing here yet." else m.status.text = ""
end sub

sub onFocused()
    if m.showingSaved = true then return
    if m.grid.itemFocused > m.loaded - 30 then loadMore()
end sub

sub onSelected()
    node = m.grid.content.getChild(m.grid.itemSelected)
    navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if press and key = "options"
        m.sortIndex = (m.sortIndex + 1) mod m.sorts.Count()
        reload()
        return true
    end if
    return false
end function
