' Run: npx brs roku/components/lib/Plex.brs roku/tests/PlexTest.brs
' Tests the pure helpers: next episode, URL building, artwork choice, formats.
sub Main()
    m.failures = 0
    m.count = 0
    testNextUp()
    testUrls()
    testArt()
    testFormats()
    testDetails()
    testVersions()
    testConnections()
    testSearch()
    testChildren()
    testIdentity()
    testFileDetails()
    testCaseClashes()
    testHomeRows()
    testPlayerHelpers()
    testLibraryOrder()
    testStreamHow()
    testLibraryTabs()
    print "TESTS " + m.count.ToStr() + " FAILURES " + m.failures.ToStr()
end sub

sub check(name as string, ok as boolean)
    m.count = m.count + 1
    if not ok
        m.failures = m.failures + 1
        print "FAIL: " + name
    end if
end sub

function ep(s as integer, e as integer, watched = false as boolean, offset = 0 as integer, at = 0 as integer) as object
    x = { type: "episode", ratingKey: "s" + s.ToStr() + "e" + e.ToStr(), parentIndex: s, index: e, duration: 3600000 }
    if watched then x.viewCount = 1
    if offset > 0 then x.viewOffset = offset
    if at > 0 then x.lastViewedAt = at
    return x
end function

sub testNextUp()
    p = nextUp([ep(1, 2), ep(1, 1), ep(2, 1)])
    check("nothing watched -> S1E1", p.episode.ratingKey = "s1e1" and p.resume = false)
    p = nextUp([ep(1, 1, true, 0, 100), ep(1, 2, false, 600000, 200), ep(1, 3)])
    check("unfinished last -> resume", p.episode.ratingKey = "s1e2" and p.resume = true)
    p = nextUp([ep(1, 1, true, 0, 100), ep(1, 2, true, 0, 300), ep(2, 1)])
    check("finished last -> next across seasons", p.episode.ratingKey = "s2e1" and p.resume = false)
    p = nextUp([ep(1, 3, false, 100000, 50), ep(2, 4, true, 0, 900), ep(2, 5)])
    check("marked watched later wins", p.episode.ratingKey = "s2e5")
    p = nextUp([ep(1, 1, true, 300000, 500), ep(1, 2, true, 0, 100)])
    check("rewatch in progress resumes", p.episode.ratingKey = "s1e1" and p.resume = true)
    p = nextUp([ep(1, 1, true), ep(1, 2, true), ep(1, 3), ep(1, 4)])
    check("no times -> furthest along", p.episode.ratingKey = "s1e3")
    p = nextUp([ep(1, 1, true, 0, 1), ep(1, 2), ep(1, 3, true, 0, 9)])
    check("finished final -> first unwatched", p.episode.ratingKey = "s1e2")
    p = nextUp([ep(1, 1, true, 0, 1), ep(1, 2, true, 0, 9)])
    check("all watched -> start over", p.episode.ratingKey = "s1e1" and p.resume = false)
    check("specials skipped", nextUp([ep(0, 1), ep(1, 1), ep(1, 2)]).episode.ratingKey = "s1e1")
    check("special resumed", nextUp([ep(0, 1, false, 5000, 9), ep(1, 1)]).episode.ratingKey = "s0e1")
    check("after special -> regular", nextUp([ep(1, 1, true, 0, 1), ep(0, 1, true, 0, 9), ep(1, 2)]).episode.ratingKey = "s1e2")
    check("no episodes -> invalid", nextUp([]) = invalid)
end sub

sub testUrls()
    srv = { uri: "http://10.0.0.2:32400", token: "tok en" }
    u = withQuery("http://h/p", [["maxVideoBitrate", 20000], ["directStream", true], ["skip", invalid], ["q", "a b&c"]])
    check("query keeps case and escapes: " + u, u = "http://h/p?maxVideoBitrate=20000&directStream=1&q=a%20b%26c")
    check("query appends with &", withQuery("http://h/p?x=1", [["y", 2]]) = "http://h/p?x=1&y=2")
    img = plexImageUrl(srv, "/library/metadata/5/thumb/1", 300, 450)
    check("image url", Instr(1, img, "/photo/:/transcode?width=300&height=450") > 0 and Instr(1, img, "url=%2Flibrary%2Fmetadata%2F5%2Fthumb%2F1") > 0 and Instr(1, img, "X-Plex-Token=tok%20en") > 0)
    check("direct image keeps absolute", plexDirectImageUrl(srv, "https://x/y.jpg") = "https://x/y.jpg")
    kept = transcodeUrl(srv, "cid", "42", { copyVideo: false, copyAudio: true, keepAudioCodec: "TrueHD" })
    check("keep original audio: copied and allowed", Instr(1, kept, "directStreamAudio=1") > 0 and Instr(1, kept, "audioCodec%3Dtruehd") > 0)
    plain = transcodeUrl(srv, "cid", "42", { copyVideo: false, copyAudio: false })
    check("no profile extra by default", Instr(1, plain, "Profile-Extra") = 0 and Instr(1, plain, "directStreamAudio=0") > 0)
    t = timelineUrl(srv, "42", "playing", 61000, 3600000)
    check("timeline", Instr(1, t, "/:/timeline?ratingKey=42&key=%2Flibrary%2Fmetadata%2F42&state=playing&time=61000&duration=3600000") > 0)
