' Plex Home users. Protected profiles ask for their 4-digit PIN on a number pad.
sub start()
    t = currentTheme()
    addLabel(m.top, "Who's watching?", 140, 150, 56, t.text, true)
    m.status = addLabel(m.top, "Loading…", 140, 230, 28, t.muted)
    m.grid = m.top.findNode("users")
    useFocusRing(m.grid)
    m.grid.observeField("itemSelected", "onUser")
    m.pin = m.top.findNode("pin")
    m.top.findNode("pinCard").color = t.surface
    m.pinTitle = m.top.findNode("pinTitle")
    setFont(m.pinTitle, "font", 34, true)
    m.pinTitle.color = t.text
    m.pinDots = m.top.findNode("pinDots")
    setFont(m.pinDots, "font", 64, true)
    m.pinDots.color = t.primary
    m.pinError = m.top.findNode("pinError")
    setFont(m.pinError, "font", 24)
    m.pinError.color = "0xF87171FF"
    m.pad = m.top.findNode("pad")
    useFocusRing(m.pad)
    keys = CreateObject("roSGNode", "ContentNode")
    for each k in ["1", "2", "3", "4", "5", "6", "7", "8", "9", "Cancel", "0", "Delete"]
        keys.appendChild(menuNode(k, k))
    end for
    m.pad.content = keys
    m.pad.observeField("itemSelected", "onPadKey")
    m.users = []
    req = { url: "https://plex.tv/api/home/users", headers: plexHeaders(appClientId(), m.global.userToken), parse: "xml", xmlTag: "User" }
    req.headers["Accept"] = "application/xml"
    startRequest(req, "onUsers")
end sub

sub focusDefault()
    if m.pin.visible then m.pad.setFocus(true) else m.grid.setFocus(true)
end sub

sub onUsers(event as object)
    r = event.getData()
    if not r.ok or r.items = invalid
        m.status.text = "Couldn't load Plex Home users (" + r.code.ToStr() + "). This account may not use Plex Home."
        return
    end if
    m.status.text = ""
    content = CreateObject("roSGNode", "ContentNode")
    for each u in r.items
        m.users.Push(u)
        n = content.createChild("ContentNode")
        n.title = strOr(u.title, strOr(u.username, "User"))
        n.addFields({ photo: strOr(u.thumb, ""), locked: strOr(u.protected, "0") = "1", current: false })
    end for
    m.grid.content = content
end sub

sub onUser()
    m.chosen = m.users[m.grid.itemSelected]
    if strOr(m.chosen.protected, "0") = "1"
        m.entered = ""
        m.pinError.text = ""
        m.pinTitle.text = "Enter PIN for " + strOr(m.chosen.title, "")
        showDots()
        m.pin.visible = true
        m.pad.setFocus(true)
    else
        switchTo("")
    end if
end sub

sub showDots()
    s = ""
    for i = 1 to 4
        if i <= Len(m.entered) then s = s + "* " else s = s + "_ "
    end for
    m.pinDots.text = s.Trim()
end sub

sub onPadKey()
    k = m.pad.content.getChild(m.pad.itemSelected).action
    if k = "Cancel"
        closePin()
    else if k = "Delete"
        if Len(m.entered) > 0 then m.entered = Left(m.entered, Len(m.entered) - 1)
        showDots()
    else if Len(m.entered) < 4
        m.entered = m.entered + k
        showDots()
        if Len(m.entered) = 4 then switchTo(m.entered)
    end if
end sub

sub closePin()
    m.pin.visible = false
    m.grid.setFocus(true)
end sub

sub switchTo(pin as string)
    url = "https://plex.tv/api/home/users/" + strOr(m.chosen.id, "") + "/switch"
    if pin <> "" then url = withQuery(url, [["pin", pin]])
    headers = plexHeaders(appClientId(), m.global.userToken)
    headers["Accept"] = "application/xml"
    m.pinError.text = "Checking…"
    startRequest({ url: url, method: "POST", headers: headers, parse: "xml" }, "onSwitched")
end sub

sub onSwitched(event as object)
    r = event.getData()
    token = invalid
    if r.ok and r.attrs <> invalid then token = r.attrs.authenticationToken
    if token = invalid or token = ""
        if m.pin.visible
            m.pinError.text = "Wrong PIN, try again."
            m.entered = ""
            showDots()
        else
            m.status.text = "Couldn't switch user (" + r.code.ToStr() + ")."
        end if
        return
    end if
    clearSaved()
    regWrite("userToken", token)
    m.global.userToken = token
    ' Same server, with this user's access.
    navigate({ to: "servers", serverId: currentServer().id })
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if press and key = "back" and m.pin.visible
        closePin()
        return true
    end if
    return false
end function
