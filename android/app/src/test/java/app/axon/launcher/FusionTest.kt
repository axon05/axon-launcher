package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FusionTest {
    private val home = "com.google.android.apps.tv.launcherx.home.HomeActivity"

    @Test fun homeKeyOpensAxonOnlyWhenEnabled() {
        assertEquals(Fusion.KeyAction.HOME, Fusion.keyAction(Fusion.KEYCODE_HOME, homeKey = true, assistKey = Fusion.ASSIST_GOOGLE))
        assertNull(Fusion.keyAction(Fusion.KEYCODE_HOME, homeKey = false, assistKey = Fusion.ASSIST_GOOGLE))
    }

    @Test fun assistantStaysWithGoogleByDefault() {
        for (code in listOf(Fusion.KEYCODE_ASSIST, Fusion.KEYCODE_VOICE_ASSIST, Fusion.KEYCODE_SEARCH)) {
            assertNull(Fusion.keyAction(code, true, Fusion.ASSIST_GOOGLE))
            assertEquals(Fusion.KeyAction.SEARCH, Fusion.keyAction(code, true, Fusion.ASSIST_AXON))
        }
    }

    @Test fun otherKeysPassThrough() {
        for (code in listOf(4, 19, 23, 24, 26, 170, 178)) assertNull(Fusion.keyAction(code, true, Fusion.ASSIST_AXON))
    }

    @Test fun assistantStaysWithGoogleUnlessAxonChosen() {
        assertEquals(Fusion.ASSIST_GOOGLE, Fusion.assistKey(null))
        assertEquals(Fusion.ASSIST_GOOGLE, Fusion.assistKey("other"))
        assertEquals(Fusion.ASSIST_AXON, Fusion.assistKey("axon"))
    }

    @Test fun profileScreensAreRecognised() {
        assertTrue(Fusion.isProfileScreen("com.google.android.gms.account.ProfilePickerDelegation"))
        assertTrue(Fusion.isProfileScreen("com.google.android.apps.tv.launcherx.profile.chooser.ProfileChooserActivity"))
        assertFalse(Fusion.isProfileScreen(home))
        assertFalse(Fusion.isProfileScreen(null))
    }

    @Test fun coversGoogleHomeUnlessChosen() {
        assertTrue(Fusion.coverGoogleHome(GoogleTv.LAUNCHERX, home, homeKey = true, googleChosen = false))
        assertFalse(Fusion.coverGoogleHome(GoogleTv.LAUNCHERX, home, homeKey = true, googleChosen = true))
        assertFalse(Fusion.coverGoogleHome(GoogleTv.LAUNCHERX, home, homeKey = false, googleChosen = false))
        assertTrue(Fusion.coverGoogleHome(Fusion.FIRE_LAUNCHER, "com.amazon.tv.launcher.ui.HomeActivity_vNext", homeKey = true, googleChosen = false))
        assertFalse(Fusion.coverGoogleHome(Fusion.FIRE_LAUNCHER, "com.amazon.tv.launcher.ui.MainSettingsActivity", homeKey = true, googleChosen = false))
    }

    @Test fun leavesGoogleScreensOtherThanHomeAlone() {
        assertFalse(Fusion.coverGoogleHome(GoogleTv.LAUNCHERX, "com.google.android.apps.tv.launcherx.profile.chooser.ProfileChooserActivity", true, false))
        assertFalse(Fusion.coverGoogleHome(GoogleTv.LAUNCHERX, "com.google.android.apps.tv.launcherx.dashboard.DashboardActivity", true, false))
        assertFalse(Fusion.coverGoogleHome("com.netflix.ninja", home, true, false))
    }

    @Test fun googleChoiceEndsWhenAnotherAppComesToTheFront() {
        assertTrue(Fusion.keepsGoogleChoice(GoogleTv.LAUNCHERX, "app.axon.launcher"))
        assertTrue(Fusion.keepsGoogleChoice("com.android.systemui", "app.axon.launcher"))
        assertFalse(Fusion.keepsGoogleChoice("com.netflix.ninja", "app.axon.launcher"))
        assertFalse(Fusion.keepsGoogleChoice("app.axon.launcher", "app.axon.launcher"))
    }
    @Test fun homePressOpensImmediatelyAndHoldsOnlyOnce() {
        val press = Fusion.HomePress()
        assertTrue(press.press(0))
        assertFalse(press.press(0))
        assertFalse(press.press(1))
        assertTrue(press.hold())
        assertFalse(press.hold())
        press.release()
        assertFalse(press.hold())
        assertTrue(press.press(0))
    }

    @Test fun shortHomePressOpensTheLauncherOnReleaseButAHoldDoesNot() {
        val press = Fusion.HomePress()
        assertTrue(press.press(0))
        assertTrue(press.release())   // short press: open the launcher
        assertTrue(press.press(0))
        assertTrue(press.hold())      // held: Google TV's menu instead
        assertFalse(press.release())  // ... and the launcher stays put
        assertFalse(press.release())  // a stray release without a press opens nothing
    }

    @Test fun interruptedOrOrphanedHomePressCannotOpenDashboard() {
        val press = Fusion.HomePress()
        assertFalse(press.press(1))
        assertFalse(press.hold())
        assertTrue(press.press(0))
        press.release()
        assertFalse(press.hold())
        assertTrue(press.press(0))
    }

    @Test fun rebindingAxonPreservesOtherAccessibilityServices() {
        val current = "reader/.Service:axon/.Keys:other/.Keys"
        assertEquals("reader/.Service:other/.Keys", Fusion.serviceList(current, "axon/.Keys", false))
        assertEquals("reader/.Service:other/.Keys:axon/.Keys", Fusion.serviceList(current, "axon/.Keys", true))
        assertEquals("axon/.Keys", Fusion.serviceList("", "axon/.Keys", true))
    }
}
