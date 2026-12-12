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
    })
    saved = regRead("server")
    if saved <> ""
        s = ParseJson(saved)
        if s <> invalid then m.global.server = s
    end if

    art = CreateObject("roSGNode", "ArtTask")
    art.control = "RUN"
    m.global.addFields({ art: art })

    m.bg = m.top.findNode("bg")
    m.screens = m.top.findNode("screens")
    m.stack = []
    applyTheme()
    m.global.observeField("theme", "onThemeChanged")
    m.top.setFocus(true)
    goStart()
end sub

sub goStart()
    if m.global.userToken = ""
        resetTo("SignInScreen", {})
    else if m.global.server.uri = invalid
        resetTo("ServerScreen", {})
    else
        resetTo("HomeScreen", {})
    end if
end sub

sub applyTheme()
    m.bg.uri = themeImage(m.global.theme, "bg.jpg")
    m.top.backgroundColor = m.global.theme.bg
    m.top.backgroundUri = ""
end sub

' Screens read the theme when they're built, so rebuild: Home, then Settings again.
sub onThemeChanged()
    applyTheme()
    resetTo("HomeScreen", {})
    push("SettingsScreen", {})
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
    else if target = "start"
        goStart()
    else if target = "home"
        resetTo("HomeScreen", {})
    else if target = "signin"
        resetTo("SignInScreen", {})
    else if target = "servers"
        resetTo("ServerScreen", nav)
    else if target = "details"
        push("DetailsScreen", nav)
    else if target = "person"
        push("PersonScreen", nav)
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
