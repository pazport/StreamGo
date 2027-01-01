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

' The server as pictures and information are fetched from: its local-network address when this
' Roku found one that answers and "Use your local network" is on (see refreshLocalBase), as
' that's much quicker than going out to your domain and back; otherwise the usual address.
function mediaServer() as object
    s = m.global.server
    base = m.global.localBase
    if base = invalid or base = "" then return s
    return { uri: base, token: s.token, name: s.name, id: s.id, kind: s.kind, userId: s.userId }
end function

' Works out localBase from the server and the setting. Called when either changes.
sub refreshLocalBase()
    s = m.global.server
    base = ""
    if s <> invalid and regRead("localStream", "1") = "1"
        addr = strOr(s.localUri, "")
        if addr <> "" and addr <> strOr(s.uri, "") then base = addr
    end if
    m.global.localBase = base
end sub

function serverHeaders() as object
    return plexHeaders(appClientId(), m.global.server.token)
end function

' GET a server path, e.g. "/library/sections". Returns the request for HttpTask.
function serverRequest(path as string, extra = invalid as dynamic) as object
    s = m.global.server
    if isJfServer(s) then return jfRequest(s, path, extra)
    url = s.uri + path
    if extra <> invalid then url = withQuery(url, extra)
    req = { url: url, headers: plexHeaders(appClientId(), s.token), parse: "json" }
    ' Over the local network when possible; the usual address if that doesn't answer.
    base = m.global.localBase
    if base <> invalid and base <> ""
        req.fallbackUrl = url
        req.url = base + Mid(url, Len(s.uri) + 1)
    end if
    return req
end function

' A Plex-style request to a Jellyfin or Emby server [s]: HttpTask answers it with jfAnswer
' (Jellyfin.brs), in Plex's shape.
function jfRequest(s as object, path as string, extra = invalid as dynamic) as object
    full = path
    if extra <> invalid then full = withQuery(path, extra)
    return { kind: "jf", jfPath: full, url: s.uri + full, parse: "json", jf: { base: s.uri, token: strOr(s.token, ""), userId: strOr(s.userId, ""), clientId: appClientId() } }
end function

' The same for any server, the selected one or not (search asks every server).
function serverRequestFor(s as object, path as string, extra = invalid as dynamic) as object
    if isJfServer(s) then return jfRequest(s, path, extra)
    url = s.uri + path
    if extra <> invalid then url = withQuery(url, extra)
    return { url: url, headers: plexHeaders(appClientId(), s.token), parse: "json" }
end function

' Where playback is, for "Continue watching": Plex's timeline, or the same said to Jellyfin/Emby.
function timelineRequest(ratingKey as string, state as string, timeMs as integer, durationMs as integer) as object
    s = m.global.server
    if isJfServer(s) then return jfRequest(s, "/:/timeline", [["ratingKey", ratingKey], ["state", state], ["time", timeMs], ["duration", durationMs]])
    return { url: timelineUrl(s, ratingKey, state, timeMs, durationMs), headers: serverHeaders() }
end function

' ---- Which service (Plex, Jellyfin, Emby) -----------------------------------------------------
' Each is signed in to on its own: Plex as before (userToken, server), Jellyfin and Emby each as
' one server in "jf-jellyfin" / "jf-emby". The channel asks which to open every time it starts.

' "Plex", "Jellyfin" or "Emby", for the server [s].
function serviceName(s as dynamic) as string
    if type(s) = "roAssociativeArray"
        if strOr(s.kind, "") = "jellyfin" then return "Jellyfin"
        if strOr(s.kind, "") = "emby" then return "Emby"
    end if
    return "Plex"
end function

function savedJfServer(kind as string) as dynamic
    text = regRead("jf-" + kind)
    if text = "" then return invalid
    s = ParseJson(text)
    if type(s) <> "roAssociativeArray" or strOr(s.token, "") = "" then return invalid
    s.kind = kind
    return s
end function

sub saveJfServer(s as object)
    regWrite("jf-" + s.kind, FormatJson(s))
end sub

' The Plex server saved on this Roku, or {}.
function savedPlexServer() as object
    saved = regRead("server")
    if saved <> ""
        s = ParseJson(saved)
        if type(s) = "roAssociativeArray" then return s
    end if
    return {}
end function

' Starts an HttpTask for [req] and calls [callback] (a function name in this component)
' with the response field. Tasks are kept in m.tasks until they answer.
function startRequest(req as object, callback as string) as object
    if m.tasks = invalid then m.tasks = {}
    ' Ordinary requests go to the shared pool (one thread, connections reused).
    pool = invalid
    if m.global <> invalid and m.global.hasField("http") then pool = m.global.http
    if pool <> invalid and pool.ready = true and strOr(req.kind, "") = ""
        n = CreateObject("roSGNode", "HttpReq")
        n.request = req
        n.observeField("response", callback)
        n.observeField("response", "forgetTask")
        if m.taskSeq = invalid then m.taskSeq = 0
        m.taskSeq = m.taskSeq + 1
        m.tasks["t" + m.taskSeq.ToStr()] = n
        pool.submit = { node: n }
        return n
    end if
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

' ---- Saved answers and artwork --------------------------------------------------------------
' Screens show the answer saved last time straight away while they ask the server again, and
' posters load from the Roku's own storage once seen. Kept in cachefs:, which the Roku may
' clear when it needs room; limits are applied by ImageCacheTask. Cleared on sign-out and when
' switching user.

