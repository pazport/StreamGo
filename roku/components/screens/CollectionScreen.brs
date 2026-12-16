' A collection (everything in it, in release order) or a playlist (in its own order).
sub start()
    t = currentTheme()
    p = m.top.params
    addLabel(m.top, strOr(p.title, ""), 90, 60, 52, t.text, true, 1700)
    m.status = addLabel(m.top, "Loading…", 90, 140, 28, t.muted, false, 1700)
    m.grid = m.top.findNode("grid")
    useFocusRing(m.grid)
    m.grid.observeField("itemSelected", "onSelected")
    m.playlist = isTrue(p.playlist)
    if m.playlist
        startRequest(serverRequest("/playlists/" + strOr(p.ratingKey, "") + "/items"), "onItems")
    else
        startRequest(serverRequest("/library/collections/" + strOr(p.ratingKey, "") + "/children"), "onItems")
    end if
end sub

sub focusDefault()
    m.grid.setFocus(true)
end sub

sub onItems(event as object)
    r = event.getData()
    if r = invalid or not r.ok
        if m.playlist then m.status.text = "Couldn't load this playlist." else m.status.text = "Couldn't load this collection."
        return
    end if
    items = metadataOf(r)
    if not m.playlist then items = sortByRelease(items)
    root = CreateObject("roSGNode", "ContentNode")
    for each it in items
        root.appendChild(itemNode(it, "poster"))
    end for
    m.grid.content = root
    n = items.Count()
    if n = 0
        m.status.text = "Nothing in here yet."
    else if n = 1
        m.status.text = "1 title"
    else
        m.status.text = n.ToStr() + " titles"
    end if
end sub

sub onSelected()
    node = m.grid.content.getChild(m.grid.itemSelected)
    navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
end sub
