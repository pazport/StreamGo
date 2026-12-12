' Home: a menu row (Search, libraries, Settings, Switch user), Continue Watching, then the server's hubs.
sub start()
    t = currentTheme()
    addLogo(m.top, 90, 40)
    m.serverLabel = addLabel(m.top, currentServer().name, 1230, 56, 26, t.muted, false, 600)
    m.serverLabel.horizAlign = "right"
    m.status = addLabel(m.top, "Loading…", 90, 200, 30, t.muted)
    m.updateLabel = addLabel(m.top, "", 1230, 92, 22, t.primary, true, 600)
    m.updateLabel.horizAlign = "right"
    m.global.observeFieldScoped("update", "onUpdate")
    onUpdate()
    m.rows = m.top.findNode("rows")
    m.rows.rowLabelColor = t.text
    setFont(m.rows, "rowLabelFont", 32, true)
    m.rows.observeField("rowItemSelected", "onSelected")
    ' The rows as they were last time, straight away; then the server's answer.
    saved = readSaved("home")
    if saved <> invalid and type(saved.hubs) = "roArray"
        m.sections = saved.sections
        m.continue = saved.continue
        m.hubs = saved.hubs
        m.showingSaved = true
        build()
    end if
    load()
end sub

sub focusDefault()
    m.rows.setFocus(true)
end sub

sub refreshScreen()
    m.restore = m.rows.rowItemFocused
    load()
end sub

sub load()
    m.pending = 3
    m.fresh = { sections: [], continue: [], hubs: [], ok: 0 }
    startRequest(serverRequest("/library/sections"), "onSections")
    startRequest(serverRequest("/hubs/continueWatching"), "onContinue")
    startRequest(serverRequest("/hubs", [["count", 30]]), "onHubs")
end sub

sub onSections(event as object)
    r = event.getData()
    if r.code = 401 then
        navigate({ to: "servers" })
        return
    end if
    if r.ok then m.fresh.ok = m.fresh.ok + 1
    for each d in directoriesOf(r)
        dt = strOr(d.type, "")
        if dt = "movie" or dt = "show" then m.fresh.sections.Push({ key: d.key, title: d.title, type: d.type })
    end for
    done()
end sub

sub onContinue(event as object)
    for each h in hubsOf(event.getData())
        if h.Metadata <> invalid
            for each it in h.Metadata
                m.fresh.continue.Push(it)
            end for
        end if
    end for
    done()
end sub

sub onHubs(event as object)
    r = event.getData()
    if r.ok then m.fresh.ok = m.fresh.ok + 1
    m.fresh.hubs = dedupeHubs(hubsOf(r))
    done()
end sub

sub done()
    m.pending = m.pending - 1
    if m.pending > 0 then return
    f = m.fresh
    if f.ok = 0 and m.showingSaved = true
        ' Couldn't reach the server: keep showing what was saved.
        m.status.text = ""
        return
    end if
    m.sections = f.sections
    m.continue = f.continue
    m.hubs = f.hubs
    if m.showingSaved = true and m.restore = invalid then m.restore = m.rows.rowItemFocused
    m.showingSaved = false
    build()
    if f.ok > 0
        hubs = []
        for each h in m.hubs
            hubs.Push({ title: h.title, hubIdentifier: h.hubIdentifier, Metadata: trimItems(h.Metadata) })
        end for
        writeSaved("home", { sections: m.sections, continue: trimItems(m.continue), hubs: hubs })
    end if
end sub

sub build()
    root = CreateObject("roSGNode", "ContentNode")
    sizes = []
    heights = []

    menu = root.createChild("ContentNode")
    menu.title = "Browse"
    menu.appendChild(menuNode("Search", "search"))
    for each s in m.sections
        menu.appendChild(menuNode(s.title, "library", { key: s.key, title: s.title, type: s.type }))
    end for
    menu.appendChild(menuNode("Settings", "settings"))
    menu.appendChild(menuNode("Switch user", "users"))
    sizes.Push([300, 110])
    heights.Push(200)

    if m.continue.Count() > 0
        row = root.createChild("ContentNode")
        row.title = "Continue watching"
        for each it in m.continue
            row.appendChild(itemNode(it, "wide"))
        end for
        sizes.Push([426, 308])
        heights.Push(400)
    end if

    for each h in m.hubs
        if LCase(strOr(h.hubIdentifier, "")) <> "home.continue" and Instr(1, LCase(strOr(h.title, "")), "continue watching") = 0
            row = root.createChild("ContentNode")
            row.title = h.title
            for each it in h.Metadata
                t = strOr(it.type, "")
                if t = "movie" or t = "show" or t = "episode" or t = "season" then row.appendChild(itemNode(it, "poster"))
            end for
            if row.getChildCount() = 0
                root.removeChild(row)
            else
                sizes.Push([240, 428])
                heights.Push(520)
            end if
        end if
    end for

    m.rows.rowItemSize = sizes
    m.rows.rowHeights = heights
    m.rows.content = root
    m.status.text = ""
    if m.sections.Count() = 0 and m.hubs.Count() = 0 then m.status.text = "Couldn't load your server. Check it's running, or pick another in Settings."
    if m.restore <> invalid
        r = m.restore
        if r[0] < root.getChildCount() then m.rows.jumpToRowItem = r
        m.restore = invalid
    end if
end sub

sub onSelected()
    sel = m.rows.rowItemSelected
    node = m.rows.content.getChild(sel[0]).getChild(sel[1])
    if node.kind = "menu"
        if node.action = "library"
            navigate({ to: "library", section: node.extra })
        else
            navigate({ to: node.action })
        end if
    else
        navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
    end if
end sub

' A newer version on GitHub (MainScene checks): a reminder in the corner.
sub onUpdate()
    v = m.global.update.version
    if v <> invalid then m.updateLabel.text = "Update v" + v + " is out: see Settings"
end sub
