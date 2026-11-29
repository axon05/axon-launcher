package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
