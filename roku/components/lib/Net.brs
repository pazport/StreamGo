' roUrlTransfer set up for Plex: HTTPS certificates, gzip, error bodies kept.
function newTransfer(url as string, headers as dynamic) as object
    xfer = CreateObject("roUrlTransfer")
    token = ""
    if headers <> invalid and headers["X-Plex-Token"] <> invalid then token = headers["X-Plex-Token"]
    xfer.SetUrl(withTokenInUrl(url, token))
    xfer.SetCertificatesFile("common:/certs/ca-bundle.crt")
    xfer.InitClientCertificates()
    xfer.EnableEncodings(true)
    xfer.RetainBodyOnError(true)
    if headers <> invalid then xfer.SetHeaders(headers)
    return xfer
end function


' Turns a finished request into the response screens get: records failures in Recent errors,
' and parses JSON or XML as asked.
function finishResponse(req as object, resp as object) as object
    if not resp.ok and not isTrue(req.quiet)
        why = "HTTP " + resp.code.ToStr()
        if resp.code < 0 then why = strOr(resp.text, "no answer")
        recordError("Request " + errorPathOf(strOr(req.url, "")), why + "; server " + errorHostOf(strOr(req.url, "")))
    end if
    parse = strOr(req.parse, "")
    if resp.ok and parse = "json" and resp.text <> ""
        resp.json = ParseJson(fixCaseClashes(resp.text))
    else if resp.ok and parse = "xml"
        x = CreateObject("roXMLElement")
        if x.Parse(resp.text)
            resp.attrs = x.GetAttributes()
            items = []
            if req.xmlTag <> invalid
                for each e in x.GetNamedElements(req.xmlTag)
                    items.Push(e.GetAttributes())
                end for
            end if
            resp.items = items
        end if
    end if
    return resp
end function

' The server wasn't reached: no connection, a time-out, or a gateway saying it couldn't get there.
function noAnswer(code as integer) as boolean
    return code < 0 or code = 502 or code = 503 or code = 504
end function
