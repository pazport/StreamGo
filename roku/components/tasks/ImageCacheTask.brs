' Artwork: up to 20 MB (about 400-500 posters). Saved screen answers: up to 5 MB, and nothing
' unused for 30 days. The oldest go first.
sub init()
    m.top.functionName = "cacheLoop"
end sub

sub cacheLoop()
    port = CreateObject("roMessagePort")
    m.top.observeField("request", port)
    m.fs = CreateObject("roFileSystem")
    ' Files sit in cachefs: itself, named img-… and list-….
    keepWithin("list-", 5 * 1024 * 1024, 30)
    m.images = keepWithin("img-", 20 * 1024 * 1024, 0)
    publishSaved()
    queue = []
    queued = {}
    while true
        ' Waits for work; between downloads only looks for new requests.
        if queue.Count() = 0 then msg = wait(0, port) else msg = port.GetMessage()
        if type(msg) = "roSGNodeEvent"
            req = msg.getData()
            if isTrue(req.clear)
                for each f in m.fs.GetDirectoryListing("cachefs:/")
                    if Left(f, 4) = "img-" or Left(f, 5) = "list-" then m.fs.Delete("cachefs:/" + f)
                end for
                m.images = { files: [], total: 0 }
                publishSaved()
                queue = []
                queued = {}
            else if req.write <> invalid and req.text <> invalid
                WriteAsciiFile(req.write, req.text)
            else if req.url <> invalid and req.file <> invalid and not queued.DoesExist(req.file)
                ' A saved copy that wouldn't load: replace it.
                ' (Not one saved in the last minute: that's a fresh copy, maybe of a cover shown twice.)
                if isTrue(req.replace) and m.fs.Exists(req.file) and fileAge(req.file) > 60
                    m.fs.Delete(req.file)
                    forgetImage(req.file)
                end if
                if not m.fs.Exists(req.file)
                    queued[req.file] = true
                    queue.Push(req)
                end if
            end if
        end if
        ' One at a time, so saving never competes with what's loading on screen.
        if queue.Count() > 0
            job = queue.Shift()
            queued.Delete(job.file)
            save(job.url, job.file)
        end if
        if queue.Count() = 0 and m.unpublished = true then publishSaved()
    end while
end sub

sub save(url as string, file as string)
    if m.fs.Exists(file) then return
    x = newTransfer(url, invalid)
    x.EnableEncodings(false)
    part = file + ".part"
    if x.GetToFile(part) = 200 and m.fs.Exists(part)
        m.fs.Rename(part, file)
        addImage(file)
        publishSoon()
    else
        m.fs.Delete(part)
    end if
end sub

' Deletes the files named [prefix]… unused for [maxDays] (0 = no age limit), then the oldest
' until they take at most [limit] bytes. Returns the rest, oldest first, with their total size.
function keepWithin(prefix as string, limit as integer, maxDays as integer) as object
    now = CreateObject("roDateTime").AsSeconds()
    files = []
    for each f in m.fs.GetDirectoryListing("cachefs:/")
        path = "cachefs:/" + f
        if Left(f, Len(prefix)) <> prefix
            ' someone else's
        else if Right(f, 5) = ".part"
            m.fs.Delete(path)
        else
            st = m.fs.Stat(path)
            if st <> invalid
                at = 0
                if st.mtime <> invalid then at = st.mtime.AsSeconds()
                size = numOr(st.size, 0)
                if maxDays > 0 and at > 0 and now - at > maxDays * 86400
                    m.fs.Delete(path)
                else
                    files.Push({ path: path, at: at, size: size })
                end if
            end if
        end if
    end for
    files.SortBy("at")
    total = 0
    for each f in files
        total = total + f.size
    end for
    while total > limit and files.Count() > 0
        f = files.Shift()
        m.fs.Delete(f.path)
        total = total - f.size
    end while
    return { files: files, total: total, limit: limit }
end function

sub addImage(path as string)
    st = m.fs.Stat(path)
    size = 0
    if st <> invalid then size = numOr(st.size, 0)
    m.images.files.Push({ path: path, size: size })
    m.images.total = m.images.total + size
    while m.images.total > 20 * 1024 * 1024 and m.images.files.Count() > 0
        f = m.images.files.Shift()
        m.fs.Delete(f.path)
        m.images.total = m.images.total - f.size
    end while
end sub

' Seconds since [path] was written.
function fileAge(path as string) as integer
    st = m.fs.Stat(path)
    if st = invalid or st.mtime = invalid then return 0
    return CreateObject("roDateTime").AsSeconds() - st.mtime.AsSeconds()
end function

' Tells the screens at most every few seconds: each time costs the screens a moment, and that
' shows as stutter while scrolling.
sub publishSoon()
    if m.lastPublish = invalid then m.lastPublish = CreateObject("roTimespan")
    if m.lastPublish.TotalMilliseconds() > 5000 then publishSaved() else m.unpublished = true
end sub

' Tells the screens which pictures are saved (see the "saved" field).
sub publishSaved()
    m.unpublished = false
    if m.lastPublish = invalid then m.lastPublish = CreateObject("roTimespan")
    m.lastPublish.Mark()
    have = {}
    for each f in m.images.files
        have[f.path] = true
    end for
    m.top.saved = have
end sub

sub forgetImage(path as string)
    keep = []
    for each f in m.images.files
        if f.path <> path then keep.Push(f) else m.images.total = m.images.total - f.size
    end for
    m.images.files = keep
    publishSaved()
end sub
