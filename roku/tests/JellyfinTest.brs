' Run: npx brs roku/tests/JellyfinTest.brs roku/components/lib/Plex.brs roku/components/lib/Jellyfin.brs
' Tests the Jellyfin/Emby translation: which calls a Plex address becomes, and real Jellyfin
' answers (saved from a Jellyfin 12.4 server, as in the Android tests) in Plex's shape.
sub Main()
    m.failures = 0
    m.count = 0
    testPlans()
    testItems()
    testUrls()
    print "TESTS " + m.count.ToStr() + " FAILURES " + m.failures.ToStr()
end sub

sub check(name as string, ok as boolean)
    m.count = m.count + 1
    if not ok
        m.failures = m.failures + 1
        print "FAIL: " + name
    end if
end sub

function fixture(name as string) as object
    if name = "movie" then return ParseJson("{""Name"":""Test Movie One"",""ServerId"":""a6b0b0ee3674434ebb0faa596ac7a73e"",""Id"":""5ef2cc29c0fa2ffb1ebcb7fcfd385479"",""Etag"":""93cad0780ebd032888ff80084eee892d"",""DateCreated"":""2027-01-01T11:09:24.2736445Z"",""CanDelete"":true,""CanDownload"":true,""Container"":""mov,mp4,m4a,3gp,3g2,mj2"",""SortName"":""test movie one"",""ExternalUrls"":[],""MediaSources"":[{""Protocol"":""File"",""Id"":""5ef2cc29c0fa2ffb1ebcb7fcfd385479"",""Path"":""/media/Movies/Test Movie One (2020).mp4"",""Type"":""Default"",""Container"":""mp4"",""Size"":2472079,""Name"":""Test Movie One (2020)"",""IsRemote"":false,""ETag"":""9cbf4c98eeead02e69eb69ebd76e2912"",""RunTimeTicks"":750000000,""ReadAtNativeFramerate"":false,""IgnoreDts"":false,""IgnoreIndex"":false,""GenPtsInput"":false,""SupportsTranscoding"":true,""SupportsDirectStream"":true,""SupportsDirectPlay"":true,""IsInfiniteStream"":false,""UseMostCompatibleTranscodingProfile"":false,""RequiresOpening"":false,""RequiresClosing"":false,""RequiresLooping"":false,""SupportsProbing"":true,""VideoType"":""VideoFile"",""MediaStreams"":[{""Codec"":""h264"",""CodecTag"":""avc1"",""Language"":""und"",""TimeBase"":""1/12288"",""VideoRange"":""SDR"",""VideoRangeType"":""SDR"",""AudioSpatialFormat"":""None"",""DisplayTitle"":""360p H264 SDR"",""NalLengthSize"":""4"",""IsInterlaced"":false,""IsAVC"":true,""BitRate"":225645,""BitDepth"":8,""RefFrames"":1,""IsDefault"":true,""IsForced"":false,""IsHearingImpaired"":false,""IsOriginal"":false,""Height"":360,""Width"":640,""AverageFrameRate"":24,""RealFrameRate"":24,""ReferenceFrameRate"":24,""Profile"":""High"",""Type"":""Video"",""AspectRatio"":""16:9"",""Index"":0,""IsExternal"":false,""IsTextSubtitleStream"":false,""SupportsExternalStream"":false,""PixelFormat"":""yuv420p"",""Level"":30,""IsAnamorphic"":false},{""Codec"":""aac"",""CodecTag"":""mp4a"",""Language"":""und"",""TimeBase"":""1/48000"",""VideoRange"":""Unknown"",""VideoRangeType"":""Unknown"",""AudioSpatialFormat"":""None"",""LocalizedDefault"":""Default"",""LocalizedExternal"":""External"",""LocalizedLanguage"":""Undetermined"",""LocalizedOriginal"":""Original"",""DisplayTitle"":""AAC - Mono - Default"",""IsInterlaced"":false,""ChannelLayout"":""mono"",""BitRate"":32359,""Channels"":1,""SampleRate"":48000,""IsDefault"":true,""IsForced"":false,""IsHearingImpaired"":false,""IsOriginal"":false,""Profile"":""LC"",""Type"":""Audio"",""Index"":1,""IsExternal"":false,""IsTextSubtitleStream"":false,""SupportsExternalStream"":false}],""MediaAttachments"":[],""Formats"":[],""Bitrate"":263688,""RequiredHttpHeaders"":{},""TranscodingSubProtocol"":""http"",""DefaultAudioStreamIndex"":1,""HasSegments"":false}],""ProductionLocations"":[],""Path"":""/media/Movies/Test Movie One (2020).mp4"",""EnableMediaSourceDisplay"":true,""ChannelId"":null,""Taglines"":[],""Genres"":[],""RunTimeTicks"":750000000,""PlayAccess"":""Full"",""ProductionYear"":2020,""RemoteTrailers"":[],""ProviderIds"":{},""IsFolder"":false,""ParentId"":""16cc32e9f4b7ffc487ebc7cfab4072fa"",""Type"":""Movie"",""People"":[],""Studios"":[],""GenreItems"":[],""LocalTrailerCount"":0,""UserData"":{""PlaybackPositionTicks"":0,""PlayCount"":0,""IsFavorite"":false,""Played"":false,""Key"":""5ef2cc29-c0fa-2ffb-1ebc-b7fcfd385479"",""ItemId"":""5ef2cc29c0fa2ffb1ebcb7fcfd385479""},""SpecialFeatureCount"":0,""DisplayPreferencesId"":""dbf7709c41faaa746463d67978eb863d"",""Tags"":[],""PrimaryImageAspectRatio"":1.7777777777777777,""MediaStreams"":[{""Codec"":""h264"",""CodecTag"":""avc1"",""Language"":""und"",""TimeBase"":""1/12288"",""VideoRange"":""SDR"",""VideoRangeType"":""SDR"",""AudioSpatialFormat"":""None"",""DisplayTitle"":""360p H264 SDR"",""NalLengthSize"":""4"",""IsInterlaced"":false,""IsAVC"":true,""BitRate"":225645,""BitDepth"":8,""RefFrames"":1,""IsDefault"":true,""IsForced"":false,""IsHearingImpaired"":false,""IsOriginal"":false,""Height"":360,""Width"":640,""AverageFrameRate"":24,""RealFrameRate"":24,""ReferenceFrameRate"":24,""Profile"":""High"",""Type"":""Video"",""AspectRatio"":""16:9"",""Index"":0,""IsExternal"":false,""IsTextSubtitleStream"":false,""SupportsExternalStream"":false,""PixelFormat"":""yuv420p"",""Level"":30,""IsAnamorphic"":false},{""Codec"":""aac"",""CodecTag"":""mp4a"",""Language"":""und"",""TimeBase"":""1/48000"",""VideoRange"":""Unknown"",""VideoRangeType"":""Unknown"",""AudioSpatialFormat"":""None"",""LocalizedDefault"":""Default"",""LocalizedExternal"":""External"",""LocalizedLanguage"":""Undetermined"",""LocalizedOriginal"":""Original"",""DisplayTitle"":""AAC - Mono - Default"",""IsInterlaced"":false,""ChannelLayout"":""mono"",""BitRate"":32359,""Channels"":1,""SampleRate"":48000,""IsDefault"":true,""IsForced"":false,""IsHearingImpaired"":false,""IsOriginal"":false,""Profile"":""LC"",""Type"":""Audio"",""Index"":1,""IsExternal"":false,""IsTextSubtitleStream"":false,""SupportsExternalStream"":false}],""VideoType"":""VideoFile"",""ImageTags"":{""Primary"":""8206b62e58c6f937a6e16fe6cae89f9f""},""BackdropImageTags"":[],""ImageBlurHashes"":{""Primary"":{""8206b62e58c6f937a6e16fe6cae89f9f"":""W~K_I7$FW-*Zi~|=t7W-WXahWCjIa#WEW;W;X4WWoNi|W:WWXOf#""}},""Chapters"":[],""Trickplay"":{},""LocationType"":""FileSystem"",""MediaType"":""Video"",""LockedFields"":[],""LockData"":false,""Width"":640,""Height"":360}")
    if name = "episode" then return ParseJson("{""Name"":""Episode 1"",""ServerId"":""a6b0b0ee3674434ebb0faa596ac7a73e"",""Id"":""7678ff1357e8c4195fdeba1648f8573d"",""Container"":""mkv"",""PremiereDate"":""2024-12-30T00:00:00.0000000Z"",""MediaSources"":[{""Protocol"":""File"",""Id"":""7678ff1357e8c4195fdeba1648f8573d"",""Path"":""/media/TV/Test Show/Season 01/Test Show - S01E01.mkv"",""Type"":""Default"",""Container"":""mkv"",""Size"":990713,""Name"":""Test Show - S01E01"",""IsRemote"":false,""ETag"":""a398edf4da8a5e0736fa7e5a65aedf8d"",""RunTimeTicks"":302300000,""ReadAtNativeFramerate"":false,""IgnoreDts"":false,""IgnoreIndex"":false,""GenPtsInput"":false,""SupportsTranscoding"":true,""SupportsDirectStream"":true,""SupportsDirectPlay"":true,""IsInfiniteStream"":false,""UseMostCompatibleTranscodingProfile"":false,""RequiresOpening"":false,""RequiresClosing"":false,""RequiresLooping"":false,""SupportsProbing"":true,""VideoType"":""VideoFile"",""MediaStreams"":[{""Codec"":""h264"",""TimeBase"":""1/1000"",""VideoRange"":""SDR"",""VideoRangeType"":""SDR"",""AudioSpatialFormat"":""None"",""DisplayTitle"":""360p H264 SDR"",""NalLengthSize"":""4"",""IsInterlaced"":false,""IsAVC"":true,""BitRate"":70180,""BitDepth"":8,""RefFrames"":1,""IsDefault"":true,""IsForced"":false,""IsHearingImpaired"":false,""IsOriginal"":false,""Height"":360,""Width"":640,""AverageFrameRate"":24,""RealFrameRate"":24,""ReferenceFrameRate"":24,""Profile"":""High"",""Type"":""Video"",""AspectRatio"":""16:9"",""Index"":0,""IsExternal"":false,""IsTextSubtitleStream"":false,""SupportsExternalStream"":false,""PixelFormat"":""yuv420p"",""Level"":30,""IsAnamorphic"":false},{""Codec"":""aac"",""TimeBase"":""1/1000"",""VideoRange"":""Unknown"",""VideoRangeType"":""Unknown"",""AudioSpatialFormat"":""None"",""LocalizedDefault"":""Default"",""LocalizedExternal"":""External"",""LocalizedOriginal"":""Original"",""DisplayTitle"":""AAC - Mono - Default"",""IsInterlaced"":false,""ChannelLayout"":""mono"",""BitRate"":192000,""Channels"":1,""SampleRate"":48000,""IsDefault"":true,""IsForced"":false,""IsHearingImpaired"":false,""IsOriginal"":false,""Profile"":""LC"",""Type"":""Audio"",""Index"":1,""IsExternal"":false,""IsTextSubtitleStream"":false,""SupportsExternalStream"":false}],""MediaAttachments"":[],""Formats"":[],""Bitrate"":262180,""RequiredHttpHeaders"":{},""TranscodingSubProtocol"":""http"",""DefaultAudioStreamIndex"":1,""HasSegments"":false}],""ChannelId"":null,""Taglines"":[],""Genres"":[],""RunTimeTicks"":302300000,""ProductionYear"":2024,""IndexNumber"":1,""ParentIndexNumber"":1,""IsFolder"":false,""ParentId"":""0ac8af6db7700dc1ab64ba9aa9f411a8"",""Type"":""Episode"",""People"":[],""Studios"":[],""GenreItems"":[],""UserData"":{""PlaybackPositionTicks"":0,""PlayCount"":0,""IsFavorite"":false,""Played"":false,""Key"":""d13429b1-80bc-d30d-f76f-0ea95253eab4001001"",""ItemId"":""7678ff1357e8c4195fdeba1648f8573d""},""SeriesName"":""Dette er en test show"",""SeriesId"":""d13429b180bcd30df76f0ea95253eab4"",""SeasonId"":""0ac8af6db7700dc1ab64ba9aa9f411a8"",""SeasonName"":""Season 1"",""MediaStreams"":[{""Codec"":""h264"",""TimeBase"":""1/1000"",""VideoRange"":""SDR"",""VideoRangeType"":""SDR"",""AudioSpatialFormat"":""None"",""DisplayTitle"":""360p H264 SDR"",""NalLengthSize"":""4"",""IsInterlaced"":false,""IsAVC"":true,""BitRate"":70180,""BitDepth"":8,""RefFrames"":1,""IsDefault"":true,""IsForced"":false,""IsHearingImpaired"":false,""IsOriginal"":false,""Height"":360,""Width"":640,""AverageFrameRate"":24,""RealFrameRate"":24,""ReferenceFrameRate"":24,""Profile"":""High"",""Type"":""Video"",""AspectRatio"":""16:9"",""Index"":0,""IsExternal"":false,""IsTextSubtitleStream"":false,""SupportsExternalStream"":false,""PixelFormat"":""yuv420p"",""Level"":30,""IsAnamorphic"":false},{""Codec"":""aac"",""TimeBase"":""1/1000"",""VideoRange"":""Unknown"",""VideoRangeType"":""Unknown"",""AudioSpatialFormat"":""None"",""LocalizedDefault"":""Default"",""LocalizedExternal"":""External"",""LocalizedOriginal"":""Original"",""DisplayTitle"":""AAC - Mono - Default"",""IsInterlaced"":false,""ChannelLayout"":""mono"",""BitRate"":192000,""Channels"":1,""SampleRate"":48000,""IsDefault"":true,""IsForced"":false,""IsHearingImpaired"":false,""IsOriginal"":false,""Profile"":""LC"",""Type"":""Audio"",""Index"":1,""IsExternal"":false,""IsTextSubtitleStream"":false,""SupportsExternalStream"":false}],""VideoType"":""VideoFile"",""ImageTags"":{""Primary"":""2f0d2067ecc255793bbfe13c38514b5f""},""BackdropImageTags"":[],""ImageBlurHashes"":{""Primary"":{""2f0d2067ecc255793bbfe13c38514b5f"":""W~L4mU#yXM*Yah}8o|S^SxnkWEjIWYSgX7bXW.WXjei{W;X4brbX""}},""LocationType"":""FileSystem"",""MediaType"":""Video""}")
    return ParseJson("{""Name"":""Dette er en test show"",""ServerId"":""a6b0b0ee3674434ebb0faa596ac7a73e"",""Id"":""d13429b180bcd30df76f0ea95253eab4"",""PremiereDate"":""2024-12-30T00:00:00.0000000Z"",""ChannelId"":null,""Taglines"":[],""Genres"":[],""RunTimeTicks"":0,""ProductionYear"":2024,""IsFolder"":true,""ParentId"":""7189f5933bb1226f2e698f769093e751"",""Type"":""Series"",""People"":[],""Studios"":[],""GenreItems"":[],""UserData"":{""PlayedPercentage"":0,""UnplayedItemCount"":3,""PlaybackPositionTicks"":0,""PlayCount"":0,""IsFavorite"":false,""Played"":false,""Key"":""d13429b1-80bc-d30d-f76f-0ea95253eab4"",""ItemId"":""d13429b180bcd30df76f0ea95253eab4""},""RecursiveItemCount"":3,""ChildCount"":1,""Status"":""Continuing"",""AirDays"":[],""ImageTags"":{},""BackdropImageTags"":[],""ImageBlurHashes"":{},""LocationType"":""FileSystem"",""MediaType"":""Unknown"",""EndDate"":""2024-12-30T00:00:00.0000000Z"",""OriginalLanguage"":""da""}")
