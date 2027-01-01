' Jellyfin and Emby servers (Jellyfin grew out of Emby; their APIs are nearly the same).
'
' The screens ask for Plex addresses (/library/metadata/1, /hubs, ...). For a Jellyfin or Emby
' server, serverRequest marks the request kind "jf" and HttpTask hands it to jfAnswer, which
' makes the matching Jellyfin/Emby calls and answers in Plex's shape ({ MediaContainer: ... }),
' so every screen works unchanged. The same is done in the Android app's JellyfinApi.kt.
'
' jfPlan and jfItem are pure, so tests can run them without a Roku.

' For lists (library pages, home rows, search): only what a poster and its description need. The
' file's tracks and the cast come with the details page, so a page in a big library is a fraction
' of the size and quicker for the server to put together.
function jfListFields() as string
    return "Overview,ChildCount,RecursiveItemCount,PremiereDate,ParentId,DateCreated"
end function

function jfFields() as string
    return "Overview,Genres,People,Studios,Taglines,MediaSources,MediaStreams,ChildCount,RecursiveItemCount,PremiereDate,ParentId,DateCreated"
end function

' "/library/sections/3/all?type=1&sort=year%3Adesc" -> { path, q } (q's values decoded).
function jfSplitPath(full as string) as object
    q = {}
    path = full
    i = Instr(1, full, "?")
    if i > 0
        path = Left(full, i - 1)
        for each pair in Mid(full, i + 1).Split("&")
            j = Instr(1, pair, "=")
            if j > 1
                q[Left(pair, j - 1)] = Mid(pair, j + 1).DecodeUriComponent()
            else if pair <> ""
                q[pair] = ""
            end if
        end for
    end if
    return { path: path, q: q }
end function

' What a Plex address asks for, as { op, id, ... }; op "none" for things Jellyfin/Emby don't have
' (answered with nothing), "unknown" otherwise.
function jfPlan(full as string) as object
    sp = jfSplitPath(full)
    p = sp.path
    q = sp.q
    parts = p.Split("/")
    ' "/library/sections/3/all".Split("/") -> ["", "library", "sections", "3", "all"]
    n = parts.Count()
    plan = { op: "unknown", q: q, path: p }
    if p = "/library/sections"
        plan.op = "views"
    else if p = "/hubs/continueWatching"
        plan.op = "resumeHub"
    else if p = "/hubs"
        plan.op = "homeHubs"
    else if p = "/hubs/promoted" or p = "/library/sections/all"
        plan.op = "none"
    else if p = "/hubs/search" or p = "/library/search"
        plan.op = "search"
        plan.text = strOr(q.query, "")
    else if n = 4 and parts[1] = "hubs" and parts[2] = "sections"
        plan.op = "sectionHubs"
        plan.id = parts[3]
    else if n = 5 and parts[1] = "library" and parts[2] = "sections"
        plan.id = parts[3]
        what = parts[4]
        if what = "all"
            plan.op = "page"
            ' Browsing by a person: not on Jellyfin/Emby yet.
            for each k in ["actor", "director", "writer", "producer"]
                if q[k] <> invalid then plan.op = "none"
            end for
            if strOr(q.type, "") = "18" then plan.op = "collectionSearch"
        else if what = "sorts"
            plan.op = "none"
        else if what = "filters"
            plan.op = "filters"
        else if what = "genre"
            plan.op = "genres"
        else if what = "collections"
            plan.op = "collections"
        else if what = "folder"
            plan.op = "folder"
        end if
    else if n = 4 and parts[1] = "jf" and parts[2] = "folder"
        plan.op = "folder"
        plan.id = parts[3]
    else if parts.Count() >= 4 and parts[1] = "library" and parts[2] = "metadata"
        plan.id = parts[3]
        if n = 4
            plan.op = "item"
        else if parts[4] = "children"
            plan.op = "children"
        else if parts[4] = "allLeaves"
            plan.op = "episodes"
        else if parts[4] = "related"
            plan.op = "related"
        end if
    else if n = 5 and parts[1] = "library" and parts[2] = "collections" and parts[4] = "children"
        plan.op = "children"
        plan.id = parts[3]
    else if n = 4 and parts[1] = "playlists" and parts[3] = "items"
        plan.op = "children"
        plan.id = parts[2]
    else if n >= 3 and parts[1] = "library" and parts[2] = "parts"
        ' Choosing the audio or subtitles on the server: the Roku sends its choice with the stream.
        plan.op = "none"
    else if p = "/:/scrobble" or p = "/:/unscrobble"
        plan.op = "watched"
        plan.id = strOr(q.key, "")
        plan.watched = (p = "/:/scrobble")
    else if p = "/:/timeline"
        plan.op = "report"
        plan.id = strOr(q.ratingKey, "")
    end if
    return plan
