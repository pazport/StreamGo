sub init()
    t = currentTheme()
    m.bg = m.top.findNode("bg")
    m.bg.color = withAlpha(t.surface, 170)
    m.thumb = m.top.findNode("thumb")
    m.title = m.top.findNode("title")
    setFont(m.title, "font", 32, true)
    m.title.color = t.text
    m.meta = m.top.findNode("meta")
    setFont(m.meta, "font", 24)
    m.meta.color = t.muted
    m.summary = m.top.findNode("summary")
    setFont(m.summary, "font", 22)
    m.summary.color = t.muted
end sub

sub showContent()
    c = m.top.itemContent
    if c = invalid then return
    it = c.raw
    m.title.text = strOr(it.index, "") + ".  " + strOr(it.title, "")
    meta = formatDuration(it.duration)
    if numOr(it.viewCount, 0) > 0 then meta = meta + "  ·  Watched"
    m.meta.text = meta
    m.summary.text = strOr(it.summary, "")
    n = itemNode(it, "wide")
    n.kind = "art"
    n.addFields({ showTick: true })
    m.thumb.itemContent = n
end sub

sub onFocusPercent()
    t = currentTheme()
    f = shownFocus()
    if f > 0.5 then m.bg.color = withAlpha(t.primary, 60) else m.bg.color = withAlpha(t.surface, 170)
end sub
