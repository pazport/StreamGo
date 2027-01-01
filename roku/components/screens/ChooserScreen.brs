' Shown every time the channel starts: three tiles, Emby, Plex and Jellyfin, each with its name
' underneath and whether it's signed in. Left and right move, OK opens it. Starts on the one
' used last. The pictures are StreamGo's own, in each service's colours, not their logos.
sub start()
    t = currentTheme()
    addLogo(m.top, 140, 120)
    title = addLabel(m.top, "Which would you like to open?", 0, 300, 56, t.text, true)
    title.width = 1920
    title.horizAlign = "center"
    m.kinds = ["emby", "plex", "jellyfin"]
    names = ["Emby", "Plex", "Jellyfin"]
    m.tiles = []
    size = 240
    gap = 110
    left = Int((1920 - (3 * size + 2 * gap)) / 2)
    for i = 0 to 2
        x = left + i * (size + gap)
        g = CreateObject("roSGNode", "Group")
        g.translation = [x, 420]
        ' The focus ring behind the picture.
        ring = CreateObject("roSGNode", "Poster")
        ring.uri = themeImage(t, "focus.9.png")
        ring.translation = [-16, -16]
        ring.width = size + 32
        ring.height = size + 32
        ring.visible = false
        g.appendChild(ring)
        pic = CreateObject("roSGNode", "Poster")
        pic.uri = "pkg:/images/service_" + m.kinds[i] + ".png"
        pic.width = size
        pic.height = size
        g.appendChild(pic)
        g.scaleRotateCenter = [size / 2, size / 2]
        nameLabel = addLabel(g, names[i], 0, size + 30, 44, t.text, true)
        nameLabel.width = size
        nameLabel.horizAlign = "center"
        note = addLabel(g, signedInNote(m.kinds[i]), -40, size + 90, 26, t.muted)
        note.width = size + 80
        note.horizAlign = "center"
        m.top.appendChild(g)
        m.tiles.Push({ group: g, ring: ring })
    end for
    hint = addLabel(m.top, "You can switch later from your account picture on Home.", 0, 900, 28, t.muted)
    hint.width = 1920
    hint.horizAlign = "center"
    m.index = 1
    last = regRead("lastService", "plex")
    for i = 0 to 2
        if m.kinds[i] = last then m.index = i
    end for
    showFocus()
end sub

function signedInNote(kind as string) as string
    if kind = "plex"
        if m.global.userToken <> "" then return "Signed in"
        return "Sign in with a code"
    end if
    s = savedJfServer(kind)
    if s <> invalid then return strOr(s.name, "Signed in")
    return "Sign in with your server"
end function

sub showFocus()
    for i = 0 to 2
        on = (i = m.index)
        m.tiles[i].ring.visible = on
        if on then m.tiles[i].group.scale = [1.06, 1.06] else m.tiles[i].group.scale = [1, 1]
    end for
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "left" and m.index > 0
        m.index = m.index - 1
        showFocus()
        return true
    else if key = "right" and m.index < 2
        m.index = m.index + 1
        showFocus()
        return true
    else if key = "OK"
        navigate({ to: m.kinds[m.index] })
        return true
    end if
    return false
end function
