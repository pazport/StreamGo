sub init()
    t = currentTheme()
    m.top.findNode("fill").color = t.primary
    m.initial = m.top.findNode("initial")
    m.initial.font = sysFont(84, true)
    m.initial.color = t.onPrimary
    m.name = m.top.findNode("name")
    m.name.font = sysFont(28, true)
    m.name.color = t.text
    m.note = m.top.findNode("note")
    m.note.font = sysFont(22)
    m.note.color = t.muted
end sub

sub showContent()
    c = m.top.itemContent
    m.name.text = c.title
    m.initial.text = UCase(Left(c.title, 1))
    m.top.findNode("photo").uri = c.photo
    m.top.findNode("lock").visible = isTrue(c.locked)
    if isTrue(c.current) then m.note.text = "Watching now" else m.note.text = ""
end sub

sub onFocusPercent()
    s = 1 + 0.08 * m.top.focusPercent
    m.top.findNode("avatar").scale = [s, s]
end sub
