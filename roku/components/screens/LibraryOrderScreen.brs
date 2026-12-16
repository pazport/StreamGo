' Settings > Library order. OK picks a library up; Up and Down then move it; OK drops it.
' Saved as you go (per server), and the home screen uses it when you go back.
sub start()
    t = currentTheme()
    addLabel(m.top, "Library order", 140, 110, 56, t.text, true)
    m.hint = addLabel(m.top, "Loading…", 140, 190, 26, t.muted, false, 1640)
    m.hint.wrap = true
    m.list = m.top.findNode("list")
    m.list.color = t.text
    m.list.focusedColor = t.onPrimary
    setFont(m.list, "font", 32)
    setFont(m.list, "focusedFont", 32, true)
    m.list.focusBitmapUri = themeImage(t, "btn_focus.9.png")
    m.list.observeField("itemSelected", "onSelect")
    m.list.observeField("itemFocused", "onFocus")
    m.sections = []
    m.keys = []
    m.held = -1
    startRequest(serverRequest("/library/sections"), "onSections")
end sub

sub focusDefault()
    m.list.setFocus(true)
end sub

sub onSections(event as object)
    r = event.getData()
    for each d in directoriesOf(r)
        dt = strOr(d.type, "")
        if dt = "movie" or dt = "show" then m.sections.Push({ key: strOr(d.key, ""), title: strOr(d.title, "") })
    end for
    if m.sections.Count() = 0
        m.hint.text = "Couldn't load your libraries. Check the server is running, then try again."
        return
    end if
    m.hint.text = "Select a library to pick it up, move it with Up and Down, then press OK to put it down. Search always stays first."
    m.keys = []
    for each s in orderSections(m.sections, libraryOrder())
        m.keys.Push(s.key)
    end for
    render(0)
end sub

sub render(focus as integer)
    titles = {}
    for each s in m.sections
        titles[s.key] = s.title
    end for
    content = CreateObject("roSGNode", "ContentNode")
    for i = 0 to m.keys.Count() - 1
        n = content.createChild("ContentNode")
        n.title = (i + 1).ToStr() + ".  " + titles[m.keys[i]]
        if i = m.held then n.title = n.title + "      (moving: Up / Down, OK to put down)"
    end for
    n = content.createChild("ContentNode")
    n.title = "Reset to the server's order"
    m.rendering = true
    m.list.content = content
    m.list.jumpToItem = focus
    m.rendering = false
end sub

sub onSelect()
    i = m.list.itemSelected
    if i >= m.keys.Count()
        ' Reset.
        regDelete(libraryOrderKey())
        m.held = -1
        m.keys = []
        for each s in m.sections
            m.keys.Push(s.key)
        end for
        render(i)
        return
    end if
    if m.held = i then m.held = -1 else m.held = i
    render(i)
end sub

' While a library is picked up, moving the focus moves the library with it.
sub onFocus()
    if m.rendering = true or m.held < 0 then return
    i = m.list.itemFocused
    if i = m.held then return
    if i >= m.keys.Count()
        m.list.jumpToItem = m.held ' can't go below the last library while moving one
        return
    end if
    m.keys = moveItem(m.keys, m.held, i)
    m.held = i
    saveLibraryOrder(m.keys)
    render(i)
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if press and key = "back" and m.held >= 0
        ' Put it down first; Back again leaves.
        m.held = -1
        render(m.list.itemFocused)
        return true
    end if
    return false
end function