end sub

sub testArt()
    j = ParseJson("{""MediaContainer"":{""Metadata"":[{""Image"":[{""type"":""background"",""url"":""https://b""},{""type"":""coverPoster"",""url"":""https://p""}]}]}}")
    a = pickOnlineArt(j)
    check("online art from Image list", a.poster = "https://p" and a.backdrop = "https://b")
    a = pickOnlineArt(ParseJson("{""MediaContainer"":{""Metadata"":[{""thumb"":""https://t"",""art"":""/relative""}]}}"))
    check("online art prefers absolute thumb, ignores relative", a.poster = "https://t" and a.backdrop = "")
    check("online art empty", pickOnlineArt(invalid).poster = "")
    e = { type: "episode", thumb: "/e", grandparentThumb: "/show", guid: "plex://episode/1", grandparentGuid: "plex://show/2", art: invalid, grandparentArt: "/sart" }
    check("episode poster is the show's", posterOf(e).path = "/show" and posterOf(e).guid = "plex://show/2")
    check("episode wide is its still", wideOf(e).path = "/e" and wideOf(e).guid = "plex://episode/1")
    check("episode backdrop is the show's", backdropOf(e).path = "/sart" and backdropOf(e).guid = "plex://show/2")
end sub

sub testFormats()
    check("mkv", streamFormatFor("mkv") = "mkv")
    check("mov -> mp4", streamFormatFor("MOV") = "mp4")
    check("avi unsupported", streamFormatFor("avi") = "")
    check("h264 name", rokuVideoCodec("h264") = "mpeg4 avc")
    check("dts name", rokuAudioCodec("dca") = "dts")
    check("duration", formatDuration(5400000) = "1h 30m" and formatDuration(1500000) = "25 min" and formatDuration(invalid) = "")
    check("progress", Abs(progressOf({ duration: 1000, viewOffset: 250 }) - 0.25) < 0.001 and progressOf({ duration: 1000 }) = -1)
    hubs = dedupeHubs([{ title: "A", Metadata: [{}] }, { title: "A", Metadata: [{}] }, { title: "B", Metadata: [] }, { title: "C", Metadata: [{}] }])
    check("hubs deduped", hubs.Count() = 2 and hubs[1].title = "C")
    check("episode code", episodeCode({ parentIndex: 3, index: 7 }) = "S3 · E7")
end sub