end function

' Plex sort names as Jellyfin/Emby sorts: { by, order }.
function jfSort(plexSort as string) as object
    order = "Ascending"
    if Right(plexSort, 5) = ":desc" then order = "Descending"
    field = plexSort
    i = Instr(1, plexSort, ":")
    if i > 0 then field = Left(plexSort, i - 1)
    by = "SortName"
    if field = "year" then by = "ProductionYear,SortName"
    if field = "originallyAvailableAt" then by = "PremiereDate,SortName"
    if field = "rating" or field = "audienceRating" then by = "CommunityRating,SortName"
    if field = "contentRating" then by = "OfficialRating,SortName"
    if field = "duration" then by = "Runtime,SortName"
    if field = "viewCount" then by = "PlayCount,SortName"
    if field = "addedAt" then by = "DateCreated,SortName"
    if field = "lastViewedAt" then by = "DatePlayed,SortName"
    if field = "random" then by = "Random"
    return { by: by, order: order }
end function

' A library page's query, from the Plex listing's (type, sort, unwatched, genre, paging).
function jfPageQuery(section as string, q as object) as object
    t = strOr(q.type, "")
    types = "Movie,Series"
    if t = "1" then types = "Movie"
    if t = "2" then types = "Series"
    if t = "3" then types = "Season"
    if t = "4" then types = "Episode"
    s = jfSort(strOr(q.sort, "titleSort"))
    out = [["ParentId", section], ["Recursive", "true"], ["IncludeItemTypes", types], ["SortBy", s.by], ["SortOrder", s.order]]
    if strOr(q.unwatched, "") = "1" then out.Push(["Filters", "IsUnplayed"])
    if q.genre <> invalid then out.Push(["Genres", q.genre])
    if q.year <> invalid then out.Push(["Years", q.year])
    return jfWithPaging(out, q)
end function

function jfWithPaging(out as object, q as object) as object
    out.Push(["StartIndex", strOr(q["X-Plex-Container-Start"], "0")])
    out.Push(["Limit", strOr(q["X-Plex-Container-Size"], "200")])
    out.Push(["Fields", jfListFields()])
    out.Push(["ImageTypeLimit", "1"])
    return out
end function

' Ticks (10,000,000 a second) as milliseconds; invalid stays invalid.
function jfMs(ticks as dynamic) as dynamic
    if ticks = invalid then return invalid
    t = type(ticks)
    if t = "String" or t = "roString" then return Int(Val(ticks) / 10000)
    return Int(ticks / 10000)
end function

function jfStreamKind(t as string) as integer
    if t = "Video" then return 1
    if t = "Audio" then return 2
    if t = "Subtitle" then return 3
    return 0
end function

function jfSubtitleExt(codec as dynamic) as string
    c = LCase(strOr(codec, ""))
    if c = "webvtt" or c = "vtt" then return "vtt"
    if c = "ass" or c = "ssa" then return c
    return "srt"
end function

function jfFirstContainer(c as dynamic) as string
    s = LCase(strOr(c, ""))
    i = Instr(1, s, ",")
    if i > 0 then s = Left(s, i - 1)
    return s
end function

