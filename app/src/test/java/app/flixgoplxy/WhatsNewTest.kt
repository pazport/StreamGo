package app.flixgoplxy

import app.flixgoplxy.data.WhatsNew
import app.flixgoplxy.data.WhatsNew.Change
import app.flixgoplxy.data.WhatsNew.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewTest {
    private val all = listOf(
        Release("1.0.26", listOf(Change("What's new popup"))),
        Release("1.0.25", emptyList()), // README only
        Release("1.0.24", listOf(Change("Details pages"))),
        Release("1.0.23", listOf(Change("Hardware decoder for 4K"))),
        Release("1.0.9", listOf(Change("Old"))),
    )

    private fun versions(list: List<Release>) = list.map { it.version }

    @Test fun showsEverythingSinceTheVersionLastSeenSkippingEmptyReleases() {
        assertEquals(listOf("1.0.26", "1.0.24"), versions(WhatsNew.onStart(all, "1.0.23", "1.0.26", isUpdate = true)))
    }

    @Test fun showsNothingTwiceOrOnAFreshInstall() {
        assertTrue(WhatsNew.onStart(all, "1.0.26", "1.0.26", isUpdate = true).isEmpty())
        assertTrue(WhatsNew.onStart(all, null, "1.0.26", isUpdate = false).isEmpty())
    }

    @Test fun updatingFromBeforeThisFeatureShowsJustTheCurrentRelease() {
        assertEquals(listOf("1.0.26"), versions(WhatsNew.onStart(all, null, "1.0.26", isUpdate = true)))
    }

    @Test fun versionsCompareAsNumbers() {
        assertTrue(WhatsNew.compare("1.0.9", "1.0.10") < 0)
        assertTrue(WhatsNew.compare("v1.1.0", "1.0.99") > 0)
        assertEquals(0, WhatsNew.compare("1.0.26", "v1.0.26"))
        assertEquals(listOf("1.0.24", "1.0.23"), versions(WhatsNew.since(all, "1.0.9", "1.0.24")))
    }

    @Test fun parsesWhatCiWrites() {
        val r = WhatsNew.parse("""[{"version":"1.0.26","changes":[{"title":"A","details":"B"}]},{"version":"1.0.25","changes":[]}]""")
        assertEquals("B", r[0].changes[0].details)
        assertTrue(r[1].changes.isEmpty())
    }
}
