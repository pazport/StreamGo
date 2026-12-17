' Lists the account's servers; picks the best connection (local, remote, relay) to the one chosen.
' params.serverId: pick that server straight away (after switching user).
sub start()
    t = currentTheme()
    addLogo(m.top, 140, 120)
    addLabel(m.top, "Choose a server", 140, 220, 56, t.text, true)
    m.status = addLabel(m.top, "Looking for your servers…", 140, 900, 28, t.muted)
    m.list = m.top.findNode("list")
    m.list.color = t.text
    m.list.focusedColor = t.onPrimary
    setFont(m.list, "font", 34)
    setFont(m.list, "focusedFont", 34, true)
    m.list.focusBitmapUri = themeImage(t, "btn_focus.9.png")
    m.list.observeField("itemSelected", "onSelected")
    m.servers = []
    url = "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1"
    startRequest({ url: url, headers: plexHeaders(appClientId(), m.global.userToken), parse: "json" }, "onResources")
end sub

sub focusDefault()
    m.top.findNode("list").setFocus(true)
end sub

sub onResources(event as object)
    r = event.getData()
    if r.code = 401
        regDelete("userToken")
        m.global.userToken = ""
        navigate({ to: "signin" })
        return
    end if
    if not r.ok or r.json = invalid
        m.status.text = "Couldn't load servers (" + r.code.ToStr() + "). Press Back and try again."
        return
    end if
    content = CreateObject("roSGNode", "ContentNode")
    for each res in r.json
        if Instr(1, strOr(res.provides, ""), "server") > 0
            m.servers.Push(res)
            row = content.createChild("ContentNode")
            label = res.name
            if not isTrue(res.owned) and res.sourceTitle <> invalid then label = label + "  (shared by " + res.sourceTitle + ")"
            row.title = label
        end if
    end for
    m.list.content = content
    if m.servers.Count() = 0
        m.status.text = "No servers on this account."
        return
    end if
    m.status.text = ""
    want = m.top.params.serverId
    for i = 0 to m.servers.Count() - 1
        if want <> invalid and strOr(m.servers[i].clientIdentifier, "") = want
            choose(i)
            return
        end if
    end for
    if m.servers.Count() = 1 then choose(0)
end sub

sub onSelected()
    choose(m.list.itemSelected)
end sub

sub choose(i as integer)
    res = m.servers[i]
    m.chosen = res
    m.status.text = "Connecting to " + res.name + "…"
    conns = []
    if res.connections <> invalid
        for each c in res.connections
            conns.Push({ uri: c.uri, local: isTrue(c.local), relay: isTrue(c.relay), protocol: strOr(c.protocol, "") })
        end for
    end if
    startRequest({ kind: "pickConnection", connections: conns, token: res.accessToken, clientId: appClientId(), serverId: strOr(res.clientIdentifier, "") }, "onPicked")
end sub

sub onPicked(event as object)
    r = event.getData()
    if not r.ok
        m.status.text = "Couldn't connect to " + m.chosen.name + ". Is it running?"
        return
    end if
    s = { uri: r.uri, localUri: strOr(r.localUri, ""), token: m.chosen.accessToken, name: m.chosen.name, id: m.chosen.clientIdentifier }
    regWrite("server", FormatJson(s))
    m.global.server = s
    m.global.artFails = 0
    navigate({ to: "home" })
end sub
