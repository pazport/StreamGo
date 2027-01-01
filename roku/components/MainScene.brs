' Owns the global state and a stack of screens. Screens ask to move by setting their
' "navigate" field; Back pops the stack (and leaves the app from the first screen).
sub init()
    m.global.addFields({
        clientId: appClientId()
        userToken: regRead("userToken")
        server: {}
        theme: themeById(regRead("theme", "glass"))
        quality: Val(regRead("quality", "0"), 10)
        artFails: 0
        update: {}
        updateStatus: ""
        localBase: ""
        posterInfo: regRead("posterInfo", "1") = "1"
        errors: []
        knownServers: {}
        searchModes: {}
    })
    ' The server is set once a service is picked (see usePlex, useJf).
    refreshLocalBase()
    m.global.observeField("server", "refreshLocalBase")

    http = CreateObject("roSGNode", "HttpPool")
    http.control = "RUN"
    m.global.addFields({ http: http })

    art = CreateObject("roSGNode", "ArtTask")
    art.control = "RUN"
    m.global.addFields({ art: art })
    imgCache = CreateObject("roSGNode", "ImageCacheTask")
    imgCache.control = "RUN"
    m.global.addFields({ imgCache: imgCache })

    m.bg = m.top.findNode("bg")
    m.screens = m.top.findNode("screens")
    m.stack = []
    applyTheme()
    m.global.observeField("theme", "onThemeChanged")
    m.top.setFocus(true)
    ' Made here, not in the XML: it reads the theme, which only exists from this point.
    m.dialog = CreateObject("roSGNode", "WhatsNewDialog")
    m.dialog.visible = false
    m.top.appendChild(m.dialog)
    m.dialog.observeField("closed", "onDialogClosed")
    m.dialogQueue = []
    m.top.setCertificatesFile("common:/certs/ca-bundle.crt")
    m.top.initClientCertificates()
    startUp()
    showInstalledNotes()
    m.updateTimer = CreateObject("roSGNode", "Timer")
    m.updateTimer.repeat = true
    m.updateTimer.observeField("fire", "onUpdateTimer")
    restartUpdateTimer()
    if regRead("autoUpdate", "1") = "1" then checkForUpdate()
end sub

' "Check for updates automatically" every so often (Settings > Updates), as on Android.
sub restartUpdateTimer()
    m.updateTimer.control = "stop"
    every = Val(regRead("updateEvery", "3600"), 10)
    if every < 60 then every = 60
    m.updateTimer.duration = every
    if regRead("autoUpdate", "1") = "1" then m.updateTimer.control = "start"
end sub

sub onUpdateTimer()
    if regRead("autoUpdate", "1") = "1" then checkForUpdate()
end sub

' Whether a video is playing (update notices wait until it isn't).
function playing() as boolean
    if m.stack.Count() = 0 then return false
    return m.stack[m.stack.Count() - 1].subtype() = "PlayerScreen"
end function

' ---- Server address --------------------------------------------------------------------------

' On start, checks the saved server's addresses again and switches to a better one that answers:
' HTTPS when the server has it, or a new address after the server's IP changed. Keeps the saved
' address if nothing better answers.
sub refreshConnection()
    s = m.global.server
    if isJfServer(s) then return
    if m.global.userToken = "" or s.uri = invalid or s.id = invalid then return
    startRequest({ url: "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1", headers: plexHeaders(appClientId(), m.global.userToken), parse: "json" }, "onRefreshResources")
end sub

sub onRefreshResources(event as object)
    r = event.getData()
    if r = invalid or not r.ok or type(r.json) <> "roArray" then return
    for each res in r.json
        if strOr(res.clientIdentifier, "") = m.global.server.id and res.connections <> invalid
            conns = []
            for each c in res.connections
                conns.Push({ uri: c.uri, local: isTrue(c.local), relay: isTrue(c.relay), protocol: strOr(c.protocol, "") })
            end for
            m.refreshToken = strOr(res.accessToken, m.global.server.token)
            startRequest({ kind: "pickConnection", connections: conns, token: m.refreshToken, clientId: appClientId(), serverId: m.global.server.id }, "onRefreshPicked")
            return
        end if
    end for
end sub

