package app.axon.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionsTest {
    @Test fun higherVersionsAreNewer() {
        assertTrue(Versions.isNewer("1.0.2", "1.0.1"))
        assertTrue(Versions.isNewer("v1.1", "1.0.9"))
        assertTrue(Versions.isNewer("2.0.0", "1.12.3"))
        assertTrue(Versions.isNewer("1.0.10", "1.0.9"))
    }

    @Test fun sameOrOlderVersionsAreNotNewer() {
        assertFalse(Versions.isNewer("1.0.1", "1.0.1"))
        assertFalse(Versions.isNewer("v1.0", "1.0.0"))
        assertFalse(Versions.isNewer("1.0.0", "1.0.1"))
        assertFalse(Versions.isNewer("1.0.2-beta", "1.0.2"))
    }
}
