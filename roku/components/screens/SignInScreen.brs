' Sign in with a plex.tv/link code: show the code, poll until the account approves it.
sub start()
    t = currentTheme()
    addLogo(m.top, 140, 120)
    addLabel(m.top, "Sign in with your Plex account", 140, 300, 56, t.text, true)
    addLabel(m.top, "On your phone or computer, go to", 140, 400, 34, t.muted)
    addLabel(m.top, "plex.tv/link", 140, 450, 52, t.primary, true)
    addLabel(m.top, "and enter this code:", 140, 530, 34, t.muted)
    m.code = addLabel(m.top, "····", 140, 590, 120, t.text, true)
    m.status = addLabel(m.top, "Getting a code…", 140, 760, 28, t.muted)
    m.timer = CreateObject("roSGNode", "Timer")
    m.timer.repeat = true
    m.timer.duration = 2
    m.timer.observeField("fire", "poll")
    m.top.appendChild(m.timer)
    newPin()
end sub

sub newPin()
    startRequest({ url: "https://plex.tv/api/v2/pins", method: "POST", headers: plexHeaders(appClientId()), parse: "json" }, "onPin")
end sub

sub onPin(event as object)
    r = event.getData()
    if not r.ok or r.json = invalid
        m.status.text = "Couldn't reach plex.tv (" + r.code.ToStr() + "). Retrying…"
        m.retry = CreateObject("roSGNode", "Timer")
        m.retry.duration = 5
        m.retry.observeField("fire", "newPin")
        m.top.appendChild(m.retry)
        m.retry.control = "start"
        return
    end if
    m.pinId = r.json.id
    m.code.text = r.json.code
    m.status.text = "Waiting for you to enter the code…"
    m.timer.control = "start"
end sub

sub poll()
    startRequest({ url: "https://plex.tv/api/v2/pins/" + m.pinId.ToStr(), headers: plexHeaders(appClientId()), parse: "json" }, "onPoll")
end sub

sub onPoll(event as object)
    r = event.getData()
    if r.code = 404
        ' The code expired: get a new one.
        m.timer.control = "stop"
        newPin()
        return
    end if
    if r.ok and r.json <> invalid and r.json.authToken <> invalid and r.json.authToken <> ""
        m.timer.control = "stop"
        regWrite("userToken", r.json.authToken)
        m.global.userToken = r.json.authToken
        navigate({ to: "servers" })
    end if
end sub

sub closeScreen()
    if m.timer <> invalid then m.timer.control = "stop"
end sub
