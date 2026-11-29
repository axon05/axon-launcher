package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppOrderTest {
    private val entries = listOf(
        CatalogEntry("com.zdf.mediathek", "ZDF", "app", ""),
        CatalogEntry("com.netflix.ninja", "Netflix", "app", ""),
        CatalogEntry("com.google.android.youtube.tv", "YouTube", "app", ""),
        CatalogEntry("com.spotify.tv.android", "Spotify", "app", ""),
        CatalogEntry("input.hw4", "HDMI 1", "input", ""),
    )

    @Test
    fun freshInstallPutsWellKnownAppsFirstThenTheRestByName() {
        val sorted = AppOrder.sortRecent(entries, emptyMap())
        assertEquals(
            listOf("YouTube", "Netflix", "Spotify", "HDMI 1", "ZDF"),
            sorted.map { it.name },
        )
    }

    @Test
    fun recentlyLaunchedAppearFirstFollowedByTheUnusedOnes() {
        val lastUsed = mapOf(
            "com.google.android.youtube.tv" to 2000L,
            "com.zdf.mediathek" to 5000L,
        )
        val sorted = AppOrder.sortRecent(entries, lastUsed)
        assertEquals(
            listOf("ZDF", "YouTube", "Netflix", "Spotify", "HDMI 1"),
            sorted.map { it.name },
        )
    }

    @Test
    fun homeEntriesAreCappedAtTwelve() {
        val many = (1..20).map { i ->
            CatalogEntry("app.$i", "App %02d".format(i), "app", "")
        }
        val home = AppOrder.homeEntries(many, mapOf("app.19" to 100L))
        assertEquals(AppOrder.MAX_HOME_TILES, home.size)
        assertEquals("app.19", home.first().appId)
    }

    @Test
    fun playStorePlayMoviesAndSettingsAreHiddenEverywhere() {
        val hidden = listOf(
            CatalogEntry("com.android.vending", "Play Store", "app", ""),
            CatalogEntry("com.google.android.videos", "Play Filme", "app", ""),
            CatalogEntry("com.android.tv.settings", "Einstellungen", "app", ""),
        )
        val all = entries + hidden
        val lastUsed = hidden.associate { it.appId to 9000L }
        val ids = hidden.map { it.appId }.toSet()
        assertTrue(AppOrder.homeEntries(all, lastUsed).none { it.appId in ids })
        for (sort in AllAppsSort.entries) {
            val list = AppOrder.sortAllApps(all, lastUsed, sort)
            assertTrue(list.none { it.appId in ids })
            assertEquals(entries.size, list.size)
        }
    }

    @Test
    fun recordLaunchAlwaysMovesEntryToFrontEvenWithSameClock() {
        val initial = mapOf("a" to 1000L, "b" to 2000L)
        val updated = AppOrder.recordLaunch(initial, "a", nowMs = 1500L)
        assertTrue(updated.getValue("a") > updated.getValue("b"))
    }

    @Test
    fun sortAllAppsSwitchesBetweenRecentAndName() {
        val lastUsed = mapOf("com.zdf.mediathek" to 9000L)
        val byRecent = AppOrder.sortAllApps(entries, lastUsed, AllAppsSort.RECENT)
        val byName = AppOrder.sortAllApps(entries, lastUsed, AllAppsSort.NAME)
        assertEquals("ZDF", byRecent.first().name)
        assertEquals("HDMI 1", byName.first().name)
    }

    @Test
    fun timestampsRoundTripThroughJson() {
        val original = mapOf("com.netflix.ninja" to 1700000000000L, "input.hw4" to 1700000005000L)
        val parsed = AppOrder.parseTimestamps(AppOrder.toJson(original))
        assertEquals(original, parsed)
        assertEquals(emptyMap<String, Long>(), AppOrder.parseTimestamps(null))
        assertEquals(emptyMap<String, Long>(), AppOrder.parseTimestamps("not-json"))
    }
}
