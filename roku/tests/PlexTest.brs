' Run: npx brs roku/components/lib/Plex.brs roku/tests/PlexTest.brs
' Tests the pure helpers: next episode, URL building, artwork choice, formats.
sub Main()
    m.failures = 0
    m.count = 0
    testNextUp()
    testUrls()
    testArt()
    testFormats()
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
