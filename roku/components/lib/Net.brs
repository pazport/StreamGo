' roUrlTransfer set up for Plex: HTTPS certificates, gzip, error bodies kept.
function newTransfer(url as string, headers as dynamic) as object
    xfer = CreateObject("roUrlTransfer")
    xfer.SetUrl(url)
    xfer.SetCertificatesFile("common:/certs/ca-bundle.crt")
    xfer.InitClientCertificates()
    xfer.EnableEncodings(true)
    xfer.RetainBodyOnError(true)
    if headers <> invalid then xfer.SetHeaders(headers)
    return xfer
end function

