' Settings, laid out as in the Android app: one scrolling column with Appearance, Playback,
' Library order, Server and Updates. Up / Down move between rows, Left / Right between choices,
' OK changes the setting.
sub start()
    t = currentTheme()
    m.t = t
    addLabel(m.top, "Settings", 130, 50, 52, t.text, true)
    m.content = m.top.findNode("content")
    ' Holds the focus for every row but the themes; its keys reach onKeyEvent below.
    m.keys = m.top.findNode("keys")
    m.qualities = [[0, "Original"], [20000, "20 Mbps"], [12000, "12 Mbps"], [8000, "8 Mbps"], [4000, "4 Mbps"], [2000, "2 Mbps"]]
    m.intervals = [[900, "15 minutes"], [3600, "1 hour"], [21600, "6 hours"], [86400, "1 day"]]
    m.cur = -1
    build("")
    m.global.observeFieldScoped("updateStatus", "onUpdateStatus")
end sub

' Lays out every row; focuses the row [focusId] (or the first).
sub build(focusId as string)
    t = m.t
    m.content.removeChildrenIndex(m.content.getChildCount(), 0)
    m.x0 = 0
    m.width = 1660
    m.y = 0
    m.rows = []
    m.cur = -1

    addHeading("Appearance")
    addThemes()
    addSwitch("posterInfo", "Descriptions on posters", "Shows the year, age rating, length, score and plot over a poster when you stay on it for a moment.")

    addHeading("Playback")
    addChips("quality", "Quality", m.qualities, "Original plays the file directly. Lower settings ask the server to convert it to that bitrate. You can still change it for one video from the player's settings.")
    addSwitch("forceOriginal", "Always play the original file", "Never ask the server to convert, even if this Roku has trouble with the file. If it can't be played here, you get a message instead.")
    addSwitch("quickStart", "Quick start", "Big files that aren't MP4 (such as MKV) start in seconds: the server repackages them as it sends them, with the picture and sound unchanged. Jumping far ahead can take a moment longer. Turn off to always open the original file.")
    addSwitch("convertTooBig", "4K this Roku can't play: convert to 1080p", "When this Roku can't play a 4K file, the server sends it in 1080p, even with ""Always play the original file"" on. Everything else still plays as the original.")
    addSwitch("keepAudio", "Keep original audio", "When the server converts the video (a lower quality, or a file this Roku can't play), the audio is copied exactly as it is, so Dolby, DTS and Atmos stay intact.")
    addSwitch("localStream", "Use your local network", "When this Roku is on the same network as the server, videos, pictures and information come straight from the server's local address instead of going out to your domain and back, so everything loads and starts much faster. If that address doesn't work, the usual one is used.")

    addHeading("Library order")
    addButton("libraries", "Change library order", "The order of your libraries in the Browse row on the home screen.")

    addHeading("Server")
    srv = currentServer()
    addInfo(strOr(srv.name, "—"), t.text, 30)
    addInfo(strOr(srv.uri, ""), t.muted, 24)
    addButton("servers", "Change server", "")
    addButton("signout", "Sign out", "")

    addHeading("Updates")
    addSwitch("autoUpdate", "Check for updates automatically", "Checks while the channel is open. An update notice never interrupts a video.")
    addChips("updateEvery", "Check every", m.intervals, "")
    m.statusLabel = addInfo(updateStatusText(), t.text, 26)
    addButton("checknow", "Check for updates now", "A Roku can't install updates by itself: run the Roku updater on your PC, or upload StreamGo-Roku.zip on the Roku's installer page.")
    news = "What's new"
    if m.global.update <> invalid and m.global.update.version <> invalid then news = "Update available: v" + m.global.update.version
    addButton("news", news, "")

    addHeading("Recent errors")
    errors = m.global.errors
    if type(errors) <> "roArray" then errors = []
    if errors.Count() = 0
        addInfo("None", t.muted, 24)
    else
        addInfo("If something isn't loading, these say why. Take a photo of this if you need help.", t.muted, 24)
        n = 0
        for each e in errors
            if n < 15
                addInfo(strOr(e.time, "") + "  " + strOr(e.what, ""), t.text, 24)
                addInfo(strOr(e.detail, ""), t.muted, 22)
            end if
            n = n + 1
        end for
        addButton("clearerrors", "Clear", "")
    end if
    addInfo("StreamGo " + appVersionName() + " for Roku", t.muted, 24)
    m.y = m.y + 40

    m.focusables = []
    first = 0
    for i = 0 to m.rows.Count() - 1
        if m.rows[i].kind <> "info"
            if m.rows[i].id = focusId then first = m.focusables.Count()
            m.focusables.Push(i)
        end if
    end for
    updateValues()
    setCurrent(first)