sub testDetails()
    j = ParseJson("{""type"":""movie"",""ratingKey"":""9"",""rating"":9.7,""ratingImage"":""rottentomatoes://image.rating.ripe"",""audienceRating"":8.9,""audienceRatingImage"":""rottentomatoes://image.rating.upright"",""originallyAvailableAt"":""1994-11-11"",""studio"":""Disney"",""Genre"":[{""tag"":""Comedy""},{""tag"":""Family""}],""Country"":[{""tag"":""USA""}],""Director"":[{""id"":5,""tag"":""John Pasquin""}],""Writer"":[{""id"":6,""tag"":""Leo Benvenuti""},{""id"":7,""tag"":""Steve Rudnick""}],""Role"":[{""id"":1,""tag"":""Tim Allen"",""role"":""Scott Calvin""},{""id"":2,""tag"":""Judge Reinhold"",""role"":""Neal"",""thumb"":""https://x/j.jpg""},{""id"":5,""tag"":""John Pasquin"",""role"":""Cameo""}],""Producer"":[{""id"":8,""tag"":""Tim Allen"",""thumb"":""https://x/t.jpg""}],""Media"":[{""bitrate"":62000,""container"":""mkv"",""Part"":[{""container"":""mkv"",""size"":58300000000,""Stream"":[{""streamType"":1,""displayTitle"":""4K (HEVC Main 10 HDR)""},{""streamType"":2,""displayTitle"":""English (TRUEHD 7.1)""},{""streamType"":2,""displayTitle"":""English (AC3 5.1)""},{""streamType"":3,""language"":""English""},{""streamType"":3,""language"":""English""},{""streamType"":3,""language"":""French""}]}]}]}")
    ppl = peopleOf(j)
    check("people: cast first, deduped", ppl.Count() = 5 and ppl[0].name = "Tim Allen" and ppl[0].label = "Scott Calvin" and ppl[0].kind = "actor" and ppl[0].id = "1")
    check("people: thumb from later entry", ppl[0].thumb = "https://x/t.jpg")
    check("people: crew labelled", ppl[3].name = "Leo Benvenuti" and ppl[3].label = "Writer" and ppl[3].kind = "writer")
    check("initials", initialsOf("Sam Rockwell") = "SR" and initialsOf("Madonna") = "M" and initialsOf("Jean-Luc Picard") = "JP" and initialsOf("") = "")
    r = ratingsOf(j)
    check("ratings: " + r.Join("|"), r.Join("|") = "Rotten Tomatoes 97%|Audience 89%")
    check("imdb rating", ratingsOf({ rating: 7.84, ratingImage: "imdb://image.rating" })[0] = "IMDb 7.8")
    check("plain rating", ratingsOf({ rating: 7 })[0] = "★ 7.0" and ratingsOf({}).Count() = 0)
    check("genres", genresOf(j) = "Comedy, Family")
    check("release date", releaseDateOf("1975-12-17") = "17 December 1975" and releaseDateOf("bad") = "" and releaseDateOf(invalid) = "")
    f = factsOf(j)
    lines = []
    for each kv in f
        lines.Push(kv[0] + "=" + kv[1])
    end for
    got = lines.Join("|")
    check("facts: " + got, got = "Released=11 November 1994|Studio=Disney|Country=USA|Director=John Pasquin|Writers=Leo Benvenuti, Steve Rudnick|Video=4K (HEVC Main 10 HDR)|Audio=English (TRUEHD 7.1), English (AC3 5.1)|Subtitles=English, French|File=MKV · 58.3 GB · 62 Mbps")
    g = factsOf({ Media: [{ videoResolution: "1080", videoCodec: "h264", audioCodec: "aac", audioChannels: 2 }] })
    check("facts without streams", g.Count() = 2 and g[0][1] = "1080p H264" and g[1][1] = "AAC stereo")
    s = sortByYearDesc([{ year: 1994 }, { year: 2006 }, {}, { year: 2002 }])
    check("by year", s[0].year = 2006 and s[1].year = 2002 and s[2].year = 1994)
    s = sortByRelease([{ year: 2006, originallyAvailableAt: "2006-11-03" }, { year: 1994 }, { originallyAvailableAt: "2002-11-01" }])
    check("by release", s[0].year = 1994 and s[1].originallyAvailableAt = "2002-11-01")
    rel = relatedRows([{ title: "More with Tim Allen", Metadata: [{ ratingKey: "1" }] }, { title: "Similar", Metadata: [{ ratingKey: "9" }, { ratingKey: "3" }] }, { title: "Empty", Metadata: [{ ratingKey: "9" }] }], "9", "Tim Allen")
    check("related rows", rel.Count() = 1 and rel[0].title = "Similar" and rel[0].items.Count() = 1)
    seen = {}
    a = newItems([{ ratingKey: "1" }, { ratingKey: "2" }, { ratingKey: "1" }], seen, "2")
    check("new items", a.Count() = 1 and newItems([{ ratingKey: "1" }, { ratingKey: "3" }], seen).Count() = 1)
end sub

sub testVersions()
    check("versions", compareVersions("1.0.9", "1.0.10") = -1 and compareVersions("1.0.28", "1.0.00028") = 0 and compareVersions("v1.1", "1.0.99") = 1 and compareVersions("1.0.1", "") = 1)
    all = ParseJson("[{""version"":""1.0.30"",""changes"":[{""title"":""C"",""details"":""""}]},{""version"":""1.0.29"",""changes"":[]},{""version"":""1.0.28"",""changes"":[{""title"":""B"",""details"":""One.\n\nTwo.""}]},{""version"":""1.0.27"",""changes"":[{""title"":""A"",""details"":""""}]}]")
    got = notesSince(all, "1.0.27", "1.0.30")
    check("notes since", got.Count() = 2 and got[0].version = "1.0.30" and got[1].version = "1.0.28")
    check("notes up to current", notesSince(all, "1.0.27", "1.0.28").Count() = 1 and notesSince(invalid, "", "1").Count() = 0)
    t = whatsNewText(got)
    check("whats new text", t = "Version 1.0.30" + Chr(10) + "•  C" + Chr(10) + Chr(10) + "Version 1.0.28" + Chr(10) + "•  B" + Chr(10) + "One." + Chr(10) + "Two.")
    check("single release has no heading", whatsNewText([all[3]]) = "•  A")
end sub

