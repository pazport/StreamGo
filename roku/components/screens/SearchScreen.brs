' Type with the on-screen keyboard; results update as you type. Right moves to the results.
' Searches every server on the account at once. Titles from a server other than the selected
' one say which server they're on, and opening one makes that server the selected one.
sub start()
    t = currentTheme()
    addLabel(m.top, "Search", 90, 60, 52, t.text, true)
    m.hint = "Movies, shows, episodes and collections on all your servers"
    if isJfServer(currentServer()) then m.hint = "Movies, shows, episodes and collections on " + strOr(currentServer().name, "your server")
    m.status = addLabel(m.top, m.hint, 700, 100, 26, t.muted, false, 1100)
    m.keyboard = m.top.findNode("keyboard")
    m.keyboard.observeField("text", "onText")
    m.grid = m.top.findNode("grid")
    useFocusRing(m.grid)
    m.grid.observeField("itemSelected", "onSelected")
    m.debounce = CreateObject("roSGNode", "Timer")
    m.debounce.duration = 0.6
    m.debounce.observeField("fire", "search")
    m.top.appendChild(m.debounce)
    m.query = ""
    m.reqs = {}
    m.seq = 0
    m.gen = 0
    cur = currentServer()
    m.servers = [{ id: strOr(cur.id, ""), name: strOr(cur.name, ""), uri: cur.uri, token: cur.token, current: true, kind: cur.kind, userId: cur.userId }]
    ' Jellyfin and Emby: just this server (there's no account listing others).
    if isJfServer(cur)
        return
    end if
    findServers()
end sub

sub focusDefault()
    m.keyboard.setFocus(true)
end sub

' ---- The account's servers --------------------------------------------------------------------

' The other servers on the account and an address for each that answers; kept for 10 minutes.
sub findServers()
    known = m.global.knownServers
    now = CreateObject("roDateTime").AsSeconds()
    if known <> invalid and known.list <> invalid
        if strOr(known.currentId, "") = m.servers[0].id and now - numOr(known.at, 0) < 600
            m.servers = known.list
            return
        end if
    end if
    startRequest({ url: "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1", headers: plexHeaders(appClientId(), m.global.userToken), parse: "json" }, "onResources")
end sub

sub onResources(event as object)
    r = event.getData()
    if r = invalid or not r.ok or type(r.json) <> "roArray" then return
    m.picking = {}
    for each res in r.json
        id = strOr(res.clientIdentifier, "")
        if Instr(1, strOr(res.provides, ""), "server") > 0 and id <> m.servers[0].id and res.connections <> invalid and res.accessToken <> invalid
            conns = []
            for each c in res.connections
                conns.Push({ uri: c.uri, local: isTrue(c.local), relay: isTrue(c.relay), protocol: strOr(c.protocol, "") })
            end for
            m.picking[id] = { id: id, name: strOr(res.name, ""), token: res.accessToken, current: false }
            startRequest({ kind: "pickConnection", connections: conns, token: res.accessToken, clientId: appClientId(), id: id, serverId: id }, "onPicked")
        end if
    end for
end sub

sub onPicked(event as object)
    r = event.getData()
    id = strOr(r.id, "")
    srv = m.picking[id]
    if srv = invalid then return
    m.picking.Delete(id)
    if r.ok
        srv.uri = r.uri
        m.servers.Push(srv)
    end if
    if m.picking.Count() = 0
        m.global.knownServers = { at: CreateObject("roDateTime").AsSeconds(), currentId: m.servers[0].id, list: m.servers }
        ' Text typed before every server was found: search again, now on all of them.
        if m.query <> ""
            m.query = ""
            search()
        end if
    end if
end sub

' ---- Searching ----------------------------------------------------------------------------------

sub onText()
    m.debounce.control = "stop"
    m.debounce.control = "start"
end sub

