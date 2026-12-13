sub init()
    m.views = []
    m.top.observeField("focusedChild", "highlight")
end sub

sub build()
    for each v in m.views
        m.top.removeChild(v)
    end for
    m.views = []
    x = 0
    for each b in m.top.buttons
        v = CreateObject("roSGNode", "FlixButton")
        v.primary = isTrue(b.primary)
        v.text = b.text
        v.translation = [x, 0]
        m.top.appendChild(v)
        m.views.Push(v)
        x = x + v.buttonWidth + 20
    end for
    if x > 0 then x = x - 20
    m.top.width = x
    if m.top.focusIndex >= m.views.Count() then m.top.focusIndex = 0
    highlight()
end sub

sub highlight()
    focused = m.top.isInFocusChain()
    for i = 0 to m.views.Count() - 1
        m.views[i].highlighted = focused and i = m.top.focusIndex
    end for
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    n = m.views.Count()
    if key = "left" and m.top.focusIndex > 0
        m.top.focusIndex = m.top.focusIndex - 1
        return true
    else if key = "right" and m.top.focusIndex < n - 1
        m.top.focusIndex = m.top.focusIndex + 1
        return true
    else if key = "OK" and n > 0
        m.top.selected = m.top.focusIndex
        return true
    end if
    return false
end function
