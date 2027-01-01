' Home: a menu row (Search, libraries), Continue watching, then Recently added
' TV and Movies, Popular, and the other rows chosen on the server.
sub start()
    t = currentTheme()
    addLogo(m.top, 90, 40)
    m.serverLabel = addLabel(m.top, currentServer().name, 1100, 50, 26, t.muted, false, 600)
    m.serverLabel.horizAlign = "right"
    setupAccount(t)
    m.status = addLabel(m.top, "Loading…", 90, 200, 30, t.muted)
    m.updateLabel = addLabel(m.top, "", 1100, 86, 22, t.primary, true, 600)
    m.updateLabel.horizAlign = "right"
    m.global.observeFieldScoped("update", "onUpdate")
    onUpdate()
    m.rows = m.top.findNode("rows")
    useFocusRing(m.rows)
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
    if m.accountMenu.visible
        m.accountList.setFocus(true)
    else if m.onAccount = true
        m.account.setFocus(true)
    else
        m.rows.setFocus(true)
    end if
end sub

' ---- Account (match the Android app's AccountButton) ---------------------------------------

sub setupAccount(t as object)
    m.account = m.top.findNode("account")
    m.accountRing = m.top.findNode("accountRing")
    ' The text colour, so the ring stands out against any picture or initial.
    m.accountRing.blendColor = t.text
    m.top.findNode("accountFill").color = t.primary
    m.accountInitial = m.top.findNode("accountInitial")
    setFont(m.accountInitial, "font", 34, true)
    m.accountInitial.color = t.onPrimary
    m.accountPhoto = m.top.findNode("accountPhoto")
    allowHttps(m.accountPhoto)
    m.accountMenu = m.top.findNode("accountMenu")
    m.top.findNode("accountPanel").color = t.surface
    m.accountNameLabel = m.top.findNode("accountName")
    setFont(m.accountNameLabel, "font", 32, true)
    m.accountNameLabel.color = t.text
    m.accountServerLabel = m.top.findNode("accountServer")
    setFont(m.accountServerLabel, "font", 22)
    m.accountServerLabel.color = t.muted
    m.accountList = m.top.findNode("accountList")
    m.accountList.color = t.text
    m.accountList.focusedColor = t.onPrimary
    setFont(m.accountList, "font", 30)
    setFont(m.accountList, "focusedFont", 30, true)
    m.accountList.focusBitmapUri = themeImage(t, "btn_focus.9.png")
    m.accountList.observeField("itemSelected", "onAccountPick")
    m.onAccount = false
    ' The picture saved last time straight away, then plex.tv's.
    if isJfServer(currentServer())
        ' Jellyfin and Emby: the user signed in on that server.
        showAccount(strOr(currentServer().userName, ""), "")
    else
        showAccount(regRead("accountName", ""), regRead("accountThumb", ""))
    end if
    if m.global.userToken <> "" and not isJfServer(currentServer())
        startRequest({ url: "https://plex.tv/api/v2/user", headers: plexHeaders(appClientId(), m.global.userToken), parse: "json" }, "onAccount")
    end if
end sub

sub showAccount(name as string, thumb as string)
    m.accountName = name
    letter = "?"
    if name <> "" then letter = UCase(Left(name, 1))
    m.accountInitial.text = letter
    if thumb <> "" and m.accountPhoto.uri <> thumb then m.accountPhoto.uri = thumb
end sub

sub onAccount(event as object)
    r = event.getData()
    if not r.ok or r.json = invalid then return
    u = r.json
    name = strOr(u.title, "")
    if name = "" then name = strOr(u.friendlyName, strOr(u.username, ""))
    thumb = strOr(u.thumb, "")
    regWrite("accountName", name)
    regWrite("accountThumb", thumb)
    showAccount(name, thumb)
end sub

sub focusAccount(on as boolean)
    m.onAccount = on
    m.accountRing.visible = on
    if on
        m.account.scale = [1.08, 1.08]
        ' The picture itself takes focus (not the screen, which holds the rows), so the rows
        ' know they've lost it and drop their highlight. Keys still come to onKeyEvent here.
        m.account.setFocus(true)
    else
        m.account.scale = [1, 1]
        m.rows.setFocus(true)
    end if
end sub

