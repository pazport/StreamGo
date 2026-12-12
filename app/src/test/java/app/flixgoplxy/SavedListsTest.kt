package app.flixgoplxy

import app.flixgoplxy.data.Metadata
import app.flixgoplxy.data.SavedLists
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class SavedListsTest {
    private val ser = ListSerializer(Metadata.serializer())

    @Test
    fun savesAndReadsBack() {
        val dir = Files.createTempDirectory("lists").toFile()
        SavedLists.attach(dir)
        SavedLists.write("srv|user|home", ser, listOf(Metadata(ratingKey = "1", type = "movie", title = "The Santa Clause", year = 1994)))
        val back = SavedLists.read("srv|user|home", ser)
        assertEquals("The Santa Clause", back?.single()?.title)
        assertNull(SavedLists.read("other-server|user|home", ser))
        SavedLists.clear()
        assertNull(SavedLists.read("srv|user|home", ser))
    }

    @Test
    fun dropsOldAndKeepsUnderTheLimit() {
        val dir = Files.createTempDirectory("lists").toFile()
        SavedLists.attach(dir)
        val now = System.currentTimeMillis()
        val stale = java.io.File(dir, "stale.json").apply { writeText("[]"); setLastModified(now - SavedLists.MAX_AGE_MS - 1000) }
        val big = ByteArray(8 * 1024 * 1024)
        val oldest = java.io.File(dir, "a.json").apply { writeBytes(big); setLastModified(now - 3000) }
        val middle = java.io.File(dir, "b.json").apply { writeBytes(big); setLastModified(now - 2000) }
        val newest = java.io.File(dir, "c.json").apply { writeBytes(big); setLastModified(now - 1000) }
        SavedLists.prune(now)
        assertEquals(listOf(false, false, true, true), listOf(stale, oldest, middle, newest).map { it.exists() })
    }
}
