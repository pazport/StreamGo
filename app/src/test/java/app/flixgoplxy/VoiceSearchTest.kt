package app.flixgoplxy

import app.flixgoplxy.data.VoiceSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceSearchTest {
    @Test fun bestMatch() {
        assertEquals("the matrix", VoiceSearch.bestOf(listOf("  the   matrix ", "the mattress")))
        assertEquals("dune", VoiceSearch.bestOf(listOf("", " ", "dune")))
        assertNull(VoiceSearch.bestOf(emptyList()))
        assertNull(VoiceSearch.bestOf(null))
    }
}
