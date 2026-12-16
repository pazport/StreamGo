sub init()
    m.tile = invalid
    m.tileType = ""
end sub

sub showContent()
    c = m.top.itemContent
    if c = invalid then return
    want = "PosterItem"
    if c.kind = "facts" then want = "FactsItem"
    if m.tileType <> want
        if m.tile <> invalid then m.top.removeChild(m.tile)
        m.tile = m.top.createChild(want)
        m.tileType = want
    end if
    layout()
    m.tile.itemContent = c
    onFocusPercent()
end sub

sub layout()
    if m.tile = invalid then return
    m.tile.width = m.top.width
    m.tile.height = m.top.height
end sub

sub onFocusPercent()
    if m.tile = invalid then return
    m.tile.rowListHasFocus = listHasFocusNow()
    m.tile.focusPercent = shownFocus()
end sub