sub openAccountMenu(confirmSignOut = false as boolean)
    m.confirming = confirmSignOut
    name = m.accountName
    if name = "" then name = "Account"
    m.accountNameLabel.text = name
    m.accountServerLabel.text = "Server: " + currentServer().name
    items = ["Settings", "Switch user", "Switch servers", "Sign out"]
    service = serviceName(currentServer())
    if confirmSignOut
        m.accountNameLabel.text = "Sign out?"
        m.accountServerLabel.text = "You'll need to sign in to " + service + " again."
        items = ["Yes, sign out", "Cancel"]
    end if
    content = CreateObject("roSGNode", "ContentNode")
    for each text in items
        n = content.createChild("ContentNode")
        n.title = text
    end for
    m.accountList.content = content
    m.accountList.jumpToItem = 0
    m.accountMenu.visible = true
    m.accountList.setFocus(true)
end sub

sub closeAccountMenu()
    m.accountMenu.visible = false
    focusAccount(true)
end sub

sub onAccountPick()
    i = m.accountList.itemSelected
    if m.confirming = true
        if i = 0
            m.accountMenu.visible = false
            signOutNow()
        else
            openAccountMenu(false)
        end if
        return
    end if
    if i = 3
        openAccountMenu(true)
        return
    end if
    m.accountMenu.visible = false
    focusAccount(false)
    if i = 0 then navigate({ to: "settings" })
    ' Jellyfin and Emby: another user signs in on the same server.
    if i = 1 and isJfServer(currentServer()) then navigate({ to: "jfsignin", kind: currentServer().kind, address: currentServer().uri })
    if i = 1 and not isJfServer(currentServer()) then navigate({ to: "users" })
    if i = 2 then navigate({ to: "choose" })
end sub

' Up from the top row reaches the picture (and * opens its menu from anywhere on Home); Down
' goes back to the rows. Back closes the menu.
function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if m.accountMenu.visible
        if key = "back" or key = "left"
            if m.confirming = true then openAccountMenu(false) else closeAccountMenu()
            return true
        end if
        return false
    end if
    if m.onAccount = true
        if key = "OK"
            openAccountMenu(false)
            return true
        else if key = "down" or key = "back"
            focusAccount(false)
            return true
        end if
        return true
    end if
    if key = "up"
        focusAccount(true)
        return true
    else if key = "options"
        focusAccount(true)
        openAccountMenu(false)
        return true
    end if
    return false
end function

sub refreshScreen()
    m.restore = m.rows.rowItemFocused
    load()
end sub

' Asks for the libraries, Continue watching and the server's home rows at once; once the
' libraries are known, also for the rows chosen in Plex (Manage Recommendations, "Visible on
' Home") and for the most played titles. Rows that come back without items are asked for on
' their own. Everything is shown together when the last answer is in.
sub load()
    if m.gen = invalid then m.gen = 0
    m.gen = m.gen + 1
    m.pending = 0
    m.fresh = { sections: [], continue: [], promoted: [], hubs: [], played: [], filled: {}, ok: 0 }
    ask("/library/sections", invalid, "onSections")
    ask("/hubs/continueWatching", invalid, "onContinue")
    ask("/hubs", [["count", 20]], "onHubs")
end sub

sub ask(path as string, extra as dynamic, callback as string, tag = "" as string)
    req = serverRequest(path, extra)
    req.id = m.gen.ToStr() + "|" + tag
    m.pending = m.pending + 1
    startRequest(req, callback)
end sub

' Whether [r] answers the current load (an older one's answers are ignored), and its tag.
function thisLoad(r as object) as dynamic
    id = strOr(r.id, "")
    bar = Instr(1, id, "|")
    if bar = 0 or Left(id, bar - 1) <> m.gen.ToStr() then return invalid
    return Mid(id, bar + 1)
end function