end sub

function updateStatusText() as string
    st = strOr(m.global.updateStatus, "")
    if st = "" then st = "Version " + appVersionName()
    return st
end function

sub onUpdateStatus()
    if m.statusLabel <> invalid then m.statusLabel.text = updateStatusText()
end sub

sub focusDefault()
    setCurrent(m.cur)
end sub

' ---- Rows ----------------------------------------------------------------------------------

function newRow(kind as string, id as string, height as integer) as object
    g = CreateObject("roSGNode", "Group")
    g.translation = [130 + m.x0, 150 + m.y]
    m.content.appendChild(g)
    row = { kind: kind, id: id, group: g, y: m.y, height: height }
    m.rows.Push(row)
    m.y = m.y + height
    return row
end function

sub addHeading(text as string)
    m.y = m.y + 30
    row = newRow("info", "", 64)
    addLabel(row.group, text, 0, 0, 40, m.t.text, true)
end sub

function addInfo(text as string, color as string, size as integer) as object
    row = newRow("info", "", size + 18)
    return addLabel(row.group, text, 24, 0, size, color, false, m.width - 48)
end function

' The highlight behind a focused row.
function addRowBg(row as object) as object
    bg = CreateObject("roSGNode", "Poster")
    bg.uri = themeImage(m.t, "btn_focus.9.png")
    bg.width = m.width
    bg.height = row.height - 8
    bg.visible = false
    row.group.appendChild(bg)
    return bg
end function

' A row's title and (optional) explanation; returns the height they need.
function addTexts(row as object, title as string, help as string, rightSpace as integer) as integer
    row.title = addLabel(row.group, title, 24, 16, 32, m.t.text, true)
    h = 64
    if help <> ""
        row.help = addLabel(row.group, help, 24, 62, 24, m.t.muted, false, m.width - 48 - rightSpace)
        row.help.wrap = true
        row.help.maxLines = 3
        lines = Int(Len(help) / 95) + 1
        if lines > 3 then lines = 3
        h = 66 + lines * 32
    end if
    return h + 14
end function

sub finishRow(row as object, height as integer)
    m.y = m.y - row.height + height
    row.height = height
    row.bg.height = height - 8
end sub

sub addSwitch(id as string, title as string, help as string)
    row = newRow("switch", id, 80)
    row.bg = addRowBg(row)
    h = addTexts(row, title, help, 160)
    finishRow(row, h)
    row.track = addRect(row.group, m.width - 130, 18, 96, 44, m.t.surfaceHigh)
    row.knob = CreateObject("roSGNode", "Poster")
    row.knob.uri = "pkg:/images/player/circle.png"
    row.knob.width = 36
    row.knob.height = 36
    row.knob.blendColor = "0xFFFFFFFF"
    row.group.appendChild(row.knob)
end sub

sub addButton(id as string, title as string, help as string)
    row = newRow("button", id, 80)
    row.bg = addRowBg(row)
    h = addTexts(row, title, help, 0)
    finishRow(row, h)
end sub

