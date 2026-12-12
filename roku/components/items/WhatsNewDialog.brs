sub init()
    t = currentTheme()
    m.top.findNode("panel").color = t.surface
    m.top.findNode("accent").color = t.primary
    m.headingLabel = m.top.findNode("headingLabel")
    setFont(m.headingLabel, "font", 48, true)
    m.headingLabel.color = t.text
    m.noteLabel = m.top.findNode("noteLabel")
    setFont(m.noteLabel, "font", 26)
    m.noteLabel.color = t.muted
    m.text = m.top.findNode("text")
    setFont(m.text, "font", 28)
    m.text.color = t.text
    m.qr = m.top.findNode("qr")
    m.qrLabel = m.top.findNode("qrLabel")
    setFont(m.qrLabel, "font", 22)
    m.qrLabel.color = t.muted
    hint = m.top.findNode("hint")
    setFont(hint, "font", 24)
    hint.color = t.muted
    m.top.observeField("focusedChild", "onFocus")
end sub

sub layout()
    m.headingLabel.text = m.top.heading
    m.noteLabel.text = m.top.note
    top = 240
    if m.top.note <> "" then top = 250 + Int(m.noteLabel.boundingRect().height) + 20
    w = 1280
    if m.top.showQr then w = 920
    m.noteLabel.width = w
    m.text.translation = [320, top]
    m.text.width = w
    m.text.height = 860 - top
    m.text.text = m.top.body
    m.qr.visible = m.top.showQr
    m.qrLabel.visible = m.top.showQr
    m.qr.translation = [1300, 250]
    m.qrLabel.translation = [1300, 560]
end sub

' The text scrolls itself; keep focus on it whenever the dialog gets focus.
sub onFocus()
    if m.top.hasFocus() then m.text.setFocus(true)
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "OK" or key = "back"
        m.top.closed = true
        return true
    end if
    ' Nothing behind the dialog should move while it's open.
    return true
end function
