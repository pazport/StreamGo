' Everything in the movie and TV libraries a person is in. The component calls
' findWithPerson(kind, id) and defines onPersonResults(items), which gets the titles newest
' first once every library has answered. kind: actor, director, writer or producer.

sub findWithPerson(kind as string, id as string)
    m.personQuery = { kind: kind, id: id, waiting: 0, items: [], seen: {} }
    startRequest(serverRequest("/library/sections"), "onPersonSections")
end sub

sub onPersonSections(event as object)
    q = m.personQuery
    for each d in directoriesOf(event.getData())
        t = strOr(d.type, "")
        if t = "movie" or t = "show"
            q.waiting = q.waiting + 1
            startRequest(serverRequest("/library/sections/" + strOr(d.key, "") + "/all", [[q.kind, q.id]]), "onPersonPage")
        end if
    end for
    if q.waiting = 0 then onPersonResults([])
end sub

sub onPersonPage(event as object)
    q = m.personQuery
    q.items.Append(newItems(metadataOf(event.getData()), q.seen))
    q.waiting = q.waiting - 1
    if q.waiting = 0 then onPersonResults(sortByYearDesc(q.items))
end sub