sub search()
    q = m.keyboard.text.Trim()
    if q = m.query then return
    m.query = q
    m.gen = m.gen + 1
    m.hits = []
    m.answers = []
    m.cols = []
    m.waiting = 0
    if Len(q) < 2
        m.grid.content = CreateObject("roSGNode", "ContentNode")
        m.status.text = m.hint
        return
    end if
    m.status.text = "Searching…"
    for i = 0 to m.servers.Count() - 1
        m.hits.Push(invalid)
        m.cols.Push({ items: [], pending: 0 })
        m.waiting = m.waiting + 2 ' its search, and its collections
        findCollections(i)
        ' A server that answered before is asked the way that worked; a new one both ways at once.
        mode = strOr(m.global.searchModes[m.servers[i].id], "")
        skipped = { ok: false, items: [] }
        if mode = "library"
            m.answers.Push({ hub: skipped })
            ask(i, "library")
        else if mode = "hub"
            m.answers.Push({ library: skipped })
            ask(i, "hub")
        else
            m.answers.Push({})
            ask(i, "hub")
            ask(i, "library")
        end if
    end for
end sub

' Plex's hub search or the newer library search (servers differ in which one answers).
sub ask(i as integer, stage as string)
    srv = m.servers[i]
    if stage = "hub"
        req = serverRequestFor(srv, "/hubs/search", [["query", m.query], ["limit", 30], ["includeCollections", 1]])
    else
        req = serverRequestFor(srv, "/library/search", [["query", m.query], ["limit", 50], ["searchTypes", "movies,tv"], ["includeCollections", 1], ["includeMetadata", 1]])
    end if
    m.seq = m.seq + 1
    id = "s" + m.seq.ToStr()
    m.reqs[id] = { q: m.gen, i: i, stage: stage }
    req.id = id
    startRequest(req, "onResults")
end sub

sub onResults(event as object)
    r = event.getData()
    info = m.reqs[strOr(r.id, "")]
    if info = invalid then return
    m.reqs.Delete(r.id)
    if info.q <> m.gen or m.hits[info.i] <> invalid then return ' an older search, or already answered
    items = []
    if r.ok then items = searchItemsOf(r.json)
    ans = m.answers[info.i]
    ans[info.stage] = { ok: r.ok, items: items, code: r.code }
    pick = chooseSearch(ans.hub, ans.library)
    if pick = invalid then return
    if pick.mode <> ""
        modes = m.global.searchModes
        modes[m.servers[info.i].id] = pick.mode
        m.global.searchModes = modes
    end if
    if pick.error = invalid
        m.hits[info.i] = { items: pick.items }
    else
        m.hits[info.i] = { items: [], error: "error " + strOr(r.code, "?") }
    end if
    m.waiting = m.waiting - 1
    showResults()
end sub

' ---- Collections ------------------------------------------------------------------------------

' Collections whose title contains the text, from each movie and TV library on server [i]
' (Plex's own searches leave them out on some servers). Library lists are kept per screen.
sub findCollections(i as integer)
    if m.libs = invalid then m.libs = {}
    srv = m.servers[i]
    libs = m.libs[srv.uri]
    if libs = invalid
        m.seq = m.seq + 1
        id = "l" + m.seq.ToStr()
        m.reqs[id] = { q: m.gen, i: i }
        req = serverRequestFor(srv, "/library/sections")
        req.id = id
        startRequest(req, "onLibraries")
        return
    end if
    col = m.cols[i]
    for each key in libs
        m.seq = m.seq + 1
        id = "c" + m.seq.ToStr()
        m.reqs[id] = { q: m.gen, i: i }
        col.pending = col.pending + 1
        m.reqs[id].section = key
        req = serverRequestFor(srv, "/library/sections/" + key + "/all", [["type", 18], ["title", m.query]])
        req.id = id
        startRequest(req, "onCollections")
    end for
    if col.pending = 0 then collectionsDone(i)
end sub