' A Jellyfin/Emby item in Plex's shape.
function jfItem(i as object) as object
    jt = strOr(i.Type, "")
    t = LCase(jt)
    if jt = "Movie" or jt = "Video" or jt = "MusicVideo" then t = "movie"
    if jt = "Series" then t = "show"
    if jt = "BoxSet" then t = "collection"
    if jt = "Folder" or jt = "CollectionFolder" or jt = "UserView" then t = "folder"
    id = strOr(i.Id, "")
    out = { ratingKey: id, type: t, title: strOr(i.Name, "") }
    out.key = "/library/metadata/" + id
    if t = "show" or t = "season" or t = "collection" then out.key = out.key + "/children"
    if t = "folder" then out.key = "/jf/folder/" + id
    if i.ProductionYear <> invalid then out.year = i.ProductionYear
    if i.Overview <> invalid then out.summary = i.Overview
    if type(i.Taglines) = "roArray" and i.Taglines.Count() > 0 then out.tagline = i.Taglines[0]
    if i.OfficialRating <> invalid then out.contentRating = i.OfficialRating
    if i.CommunityRating <> invalid then out.audienceRating = i.CommunityRating
    if i.CriticRating <> invalid then out.rating = i.CriticRating / 10
    if i.PremiereDate <> invalid then out.originallyAvailableAt = Left(i.PremiereDate, 10)
    if type(i.Studios) = "roArray" and i.Studios.Count() > 0 then out.studio = strOr(i.Studios[0].Name, "")
    if i.IndexNumber <> invalid then out.index = i.IndexNumber
    if i.ParentIndexNumber <> invalid then out.parentIndex = i.ParentIndexNumber
    if i.ChildCount <> invalid then out.childCount = i.ChildCount
    d = jfMs(i.RunTimeTicks)
    if d <> invalid then out.duration = d

    ' Pictures: the item's own, else its show's.
    tags = i.ImageTags
    if type(tags) = "roAssociativeArray" and tags.Primary <> invalid then out.thumb = "/Items/" + id + "/Images/Primary?tag=" + tags.Primary
    seriesId = strOr(i.SeriesId, "")
    seriesPoster = ""
    if seriesId <> ""
        seriesPoster = "/Items/" + seriesId + "/Images/Primary"
        if i.SeriesPrimaryImageTag <> invalid then seriesPoster = seriesPoster + "?tag=" + i.SeriesPrimaryImageTag
    end if
    backdrop = ""
    if type(i.BackdropImageTags) = "roArray" and i.BackdropImageTags.Count() > 0
        backdrop = "/Items/" + id + "/Images/Backdrop/0?tag=" + i.BackdropImageTags[0]
    else if i.ParentBackdropItemId <> invalid
        backdrop = "/Items/" + i.ParentBackdropItemId + "/Images/Backdrop/0"
        if type(i.ParentBackdropImageTags) = "roArray" and i.ParentBackdropImageTags.Count() > 0 then backdrop = backdrop + "?tag=" + i.ParentBackdropImageTags[0]
    end if
    if backdrop <> "" then out.art = backdrop
    if t = "episode"
        out.grandparentTitle = strOr(i.SeriesName, "")
        out.parentTitle = strOr(i.SeasonName, "")
        out.grandparentRatingKey = seriesId
        out.parentRatingKey = strOr(i.SeasonId, "")
        if seriesPoster <> "" then out.grandparentThumb = seriesPoster
        if backdrop <> "" then out.grandparentArt = backdrop
    else if t = "season"
        out.parentTitle = strOr(i.SeriesName, "")
        out.parentRatingKey = strOr(i.SeriesId, strOr(i.ParentId, ""))
        if seriesPoster <> "" then out.parentThumb = seriesPoster
        if out.thumb = invalid and seriesPoster <> "" then out.thumb = seriesPoster
    end if

    ' Watched, part-watched, and episodes watched of a show or season.
    ud = i.UserData
    if type(ud) = "roAssociativeArray"
        played = isTrue(ud.Played)
        count = numOr(ud.PlayCount, 0)
        if played and count < 1 then count = 1
        out.viewCount = count
        resumeAt = jfMs(ud.PlaybackPositionTicks)
        if resumeAt <> invalid and resumeAt > 0 then out.viewOffset = resumeAt
        if t = "show" or t = "season"
            leaves = invalid
            if t = "show" then leaves = i.RecursiveItemCount else leaves = i.ChildCount
            unplayed = ud.UnplayedItemCount
            if leaves = invalid and unplayed <> invalid then leaves = unplayed
            if leaves <> invalid
                if unplayed <> invalid and unplayed > leaves then leaves = unplayed
                out.leafCount = leaves
                if unplayed <> invalid
                    out.viewedLeafCount = leaves - unplayed
                else if played
                    out.viewedLeafCount = leaves
                else
                    out.viewedLeafCount = 0
                end if
            end if
        end if
    end if

    ' Genres and people.
    if type(i.Genres) = "roArray"
        g = []
        for each name in i.Genres
            g.Push({ tag: name })
        end for
        out.Genre = g
    end if
    if type(i.People) = "roArray"
        roles = []
        dirs = []
        writers = []
        for each person in i.People
            pt = strOr(person.Type, "")
            entry = { tag: strOr(person.Name, "") }
            if pt = "Actor" or pt = "GuestStar"
                if person.Role <> invalid then entry.role = person.Role
                if person.Id <> invalid and person.PrimaryImageTag <> invalid then entry.thumb = "/Items/" + person.Id + "/Images/Primary?tag=" + person.PrimaryImageTag
                roles.Push(entry)
            else if pt = "Director"
                dirs.Push(entry)
            else if pt = "Writer"
                writers.Push(entry)
            end if
        end for
        out.Role = roles
        out.Director = dirs
        out.Writer = writers
    end if

    ' The file: its tracks, and where to play it from.
    if type(i.MediaSources) = "roArray" and i.MediaSources.Count() > 0
        src = i.MediaSources[0]
        sid = strOr(src.Id, id)
        streams = []
        video = invalid
        mainAudio = invalid
        if type(src.MediaStreams) = "roArray"
            for each s in src.MediaStreams
                if strOr(s.Type, "") = "Video" and video = invalid then video = s
                if strOr(s.Type, "") = "Audio" and (mainAudio = invalid or (isTrue(s.IsDefault) and not isTrue(mainAudio.IsDefault))) then mainAudio = s
            end for
            for each s in src.MediaStreams
                kind = jfStreamKind(strOr(s.Type, ""))
                if kind > 0
                    st = { id: numOr(s.Index, 0), index: numOr(s.Index, 0), streamType: kind, codec: LCase(strOr(s.Codec, "")) }
                    if s.Language <> invalid
                        st.languageCode = s.Language
                        st.language = s.Language
                    end if
                    if s.DisplayTitle <> invalid
                        st.displayTitle = s.DisplayTitle
                        st.extendedDisplayTitle = s.DisplayTitle
                    end if
                    if s.Title <> invalid then st.title = s.Title
                    if s.Channels <> invalid then st.channels = s.Channels
                    if s.ChannelLayout <> invalid then st.audioChannelLayout = s.ChannelLayout
                    if s.Width <> invalid then st.width = s.Width
                    if s.Height <> invalid then st.height = s.Height
                    if s.BitRate <> invalid then st.bitrate = Int(s.BitRate / 1000)
                    st.default = isTrue(s.IsDefault)
                    st.forced = isTrue(s.IsForced)
                    if kind = 2 then st.selected = (mainAudio <> invalid and numOr(s.Index, -1) = numOr(mainAudio.Index, -2))
                    range = strOr(s.VideoRangeType, "")
                    if Left(range, 4) = "DOVI" then st.DOVIPresent = true
                    if Instr(1, range, "HDR10") > 0 or Left(range, 4) = "DOVI" then st.colorTrc = "smpte2084"
                    if Instr(1, range, "HLG") > 0 then st.colorTrc = "arib-std-b67"
                    if kind = 3 and isTrue(s.IsExternal) then st.key = "/Videos/" + id + "/" + sid + "/Subtitles/" + numOr(s.Index, 0).ToStr() + "/0/Stream." + jfSubtitleExt(s.Codec)
                    streams.Push(st)
                end if
            end for
        end if
        container = jfFirstContainer(src.Container)
        media = { id: 1, container: container }
        md = jfMs(src.RunTimeTicks)
        if md = invalid then md = d
        if md <> invalid then media.duration = md
        if src.Bitrate <> invalid then media.bitrate = Int(src.Bitrate / 1000)
        if video <> invalid
            media.videoCodec = LCase(strOr(video.Codec, ""))
            if video.Width <> invalid then media.width = video.Width
            if video.Height <> invalid
                media.height = video.Height
                h = video.Height
                res = "sd"
                if h >= 700 then res = "720"
                if h >= 1000 then res = "1080"
                if h >= 1600 then res = "4k"
                media.videoResolution = res
            end if
        end if
        if mainAudio <> invalid
            media.audioCodec = LCase(strOr(mainAudio.Codec, ""))
            if mainAudio.Channels <> invalid then media.audioChannels = mainAudio.Channels
        end if
        part = { id: 1, key: "/Videos/" + id + "/stream?static=true&MediaSourceId=" + sid, container: container, Stream: streams }
        if src.Size <> invalid then part.size = src.Size
        media.Part = [part]
        out.Media = [media]
    end if
    return out
