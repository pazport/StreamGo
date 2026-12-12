sub init()
    t = currentTheme()
    m.ring = m.top.findNode("ring")
    m.ring.uri = themeImage(t, "focus.9.png")
    m.name = m.top.findNode("name")
    m.name.font = sysFont(28, true)
    m.name.color = t.text
    m.desc = m.top.findNode("desc")
    m.desc.font = sysFont(22)
    m.desc.color = t.muted
end sub

sub showContent()
    c = m.top.itemContent
    m.top.findNode("swatch").uri = "pkg:/images/themes/" + c.themeId + "/swatch.png"
    m.name.text = c.title
    if isTrue(c.current) then m.desc.text = "Selected" else m.desc.text = c.desc
    onFocusPercent()
end sub

sub onFocusPercent()
    c = m.top.itemContent
    f = m.top.focusPercent
    if c <> invalid and isTrue(c.current) and f < 0.6 then f = 0.6
    m.ring.opacity = f
end sub
