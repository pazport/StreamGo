sub init()
    m.top.functionName = "artLoop"
end sub

sub artLoop()
    port = CreateObject("roMessagePort")
    m.top.observeField("request", port)
    cache = {}
    queue = []
    queued = {}
    running = {}
    while true
        msg = wait(0, port)
        t = type(msg)
        if t = "roSGNodeEvent"
            guid = msg.getData().guid
            if guid <> invalid and Left(guid, 7) = "plex://"
                if cache.DoesExist(guid)
                    m.top.result = cache[guid]
                else if not queued.DoesExist(guid)
                    queued[guid] = true
                    queue.Push(guid)
                end if
            end if
        else if t = "roUrlEvent"
            key = msg.GetSourceIdentity().ToStr()
            guid = running[key].guid
            running.Delete(key)
            art = { poster: "", backdrop: "" }
            if msg.GetResponseCode() = 200 then art = pickOnlineArt(ParseJson(msg.GetString()))
            entry = { guid: guid, poster: art.poster, backdrop: art.backdrop }
            cache[guid] = entry
            queued.Delete(guid)
            m.top.result = entry
        end if
        ' Up to 6 lookups at once.
        while queue.Count() > 0 and running.Count() < 6
            guid = queue.Shift()
            parts = guid.Split("/")
            id = parts[parts.Count() - 1]
            x = newTransfer("https://metadata.provider.plex.tv/library/metadata/" + id, plexHeaders(m.global.clientId, m.global.userToken))
            x.SetMessagePort(port)
            if x.AsyncGetToString()
                running[x.GetIdentity().ToStr()] = { guid: guid, xfer: x }
            end if
        end while
    end while
end sub
