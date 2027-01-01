' Sign-in to a Jellyfin or Emby server: its address, a user name and a password, typed with the
' keyboard on the right. Up and down pick a line; OK (or right) types into it; Back or left
' returns to the lines. "Sign in" checks the server and signs in.
sub start()
    t = currentTheme()
    m.kind = strOr(m.top.params.kind, "jellyfin")
    m.service = "Jellyfin"
    if m.kind = "emby" then m.service = "Emby"
    pic = CreateObject("roSGNode", "Poster")
    pic.uri = "pkg:/images/service_" + m.kind + ".png"
    pic.translation = [100, 110]
    pic.width = 120
    pic.height = 120
    m.top.appendChild(pic)
    addLabel(m.top, "Sign in to your " + m.service + " server", 250, 140, 52, t.text, true)
    addLabel(m.top, "The address you'd type in a browser, e.g. 192.168.1.20 or https://media.example.com", 100, 270, 28, t.muted)
    addLabel(m.top, "Leave the port out and 8096 (the usual one) is used.", 100, 310, 28, t.muted)
    m.status = addLabel(m.top, "", 100, 900, 30, t.muted, false, 1720)
    m.values = [strOr(m.top.params.address, regRead("jf-addr-" + m.kind, "")), "", ""]
    m.labels = ["Address", "User", "Password"]
    m.list = m.top.findNode("fields")
    m.list.color = t.text
    m.list.focusedColor = t.onPrimary
    setFont(m.list, "font", 28)
    setFont(m.list, "focusedFont", 28, true)
    m.list.focusBitmapUri = themeImage(t, "btn_focus.9.png")
    m.list.observeField("itemSelected", "onSelected")
    m.list.observeField("itemFocused", "onFocused")
    m.keyboard = m.top.findNode("keyboard")
    m.keyboard.observeField("text", "onTyped")
    ' The keyboard against the right edge; the lines take the room left of it.
    kw = Int(m.keyboard.boundingRect().width)
    if kw < 600 or kw > 1500 then kw = 1100
    kx = 1920 - 70 - kw
    m.keyboard.translation = [kx, 380]
    m.list.itemSize = [kx - 100 - 40, 84]
    m.editing = 0
    m.busy = false
    showFields()
    ' Straight to the first empty line.
    first = 0
    if m.values[0] <> "" then first = 1
    m.list.jumpToItem = first
    editLine(first)
end sub

sub focusDefault()
    if m.list <> invalid then m.list.setFocus(true)
end sub

sub showFields()
    content = CreateObject("roSGNode", "ContentNode")
    for i = 0 to 2
        v = m.values[i]
        if i = 2 and v <> "" then v = String(Len(v), "•")
        if v = "" then v = "—"
        n = content.createChild("ContentNode")
        n.title = m.labels[i] + ":  " + v
    end for
    n = content.createChild("ContentNode")
    n.title = "Sign in"
    focused = m.list.itemFocused
    m.list.content = content
    if focused <> invalid and focused >= 0 then m.list.jumpToItem = focused
end sub

' The keyboard types into line [i].
sub editLine(i as integer)
    if i < 0 or i > 2 then return
    m.editing = i
    m.keyboard.textEditBox.secureMode = (i = 2)
    m.keyboard.text = m.values[i]
end sub

sub onFocused()
    editLine(m.list.itemFocused)
end sub

sub onSelected()
    i = m.list.itemSelected
    if i = 3
        signIn()
    else
        editLine(i)
        m.keyboard.setFocus(true)
    end if
end sub

sub onTyped()
    if m.values[m.editing] = m.keyboard.text then return
    m.values[m.editing] = m.keyboard.text
    showFields()
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if m.keyboard.isInFocusChain() and (key = "back" or key = "left")
        m.list.setFocus(true)
        return true
    end if
    if m.list.hasFocus() and key = "right"
        m.keyboard.setFocus(true)
        return true
    end if
    return false
end function

' ---- Signing in --------------------------------------------------------------------------------

sub signIn()
    if m.busy then return
    m.base = jfBase(m.values[0])
    if m.base = "" or m.values[1].Trim() = ""
        m.status.text = "Type the server's address and your user name first."
        return
    end if
    m.busy = true
    m.status.text = "Connecting to " + m.base + "…"
    startRequest({ url: m.base + "/System/Info/Public", headers: jfHeaders(appClientId()), parse: "json", timeout: 10000, quiet: true }, "onInfo")
end sub

sub onInfo(event as object)
    r = event.getData()
    if not r.ok or type(r.json) <> "roAssociativeArray" or r.json.Id = invalid
        m.busy = false
        if r.ok or r.code = 404
            m.status.text = "That address didn't answer like a " + m.service + " server. Check the address and port."
        else
            why = strOr(r.text, "")
            if why = "" then why = "no answer from " + m.base
            m.status.text = "Couldn't reach the server (" + why + "). Check the address and port, and that it's switched on."
        end if
        return
    end if
    m.info = r.json
    body = FormatJson({ "Username": m.values[1].Trim(), "Pw": m.values[2] })
    m.status.text = "Signing in…"
    startRequest({ url: m.base + "/Users/AuthenticateByName", method: "POST", body: body, headers: jsonHeaders(jfHeaders(appClientId())), parse: "json", timeout: 15000, quiet: true }, "onAuth")
end sub

function jsonHeaders(h as object) as object
    h["Content-Type"] = "application/json"
    return h
end function

sub onAuth(event as object)
    r = event.getData()
    m.busy = false
    if r.code = 401 or r.code = 403
        m.status.text = "The user name or password wasn't accepted."
        return
    end if
    if not r.ok or type(r.json) <> "roAssociativeArray" or strOr(r.json.AccessToken, "") = ""
        m.status.text = "Couldn't sign in (error " + r.code.ToStr() + ")."
        return
    end if
    user = r.json.User
    if type(user) <> "roAssociativeArray" then user = {}
    s = {
        kind: m.kind
        uri: m.base
        token: r.json.AccessToken
        userId: strOr(user.Id, "")
        userName: strOr(user.Name, m.values[1].Trim())
        name: strOr(m.info.ServerName, m.base)
        id: strOr(r.json.ServerId, strOr(m.info.Id, ""))
    }
    saveJfServer(s)
    regWrite("jf-addr-" + m.kind, m.base)
    navigate({ to: m.kind })
end sub
