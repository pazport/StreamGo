' Theme picker on top; quality, user, server and sign out below.
sub start()
    t = currentTheme()
    addLabel(m.top, "Settings", 90, 60, 52, t.text, true)
    addLabel(m.top, "Theme", 90, 180, 32, t.text, true)
    m.themes = m.top.findNode("themes")
    useFocusRing(m.themes)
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
    if regRead("forceOriginal", "0") = "1" then label = "Original (always)"
    m.optionIds = ["quality", "original", "audio", "libraries", "news", "users", "servers", "signout"]
    texts = ["Quality: " + label, "Always play the original file: " + onOff("forceOriginal"), "Keep original audio: " + onOff("keepAudio"), "Library order", news, "Switch user", "Change server", "Sign out"]
    for each text in texts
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

function onOff(key as string) as string
    if regRead(key, "0") = "1" then return "On"
    return "Off"
end function

sub toggle(key as string)
    if regRead(key, "0") = "1" then regWrite(key, "0") else regWrite(key, "1")
end sub

sub onOption()
    i = m.options.itemSelected
    id = m.optionIds[i]
    if id = "quality"
        ' Next quality.
        idx = 0
        for j = 0 to m.qualities.Count() - 1
            if m.qualities[j][0] = m.global.quality then idx = j
        end for
        idx = (idx + 1) mod m.qualities.Count()
        m.global.quality = m.qualities[idx][0]
        regWrite("quality", m.global.quality.ToStr())
        ' Picking a lower quality means the original isn't forced any more.
        if m.global.quality > 0 then regWrite("forceOriginal", "0")
    else if id = "original"
        toggle("forceOriginal")
        if regRead("forceOriginal", "0") = "1"
            m.global.quality = 0
            regWrite("quality", "0")
        end if
    else if id = "audio"
        toggle("keepAudio")
    else if id = "libraries"
        navigate({ to: "libraryorder" })
    else if id = "news"
        navigate({ to: "whatsnew" })
    else if id = "users"
        navigate({ to: "users" })
    else if id = "servers"
        navigate({ to: "servers" })
    else if id = "signout"
        signOutNow()
    end if
    if id = "quality" or id = "original" or id = "audio"
        buildOptions()
        m.options.jumpToItem = i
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