sub addChips(id as string, title as string, options as object, help as string)
    row = newRow("chips", id, 80)
    row.options = options
    row.bg = addRowBg(row)
    row.title = addLabel(row.group, title, 24, 16, 32, m.t.text, true)
    row.chips = []
    x = 24
    for each q in options
        c = CreateObject("roSGNode", "Poster")
        c.translation = [x, 66]
        c.width = 190
        c.height = 60
        row.group.appendChild(c)
        l = CreateObject("roSGNode", "Label")
        l.width = 190
        l.height = 60
        l.horizAlign = "center"
        l.vertAlign = "center"
        setFont(l, "font", 26, true)
        c.appendChild(l)
        l.text = q[1]
        row.chips.Push({ poster: c, label: l })
        x = x + 206
    end for
    row.chip = 0
    if help = ""
        finishRow(row, 150)
        return
    end if
    row.help = addLabel(row.group, help, 24, 142, 24, m.t.muted, false, m.width - 48)
    row.help.wrap = true
    row.help.maxLines = 2
    finishRow(row, 230)
end sub

sub addThemes()
    row = newRow("themes", "themes", 290)
    m.themes = CreateObject("roSGNode", "MarkupGrid")
    m.themes.itemComponentName = "ThemeItem"
    m.themes.numColumns = 5
    m.themes.numRows = 1
    m.themes.itemSize = [300, 260]
    m.themes.itemSpacing = [40, 0]
    m.themes.drawFocusFeedback = false
    row.group.appendChild(m.themes)
    useFocusRing(m.themes)
    content = CreateObject("roSGNode", "ContentNode")
    for each th in allThemes()
        n = content.createChild("ContentNode")
        n.addFields({ themeId: th.id, desc: th.desc, current: th.id = m.t.id })
        n.title = th.name
    end for
    m.themes.content = content
    m.themes.observeField("itemSelected", "onTheme")
end sub

' ---- Values --------------------------------------------------------------------------------

function settingOn(key as string) as boolean
    def = "0"
    if key = "localStream" or key = "autoUpdate" or key = "posterInfo" or key = "convertTooBig" or key = "quickStart" then def = "1"
    return regRead(key, def) = "1"
end function

' Which of a chips row's options is chosen now.
function chosenChip(row as object) as integer
    if row.id = "quality"
        if settingOn("forceOriginal") then return 0
        value = m.global.quality
    else
        value = Val(regRead("updateEvery", "3600"), 10)
    end if
    for i = 0 to row.options.Count() - 1
        if row.options[i][0] = value then return i
    end for
    return 0
end function

sub updateValues()
    forced = settingOn("forceOriginal")
    for each row in m.rows
        if row.kind = "switch"
            isOn = settingOn(row.id)
            focusedRow = m.cur >= 0 and m.rows[m.focusables[m.cur]].id = row.id
            if focusedRow
                ' On the highlight (which is the accent colour): a dark track, a dim knob when off.
                if isOn then row.track.color = "0x00000088" else row.track.color = "0x00000040"
                if isOn then row.knob.blendColor = "0xFFFFFFFF" else row.knob.blendColor = "0xFFFFFFA0"
            else
                if isOn then row.track.color = m.t.primary else row.track.color = withAlpha(m.t.muted, 110)
                row.knob.blendColor = "0xFFFFFFFF"
            end if
            if isOn then row.knob.translation = [m.width - 130 + 56, 22] else row.knob.translation = [m.width - 130 + 4, 22]
        else if row.kind = "chips"
            chosen = chosenChip(row)
            dimmed = (row.id = "quality" and forced) or (row.id = "updateEvery" and not settingOn("autoUpdate"))
            for i = 0 to row.chips.Count() - 1
                c = row.chips[i]
                selected = i = chosen
                focused = m.cur >= 0 and m.rows[m.focusables[m.cur]].id = row.id and row.chip = i
                if focused
                    c.poster.uri = themeImage(m.t, "btn_focus.9.png")
                    c.label.color = m.t.onPrimary
                else if selected
                    c.poster.uri = themeImage(m.t, "btn2_focus.9.png")
                    c.label.color = m.t.primary
                else
                    c.poster.uri = themeImage(m.t, "btn2.9.png")
                    c.label.color = m.t.text
                end if
                if dimmed and not selected then c.poster.opacity = 0.45 else c.poster.opacity = 1
            end for
        end if
    end for