end function

function jfItems(list as dynamic) as object
    out = []
    if type(list) <> "roArray" then return out
    for each i in list
        if type(i) = "roAssociativeArray" then out.Push(jfItem(i))
    end for
    return out
end function

' Movie and TV libraries as Plex sections.
function jfSections(views as dynamic) as object
    out = []
    if type(views) <> "roArray" then return out
    for each v in views
        ct = strOr(v.CollectionType, "")
        if ct = "movies" or ct = "tvshows" or (ct = "" and strOr(v.Type, "") = "CollectionFolder")
            kind = "movie"
            if ct = "tvshows" then kind = "show"
            out.Push({ key: strOr(v.Id, ""), title: strOr(v.Name, ""), type: kind })
        end if
    end for
    return out
end function

' A listing split as Plex does it: folders as Directory entries, titles as Metadata.
function jfListing(list as dynamic, total as dynamic) as object
    dirs = []
    md = []
    for each it in jfItems(list)
        if it.type = "folder"
            dirs.Push({ key: it.key, title: it.title, thumb: it.thumb })
        else
            md.Push(it)
        end if
    end for
    mc = { Directory: dirs, Metadata: md, size: dirs.Count() + md.Count() }
    if total <> invalid then mc.totalSize = total
    return mc
end function

' The filters shown above a library.
function jfFilters(section as string) as object
    return [
        { filter: "unwatched", filterType: "boolean", title: "Unwatched", key: "/library/sections/" + section + "/unwatched" }
        { filter: "genre", filterType: "string", title: "Genre", key: "/library/sections/" + section + "/genre" }
    ]
