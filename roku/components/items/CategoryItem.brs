sub init()
    m.card = m.top.findNode("card")
    m.mask = m.top.findNode("mask")
    m.fill = m.top.findNode("fill")
    m.art = m.top.findNode("art")
    allowHttps(m.art)
    m.tint = m.top.findNode("tint")
    m.name = m.top.findNode("name")
    m.ring = m.top.findNode("ring")
    m.dim = m.top.findNode("dim")
    t = currentTheme()
    m.ring.uri = themeImage(t, "focus.9.png")
    m.name.color = "0xFFFFFFFF"
    setFont(m.name, "font", 34, true)
end sub

sub showContent()
    c = m.top.itemContent
    if c = invalid then return
    m.name.text = c.title
    m.fill.color = c.color
    m.tint.color = withAlphaOf(c.color, 200)
    m.art.uri = strOr(c.artUrl, "")
    c.observeFieldScoped("artUrl", "onArt")
    onFocusPercent()
end sub

sub onArt()
    c = m.top.itemContent
    if c <> invalid then m.art.uri = strOr(c.artUrl, "")
end sub

function withAlphaOf(color as string, alpha as integer) as string
    hexes = "0123456789ABCDEF"
    return Left(color, 8) + Mid(hexes, Int(alpha / 16) + 1, 1) + Mid(hexes, (alpha mod 16) + 1, 1)
end function

sub layout()
    w = m.top.width
    h = m.top.height
    if w <= 0 or h <= 0 then return
    for each n in [m.fill, m.art, m.tint, m.name, m.dim]
        n.width = w
        n.height = h
    end for
    m.mask.maskUri = themeImage(currentTheme(), "mask_wide.png")
    m.mask.maskSize = [w, h]
    m.ring.width = w + 12
    m.ring.height = h + 12
    m.ring.translation = [-6, -6]
    m.card.scaleRotateCenter = [w / 2, h / 2]
end sub

sub onFocusPercent()
    f = shownFocus()
    m.ring.opacity = 0 ' the list draws the focus ring (useFocusRing)
    s = 1 + 0.04 * f
    m.card.scale = [s, s]
    m.dim.opacity = 1 - focusDim()
end sub