end sub

' ---- Focus ---------------------------------------------------------------------------------

sub setCurrent(i as integer)
    if i < 0 then i = 0
    if i > m.focusables.Count() - 1 then i = m.focusables.Count() - 1
    if m.cur >= 0 then highlight(m.rows[m.focusables[m.cur]], false)
    m.cur = i
    row = m.rows[m.focusables[i]]
    highlight(row, true)
    if row.kind = "themes"
        m.themes.setFocus(true)
    else
        m.themes.setFocus(false)
        m.keys.setFocus(true)
    end if
    ' Keep the row on screen, with the heading above it showing.
    if row.kind = "chips" then row.chip = chosenChip(row)
    shift = m.content.translation[1]
    if row.y + shift < 80 then shift = 80 - row.y
    ' The last row also brings what's under it (the version) into view.
    bottom = row.y + row.height
    if i = m.focusables.Count() - 1 then bottom = m.y
    if bottom + shift > 900 then shift = 900 - bottom
    if shift > 0 or i = 0 then shift = 0
    m.content.translation = [0, shift]
    updateValues()
end sub

sub highlight(row as object, lit as boolean)
    if row.kind = "themes" then return
    row.bg.visible = lit and row.kind <> "chips"
    color = m.t.text
    muted = m.t.muted
    if lit and row.kind <> "chips"
        color = m.t.onPrimary
        muted = withAlpha(m.t.onPrimary, 210)
    else if lit
        color = m.t.primary
    end if
    row.title.color = color
    if row.help <> invalid then row.help.color = muted
end sub

' ---- Actions -------------------------------------------------------------------------------

sub onTheme()
    th = allThemes()[m.themes.itemSelected]
    regWrite("theme", th.id)
    m.global.theme = th ' MainScene rebuilds the screens in the new theme
end sub

sub activate(row as object)
    id = row.id
    if row.kind = "switch"
        if settingOn(id) then regWrite(id, "0") else regWrite(id, "1")
        if id = "forceOriginal" and settingOn(id)
            m.global.quality = 0
            regWrite("quality", "0")
        end if
    else if row.kind = "chips" and id = "updateEvery"
        regWrite("updateEvery", row.options[row.chip][0].ToStr())
        navigate({ to: "updatetimer" })
    else if row.kind = "chips"
        q = m.qualities[row.chip][0]
        m.global.quality = q
        regWrite("quality", q.ToStr())
        ' Picking a lower quality means the original isn't forced any more.
        if q > 0 then regWrite("forceOriginal", "0")
    else if id = "libraries"
        navigate({ to: "libraryorder" })
    else if id = "news"
        navigate({ to: "whatsnew" })
    else if id = "servers"
        navigate({ to: "servers" })
    else if id = "signout"
        signOutNow()
    else if id = "checknow"
        navigate({ to: "checkupdate" })
    else if id = "clearerrors"
        m.global.errors = []
        build("")
        return
    end if
    if id = "autoUpdate" then navigate({ to: "updatetimer" })
    if id = "localStream" then refreshLocalBase()
    if id = "posterInfo" then m.global.posterInfo = settingOn("posterInfo")
    updateValues()
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press or m.cur < 0 then return false
    row = m.rows[m.focusables[m.cur]]
    if key = "down"
        if m.cur < m.focusables.Count() - 1 then setCurrent(m.cur + 1)
        return true
    else if key = "up"
        if m.cur > 0 then setCurrent(m.cur - 1)
        return true
    else if row.kind = "themes"
        return false
    else if key = "left" and row.kind = "chips"
        if row.chip > 0 then row.chip = row.chip - 1
        updateValues()
        return true
    else if key = "right" and row.kind = "chips"
        if row.chip < row.chips.Count() - 1 then row.chip = row.chip + 1
        updateValues()
        return true
    else if key = "OK"
        activate(row)
        return true
    end if
    return false
end function