sub onRefreshPicked(event as object)
    r = event.getData()
    s = m.global.server
    if r = invalid or not r.ok then return
    if r.uri = s.uri and strOr(r.localUri, "") = strOr(s.localUri, "") then return
    print "Server address: "; s.uri; " -> "; r.uri
    s.uri = r.uri
    s.localUri = strOr(r.localUri, "")
    s.token = m.refreshToken
    regWrite("server", FormatJson(s))
    m.global.server = s
end sub

' ---- What's new and updates (as in the Android app) ----------------------------------------

function bundledNotes() as dynamic
    return ParseJson(ReadAsciiFile("pkg:/whats_new.json"))
end function

' After an update: what changed since the version last opened.
sub showInstalledNotes()
    current = appVersionName()
    last = regRead("lastSeenVersion")
    regWrite("lastSeenVersion", current)
    if last = current then return
    all = bundledNotes()
    if last = ""
        ' A fresh install has nothing to show. Signed in already: updated from a version
        ' before this popup, so show this version's changes.
        if m.global.userToken = "" then return
        list = []
        for each r in notesSince(all, "0", current)
            if compareVersions(r.version, current) = 0 then list.Push(r)
        end for
    else
        list = notesSince(all, last, current)
    end if
    if list.Count() = 0 then return
    note = ""
    if list.Count() > 1 then note = "Including " + (list.Count() - 1).ToStr() + " earlier updates you skipped."
    openDialog({ heading: "What's new in v" + current, note: note, body: whatsNewText(list), showQr: false })
end sub

' Asks GitHub for the latest release. A Roku can't install it itself, so say how.
sub checkForUpdate()
    repo = CreateObject("roAppInfo").GetValue("update_repo")
    if repo = "" then return
    m.global.updateStatus = "Checking for updates…"
    startRequest({ url: "https://github.com/" + repo + "/releases/latest/download/version.json", parse: "json", timeout: 30000 }, "onUpdateInfo")
end sub

sub onUpdateInfo(event as object)
    r = event.getData()
    current = appVersionName()
    if r = invalid or r.json = invalid
        m.global.updateStatus = "Couldn't check for updates"
        return
    end if
    j = r.json
    latest = strOr(j.versionName, "")
    if compareVersions(latest, current) <= 0
        m.global.updateStatus = "Up to date (" + current + ")"
        return
    end if
    m.global.updateStatus = "Update available: v" + latest
    list = notesSince(j.rokuReleases, current, latest)
    body = whatsNewText(list)
    if body = "" then body = "No changes to the Roku channel itself in this one: updating keeps it on the same version as the Android app."
    note = "You have v" + current + ". To update, download the channel zip (scan the code, or go to pazport.github.io/StreamGo/r.zip) and upload it on your Roku's installer page, the same way you installed it."
    upd = { version: latest, heading: "Update available: v" + latest, note: note, body: body, showQr: true }
    m.global.update = upd
    if regRead("updateShown") <> latest and not playing()
        regWrite("updateShown", latest)
        openDialog(upd)
    end if
end sub

' Settings' "What's new": the update if there is one, else the recent changes.
sub showWhatsNew()
    upd = m.global.update
    if upd.version <> invalid
        openDialog(upd)
        return
    end if
    current = appVersionName()
    list = []
    for each r in notesSince(bundledNotes(), "0", current)
        if list.Count() < 5 then list.Push(r)
    end for
    body = whatsNewText(list)
    if body = "" then body = "No notes in this version."
    openDialog({ heading: "Recent updates", note: "You have v" + current + ", the latest version.", body: body, showQr: false })
end sub

sub openDialog(d as object)
    m.dialogQueue.Push(d)
    if not m.dialog.visible then nextDialog()
end sub

sub nextDialog()
    if m.dialogQueue.Count() = 0
        m.dialog.visible = false
        if m.stack.Count() > 0 then m.stack.Peek().takeFocus = true
        return
    end if
    d = m.dialogQueue.Shift()
    m.dialog.heading = d.heading
    m.dialog.note = d.note
    m.dialog.showQr = d.showQr
    m.dialog.body = d.body
    m.dialog.visible = true
    m.dialog.setFocus(true)
end sub

sub onDialogClosed()
    nextDialog()
end sub

' When the channel starts: straight into the service used last when it's signed in, else the
' choice. (Switch servers, in the account menu, shows the choice any time.)
sub startUp()
    last = regRead("lastService", "plex")
    if last = "plex"
        if m.global.userToken <> "" and savedPlexServer().uri <> invalid
            usePlex()
            return
        end if
    else if savedJfServer(last) <> invalid
        useJf(last)
        return
    end if
    goStart()
