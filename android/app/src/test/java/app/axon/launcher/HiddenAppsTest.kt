package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class HiddenAppsTest {
    private val netflix = CatalogEntry("com.netflix.ninja", "Netflix", CatalogEntry.KIND_APP)
    private val youtube = CatalogEntry("com.google.android.youtube.tv", "YouTube", CatalogEntry.KIND_APP)
    private val hdmi = CatalogEntry("input.hw1", "HDMI 1", CatalogEntry.KIND_INPUT)
    private val all = listOf(netflix, youtube, hdmi)

    @Test fun hiddenAppsLeaveTheList() {
        assertEquals(listOf(youtube, hdmi), AppOrder.withoutHidden(all, listOf(netflix.appId)))
        assertEquals(listOf(netflix), AppOrder.onlyHidden(all, listOf(netflix.appId)))
    }

    @Test fun inputsCantBeHidden() {
        assertEquals(all, AppOrder.withoutHidden(all, listOf(hdmi.appId)))
        assertEquals(emptyList<CatalogEntry>(), AppOrder.onlyHidden(all, listOf(hdmi.appId)))
    }

    @Test fun nothingHiddenKeepsEverything() {
        assertEquals(all, AppOrder.withoutHidden(all, emptyList()))
        assertEquals(emptyList<CatalogEntry>(), AppOrder.onlyHidden(all, emptyList()))
    }

    @Test fun toggleHidesAndShowsAgain() {
        val hidden = AppOrder.toggleHidden(emptyList(), netflix.appId)
        assertEquals(listOf(netflix.appId), hidden)
        assertEquals(emptyList<String>(), AppOrder.toggleHidden(hidden, netflix.appId))
    }
}
