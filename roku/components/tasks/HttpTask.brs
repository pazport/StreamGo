sub init()
    m.top.functionName = "go"
end sub

sub go()
    req = m.top.request
    if strOr(req.kind, "") = "pickConnection"
        m.top.response = pickConnection(req)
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

    parse = strOr(req.parse, "")
    if resp.ok and parse = "json" and resp.text <> ""
        resp.json = ParseJson(resp.text)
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

' Tries every connection of a server at once; keeps the best that answers:
' local first, then remote, then relay.
function pickConnection(req as object) as object
    port = CreateObject("roMessagePort")
    pending = {}
    for each c in req.connections
        x = newTransfer(c.uri + "/identity", plexHeaders(req.clientId, req.token))
        x.SetMessagePort(port)
        if x.AsyncGetToString()
            pending[x.GetIdentity().ToStr()] = { xfer: x, conn: c }
        end if
    end for

    best = invalid
    bestRank = 99
    clock = CreateObject("roTimespan")
    while pending.Count() > 0 and clock.TotalMilliseconds() < 6000 and bestRank > 0
        msg = wait(250, port)
        if type(msg) = "roUrlEvent"
            key = msg.GetSourceIdentity().ToStr()
            entry = pending[key]
            if entry <> invalid
                pending.Delete(key)
                if msg.GetResponseCode() = 200
                    rank = connectionRank(entry.conn)
                    if rank < bestRank
                        bestRank = rank
                        best = entry.conn
                    end if
                end if
            end if
        end if
    end while
    for each k in pending
        pending[k].xfer.AsyncCancel()
    end for
    if best = invalid then return { ok: false, code: 0, text: "No connection answered" }
    return { ok: true, code: 200, uri: best.uri }
end function

function connectionRank(c as object) as integer
    if isTrue(c.relay) then return 2
    if isTrue(c.local) then return 0
    return 1
end function
