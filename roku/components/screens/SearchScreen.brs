' Type with the on-screen keyboard; results update as you type. Right moves to the results.
sub start()
    t = currentTheme()
    addLabel(m.top, "Search", 90, 60, 52, t.text, true)
    m.status = addLabel(m.top, "Movies, shows and episodes on " + currentServer().name, 700, 100, 26, t.muted, false, 1100)
    m.keyboard = m.top.findNode("keyboard")
    m.keyboard.observeField("text", "onText")
    m.grid = m.top.findNode("grid")
    m.grid.observeField("itemSelected", "onSelected")
    m.debounce = CreateObject("roSGNode", "Timer")
    m.debounce.duration = 0.6
    m.debounce.observeField("fire", "search")
    m.top.appendChild(m.debounce)
    m.query = ""
end sub

sub focusDefault()
    m.keyboard.setFocus(true)
end sub

sub onText()
    m.debounce.control = "stop"
    m.debounce.control = "start"
end sub

sub search()
    q = m.keyboard.text.Trim()
    if q = m.query then return
    m.query = q
    if Len(q) < 2
        m.grid.content = CreateObject("roSGNode", "ContentNode")
        return
    end if
    m.status.text = "Searching…"
    req = serverRequest("/hubs/search", [["query", q], ["limit", 30]])
    req.id = q
    startRequest(req, "onResults")
end sub

sub onResults(event as object)
    r = event.getData()
    if r.id <> m.query then return ' an older search
    root = CreateObject("roSGNode", "ContentNode")
    for each h in hubsOf(r)
        if h.Metadata <> invalid
            for each it in h.Metadata
                t = strOr(it.type, "")
                if t = "movie" or t = "show" or t = "episode" then root.appendChild(itemNode(it, "poster"))
            end for
        end if
    end for
    m.grid.content = root
    if root.getChildCount() = 0
        m.status.text = "Nothing found for " + Chr(34) + m.query + Chr(34) + "."
    else
        m.status.text = root.getChildCount().ToStr() + " results"
    end if
end sub

sub onSelected()
    node = m.grid.content.getChild(m.grid.itemSelected)
    navigate({ to: "details", ratingKey: node.ratingKey, item: node.raw })
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "right" and m.keyboard.isInFocusChain() and m.grid.content <> invalid and m.grid.content.getChildCount() > 0
        m.grid.setFocus(true)
        return true
    else if key = "left" and m.grid.isInFocusChain()
        m.keyboard.setFocus(true)
        return true
    end if
    return false
end function