sub testConnections()
    localHttp = { uri: "http://192.168.1.10:32400", local: true, protocol: "http" }
    localHttps = { uri: "https://192-168-1-10.abc.plex.direct:32400", local: true, protocol: "https" }
    domain = { uri: "https://plex.example.co.uk", local: false, protocol: "https" }
    remoteHttp = { uri: "http://81.2.3.4:32400", local: false, protocol: "http" }
    relay = { uri: "https://1-2-3-4.abc.plex.direct:8443", relay: true, protocol: "https" }
    r = [connectionRank(localHttps), connectionRank(domain), connectionRank(localHttp), connectionRank(remoteHttp), connectionRank(relay)]
    check("https before http, relay last", r[0] < r[1] and r[1] < r[2] and r[2] < r[3] and r[3] < r[4])
    check("own domain beats local http", connectionRank(domain) < connectionRank(localHttp))
    check("https from the address alone", connectionRank({ uri: "HTTPS://x" }) < connectionRank({ uri: "http://x", local: true }))
    prefs = ParseJson("{""MediaContainer"":{""Setting"":[{""id"":""FriendlyName"",""value"":""FLIXGO""},{""id"":""customConnections"",""value"":""https://plex.flixgo.co.uk:443, http://116.202.213.215:42400/""}]}}")
    custom = parseCustomConnections(prefs)
    check("custom access URLs", custom.Count() = 2 and custom[0] = "https://plex.flixgo.co.uk:443" and custom[1] = "http://116.202.213.215:42400")
    check("no custom URLs", parseCustomConnections(invalid).Count() = 0 and parseCustomConnections(ParseJson("{""MediaContainer"":{}}")).Count() = 0)
    ip = { uri: "http://116.202.213.215:42400", local: false, protocol: "http" }
    direct = { uri: "https://116-202-213-215.abc.plex.direct:42400", local: false, protocol: "https" }
    all = withExtraConnections([ip, direct], custom)
    check("custom added once", all.Count() = 3 and all[2].protocol = "https" and not all[2].local)
    check("own domain first", connectionRank(all[2]) < connectionRank(direct) and connectionRank(direct) < connectionRank(ip))
    check("same address", sameAddress("https://Plex.FlixGo.co.uk:443/", "https://plex.flixgo.co.uk") and not sameAddress("http://a:8080", "http://a"))
    check("token in address", withTokenInUrl("https://plex.flixgo.co.uk/library/sections/19/all?sort=titleSort", "abc") = "https://plex.flixgo.co.uk/library/sections/19/all?sort=titleSort&X-Plex-Token=abc")
    check("token in plain address", withTokenInUrl("https://plex.flixgo.co.uk/:/prefs", "abc") = "https://plex.flixgo.co.uk/:/prefs?X-Plex-Token=abc")
    check("token not twice, not for plex.tv", withTokenInUrl("https://x/a?X-Plex-Token=abc", "abc") = "https://x/a?X-Plex-Token=abc" and withTokenInUrl("https://plex.tv/api/v2/user", "abc") = "https://plex.tv/api/v2/user" and withTokenInUrl("https://metadata.provider.plex.tv/x", "abc") = "https://metadata.provider.plex.tv/x" and withTokenInUrl("https://x/a", invalid) = "https://x/a")
    check("worth looking for better", couldDoBetter(ip) and couldDoBetter(direct) and not couldDoBetter(all[2]) and not couldDoBetter(localHttps))
end sub