end function

function jfGenres(section as string, list as dynamic) as object
    out = []
    if type(list) <> "roArray" then return out
    for each g in list
        nm = strOr(g.Name, "")
        out.Push({ key: nm, title: nm, fastKey: "/library/sections/" + section + "/all?genre=" + urlEscape(nm) })
    end for
    return out
end function

' ---- Talking to the server (in HttpTask) -----------------------------------------------------

' One call to the server: { ok, code, json }.
function jfCall(j as object, path as string, pairs = invalid as dynamic, method = "GET" as string, body = "" as string) as object
    url = j.base + path
    if pairs <> invalid then url = withQuery(url, pairs)
    headers = jfHeaders(j.clientId, j.token)
    if body <> "" then headers["Content-Type"] = "application/json"
    x = newTransfer(url, headers)
    port = CreateObject("roMessagePort")
    x.SetMessagePort(port)
    if method = "GET"
        x.AsyncGetToString()
    else
        x.SetRequest(method)
        x.AsyncPostFromString(body)
    end if
    msg = wait(20000, port)
    out = { ok: false, code: -1, json: invalid, path: path }
    if type(msg) = "roUrlEvent"
        out.code = msg.GetResponseCode()
        out.ok = out.code >= 200 and out.code < 300
        text = msg.GetString()
        if out.ok and text <> "" then out.json = ParseJson(text)
        if out.code < 0 then out.why = msg.GetFailureReason()
    else
        x.AsyncCancel()
        out.why = "timed out"
    end if
    return out
end function

function jfItemsOf(r as object) as dynamic
    if r.json = invalid then return []
    if type(r.json) = "roArray" then return r.json
    if type(r.json.Items) = "roArray" then return r.json.Items
    return []
end function

function jfUser(j as object) as string
    return "/Users/" + j.userId
end function

function jfHub(title as string, ident as string, items as object) as object
    return { title: title, hubIdentifier: ident, type: "mixed", size: items.Count(), Metadata: items }
end function

