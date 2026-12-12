sub init()
    m.bg = m.top.findNode("bg")
    m.label = m.top.findNode("label")
    setFont(m.label, "font", 30, true)
end sub

sub layout()
    t = currentTheme()
    m.label.text = m.top.text
    ' Measure at natural width (a fixed width would measure itself and grow each time).
    m.label.width = 0
    w = Int(m.label.boundingRect().width) + 72
    if w < 150 then w = 150
    m.bg.width = w
    m.label.width = w
    m.top.buttonWidth = w
    if m.top.primary
        name = "btn"
        m.label.color = t.onPrimary
    else
        name = "btn2"
        m.label.color = t.text
    end if
    if m.top.highlighted then name = name + "_focus"
    m.bg.uri = themeImage(t, name + ".9.png")
end sub