sub testSearch()
    hubs = ParseJson("{""MediaContainer"":{""Hub"":[{""type"":""movie"",""Metadata"":[{""ratingKey"":""1"",""type"":""movie""}]},{""type"":""actor"",""Directory"":[{""tag"":""X""}]},{""type"":""episode"",""Metadata"":[{""ratingKey"":""3"",""type"":""episode""},{""ratingKey"":""1"",""type"":""movie""}]}]}}")
    got = searchItemsOf(hubs)
    check("hub search", got.Count() = 2 and got[0].ratingKey = "1" and got[1].ratingKey = "3")
    lib = ParseJson("{""MediaContainer"":{""SearchResult"":[{""score"":0.9,""Metadata"":{""ratingKey"":""7"",""type"":""movie""}},{""Directory"":{""tag"":""Alien""}},{""Metadata"":{""ratingKey"":""9"",""type"":""artist""}},{""Metadata"":{""ratingKey"":""8"",""type"":""show""}}]}}")
    got = searchItemsOf(lib)
    check("library search", got.Count() = 2 and got[0].ratingKey = "7" and got[1].ratingKey = "8")
    check("empty search", searchItemsOf(ParseJson("{""MediaContainer"":{""size"":0}}")).Count() = 0 and searchItemsOf(invalid).Count() = 0)
    a = withServerArt({ ratingKey: "1", thumb: "/library/metadata/1/thumb/9", art: "https://x/y.jpg" }, { uri: "https://plex.example.co.uk", token: "tok" })
    check("art on another server", a.thumb = "https://plex.example.co.uk/library/metadata/1/thumb/9?X-Plex-Token=tok" and a.art = "https://x/y.jpg" and a.ratingKey = "1")
    col = ParseJson("{""MediaContainer"":{""Hub"":[{""type"":""collection"",""Metadata"":[{""ratingKey"":""40"",""type"":""collection"",""title"":""Alien Collection"",""childCount"":4}]}]}}")
    got = searchItemsOf(col)
    check("collections found", got.Count() = 1 and got[0].ratingKey = "40")
    check("collection subtitle", subtitleOf(got[0]) = "Collection · 4 titles" and collectionCount({}) = "Collection")
    one = { ok: true, items: [{ ratingKey: "1" }] }
    none = { ok: true, items: [] }
    bad = { ok: false, items: [] }
    check("hub answer used at once", chooseSearch(one, invalid).mode = "hub")
    check("waits for library when hub is empty", chooseSearch(none, invalid) = invalid and chooseSearch(invalid, one) = invalid)
    check("library used when hub is empty", chooseSearch(none, one).mode = "library" and chooseSearch(bad, one).items.Count() = 1)
    check("nothing found", chooseSearch(none, none).items.Count() = 0 and chooseSearch(none, none).error = invalid)
    check("both failed", chooseSearch(bad, bad).error = true)
    dirs = ParseJson("{""MediaContainer"":{""Hub"":[{""type"":""movie"",""Metadata"":[{""ratingKey"":""1"",""type"":""movie""}]},{""type"":""collection"",""Directory"":[{""ratingKey"":""41"",""type"":""collection"",""title"":""The Santa Clause Collection""}]},{""type"":""genre"",""Directory"":[{""tag"":""Comedy"",""type"":""genre""}]}]}}")
    got = searchItemsOf(dirs)
    check("collections as Directory", got.Count() = 2 and got[1].ratingKey = "41")
    merged = mergeCollections([{ ratingKey: "41", type: "collection" }], [{ ratingKey: "1", type: "movie" }, { ratingKey: "42", type: "collection" }, { ratingKey: "41", type: "collection" }])
    check("lower from original", lowerQualityFor(0, 60000) = 20000 and lowerQualityFor(0, 18000) = 8000 and lowerQualityFor(0, 3000) = 2000 and lowerQualityFor(0, 0) = 8000)
    check("lower from picked", lowerQualityFor(20000, 60000) = 12000 and lowerQualityFor(2000, 60000) = 0)
    check("4K is above 1080p", isAbove1080({ height: 2160 }) and isAbove1080({ videoResolution: "4k" }) and not isAbove1080({ height: 1080, videoResolution: "1080" }) and not isAbove1080(invalid))
    check("quick start for MKV", quickStartFor("mkv", false, true) and not quickStartFor("mp4", false, true))
    check("no quick start with subtitles or when off", not quickStartFor("mkv", true, true) and not quickStartFor("mkv", false, false))
    full = { ratingKey: "1", Media: [{ Part: [{ id: 5, Stream: [{ streamType: 1 }] }] }] }
    check("details for playback", hasPlaybackDetails(full) and not hasPlaybackDetails({ ratingKey: "1", Media: [{ Part: [{ id: 5 }] }] }) and not hasPlaybackDetails(invalid))
    stops = []
    first = rebufferedTooOften(stops, 10)
    second = rebufferedTooOften(stops, 50)
    check("two stops are fine", not first and not second)
    check("third stop in 2 minutes", rebufferedTooOften(stops, 100))
    old = [0, 10]
    check("old stops forgotten", not rebufferedTooOften(old, 200))
    names = { "1": "Movies", "2": "4K Movies" }
    check("library from server", libraryNameOf({ librarySectionTitle: "Kids", librarySectionID: 1 }, names) = "Kids")
    check("library from section ID", libraryNameOf({ librarySectionID: 2 }, names) = "4K Movies" and libraryNameOf({ librarySectionID: "1" }, names) = "Movies")
    check("library unknown", libraryNameOf({ librarySectionID: 9 }, names) = "" and libraryNameOf({}, invalid) = "")
    check("collections first", merged.Count() = 3 and merged[0].ratingKey = "41" and merged[1].ratingKey = "42" and merged[2].ratingKey = "1")
end sub

