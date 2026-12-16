package app.flixgoplxy

import app.flixgoplxy.data.LibraryOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryOrderTest {
    private val libs = listOf("1" to "Movies", "2" to "TV", "3" to "Kids", "4" to "4K")

    @Test fun savedOrderFirst_thenTheRest() {
        assertEquals(listOf("3", "1", "2", "4"), LibraryOrder.apply(libs, listOf("3", "1")) { it.first }.map { it.first })
    }

    @Test fun removedLibrariesAreIgnored_andNoOrderKeepsTheServers() {
        assertEquals(listOf("4", "1", "2", "3"), LibraryOrder.apply(libs, listOf("9", "4")) { it.first }.map { it.first })
        assertEquals(libs, LibraryOrder.apply(libs, emptyList()) { it.first })
    }

    @Test fun move() {
        assertEquals(listOf("d", "a", "b", "c"), LibraryOrder.move(listOf("a", "b", "c", "d"), 3, 0))
        assertEquals(listOf("b", "a", "c"), LibraryOrder.move(listOf("a", "b", "c"), 0, 1))
        assertEquals(listOf("a", "b"), LibraryOrder.move(listOf("a", "b"), 1, 2))
    }

    @Test fun parse() {
        assertEquals(listOf("3", "1", "2"), LibraryOrder.parse("3,1,,2"))
        assertEquals(emptyList<String>(), LibraryOrder.parse(null))
    }
}
