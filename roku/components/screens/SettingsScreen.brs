' Theme picker on top; quality, user, server and sign out below.
sub start()
    t = currentTheme()
    addLabel(m.top, "Settings", 90, 60, 52, t.text, true)
    addLabel(m.top, "Theme", 90, 180, 32, t.text, true)
    m.themes = m.top.findNode("themes")
    content = CreateObject("roSGNode", "ContentNode")
    for each th in allThemes()
        n = content.createChild("ContentNode")
        n.addFields({ themeId: th.id, desc: th.desc, current: th.id = t.id })
        n.title = th.name
    end for
    m.themes.content = content
    m.themes.observeField("itemSelected", "onTheme")

    m.options = m.top.findNode("options")
    m.options.color = t.text
    m.options.focusedColor = t.onPrimary
    setFont(m.options, "font", 32)
    setFont(m.options, "focusedFont", 32, true)
    m.options.focusBitmapUri = themeImage(t, "btn_focus.9.png")
    m.options.observeField("itemSelected", "onOption")
    m.qualities = [[0, "Original (play the file directly)"], [20000, "20 Mbps"], [12000, "12 Mbps"], [8000, "8 Mbps"], [4000, "4 Mbps"], [2000, "2 Mbps"]]
    buildOptions()
    addLabel(m.top, "FlixGoPlxy " + appVersionName() + " for Roku  ·  Server: " + currentServer().name, 90, 1000, 24, t.muted)
    m.focusThemes = true
end sub

sub buildOptions()
    label = "Original"
    for each q in m.qualities
        if q[0] = m.global.quality then label = q[1]
    end for
    content = CreateObject("roSGNode", "ContentNode")
    news = "What's new"
    if m.global.update.version <> invalid then news = "Update available: v" + m.global.update.version
    for each text in ["Quality: " + label, news, "Switch user", "Change server", "Sign out"]
        n = content.createChild("ContentNode")
        n.title = text
    end for
    m.options.content = content
end sub

sub focusDefault()
    if m.focusThemes then m.themes.setFocus(true) else m.options.setFocus(true)
end sub

sub onTheme()
    th = allThemes()[m.themes.itemSelected]
    regWrite("theme", th.id)
    m.global.theme = th ' MainScene rebuilds the screens in the new theme
end sub

sub onOption()
    i = m.options.itemSelected
    if i = 0
        ' Next quality.
        idx = 0
        for j = 0 to m.qualities.Count() - 1
            if m.qualities[j][0] = m.global.quality then idx = j
        end for
        idx = (idx + 1) mod m.qualities.Count()
        m.global.quality = m.qualities[idx][0]
        regWrite("quality", m.global.quality.ToStr())
        buildOptions()
        m.options.jumpToItem = 0
    else if i = 1
        navigate({ to: "whatsnew" })
    else if i = 2
        navigate({ to: "users" })
    else if i = 3
        navigate({ to: "servers" })
    else if i = 4
        clearSaved()
        regDelete("userToken")
        regDelete("server")
        m.global.userToken = ""
        m.global.server = {}
        navigate({ to: "signin" })
    end if
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "down" and m.focusThemes
        m.focusThemes = false
        m.options.setFocus(true)
        return true
    else if key = "up" and not m.focusThemes
        m.focusThemes = true
        m.themes.setFocus(true)
        return true
    end if
    return false
end function