sub testChildren()
    md = ParseJson("{""MediaContainer"":{""Metadata"":[{""ratingKey"":""11"",""type"":""season""},{""ratingKey"":""12"",""type"":""season""}]}}")
    check("seasons as Metadata", listItemsOf(md).Count() = 2)
    dir = ParseJson("{""MediaContainer"":{""Directory"":[{""key"":""/library/metadata/10/allLeaves"",""title"":""All episodes""},{""ratingKey"":""11"",""type"":""season""},{""ratingKey"":""12"",""type"":""season""}]}}")
    got = listItemsOf(dir)
    check("seasons as Directory", got.Count() = 2 and got[0].ratingKey = "11")
    eps = ParseJson("{""MediaContainer"":{""Metadata"":[{""ratingKey"":""21"",""type"":""episode""}]}}")
    check("episodes are not seasons", seasonsOf(listItemsOf(eps)).Count() = 0 and seasonsOf(got).Count() = 2)
    check("no answer", listItemsOf(invalid).Count() = 0 and listItemsOf(ParseJson("{""MediaContainer"":{""size"":0}}")).Count() = 0)
end sub

sub testIdentity()
    check("identity from JSON", identityOf("{""MediaContainer"":{""size"":0,""machineIdentifier"":""abc"",""version"":""1""}}") = "abc")
    check("identity from XML", identityOf("<MediaContainer size=""0"" machineIdentifier=""282f"" version=""1.43""/>") = "282f")
    check("no identity", identityOf("<html>401</html>") = "" and identityOf(invalid) = "")
    check("shared address skipped", not sameServerIds(["1edb", "282f", "1edb", "8388", "282f"], "1edb"))
    check("one server", sameServerIds(["1edb", invalid, "1edb"], "1edb") and not sameServerIds([invalid, invalid], "1edb"))
    check("no id to compare", sameServerIds(["x"], "") and sameServerIds([""], "1edb"))
    check("checks per address", identityChecks({ uri: "https://plex.example.co.uk" }) = 5 and identityChecks({ uri: "https://1-2-3-4.abc.plex.direct:32400" }) = 1 and identityChecks({ uri: "http://192.168.1.5:32400", local: true }) = 1)
end sub

sub testFileDetails()
    item = ParseJson("{""type"":""movie"",""Media"":[{""videoResolution"":""4k"",""audioCodec"":""truehd"",""audioChannels"":8,""Part"":[{""id"":9,""Stream"":[" + "{""id"":1,""streamType"":1,""displayTitle"":""4K DoVi/HDR10 (HEVC Main 10)"",""DOVIPresent"":true}," + "{""id"":2,""streamType"":2,""codec"":""truehd"",""channels"":8,""language"":""English"",""languageCode"":""eng"",""extendedDisplayTitle"":""English (TrueHD Atmos 7.1)"",""default"":true}," + "{""id"":3,""streamType"":2,""codec"":""ac3"",""channels"":6,""language"":""Français"",""languageCode"":""fre""}," + "{""id"":4,""streamType"":2,""codec"":""aac"",""channels"":2,""language"":""English"",""languageCode"":""eng"",""title"":""Commentary""}]}]}]}")
    check("quality", qualityOf(item) = "4K Dolby Vision" and qualityOf({ Media: [{ videoResolution: "1080" }] }) = "1080p")
    check("audio format", audioFormatOf(chosenAudioOf(item)) = "TrueHD Atmos 7.1" and mediaAudioFormat({ Media: [{ audioCodec: "aac", audioChannels: 2 }] }) = "AAC Stereo")
    check("audio tracks", audioStreamsOf(item).Count() = 3 and audioLanguagesOf(item).Count() = 2)
    check("track label", trackLabelOf(audioStreamsOf(item)[2]) = "English · AAC Stereo · Commentary")
    check("language from code", languageOf({ languageCode: "ger" }) = "German" and iso3("fre") = "fra" and iso3("en-GB") = "eng")
    check("prefer French", preferLanguageOf(item, "fra").id = 3 and preferLanguageOf(item, "eng") = invalid and preferLanguageOf(item, "spa") = invalid)
    selectAudioIn(item, 3)
    check("picked track", chosenAudioOf(item).id = 3 and audioOrdinalOf(item, chosenAudioOf(item)) = 1)
    check("show key", showKeyOf({ type: "episode", grandparentRatingKey: "300" }) = "300" and showKeyOf({ type: "show", ratingKey: "300" }) = "300")
end sub

sub testCaseClashes()
    text = "{""MediaContainer"":{""Metadata"":[{""ratingKey"":""1"",""guid"":""plex://movie/5d77"",""rating"":7.5,""ratingImage"":""imdb://image.rating"",""Guid"":[{""id"":""imdb://tt1""}],""Rating"":[{""image"":""imdb://image.rating"",""value"":7.5,""type"":""audience""}]}]}}"
    item = ParseJson(fixCaseClashes(text)).MediaContainer.Metadata[0]
    check("rating kept", item.rating = 7.5 and item.RatingList.Count() = 1)
    check("guid kept", item.guid = "plex://movie/5d77" and item.GuidList.Count() = 1)
    check("ratings shown", ratingsOf(item)[0] = "IMDb 7.5")
    clashed = ParseJson(text).MediaContainer.Metadata[0]
    check("saved list in rating is skipped", ratingsOf(clashed).Count() = 0)
    spaced = ParseJson(fixCaseClashes("{""rating"": 6.1, ""Rating"": [{""value"": 6.1}], ""guid"": ""plex://x"", ""Guid"": [{""id"": ""imdb://t""}]}"))
    check("spaced answer", spaced.rating = 6.1 and spaced.guid = "plex://x")
