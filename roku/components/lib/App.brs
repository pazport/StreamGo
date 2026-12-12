' App state on top of the global node: saved settings, the current server and theme.

function reg() as object
    return CreateObject("roRegistrySection", "flixgoplxy")
end function

function regRead(key as string, fallback = "" as string) as string
    s = reg()
    if s.Exists(key) then return s.Read(key)
    return fallback
end function

sub regWrite(key as string, value as string)
    s = reg()
    s.Write(key, value)
    s.Flush()
end sub

sub regDelete(key as string)
    s = reg()
    s.Delete(key)
    s.Flush()
end sub

function appClientId() as string
    id = regRead("clientId")
    if id = ""
        id = CreateObject("roDeviceInfo").GetRandomUUID()
        regWrite("clientId", id)
    end if
    return id
end function

function currentTheme() as object
    return m.global.theme
end function

function currentServer() as object
    return m.global.server
end function

function serverHeaders() as object
    return plexHeaders(appClientId(), m.global.server.token)
end function

' GET a server path, e.g. "/library/sections". Returns the request for HttpTask.
function serverRequest(path as string, extra = invalid as dynamic) as object
    s = m.global.server
    url = s.uri + path
    if extra <> invalid then url = withQuery(url, extra)
    return { url: url, headers: plexHeaders(appClientId(), s.token), parse: "json" }
end function

' Starts an HttpTask for [req] and calls [callback] (a function name in this component)
' with the response field. Tasks are kept in m.tasks until they answer.
function startRequest(req as object, callback as string) as object
    if m.tasks = invalid then m.tasks = {}
    t = CreateObject("roSGNode", "HttpTask")
    t.request = req
    t.observeField("response", callback)
    t.observeField("response", "forgetTask")
    if m.taskSeq = invalid then m.taskSeq = 0
    m.taskSeq = m.taskSeq + 1
    m.tasks["t" + m.taskSeq.ToStr()] = t
    t.control = "RUN"
    return t
end function

sub forgetTask(event as object)
    t = event.getRoSGNode()
    for each k in m.tasks
        if m.tasks[k].isSameNode(t)
            m.tasks.Delete(k)
            exit for
        end if
    end for
end sub

' Items of a Plex MediaContainer response, or [].
function metadataOf(resp as object) as object
    if resp = invalid or resp.json = invalid or resp.json.MediaContainer = invalid then return []
    md = resp.json.MediaContainer.Metadata
    if md = invalid then return []
    return md
end function

function directoriesOf(resp as object) as object
    if resp = invalid or resp.json = invalid or resp.json.MediaContainer = invalid then return []
    d = resp.json.MediaContainer.Directory
    if d = invalid then return []
    return d
end function

function hubsOf(resp as object) as object
    if resp = invalid or resp.json = invalid or resp.json.MediaContainer = invalid then return []
    h = resp.json.MediaContainer.Hub
    if h = invalid then return []
    return h
end function

' Asks the parent screen stack to go somewhere: { to: "details", ratingKey: "1" } etc.
sub navigate(where as object)
    m.top.navigate = where
end sub

' Sets a font field (font, focusedFont, rowLabelFont...) of [node] to the system font at
' [size]. A named system font resized, as Roku documents: a Font node pointing at
' "font:SystemFontFile" works on Roku devices but shows no text in emulators.
sub setFont(node as object, field as string, size as integer, bold = false as boolean)
    nm = "font:MediumSystemFont"
    if bold then nm = "font:MediumBoldSystemFont"
    ' Plain assignment (not setField), which turns the name into a Font node on every Roku.
    if field = "focusedFont"
        node.focusedFont = nm
        f = node.focusedFont
    else if field = "rowLabelFont"
        node.rowLabelFont = nm
        f = node.rowLabelFont
    else
        node.font = nm
        f = node.font
    end if
    if type(f) = "roSGNode" then f.size = size
end sub

' Lets a Poster or Video load from HTTPS addresses (a server on its own domain or plex.direct).
sub allowHttps(node as object)
    node.setCertificatesFile("common:/certs/ca-bundle.crt")
    node.initClientCertificates()
end sub
