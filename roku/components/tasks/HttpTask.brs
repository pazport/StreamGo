sub init()
    m.top.functionName = "go"
end sub

sub go()
    req = m.top.request
    if strOr(req.kind, "") = "pickConnection"
        resp = pickWithCustom(req)
        resp.id = req.id
        m.top.response = resp
        return
    end if

    xfer = newTransfer(req.url, req.headers)
    port = CreateObject("roMessagePort")
    xfer.SetMessagePort(port)
    method = strOr(req.method, "GET")
    if method = "GET"
        xfer.AsyncGetToString()
    else
        xfer.SetRequest(method)
        body = req.body
        if body = invalid then body = ""
        xfer.AsyncPostFromString(body)
    end if

    timeout = req.timeout
    if timeout = invalid then timeout = 20000
    msg = wait(timeout, port)
    resp = { code: -1, ok: false, text: "", id: req.id }
    if type(msg) = "roUrlEvent"
        resp.code = msg.GetResponseCode()
        resp.text = msg.GetString()
        resp.ok = resp.code >= 200 and resp.code < 300
        if resp.code < 0 then resp.text = msg.GetFailureReason()
    else
        xfer.AsyncCancel()
        resp.text = "timed out"
    end if

    if not resp.ok and not isTrue(req.quiet)
        why = "HTTP " + resp.code.ToStr()
        if resp.code < 0 then why = strOr(resp.text, "no answer")
        recordError("Request " + errorPathOf(strOr(req.url, "")), why + "; server " + errorHostOf(strOr(req.url, "")))
    end if

    parse = strOr(req.parse, "")
    if resp.ok and parse = "json" and resp.text <> ""
        resp.json = ParseJson(fixCaseClashes(resp.text))
    else if resp.ok and parse = "xml"
        x = CreateObject("roXMLElement")
        if x.Parse(resp.text)
            resp.attrs = x.GetAttributes()
            items = []
            if req.xmlTag <> invalid
                for each e in x.GetNamedElements(req.xmlTag)
                    items.Push(e.GetAttributes())
                end for
            end if
            resp.items = items
        end if
    end if
    m.top.response = resp
end sub

' Tries every connection of a server at once; keeps the best that answers (see connectionRank:
' HTTPS before plain HTTP, local before remote, relay last). Doesn't wait for the slow ones:
' it stops once no better connection is still trying, or 0.7 s after the first one answered.
'  Also tries the server's custom access URLs (e.g. your own domain with HTTPS), which plex.tv
' doesn't always list: read from the server once connected, and remembered for next time.
function pickWithCustom(req as object) as object
    sid = strOr(req.serverId, "")
    sec = CreateObject("roRegistrySection", "flixgoplxy")
    known = []
    if sid <> "" and sec.Exists("custom-" + sid)
        known = ParseJson(sec.Read("custom-" + sid))
        if type(known) <> "roArray" then known = []
    end if
    resp = pickConnection({ connections: withExtraConnections(req.connections, known), token: req.token, clientId: req.clientId, serverId: sid })
    if not resp.ok or sid = "" or not couldDoBetter(resp.conn) then return resp
    ' Ask the server for its custom access URLs (only its owner may read them).
    x = newTransfer(resp.uri + "/:/prefs", plexHeaders(req.clientId, req.token))
    port = CreateObject("roMessagePort")
    x.SetMessagePort(port)
    if not x.AsyncGetToString() then return resp
    msg = wait(4000, port)
    if type(msg) <> "roUrlEvent" or msg.GetResponseCode() <> 200
        x.AsyncCancel()
        return resp
    end if
    custom = parseCustomConnections(ParseJson(msg.GetString()))
    sec.Write("custom-" + sid, FormatJson(custom))
    sec.Flush()
    fresh = false
    for each u in custom
        isNew = true
        for each c in withExtraConnections(req.connections, known)
            if sameAddress(strOr(c.uri, ""), u) then isNew = false
        end for
        if isNew then fresh = true
    end for
    if not fresh then return resp
    again = pickConnection({ connections: withExtraConnections(req.connections, custom), token: req.token, clientId: req.clientId, serverId: sid })
    if again.ok then return again
    return resp
end function

' The best address that answers, and only ever as this server (see identityChecks). If every
' address that answers also answers as other servers, the best of those, as before.
function pickConnection(req as object) as object
    port = CreateObject("roMessagePort")
    expected = strOr(req.serverId, "")
    pending = {}
    groups = []
    for each c in req.connections
        g = { conn: c, rank: connectionRank(c), left: 0, ids: [] }
        groups.Push(g)
        for i = 1 to identityChecks(c)
            x = newTransfer(c.uri + "/identity", plexHeaders(req.clientId, req.token))
            x.SetMessagePort(port)
            if x.AsyncGetToString()
                pending[x.GetIdentity().ToStr()] = { xfer: x, group: g, rank: g.rank }
                g.left = g.left + 1
            end if
        end for
    end for

    best = invalid
    bestRank = 99
    mixed = invalid
    ' The best local-network address too: films stream from it (much faster than going out to a
    ' domain and back in), while everything else keeps using the best address.
    localBest = invalid
    localRank = 99
    clock = CreateObject("roTimespan")
    firstAt = -1
    while pending.Count() > 0 and clock.TotalMilliseconds() < 6000
        if firstAt >= 0 and clock.TotalMilliseconds() - firstAt > 700 then exit while
        msg = wait(100, port)
        if type(msg) = "roUrlEvent"
            key = msg.GetSourceIdentity().ToStr()
            entry = pending[key]
            if entry <> invalid
                pending.Delete(key)
                g = entry.group
                g.left = g.left - 1
                if msg.GetResponseCode() = 200 then g.ids.Push(identityOf(msg.GetString())) else g.ids.Push(invalid)
                if g.left = 0
                    if sameServerIds(g.ids, expected)
                        if firstAt < 0 then firstAt = clock.TotalMilliseconds()
                        if g.rank < bestRank
                            bestRank = g.rank
                            best = g.conn
                        end if
                        if isTrue(g.conn.local) and not isTrue(g.conn.relay) and g.rank < localRank
                            localRank = g.rank
                            localBest = g.conn
                        end if
                    else if answeredAny(g.ids)
                        if mixed = invalid or g.rank < mixed.rank then mixed = g
                    end if
                end if
            end if
        end if
        if best <> invalid and not betterPending(pending, bestRank) and not localPending(pending, localBest) then exit while
    end while
    for each k in pending
        pending[k].xfer.AsyncCancel()
    end for
    if best = invalid and mixed <> invalid then best = mixed.conn
    if best = invalid
        recordError("Connection", "No address of the server answered")
        return { ok: false, code: 0, text: "No connection answered" }
    end if
    localUri = ""
    if localBest <> invalid then localUri = localBest.uri
    return { ok: true, code: 200, uri: best.uri, conn: best, localUri: localUri }
end function

function answeredAny(ids as object) as boolean
    for each id in ids
        if id <> invalid then return true
    end for
    return false
end function

' A local address still being tried, when none has answered yet (the 0.7 s grace still applies).
function localPending(pending as object, localBest as dynamic) as boolean
    if localBest <> invalid then return false
    for each k in pending
        c = pending[k].group.conn
        if isTrue(c.local) and not isTrue(c.relay) then return true
    end for
    return false
end function

function betterPending(pending as object, rank as integer) as boolean
    for each k in pending
        if pending[k].rank < rank then return true
    end for
    return false
end function
