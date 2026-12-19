package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentSearchTest {
    @Test fun providersMapToTheirTvApps() {
        assertEquals("com.netflix.ninja", ContentSearch.appFor("Netflix"))
        assertEquals("com.netflix.ninja", ContentSearch.appFor("Netflix Standard with Ads"))
        assertEquals("com.amazon.amazonvideo.livingroom", ContentSearch.appFor("Amazon Prime Video"))
        assertEquals("com.amazon.amazonvideo.livingroom", ContentSearch.appFor("HBO Max Amazon Channel"))
        assertEquals("com.amazon.amazonvideo.livingroom", ContentSearch.appFor("ZDF Select Amazon Channel "))
        assertEquals("com.apple.atve.androidtv.appletv", ContentSearch.appFor("Apple TV Store"))
        assertEquals("com.apple.atve.androidtv.appletv", ContentSearch.appFor("ARD Plus Apple TV channel"))
        assertEquals("com.disney.disneyplus", ContentSearch.appFor("Disney Plus"))
        assertEquals("com.wbd.stream", ContentSearch.appFor("HBO Max"))
        assertEquals("de.prosiebensat1digital.seventv", ContentSearch.appFor("Joyn Plus"))
        assertEquals("de.cbc.vp2gen.rtlplus.tv", ContentSearch.appFor("RTL+"))
    }

    @Test fun storesWithoutATvAppMapToNothing() {
        assertNull(ContentSearch.appFor("Videobuster"))
        assertNull(ContentSearch.appFor("Rakuten TV"))
        assertNull(ContentSearch.appFor("JustWatch TV Free"))
    }

    @Test fun testTitlesArePublicDomainFilmsWithDrawnPosters() {
        val titles = ContentSearch.testTitles("anything")
        assertEquals(ContentSearch.TEST_TITLES.size, titles.size)
        for (t in titles) {
            assertTrue(t.title, t.posterUrl.startsWith(ContentSearch.TEST_POSTER))
            assertTrue(t.title, t.offers.isEmpty() && t.elsewhere.isEmpty())
            assertTrue(t.title, t.year in 1890..1929)
        }
    }

    @Test fun matchingTestTitleComesFirst() {
        assertEquals("Nosferatu", ContentSearch.testTitles("nosferatu").first().title)
        assertEquals("Frankenstein", ContentSearch.testTitles(" FRANKEN ").first().title)
        assertEquals(ContentSearch.TEST_TITLES, ContentSearch.testTitles(""))
    }

    @Test fun neighbouringTestPostersHaveDifferentColours() {
        assertNotEquals(ContentSearch.testPosterColors(0), ContentSearch.testPosterColors(1))
        assertEquals(ContentSearch.testPosterColors(0), ContentSearch.testPosterColors(5))
    }
}