' Answers one Plex-style request [req] ({ jfPath, jf: { base, token, userId, clientId }, method, id }).
function jfAnswer(req as object) as object
    j = req.jf
    plan = jfPlan(strOr(req.jfPath, ""))
    q = plan.q
    f = jfFields()
    lf = jfListFields()
    u = jfUser(j)
    mc = {}
    bad = invalid
    op = plan.op
    if op = "views"
        r = jfCall(j, u + "/Views")
        if r.ok then mc.Directory = jfSections(jfItemsOf(r)) else bad = r
    else if op = "resumeHub"
        r = jfCall(j, u + "/Items/Resume", [["MediaTypes", "Video"], ["Limit", "24"], ["Fields", lf], ["ImageTypeLimit", "1"]])
        if r.ok then mc.Hub = [jfHub("Continue Watching", "home.continue", jfItems(jfItemsOf(r)))] else bad = r
    else if op = "homeHubs"
        hubs = []
        r = jfCall(j, "/Shows/NextUp", [["UserId", j.userId], ["Limit", "24"], ["Fields", lf], ["ImageTypeLimit", "1"]])
        if r.ok then hubs.Push(jfHub("Next Up", "tv.nextup", jfItems(jfItemsOf(r))))
        v = jfCall(j, u + "/Views")
        if v.ok
            for each lib in jfSections(jfItemsOf(v))
                r = jfCall(j, u + "/Items/Latest", [["ParentId", lib.key], ["Limit", "24"], ["Fields", lf], ["ImageTypeLimit", "1"]])
                kind = "movie"
                if lib.type = "show" then kind = "tv"
                if r.ok then hubs.Push(jfHub("Recently Added " + lib.title, kind + ".recentlyadded." + lib.key, jfItems(jfItemsOf(r))))
            end for
        else
            bad = v
        end if
        mc.Hub = hubs
    else if op = "sectionHubs"
        hubs = []
        r = jfCall(j, u + "/Items/Resume", [["ParentId", plan.id], ["MediaTypes", "Video"], ["Limit", "24"], ["Fields", lf], ["ImageTypeLimit", "1"]])
        if r.ok then hubs.Push(jfHub("Continue Watching", "home.continue", jfItems(jfItemsOf(r))))
        r = jfCall(j, "/Shows/NextUp", [["UserId", j.userId], ["ParentId", plan.id], ["Limit", "24"], ["Fields", lf], ["ImageTypeLimit", "1"]])
        if r.ok then hubs.Push(jfHub("Next Up", "tv.nextup", jfItems(jfItemsOf(r))))
        r = jfCall(j, u + "/Items/Latest", [["ParentId", plan.id], ["Limit", "24"], ["Fields", lf], ["ImageTypeLimit", "1"]])
        if r.ok then hubs.Push(jfHub("Recently Added", "recentlyadded", jfItems(jfItemsOf(r))))
        r = jfCall(j, u + "/Items", [["ParentId", plan.id], ["Recursive", "true"], ["IncludeItemTypes", "Movie,Series"], ["SortBy", "CommunityRating,SortName"], ["SortOrder", "Descending"], ["Limit", "24"], ["Fields", lf], ["ImageTypeLimit", "1"]])
        if r.ok then hubs.Push(jfHub("Top Rated", "toprated", jfItems(jfItemsOf(r))))
        mc.Hub = hubs
    else if op = "search"
        r = jfCall(j, u + "/Items", [["SearchTerm", plan.text], ["Recursive", "true"], ["IncludeItemTypes", "Movie,Series,Episode,BoxSet"], ["Limit", "50"], ["Fields", lf], ["ImageTypeLimit", "1"]])
        if r.ok
            found = jfItems(jfItemsOf(r))
            mc.Hub = [jfHub("Results", "search", found)]
        else
            bad = r
        end if
    else if op = "page"
        r = jfCall(j, u + "/Items", jfPageQuery(plan.id, q))
        if r.ok then mc = jfListing(jfItemsOf(r), r.json.TotalRecordCount) else bad = r
    else if op = "collectionSearch"
        r = jfCall(j, u + "/Items", [["ParentId", plan.id], ["Recursive", "true"], ["IncludeItemTypes", "BoxSet"], ["SearchTerm", strOr(q.title, "")], ["Fields", lf], ["ImageTypeLimit", "1"]])
        if r.ok then mc.Metadata = jfItems(jfItemsOf(r)) else bad = r
    else if op = "collections"
        r = jfCall(j, u + "/Items", jfWithPaging([["ParentId", plan.id], ["Recursive", "true"], ["IncludeItemTypes", "BoxSet"], ["SortBy", "SortName"]], q))
        if r.ok
            mc.Metadata = jfItems(jfItemsOf(r))
            mc.totalSize = r.json.TotalRecordCount
        else
            bad = r
        end if
    else if op = "filters"
        mc.Directory = jfFilters(plan.id)
    else if op = "genres"
        r = jfCall(j, "/Genres", [["ParentId", plan.id], ["UserId", j.userId], ["SortBy", "SortName"]])
        if r.ok then mc.Directory = jfGenres(plan.id, jfItemsOf(r)) else bad = r
    else if op = "folder"
        r = jfCall(j, u + "/Items", jfWithPaging([["ParentId", plan.id], ["SortBy", "IsFolder,SortName"]], q))
        if r.ok then mc = jfListing(jfItemsOf(r), r.json.TotalRecordCount) else bad = r
    else if op = "item"
        r = jfCall(j, u + "/Items/" + plan.id, [["Fields", f]])
        if r.ok and r.json <> invalid then mc.Metadata = [jfItem(r.json)] else bad = r
    else if op = "children"
        r = jfCall(j, u + "/Items", [["ParentId", plan.id], ["SortBy", "ParentIndexNumber,IndexNumber,SortName"], ["Fields", f]])
        if r.ok then mc.Metadata = jfItems(jfItemsOf(r)) else bad = r
    else if op = "episodes"
        r = jfCall(j, "/Shows/" + plan.id + "/Episodes", [["UserId", j.userId], ["Fields", f]])
        if not r.ok or jfItemsOf(r).Count() = 0
            r = jfCall(j, u + "/Items", [["ParentId", plan.id], ["Recursive", "true"], ["IncludeItemTypes", "Episode"], ["SortBy", "ParentIndexNumber,IndexNumber"], ["Fields", f]])
        end if
        if r.ok then mc.Metadata = jfItems(jfItemsOf(r)) else bad = r
    else if op = "related"
        r = jfCall(j, "/Items/" + plan.id + "/Similar", [["UserId", j.userId], ["Limit", "16"], ["Fields", lf], ["ImageTypeLimit", "1"]])
        hubs = []
        if r.ok
            similar = jfItems(jfItemsOf(r))
            if similar.Count() > 0 then hubs.Push(jfHub("More Like This", "similar", similar))
        end if
        mc.Hub = hubs
    else if op = "watched"
        method = "POST"
        if not plan.watched then method = "DELETE"
        r = jfCall(j, u + "/PlayedItems/" + plan.id, invalid, method)
        if not r.ok then bad = r
    else if op = "report"
        ' Where playback is; "stopped" keeps the resume point.
        state = strOr(q.state, "playing")
        ticks = strOr(q.time, "0")
        if ticks <> "0" then ticks = ticks + "0000"
        paused = "false"
        if state = "paused" then paused = "true"
        body = "{" + Chr(34) + "ItemId" + Chr(34) + ":" + Chr(34) + plan.id + Chr(34) + "," + Chr(34) + "PositionTicks" + Chr(34) + ":" + ticks + "," + Chr(34) + "IsPaused" + Chr(34) + ":" + paused + "," + Chr(34) + "CanSeek" + Chr(34) + ":true," + Chr(34) + "PlaySessionId" + Chr(34) + ":" + Chr(34) + "streamgo-" + j.clientId + Chr(34) + "}"
        path = "/Sessions/Playing/Progress"
        if state = "stopped" then path = "/Sessions/Playing/Stopped"
        r = jfCall(j, path, invalid, "POST", body)
        if not r.ok then bad = r
    else if op = "none"
        mc = { Metadata: [], Directory: [], Hub: [] }
    else
        bad = { code: 404, why: "not available on this server" }
    end if
    resp = { id: req.id, ok: bad = invalid, code: 200, text: "" }
    if bad <> invalid
        resp.code = numOr(bad.code, -1)
        why = "HTTP " + resp.code.ToStr()
        if resp.code < 0 then why = strOr(bad.why, "no answer")
        if not isTrue(req.quiet) then recordError("Request " + plan.path, why + "; server " + errorHostOf(j.base))
    else
        resp.json = { MediaContainer: mc }
    end if
    return resp
end function