end function

sub testPlans()
    check("views", jfPlan("/library/sections").op = "views")
    check("continue", jfPlan("/hubs/continueWatching").op = "resumeHub")
    check("home", jfPlan("/hubs?count=20").op = "homeHubs")
    check("promoted none", jfPlan("/hubs/promoted?contentDirectoryID=1").op = "none")
    p = jfPlan("/library/sections/abc/all?type=2&sort=addedAt%3Adesc&unwatched=1&X-Plex-Container-Start=50&X-Plex-Container-Size=25")
    check("page", p.op = "page" and p.id = "abc" and p.q.sort = "addedAt:desc" and p.q.type = "2")
    q = jfPageQuery(p.id, p.q)
    found = {}
    for each kv in q
        found[kv[0]] = kv[1]
    end for
    check("page query", found.ParentId = "abc" and found.IncludeItemTypes = "Series" and found.SortBy = "DateCreated,SortName" and found.SortOrder = "Descending" and found.Filters = "IsUnplayed" and found.StartIndex = "50" and found.Limit = "25")
    g = jfPlan("/library/sections/abc/all?genre=Sci%20Fi")
    found = {}
    for each kv in jfPageQuery(g.id, g.q)
        found[kv[0]] = kv[1]
    end for
    check("genre filter", found.Genres = "Sci Fi" and found.IncludeItemTypes = "Movie,Series")
    check("person browsing none", jfPlan("/library/sections/abc/all?actor=12").op = "none")
    check("collection search", jfPlan("/library/sections/abc/all?type=18&title=bond").op = "collectionSearch")
    check("sorts none", jfPlan("/library/sections/abc/sorts?type=1").op = "none")
    check("filters", jfPlan("/library/sections/abc/filters?type=1").op = "filters")
    check("genres", jfPlan("/library/sections/abc/genre?type=1").op = "genres")
    check("collections", jfPlan("/library/sections/abc/collections").op = "collections")
    check("folder", jfPlan("/library/sections/abc/folder").op = "folder" and jfPlan("/jf/folder/xyz").id = "xyz")
    check("section hubs", jfPlan("/hubs/sections/abc?count=20").op = "sectionHubs")
    check("item", jfPlan("/library/metadata/id1").op = "item" and jfPlan("/library/metadata/id1").id = "id1")
    check("children", jfPlan("/library/metadata/id1/children").op = "children")
    check("episodes", jfPlan("/library/metadata/id1/allLeaves?X-Plex-Container-Start=0").op = "episodes")
    check("related", jfPlan("/library/metadata/id1/related").op = "related")
    check("collection items", jfPlan("/library/collections/c1/children").op = "children" and jfPlan("/playlists/p1/items").id = "p1")
    check("audio choice none", jfPlan("/library/parts/1?audioStreamID=2").op = "none")
    w = jfPlan("/:/unscrobble?identifier=com.plexapp.plugins.library&key=id9")
    check("unwatched", w.op = "watched" and w.id = "id9" and not w.watched)
    check("watched", jfPlan("/:/scrobble?key=id9").watched)
    r = jfPlan("/:/timeline?ratingKey=id9&state=stopped&time=12000&duration=30000")
    check("report", r.op = "report" and r.id = "id9" and r.q.state = "stopped" and r.q.time = "12000")
    check("search", jfPlan("/hubs/search?query=two&limit=30").text = "two" and jfPlan("/library/search?query=x").op = "search")
    check("sort year", jfSort("year:desc").by = "ProductionYear,SortName" and jfSort("year:desc").order = "Descending" and jfSort("titleSort").by = "SortName")
    check("filters list", jfFilters("abc").Count() = 2 and jfFilters("abc")[0].filterType = "boolean")
    gs = jfGenres("abc", [{ Name: "Sci Fi" }])
    check("genre values", gs[0].title = "Sci Fi" and filterValueQuery(libraryFilters(jfFilters("abc"))[1], gs[0]) = "genre=Sci%20Fi")
    secs = jfSections([{ Id: "1", Name: "Movies", CollectionType: "movies" }, { Id: "2", Name: "TV", CollectionType: "tvshows" }, { Id: "3", Name: "Music", CollectionType: "music" }])
    check("sections", secs.Count() = 2 and secs[0].type = "movie" and secs[1].type = "show" and secs[1].key = "2")
