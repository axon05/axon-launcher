package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeModeTest {
    private val entries = listOf(
        CatalogEntry("a", "A", "app", ""),
        CatalogEntry("b", "B", "app", ""),
        CatalogEntry("c", "C", "app", ""),
        CatalogEntry("com.android.vending", "Play Store", "app", ""),
    )

    @Test
    fun classicRowKeepsPinnedOrderAndSkipsMissingAndHidden() {
        val row = AppOrder.classicEntries(entries, listOf("c", "gone", "com.android.vending", "a"))
        assertEquals(listOf("c", "a"), row.map { it.appId })
    }

    @Test
    fun pinAndUnpin() {
        assertEquals(listOf("a", "b"), AppOrder.pin(listOf("a"), "b"))
        assertEquals(listOf("a"), AppOrder.pin(listOf("a"), "a"))
        assertEquals(listOf("b"), AppOrder.unpin(listOf("a", "b"), "a"))
    }

    @Test
    fun moveStopsAtTheEnds() {
        val ids = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), AppOrder.move(ids, "a", 1))
        assertEquals(listOf("a", "c", "b"), AppOrder.move(ids, "c", -1))
        assertEquals(ids, AppOrder.move(ids, "a", -1))
        assertEquals(ids, AppOrder.move(ids, "c", 1))
        assertEquals(ids, AppOrder.move(ids, "x", 1))
    }
}