end sub

sub testHomeRows()
    hubs = [
        { title: "Recently Released Movies", hubIdentifier: "movie.recentlyreleased" },
        { title: "Popular in Movies", hubIdentifier: "movie.popular" },
        { title: "Recently Added Movies", hubIdentifier: "home.movies.recent" },
        { title: "Top Rated", hubIdentifier: "movie.toprated" },
        { title: "Recently Added TV", hubIdentifier: "home.television.recent" }
    ]
    order = []
    for each h in orderHomeHubs(hubs)
        order.Push(h.title)
    end for
    check("home row order", order.Join("/") = "Recently Added TV/Recently Added Movies/Popular in Movies/Recently Released Movies/Top Rated")
    check("tv by identifier", homeHubRank({ title: "New episodes", hubIdentifier: "tv.recentlyadded" }) = 1)
    check("continue row", isContinueHub({ title: "Continue Watching", hubIdentifier: "home.continue" }) and not isContinueHub({ title: "On Deck", hubIdentifier: "home.ondeck" }))
    pop = popularOf([{ title: "a", viewCount: 2 }, { title: "b" }, { title: "c", viewCount: 9 }, { title: "d", viewCount: 0 }])
    check("popular", pop.Count() = 2 and pop[0].title = "c" and pop[1].title = "a")
    check("hub items direct", hubItemsOf({ MediaContainer: { Metadata: [{ title: "x" }] } }).Count() = 1)
    check("hub items in hub", hubItemsOf({ MediaContainer: { Hub: [{ title: "h", Metadata: [{ title: "x" }, { title: "y" }] }] } }).Count() = 2)
    check("section ids", sectionIds([{ key: "1" }, { key: "4" }]) = "1,4")
end sub

sub testPlayerHelpers()
    eps = [
        { ratingKey: "s1e2", type: "episode", parentIndex: 1, index: 2 },
        { ratingKey: "sp1", type: "episode", parentIndex: 0, index: 1 },
        { ratingKey: "s2e1", type: "episode", parentIndex: 2, index: 1 },
        { ratingKey: "s1e1", type: "episode", parentIndex: 1, index: 1 }
    ]
    a = episodesAround(eps, "s1e2")
    check("previous episode", a.previous.ratingKey = "s1e1")
    check("next episode across seasons", a.next.ratingKey = "s2e1")
    check("no next at the end", episodesAround(eps, "s2e1").next = invalid)
    check("clock", clockOf(65) = "1:05" and clockOf(3725) = "1:02:05" and clockOf(-3) = "0:00")
    item = { Media: [{ Part: [{ Stream: [{ id: 31, streamType: 3, codec: "srt", language: "English", key: "/library/streams/31" }, { id: 32, streamType: 3, codec: "pgs", languageCode: "fre", forced: true }] }] }] }
    check("no subtitles chosen", chosenSubtitleOf(item) = invalid)
    selectSubtitleIn(item, "32")
    check("subtitle chosen", chosenSubtitleOf(item).id = 32)
    check("subtitle label", subtitleLabelOf(chosenSubtitleOf(item)) = "French · PGS · Forced")
    check("roku shows srt files", isRokuSubtitleFile(subtitleStreamsOf(item)[0]) and not isRokuSubtitleFile(subtitleStreamsOf(item)[1]))
    selectSubtitleIn(item, "0")
    check("subtitles off", chosenSubtitleOf(item) = invalid)
end sub

sub testLibraryOrder()
    secs = [{ key: "1", title: "Movies" }, { key: "2", title: "TV" }, { key: "3", title: "Kids" }, { key: "4", title: "4K" }]
    o = orderSections(secs, ["3", "1"])
    check("saved order first, then the rest", o[0].key = "3" and o[1].key = "1" and o[2].key = "2" and o[3].key = "4" and o.Count() = 4)
    o = orderSections(secs, ["9", "4"])
    check("removed library ignored", o[0].key = "4" and o.Count() = 4)
    check("no order keeps server order", orderSections(secs, [])[0].key = "1")
    check("split/join", joinKeys(splitKeys("3,1,,2")) = "3,1,2" and splitKeys("").Count() = 0)
    mv = moveItem(["a", "b", "c", "d"], 3, 0)
    check("move to front", joinKeys(mv) = "d,a,b,c")
    check("move down", joinKeys(moveItem(["a", "b", "c"], 0, 1)) = "b,a,c")
    check("move out of range unchanged", joinKeys(moveItem(["a", "b"], 1, 2)) = "a,b")
