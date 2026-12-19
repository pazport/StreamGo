' Screen basics (BaseScreen calls these; screens override start/focusDefault/refreshScreen/
' closeScreen) and small helpers for building themed views in code.

sub onTakeFocus()
    if m.started <> true
        m.started = true
        start()
    end if
    focusDefault()
end sub

sub onRefresh()
    refreshScreen()
end sub

sub onClosing()
    closeScreen()
end sub

sub start()
end sub

sub focusDefault()
    m.top.setFocus(true)
end sub

sub refreshScreen()
end sub

sub closeScreen()
end sub

function addLabel(parent as object, text as string, x as integer, y as integer, size as integer, color as string, bold = false as boolean, width = 0 as integer) as object
    l = CreateObject("roSGNode", "Label")
    l.text = text
    l.translation = [x, y]
    setFont(l, "font", size, bold)
    l.color = color
    if width > 0
        l.width = width
        l.wrap = false
    end if
    parent.appendChild(l)
    return l
end function

' "StreamGo" in the theme's accent, as on Android.
function addLogo(parent as object, x as integer, y as integer) as object
    g = CreateObject("roSGNode", "Group")
    g.translation = [x, y]
    t = currentTheme()
    a = addLabel(g, "Stream", 0, 0, 52, t.primary, true)
    b = addLabel(g, "Go", Int(a.boundingRect().width) + 2, 0, 52, t.secondary, true)
    parent.appendChild(g)
    return g
end function

function addRect(parent as object, x as integer, y as integer, w as integer, h as integer, color as string) as object
    r = CreateObject("roSGNode", "Rectangle")
    r.translation = [x, y]
    r.width = w
    r.height = h
    r.color = color
    parent.appendChild(r)
    return r
end function

' Colour with a new alpha (0..255), e.g. withAlpha("0x22D3EEFF", 64).
function withAlpha(color as string, alpha as integer) as string
    hexes = "0123456789ABCDEF"
    return Left(color, 8) + Mid(hexes, Int(alpha / 16) + 1, 1) + Mid(hexes, (alpha mod 16) + 1, 1)
end function

' A ContentNode for a Plex item, for the poster/wide item components.
function itemNode(item as object, kind as string) as object
    n = CreateObject("roSGNode", "ContentNode")
    if kind = "wide"
        art = wideOf(item)
    else if kind = "backdrop"
        art = backdropOf(item)
        kind = "art"
    else
        art = posterOf(item)
    end if
    subText = subtitleOf(item)
    n.addFields({
        kind: kind
        ratingKey: strOr(item.ratingKey, "")
        itemType: strOr(item.type, "")
        artPath: strOr(art.path, "")
        artGuid: strOr(art.guid, "")
        backdrop: art.backdrop
        progress: progressOf(item)
        subtitle: subText
        raw: trimItem(item)
    })
    n.title = displayTitle(item)
    return n
end function

function menuNode(title as string, action as string, extra = invalid as dynamic) as object
    n = CreateObject("roSGNode", "ContentNode")
    n.addFields({ kind: "menu", action: action, extra: extra })
    n.title = title
    return n
end function

' A ContentNode for someone in the cast or crew (from peopleOf), for the round PosterItem.
function personNode(p as object) as object
    n = CreateObject("roSGNode", "ContentNode")
    n.addFields({
        kind: "person"
        ratingKey: ""
        itemType: "person"
        artPath: p.thumb
        artGuid: ""
        backdrop: false
        progress: -1
        subtitle: p.label
        person: p
    })
    n.title = p.name
    return n
end function

' True when [sel] (a RowList's rowItemFocused) names an item in [rowCount] rows. It's an empty
' list while the list has never had focus, e.g. on a screen behind another one.
function isRowItem(sel as dynamic, rowCount as integer) as boolean
    if type(sel) <> "roArray" or sel.Count() < 2 then return false
    if sel[0] = invalid or sel[1] = invalid then return false
    return sel[0] >= 0 and sel[0] < rowCount and sel[1] >= 0
end function

' The list draws the focus ring itself, on top of the item that has focus. This works on every
' Roku, rather than relying on what each item component is told about focus. Nothing is drawn
' where the focus was once the list loses it.
sub useFocusRing(list as object)
    t = currentTheme()
    list.drawFocusFeedback = true
    list.drawFocusFeedbackOnTop = true
    list.focusBitmapUri = themeImage(t, "focus.9.png")
    list.focusFootprintBitmapUri = "pkg:/images/clear.png"
end sub