sub onSections(event as object)
    r = event.getData()
    if thisLoad(r) = invalid then return
    if r.code = 401 then
        navigate({ to: "servers" })
        return
    end if
    if r.ok then m.fresh.ok = m.fresh.ok + 1
    for each d in directoriesOf(r)
        dt = strOr(d.type, "")
        if dt = "movie" or dt = "show" then m.fresh.sections.Push({ key: d.key, title: d.title, type: d.type })
    end for
    if m.fresh.sections.Count() > 0
        ids = sectionIds(m.fresh.sections)
        ask("/hubs/promoted", [["contentDirectoryID", ids], ["pinnedContentDirectoryID", ids], ["count", 20], ["includeMeta", 1], ["excludeContinueWatching", 1]], "onPromoted")
        n = 0
        for each s in m.fresh.sections
            if n < 8 then ask("/library/sections/" + strOr(s.key, "") + "/all", [["sort", "viewCount:desc"], ["X-Plex-Container-Start", 0], ["X-Plex-Container-Size", 20]], "onPlayed")
            n = n + 1
        end for
    end if
    done()
end sub

sub onContinue(event as object)
    r = event.getData()
    if thisLoad(r) = invalid then return
    for each h in hubsOf(r)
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
    if thisLoad(r) = invalid then return
    if r.ok then m.fresh.ok = m.fresh.ok + 1
    m.fresh.hubs = hubsOf(r)
    fillEmpty(m.fresh.hubs)
    done()
end sub

sub onPromoted(event as object)
    r = event.getData()
    if thisLoad(r) = invalid then return
    m.fresh.promoted = hubsOf(r)
    fillEmpty(m.fresh.promoted)
    done()
end sub

' Some servers list a row with only its address; ask for its items.
sub fillEmpty(hubs as object)
    for each h in hubs
        key = strOr(h.key, "")
        hasItems = type(h.Metadata) = "roArray" and h.Metadata.Count() > 0
        if not hasItems and key <> "" and not isContinueHub(h) and not m.fresh.filled.DoesExist(key)
            m.fresh.filled[key] = []
            ask(key, [["count", 20], ["X-Plex-Container-Start", 0], ["X-Plex-Container-Size", 20]], "onFilled", key)
        end if
    end for
end sub

sub onFilled(event as object)
    r = event.getData()
    key = thisLoad(r)
    if key = invalid then return
    m.fresh.filled[key] = hubItemsOf(r.json)
    done()
end sub

sub onPlayed(event as object)
    r = event.getData()
    if thisLoad(r) = invalid then return
    if r.json <> invalid and r.json.MediaContainer <> invalid and type(r.json.MediaContainer.Metadata) = "roArray"
        m.fresh.played.Append(r.json.MediaContainer.Metadata)
    end if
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
    ' The chosen rows first, then any others the server's home list has.
    all = []
    for each list in [f.promoted, f.hubs]
        for each h in list
            if not isContinueHub(h)
                if (h.Metadata = invalid or h.Metadata.Count() = 0) and f.filled.DoesExist(strOr(h.key, ""))
                    h.Metadata = f.filled[strOr(h.key, "")]
                end if
                all.Push(h)
            end if
        end for
    end for
    hubs = dedupeHubs(all)
    hasPopular = false
    for each h in hubs
        if homeHubRank(h) = 3 then hasPopular = true
    end for
    if not hasPopular
        popular = popularOf(f.played)
        if popular.Count() > 0 then hubs.Push({ title: "Popular in your libraries", hubIdentifier: "flix.popular", Metadata: popular })
    end if
    m.sections = f.sections
    m.continue = f.continue
    m.hubs = orderHomeHubs(hubs)
    if m.showingSaved = true and m.restore = invalid then m.restore = m.rows.rowItemFocused
    m.showingSaved = false
    build()
    if f.ok > 0
        saved = []
        for each h in m.hubs
            saved.Push({ title: h.title, hubIdentifier: h.hubIdentifier, Metadata: trimItems(h.Metadata) })
        end for
        writeSaved("home", { sections: m.sections, continue: trimItems(m.continue), hubs: saved })
    end if
end sub

sub build()
    root = CreateObject("roSGNode", "ContentNode")
    sizes = []
    heights = []

    menu = root.createChild("ContentNode")
    menu.title = "Browse"
    menu.appendChild(menuNode("Search", "search"))
    for each s in orderSections(m.sections, libraryOrder())
        menu.appendChild(menuNode(s.title, "library", { key: s.key, title: s.title, type: s.type }))
    end for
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
        if not isContinueHub(h)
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
        if isRowItem(r, root.getChildCount()) then m.rows.jumpToRowItem = r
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
