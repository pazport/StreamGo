package app.flixgoplxy

import app.flixgoplxy.data.Directory
import app.flixgoplxy.data.LibraryBrowse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryBrowseTest {
    @Test fun kindsDependOnTheLibrary() {
        assertEquals(listOf("Movies", "Folders"), LibraryBrowse.kinds("movie").map { it.title })
        assertEquals(listOf(2, 3, 4, null), LibraryBrowse.kinds("show").map { it.type })
    }

    @Test fun serverSortsWithFallback() {
        val s = LibraryBrowse.sorts(listOf(Directory(key = "addedAt", descKey = "addedAt:desc", title = "Date Added", defaultDirection = "desc")))
        assertEquals(1, s.size)
        assertTrue(s[0].defaultDesc)
        assertEquals("addedAt:desc", LibraryBrowse.sortParam(s[0], true))
        assertEquals("addedAt", LibraryBrowse.sortParam(s[0], false))
        assertEquals(LibraryBrowse.fallbackSorts, LibraryBrowse.sorts(emptyList()))
    }

    @Test fun filtersSplitIntoOnOffAndLists() {
        val f = LibraryBrowse.filters(listOf(
            Directory(filter = "unwatched", filterType = "boolean", title = "Unwatched", key = "/library/sections/1/unwatched"),
            Directory(filter = "genre", filterType = "string", title = "Genre", key = "/library/sections/1/genre"),
            Directory(key = "x", title = "not a filter"),
        ))
        assertEquals(2, f.size)
        assertTrue(f[0].boolean)
        assertFalse(f[1].boolean)
        assertEquals("unwatched=1", LibraryBrowse.applyBoolean(f[0]).query)
        assertEquals("genre=28", LibraryBrowse.applyValue(f[1], Directory(key = "28", title = "Action", fastKey = "/library/sections/1/all?genre=28")).query)
        assertEquals("Genre: Sci Fi", LibraryBrowse.applyValue(f[1], Directory(key = "Sci Fi", title = "Sci Fi")).label)
        assertEquals("genre=Sci+Fi", LibraryBrowse.applyValue(f[1], Directory(key = "Sci Fi", title = "Sci Fi")).query)
    }

    @Test fun listPaths() {
        val movies = LibraryBrowse.kinds("movie")
        assertEquals("/library/sections/1/all?type=1&sort=titleSort", LibraryBrowse.listPath("1", movies[0], "titleSort", LibraryBrowse.Applied.All))
        assertEquals("/library/sections/1/all?type=1&sort=year:desc&unwatched=1",
            LibraryBrowse.listPath("1", movies[0], "year:desc", LibraryBrowse.Applied("Unwatched", "unwatched=1")))
        assertEquals("/library/sections/1/folder", LibraryBrowse.listPath("1", movies[1], "titleSort", LibraryBrowse.Applied.All))
        assertEquals("/library/sections/1/folder?parent=9", LibraryBrowse.listPath("1", movies[1], "titleSort", LibraryBrowse.Applied.All, "/library/sections/1/folder?parent=9"))
    }

    @Test fun categoryColoursCycle() {
        assertEquals(LibraryBrowse.categoryColor(0), LibraryBrowse.categoryColor(LibraryBrowse.categoryColors.size))
        assertTrue(LibraryBrowse.categoryColor(0) != LibraryBrowse.categoryColor(1))
        assertEquals("13,587", LibraryBrowse.countLabel(13587))
    }
}