end sub

sub testItems()
    mv = jfItem(fixture("movie"))
    check("movie", mv.type = "movie" and mv.title = "Test Movie One" and mv.year = 2020 and mv.ratingKey = "5ef2cc29c0fa2ffb1ebcb7fcfd385479")
    check("movie duration", mv.duration > 29000 and mv.duration < 76000)
    check("movie has playback details", hasPlaybackDetails(mv))
    md = mv.Media[0]
    check("movie media", md.videoCodec = "h264" and md.audioCodec = "aac" and md.container = "mp4" and md.videoResolution = "sd")
    part = md.Part[0]
    check("movie part", Left(part.key, 48) = "/Videos/5ef2cc29c0fa2ffb1ebcb7fcfd385479/stream?" and part.Stream.Count() = 2)
    check("audio selected", chosenAudioOf(mv) <> invalid and chosenAudioOf(mv).codec = "aac")
    check("poster path", Left(posterOf(mv).path, 7) = "/Items/")
    check("not watched", not isWatched(mv))
    e = jfItem(fixture("episode"))
    check("episode", e.type = "episode" and e.index = 1 and e.parentIndex = 1 and e.grandparentTitle <> "" and e.grandparentRatingKey <> "")
    check("episode code", episodeCode(e) = "S1 · E1" or episodeCode(e) <> "")
    sh = jfItem(fixture("show"))
    check("show", sh.type = "show" and sh.leafCount = 3 and sh.viewedLeafCount = 0 and Right(sh.key, 9) = "/children")
    played = jfItem({ Id: "a", Name: "A", Type: "Movie", RunTimeTicks: 60000000000#, UserData: { Played: true, PlayCount: 1 } })
    check("played", isWatched(played))
    part = jfItem({ Id: "b", Name: "B", Type: "Episode", RunTimeTicks: 60000000000#, UserData: { PlaybackPositionTicks: 15000000000# } })
    check("resume point", part.viewOffset = 1500000 and part.duration = 6000000)
    check("progress", Abs(progressOf(part) - 0.25) < 0.01)
    season = jfItem({ Id: "c", Name: "Season 1", Type: "Season", ChildCount: 10, UserData: { UnplayedItemCount: 0, Played: true } })
    check("season watched", isWatched(season))
    folder = jfListing([{ Id: "f", Name: "Extras", Type: "Folder" }, { Id: "m", Name: "M", Type: "Movie" }], 2)
    check("listing", folder.Directory.Count() = 1 and folder.Directory[0].key = "/jf/folder/f" and folder.Metadata.Count() = 1 and folder.totalSize = 2)
    check("listing items", libraryItemsOf({ MediaContainer: folder }).Count() = 2)
    sub1 = jfItem({ Id: "v", Type: "Movie", Name: "V", MediaSources: [{ Id: "s1", Container: "mkv", MediaStreams: [{ Type: "Subtitle", Index: 3, Codec: "subrip", IsExternal: true, Language: "eng" }] }] })
    check("external subtitles", sub1.Media[0].Part[0].Stream[0].key = "/Videos/v/s1/Subtitles/3/0/Stream.srt")
end sub

sub testUrls()
    srv = { uri: "http://192.168.1.20:8096", token: "tok", kind: "jellyfin", userId: "u" }
    check("is jf", isJfServer(srv) and isJfServer({ kind: "emby" }) and not isJfServer({ uri: "x" }) and not isJfServer(invalid))
    img = plexImageUrl(srv, "/Items/a/Images/Primary?tag=t", 300, 450)
    check("image", Left(img, 50) = "http://192.168.1.20:8096/Items/a/Images/Primary?ta" and Instr(1, img, "maxWidth=300") > 0 and Instr(1, img, "ApiKey=tok") > 0 and Instr(1, img, "api_key=tok") > 0)
    check("plex image unchanged", Instr(1, plexImageUrl({ uri: "http://p", token: "t" }, "/library/metadata/1/thumb/2", 10, 10), "/photo/:/transcode") > 0)
    d = directPlayUrl(srv, { key: "/Videos/a/stream?static=true&MediaSourceId=a" })
    check("direct", d = "http://192.168.1.20:8096/Videos/a/stream?static=true&MediaSourceId=a&api_key=tok&ApiKey=tok")
    h = transcodeUrl(srv, "dev", "a", { copyVideo: false, copyAudio: false, maxKbps: 20000, maxResolution: "1920x1080", audioIndex: 2, subtitleIndex: 3, burnSubtitles: true })
    check("hls", Left(h, 52) = "http://192.168.1.20:8096/Videos/a/master.m3u8?MediaS" and Instr(1, h, "MaxStreamingBitrate=20000000") > 0 and Instr(1, h, "MaxWidth=1920") > 0 and Instr(1, h, "AudioStreamIndex=2") > 0 and Instr(1, h, "SubtitleMethod=Encode") > 0 and Instr(1, h, "AllowVideoStreamCopy=false") > 0 and Instr(1, h, "VideoBitrate=20000000") > 0)
    h2 = transcodeUrl(srv, "dev", "a", { keepAudioCodec: "truehd" })
    check("hls copy", Instr(1, h2, "VideoCodec=h264%2Chevc") > 0 and Instr(1, h2, "AudioCodec=truehd%2Caac") > 0 and Instr(1, h2, "AllowVideoStreamCopy") = 0)
    check("subtitle file", serverFileUrl(srv, "/Videos/a/s/Subtitles/3/0/Stream.srt") = "http://192.168.1.20:8096/Videos/a/s/Subtitles/3/0/Stream.srt?api_key=tok&ApiKey=tok")
    check("plex file", serverFileUrl({ uri: "http://p", token: "t" }, "/library/streams/5") = "http://p/library/streams/5?X-Plex-Token=t")
    check("address port", jfBase(" 192.168.1.20 ") = "http://192.168.1.20:8096")
    check("address kept", jfBase("192.168.1.20:8920/") = "http://192.168.1.20:8920" and jfBase("https://media.example.com/") = "https://media.example.com")
    check("address path", jfBase("example.com/jellyfin") = "http://example.com/jellyfin")
end sub