sub onLibraries(event as object)
    r = event.getData()
    info = m.reqs[strOr(r.id, "")]
    if info = invalid then return
    m.reqs.Delete(r.id)
    libs = []
    names = {}
    if r.ok and r.json <> invalid and r.json.MediaContainer <> invalid and r.json.MediaContainer.Directory <> invalid
        for each d in r.json.MediaContainer.Directory
            t = strOr(d.type, "")
            if t = "movie" or t = "show"
                libs.Push(strOr(d.key, ""))
                names[strOr(d.key, "")] = strOr(d.title, "")
            end if
        end for
    end if
    if m.libNames = invalid then m.libNames = {}
    if r.ok
        m.libs[m.servers[info.i].uri] = libs
        m.libNames[m.servers[info.i].uri] = names
    end if
    if info.q <> m.gen then return
    if r.ok
        findCollections(info.i)
    else
        collectionsDone(info.i)
    end if
end sub

sub onCollections(event as object)
    r = event.getData()
    info = m.reqs[strOr(r.id, "")]
    if info = invalid then return
    m.reqs.Delete(r.id)
    if info.q <> m.gen then return
    col = m.cols[info.i]
    if r.ok
        for each it in searchItemsOf(r.json)
            if strOr(it.type, "") = "collection"
                if it.librarySectionID = invalid then it.librarySectionID = info.section
                col.items.Push(it)
            end if
        end for
    end if
    col.pending = col.pending - 1
    if col.pending = 0 then collectionsDone(info.i)
end sub

sub collectionsDone(i as integer)
    m.waiting = m.waiting - 1
    showResults()
end sub

sub showResults()
    root = CreateObject("roSGNode", "ContentNode")
    failed = []
    for i = 0 to m.servers.Count() - 1
        srv = m.servers[i]
        h = m.hits[i]
        items = []
        if h <> invalid
            if h.error <> invalid and m.cols[i].items.Count() = 0 then failed.Push(srv.name)
            items = h.items
        end if
        if m.cols[i].pending = 0 then items = mergeCollections(m.cols[i].items, items)
        if items.Count() > 0
            for each it in items
                if srv.current
                    n = itemNode(it, "poster")
                else
                    n = itemNode(withServerArt(it, srv), "poster")
                    n.subtitle = "on " + srv.name
                    if strOr(it.type, "") = "collection" then n.subtitle = "Collection · on " + srv.name
                end if
                names = invalid
                if m.libNames <> invalid then names = m.libNames[srv.uri]
                n.addFields({ serverIndex: i, library: libraryNameOf(it, names) })
                root.appendChild(n)
            end for
        end if
    end for
    m.grid.content = root
    n = root.getChildCount()
    text = ""
    if n = 0 and m.waiting = 0
        text = "Nothing found for " + Chr(34) + m.query + Chr(34)
    else if n = 1
        text = "1 result"
    else if n > 1
        text = n.ToStr() + " results"
    end if
    if m.servers.Count() > 1 and text <> "" then text = text + " on your " + m.servers.Count().ToStr() + " servers"
    if m.waiting > 0 then text = text + "  (still searching…)"
    if failed.Count() > 0 then text = text + "  ·  Couldn't search " + failed.Join(", ")
    m.status.text = text.Trim()
end sub

sub onSelected()
    node = m.grid.content.getChild(m.grid.itemSelected)
    srv = m.servers[node.serverIndex]
    if not srv.current
        ' Open it on its own server: that server becomes the selected one.
        s = { uri: srv.uri, token: srv.token, name: srv.name, id: srv.id }
        regWrite("server", FormatJson(s))
        m.global.server = s
        m.global.artFails = 0
        m.global.knownServers = {}
    end if
    if node.itemType = "collection"
        navigate({ to: "collection", ratingKey: node.ratingKey, title: node.title, item: node.raw })
    else
        navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
    end if
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "right" and m.keyboard.isInFocusChain() and m.grid.content <> invalid and m.grid.content.getChildCount() > 0
        m.grid.setFocus(true)
        return true
    else if key = "left" and m.grid.isInFocusChain()
        m.keyboard.setFocus(true)
        return true
    end if
    return false
end function
