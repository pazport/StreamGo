' Requests run in the order they arrive, up to maxActive at once, all on this one thread (no
' thread to start per request). The Roku keeps connections open between transfers to the same
' server, so HTTPS isn't set up again each time.
sub init()
    m.top.functionName = "serve"
end sub

sub serve()
    m.port = CreateObject("roMessagePort")
    m.top.observeField("submit", m.port)
    m.queue = []
    m.active = {}
    m.maxActive = 8
    m.clock = CreateObject("roTimespan")
    m.top.ready = true
    while true
        msg = wait(250, m.port)
        kind = type(msg)
        if kind = "roSGNodeEvent"
            d = msg.getData()
            if d <> invalid and d.node <> invalid then m.queue.Push(d.node)
        else if kind = "roUrlEvent"
            finish(msg)
        end if
        expire()
        startQueued()
    end while
end sub

sub startQueued()
    while m.queue.Count() > 0 and m.active.Count() < m.maxActive
        n = m.queue.Shift()
        req = n.request
        if req = invalid then req = {}
        url = strOr(req.url, "")
        method = strOr(req.method, "GET")
        xfer = newTransfer(url, req.headers)
        xfer.SetMessagePort(m.port)
        started = false
        if method = "GET"
            started = xfer.AsyncGetToString()
        else
            xfer.SetRequest(method)
            body = req.body
            if body = invalid then body = ""
            started = xfer.AsyncPostFromString(body)
        end if
        if not started
            n.response = finishResponse(req, { code: -1, ok: false, text: "couldn't start", id: req.id })
        else
            timeout = req.timeout
            if timeout = invalid then timeout = 20000
            m.active[xfer.GetIdentity().ToStr()] = { node: n, req: req, xfer: xfer, until: m.clock.TotalMilliseconds() + timeout }
        end if
    end while
end sub

sub finish(msg as object)
    if msg.GetInt() <> 1 then return ' only "transfer complete"
    id = msg.GetSourceIdentity().ToStr()
    a = m.active[id]
    if a = invalid then return
    m.active.Delete(id)
    resp = { code: msg.GetResponseCode(), ok: false, text: msg.GetString(), id: a.req.id }
    resp.ok = resp.code >= 200 and resp.code < 300
    if resp.code < 0 then resp.text = msg.GetFailureReason()
    answer(a, resp)
end sub

' Requests past their time limit: cancelled and answered "timed out".
sub expire()
    now = m.clock.TotalMilliseconds()
    late = []
    for each id in m.active
        if now > m.active[id].until then late.Push(id)
    end for
    for each id in late
        a = m.active[id]
        m.active.Delete(id)
        a.xfer.AsyncCancel()
        answer(a, { code: -1, ok: false, text: "timed out", id: a.req.id })
    end for
end sub

' Answers a request, unless it went to the local-network address and got no answer: then
' the local address is dropped for everything and the request goes to the usual address.
sub answer(a as object, resp as object)
    fallback = strOr(a.req.fallbackUrl, "")
    if noAnswer(resp.code) and fallback <> ""
        if strOr(m.global.localBase, "") <> ""
            m.global.localBase = ""
            recordError("Connection", "The server's local address didn't answer (" + strOr(resp.text, "") + "); using " + errorHostOf(fallback))
        end if
        req = a.req
        req.url = fallback
        req.Delete("fallbackUrl")
        a.node.request = req
        m.queue.Unshift(a.node)
        return
    end if
    a.node.response = finishResponse(a.req, resp)
end sub
