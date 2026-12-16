' A person from a details page: their photo and everything in your libraries they're in.
sub start()
    t = currentTheme()
    p = m.top.params
    nm = strOr(p.name, "")
    m.top.findNode("fill").color = t.surfaceHigh
    ini = m.top.findNode("initials")
    ini.text = initialsOf(nm)
    setFont(ini, "font", 56, true)
    ini.color = t.text
    th = strOr(p.thumb, "")
    if th <> ""
        if Left(th, 4) <> "http" then th = plexImageUrl(currentServer(), th, 200, 200)
        photo = m.top.findNode("photo")
        allowHttps(photo)
        photo.uri = th
    end if
    addLabel(m.top, nm, 280, 78, 52, t.text, true, 1500)
    k = strOr(p.kind, "actor")
    role = "In your libraries"
    if k = "director" then role = "Directed"
    if k = "writer" then role = "Written"
    if k = "producer" then role = "Produced"
    m.status = addLabel(m.top, "Looking through your libraries…", 280, 150, 28, t.muted, false, 1500)
    m.role = role
    m.grid = m.top.findNode("grid")
    useFocusRing(m.grid)
    m.grid.observeField("itemSelected", "onSelected")
    if strOr(p.id, "") = ""
        onPersonResults([])
    else
        findWithPerson(k, strOr(p.id, ""))
    end if
end sub

sub focusDefault()
    m.grid.setFocus(true)
end sub

sub onPersonResults(items as object)
    root = CreateObject("roSGNode", "ContentNode")
    for each it in items
        root.appendChild(itemNode(it, "poster"))
    end for
    m.grid.content = root
    n = items.Count()
    if n = 0
        m.status.text = "Nothing else with them in your libraries."
    else if n = 1
        m.status.text = m.role + "  ·  1 title"
    else
        m.status.text = m.role + "  ·  " + n.ToStr() + " titles"
    end if
end sub

sub onSelected()
    node = m.grid.content.getChild(m.grid.itemSelected)
    navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
end sub