end sub

sub testStreamHow()
    check("direct play", videoHowOf("direct", "hevc", "", 60000, 0) = "Direct play" and audioHowOf("direct", "truehd", "") = "Direct play")
    check("audio converted, video copied", videoHowOf("audio", "hevc", "hevc", 60000, 0) = "Direct stream")
    check("audio transcode label", audioHowOf("audio", "truehd", "eac3") = "Transcode (TRUEHD → EAC3)")
    check("dca is dts", audioHowOf("all", "dca", "dts") = "Direct stream")
    check("all is transcode", videoHowOf("all", "vc1", "h264", 20000, 0) = "Transcode")
    check("quality over limit", videoHowOf("quality", "h264", "avc", 20000, 8000) = "Transcode")
    check("quality under limit copies", videoHowOf("quality", "h264", "avc", 6000, 8000) = "Direct stream")
    check("speed text", speedText(48630000) = "48.6 Mbps" and speedText(850000) = "850 kbps" and speedText(invalid) = "0 kbps")
end sub

sub testLibraryTabs()
    check("movie kinds", libraryKinds("movie").Count() = 2 and libraryKinds("movie")[1].type = 0)
    check("show kinds", libraryKinds("show")[2].title = "Episodes")
    s = librarySorts([{ key: "addedAt", descKey: "addedAt:desc", title: "Date Added", defaultDirection: "desc" }])
    check("server sorts", s.Count() = 1 and s[0].desc and sortParamOf(s[0], true) = "addedAt:desc" and sortParamOf(s[0], false) = "addedAt")
    check("fallback sorts", librarySorts(invalid)[0].key = "titleSort" and librarySorts([]).Count() = fallbackSorts().Count())
    f = libraryFilters([{ filter: "unwatched", filterType: "boolean", title: "Unwatched" }, { filter: "genre", filterType: "string", title: "Genre", key: "/library/sections/1/genre" }, { key: "x", title: "no" }])
    check("filters", f.Count() = 2 and f[0].boolean and not f[1].boolean)
    check("value query from link", filterValueQuery(f[1], { key: "28", fastKey: "/library/sections/1/all?genre=28" }) = "genre=28")
    check("value query escaped", filterValueQuery(f[1], { key: "Sci Fi" }) = "genre=Sci%20Fi")
    k = libraryKinds("movie")
    check("list path", libraryListPath("1", k[0], "titleSort", "") = "/library/sections/1/all?type=1&sort=titleSort")
    check("list path filtered", libraryListPath("1", k[0], "year:desc", "unwatched=1") = "/library/sections/1/all?type=1&sort=year:desc&unwatched=1")
    check("folders", libraryListPath("1", k[1], "x", "") = "/library/sections/1/folder" and libraryListPath("1", k[1], "x", "", "/f?parent=2") = "/f?parent=2")
    check("count text", countText(13587) = "13,587" and countText(999) = "999" and countText(1234567) = "1,234,567")
    check("colours cycle", categoryColor(0) = categoryColor(16) and categoryColor(0) <> categoryColor(1))
    items = libraryItemsOf({ MediaContainer: { Directory: [{ key: "/f?parent=2", title: "A" }], Metadata: [{ ratingKey: "5", type: "movie" }] } })
    check("folder items", items.Count() = 2 and items[0].type = "folder" and items[1].ratingKey = "5" and subtitleOf(items[0]) = "Folder")
    check("watched tick", isWatched({ type: "movie", viewCount: 1 }) and not isWatched({ type: "movie", viewCount: 1, viewOffset: 5000 }) and not isWatched({ type: "movie" }))
    check("watched tick show", isWatched({ type: "show", leafCount: 8, viewedLeafCount: 8 }) and not isWatched({ type: "season", leafCount: 8, viewedLeafCount: 3 }) and not isWatched({ type: "folder", viewCount: 2 }))
    check("watched at 90%", watchFinished(5400000, 6000000) and not watchFinished(5300000, 6000000) and not watchFinished(100, 0) and not watchFinished(invalid, 100))
    check("poster facts", posterFacts({ type: "movie", year: 2019, contentRating: "PG-13", duration: 7800000, audienceRating: 7.84 }) = "2019 · PG-13 · 2h 10m · ★ 7.8")
    check("poster facts episode", posterFacts({ type: "episode", year: 2005, duration: 2700000 }) = "45 min")
    check("poster facts show", posterFacts({ type: "show", year: 2005, rating: "8" }) = "2005 · ★ 8.0")
    check("poster facts none", posterFacts({ type: "folder" }) = "")
    check("item counts", itemCountText(1) = "1 item" and itemCountText(38) = "38 items")
end sub
