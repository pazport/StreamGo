sub init()
    t = currentTheme()
    m.panel = m.top.findNode("panel")
    m.panel.color = withAlphaOf(t.surfaceHigh, 170)
    m.lines = m.top.findNode("lines")
end sub

' Same as Ui.brs's withAlpha (not loaded here).
function withAlphaOf(color as string, alpha as integer) as string
    hexes = "0123456789ABCDEF"
    return Left(color, 8) + Mid(hexes, Int(alpha / 16) + 1, 1) + Mid(hexes, (alpha mod 16) + 1, 1)
end function

sub showContent()
    c = m.top.itemContent
    if c = invalid then return
    m.lines.removeChildrenIndex(m.lines.getChildCount(), 0)
    t = currentTheme()
    facts = c.facts
    if facts = invalid then return
    perColumn = Int((facts.Count() + 1) / 2)
    colW = Int((numOr(m.top.width, 1740) - 60) / 2)
    i = 0
    for each kv in facts
        col = Int(i / perColumn)
        row = i mod perColumn
        x = col * (colW + 20)
        y = row * 44
        a = CreateObject("roSGNode", "Label")
        a.text = kv[0]
        setFont(a, "font", 24, true)
        a.color = t.muted
        a.translation = [x, y]
        m.lines.appendChild(a)
        b = CreateObject("roSGNode", "Label")
        b.text = kv[1]
        setFont(b, "font", 24)
        b.color = t.text
        b.width = colW - 170
        b.translation = [x + 160, y]
        m.lines.appendChild(b)
        i = i + 1
    end for
end sub

sub layout()
    m.panel.width = m.top.width
    m.panel.height = m.top.height
    showContent()
end sub

sub onFocusPercent()
    m.panel.opacity = 0.8 + 0.2 * m.top.focusPercent
end sub