end sub

' Which service to open (Plex, Jellyfin or Emby).
sub goStart()
    resetTo("ChooserScreen", {})
end sub

' Plex: its saved server, or sign-in / choosing a server when there isn't one yet.
sub usePlex()
    regWrite("lastService", "plex")
    m.global.server = savedPlexServer()
    m.global.artFails = 0
    if m.global.userToken = ""
        resetTo("SignInScreen", {})
    else if m.global.server.uri = invalid
        resetTo("ServerScreen", {})
    else
        resetTo("HomeScreen", {})
        refreshConnection()
    end if
end sub

' Jellyfin or Emby: the server signed in to last time, or sign-in.
sub useJf(kind as string)
    regWrite("lastService", kind)
    s = savedJfServer(kind)
    if s = invalid
        push("JfSignInScreen", { kind: kind })
        return
    end if
    m.global.server = s
    m.global.artFails = 0
    resetTo("HomeScreen", {})
end sub

sub applyTheme()
    m.bg.uri = themeImage(m.global.theme, "bg.jpg")
    m.top.backgroundColor = m.global.theme.bg
    m.top.backgroundUri = ""
end sub

' Screens read the theme when they're built, so rebuild: Home, then Settings again. Not
' straight away: the theme is set from the Settings screen's own handler, and a Roku can close
' the channel when a screen is taken down while its code is still running. A moment later it
' has finished.
sub onThemeChanged()
    applyTheme()
    if m.themeTimer = invalid
        m.themeTimer = CreateObject("roSGNode", "Timer")
        m.themeTimer.duration = 0.1
        m.themeTimer.repeat = false
        m.themeTimer.observeField("fire", "rebuildForTheme")
        m.top.appendChild(m.themeTimer)
    end if
    m.themeTimer.control = "start"
end sub

sub rebuildForTheme()
    resetTo("HomeScreen", {})
    push("SettingsScreen", { themes: true })
end sub

function push(name as string, params as object) as object
    node = CreateObject("roSGNode", name)
    if node = invalid then return invalid
    if m.stack.Count() > 0 then m.stack.Peek().visible = false
    node.observeField("navigate", "onNavigate")
    node.params = params
    m.screens.appendChild(node)
    m.stack.Push(node)
    node.takeFocus = true
    return node
end function

sub pop()
    if m.stack.Count() = 0 then return
    top = m.stack.Pop()
    top.closing = true
    m.screens.removeChild(top)
    if m.stack.Count() = 0
        m.top.exitApp = true
        return
    end if
    prev = m.stack.Peek()
    prev.visible = true
    prev.refresh = true
    prev.takeFocus = true
end sub

sub resetTo(name as string, params as object)
    while m.stack.Count() > 0
        n = m.stack.Pop()
        n.closing = true
        m.screens.removeChild(n)
    end while
    push(name, params)
end sub

sub onNavigate(event as object)
    nav = event.getData()
    if nav = invalid or nav.to = invalid then return
    target = nav.to
    if target = "back"
        pop()
    else if target = "start" or target = "choose"
        goStart()
    else if target = "plex"
        usePlex()
    else if target = "jellyfin" or target = "emby"
        useJf(target)
    else if target = "jfsignin"
        push("JfSignInScreen", nav)
    else if target = "home"
        resetTo("HomeScreen", {})
    else if target = "signin"
        resetTo("SignInScreen", {})
    else if target = "servers"
        resetTo("ServerScreen", nav)
    else if target = "details"
        push("DetailsScreen", nav)
    else if target = "whatsnew"
        showWhatsNew()
    else if target = "checkupdate"
        checkForUpdate()
    else if target = "updatetimer"
        restartUpdateTimer()
    else if target = "person"
        push("PersonScreen", nav)
    else if target = "collection"
        push("CollectionScreen", nav)
    else if target = "library"
        push("LibraryScreen", nav)
    else if target = "player"
        push("PlayerScreen", nav)
    else if target = "search"
        push("SearchScreen", nav)
    else if target = "settings"
        push("SettingsScreen", nav)
    else if target = "users"
        push("UsersScreen", nav)
    else if target = "libraryorder"
        push("LibraryOrderScreen", nav)
    end if
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "back"
        if m.stack.Count() > 1
            pop()
            return true
        end if
        return false ' leaves the app
    end if
    return false
end function