function md5Of(text as string) as string
    ba = CreateObject("roByteArray")
    ba.FromAsciiString(text)
    d = CreateObject("roEVPDigest")
    d.Setup("md5")
    return d.Process(ba)
end function

' Per server and per user, so they never mix.
function savedPath(name as string) as string
    s = m.global.server
    user = strOr(m.global.userToken, "")
    if isJfServer(s) then user = strOr(s.userId, "") + strOr(s.token, "")
    who = strOr(s.id, strOr(s.uri, "")) + "|" + md5Of(user)
    return "cachefs:/list-" + md5Of(who + "|" + name) + ".json"
end function

function readSaved(name as string) as dynamic
    ' A missing file reads as "". (No roFileSystem here: a real Roku allows it only in tasks.)
    text = ReadAsciiFile(savedPath(name))
    if text = "" then return invalid
    return ParseJson(text)
end function

' Written by the cache task, which does all the writing to cachefs:.
sub writeSaved(name as string, value as dynamic)
    if m.global.imgCache <> invalid then m.global.imgCache.request = { write: savedPath(name), text: FormatJson(value) }
end sub

' Forgets saved answers and artwork (done by the cache task, off the screen's thread).
sub clearSaved()
    if m.global.imgCache <> invalid then m.global.imgCache.request = { clear: true }
end sub

' Where a poster at this size is kept once seen.
function savedImagePath(key as string) as string
    return "cachefs:/img-" + md5Of(key) + ".jpg"
end function

'  The server's resized copy of [path] for a poster shown at [w] x [h], and where it's saved:
' { url, file }. Named by the server's ID, so it survives a change of address.
function posterImageJob(srv as object, path as string, w as integer, h as integer) as object
    url = plexImageUrl(srv, path, Int(w * 1.25), Int(h * 1.25))
    file = savedImagePath(strOr(srv.id, strOr(srv.uri, "")) + path + "|" + w.ToStr() + "x" + h.ToStr())
    return { url: url, file: file }
end function

' Fetches the posters of [items] (shown at [w] x [h]) into the Roku's storage in the
' background, so they're there when scrolled to.
sub prefetchPosters(items as object, w as integer, h as integer)
    if m.global.imgCache = invalid then return
    srv = mediaServer()
    if srv.uri = invalid then return
    for each it in items
        p = strOr(posterOf(it).path, "")
        if p <> "" and Left(p, 4) <> "http" then m.global.imgCache.request = posterImageJob(srv, p, w, h)
    end for
end sub

' Only what lists and the details page need, so saved answers stay small.
function trimItem(it as object) as object
    out = {}
    for each k in ["ratingKey", "key", "type", "title", "titleSort", "year", "thumb", "art", "guid", "summary", "duration", "viewOffset", "viewCount", "leafCount", "viewedLeafCount", "childCount", "index", "parentIndex", "parentTitle", "parentThumb", "parentRatingKey", "parentGuid", "grandparentTitle", "grandparentThumb", "grandparentArt", "grandparentRatingKey", "grandparentGuid", "contentRating", "originallyAvailableAt", "librarySectionID", "lastViewedAt", "composite", "addedAt", "rating", "audienceRating", "studio", "tagline", "originalTitle"]
        if it[k] <> invalid then out[k] = it[k]
    end for
    return out
end function

function trimItems(list as dynamic) as object
    out = []
    if type(list) <> "roArray" then return out
    for each it in list
        if type(it) = "roAssociativeArray" then out.Push(trimItem(it))
    end for
    return out
end function

' Forgets the account and server on this Roku and goes back to choosing a service. For Jellyfin
' or Emby, only that server's sign-in is forgotten.
sub signOutNow()
    clearSaved()
    s = m.global.server
    if isJfServer(s)
        regDelete("jf-" + s.kind)
        m.global.server = {}
        navigate({ to: "choose" })
        return
    end if
    regDelete("userToken")
    regDelete("server")
    regDelete("accountName")
    regDelete("accountThumb")
    m.global.userToken = ""
    m.global.server = {}
    navigate({ to: "choose" })
end sub

' An item's focus as drawn: none while its list (RowList, MarkupGrid or MarkupList) doesn't
' have focus, so only the thing really selected shows a highlight.
'  True while the list this item is in has focus (so it isn't in another list, behind a menu).
function listHasFocusNow() as boolean
    t = m.top
    for each v in [t.rowListHasFocus, t.gridHasFocus, t.listHasFocus]
        if GetInterface(v, "ifBoolean") <> invalid and not v then return false
    end for
    return true
end function

' How bright an item is: in the list that has focus, the others are dimmed so the one picked
' stands out; everything is at full brightness otherwise.
function focusDim() as float
    if not listHasFocusNow() then return 1
    f = m.top.focusPercent
    if f = invalid then f = 0
    return 0.55 + 0.45 * f
end function

function shownFocus() as float
    t = m.top
    for each v in [t.rowListHasFocus, t.gridHasFocus, t.listHasFocus]
        if GetInterface(v, "ifBoolean") <> invalid and not v then return 0
    end for
    return t.focusPercent
end function

' The order of the libraries in the Browse row, for the current server (keys; may be empty).
function libraryOrderKey() as string
    s = m.global.server
    return "libOrder_" + md5Of(strOr(s.id, strOr(s.uri, "")))
end function

function libraryOrder() as object
    return splitKeys(regRead(libraryOrderKey(), ""))
end function

sub saveLibraryOrder(keys as object)
    regWrite(libraryOrderKey(), joinKeys(keys))
end sub
