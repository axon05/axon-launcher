package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentSearchTest {
    @Test fun streamingServicesMapToTheirTvApps() {
        assertEquals("com.netflix.ninja", ContentSearch.appFor("netflix"))
        assertEquals("com.netflix.ninja", ContentSearch.appFor("netflixbasicwithads"))
        assertEquals("com.amazon.amazonvideo.livingroom", ContentSearch.appFor("amazonprime"))
        assertEquals("com.amazon.amazonvideo.livingroom", ContentSearch.appFor("amazonhbomax"))
        assertEquals("com.apple.atve.androidtv.appletv", ContentSearch.appFor("itunes"))
        assertEquals("com.disney.disneyplus", ContentSearch.appFor("disneyplus"))
        assertEquals("de.prosiebensat1digital.seventv", ContentSearch.appFor("joynde"))
    }

    @Test fun shopsWithoutATvAppAreNotOffered() {
        assertNull(ContentSearch.appFor("amazondvdbr"))
        assertNull(ContentSearch.appFor("videobuster"))
        assertNull(ContentSearch.appFor("thalia"))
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
