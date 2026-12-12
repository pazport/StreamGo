' A collection from search: everything in it, in release order.
sub start()
    t = currentTheme()
    p = m.top.params
    addLabel(m.top, strOr(p.title, "Collection"), 90, 60, 52, t.text, true, 1700)
    m.status = addLabel(m.top, "Loading…", 90, 140, 28, t.muted, false, 1700)
    m.grid = m.top.findNode("grid")
    m.grid.observeField("itemSelected", "onSelected")
    startRequest(serverRequest("/library/collections/" + strOr(p.ratingKey, "") + "/children"), "onItems")
end sub

sub focusDefault()
    m.grid.setFocus(true)
end sub

sub onItems(event as object)
    r = event.getData()
    if r = invalid or not r.ok
        m.status.text = "Couldn't load this collection."
        return
    end if
    items = sortByRelease(metadataOf(r))
    root = CreateObject("roSGNode", "ContentNode")
    for each it in items
        root.appendChild(itemNode(it, "poster"))
    end for
    m.grid.content = root
    n = items.Count()
    if n = 0
        m.status.text = "This collection is empty."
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
