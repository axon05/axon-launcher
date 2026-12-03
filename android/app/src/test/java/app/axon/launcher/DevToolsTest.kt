package app.axon.launcher

import app.axon.launcher.ui.LauncherState
import app.axon.launcher.ui.NetworkKind
import app.axon.launcher.ui.ProfileUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevToolsTest {
    private val real = LauncherState(
        profile = ProfileUi("Real", "", "real@example.com"),
        profiles = listOf(ProfileUi("Real", "", "real@example.com")),
        network = NetworkKind.WIFI,
        batteries = listOf(DeviceBattery(DeviceBattery.Kind.HEADPHONES, "Phones", 80, false)),
    )

    @Test fun noTestValuesLeaveTheStateAsItIs() {
        val shown = DevOverrides().applyTo(real)
        assertEquals(real.profile, shown.profile)
        assertEquals(real.network, shown.network)
        assertFalse(DevOverrides().active)
    }

    @Test fun testAccountsReplaceTheProfilesOnScreen() {
        val shown = DevOverrides(testProfiles = DevOverrides.testProfiles(listOf("Alex", "Sam")), activeTestProfile = 1).applyTo(real)
        assertEquals(listOf("Alex", "Sam"), shown.profiles.map { it.name })
        assertEquals("Sam", shown.profile.name)
        assertTrue(shown.profile.account.startsWith(DevOverrides.TEST_ACCOUNT_PREFIX))
    }

    @Test fun remoteBatteryKeepsOtherAccessories() {
        val shown = DevOverrides(remoteBattery = 12).applyTo(real)
        assertEquals(listOf(DeviceBattery.Kind.REMOTE, DeviceBattery.Kind.HEADPHONES), shown.batteries.map { it.kind })
        assertEquals(12, shown.batteries.first().level)
    }

    @Test fun testAppsAndInputsAreAdded() {
        val shown = DevOverrides(testApps = 3, testInputs = 2).applyTo(real)
        assertEquals(3, shown.allEntries.count { it.appId.startsWith(DevOverrides.TEST_APP_PREFIX) })
        assertEquals(2, shown.inputs.size)
        assertTrue(shown.homeEntries.size <= AppOrder.MAX_HOME_TILES)
    }

    @Test fun testMediaAndNetworkShowUp() {
        val shown = DevOverrides(testMedia = DevOverrides.testMedia(), network = NetworkKind.NONE).applyTo(real)
        assertEquals("Lorem Ipsum", shown.nowPlaying?.title)
        assertEquals("", shown.nowPlaying?.appId)   // neutral: no app icon
        assertEquals("", shown.nowPlaying?.cover)
        assertEquals(NetworkKind.NONE, shown.network)
        assertNull(real.nowPlaying)
    }

    @Test fun testTitlesAreATestValue() {
        assertTrue(DevOverrides(testTitles = true).active)
        assertTrue(DevOverrides(testTitles = true).applyTo(real).dev.testTitles)
    }
}
