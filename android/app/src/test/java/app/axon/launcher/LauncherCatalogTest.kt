package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherCatalogTest {
    private fun activity(pkg: String, label: String, tv: Boolean, system: Boolean = false) = LauncherCatalog.Activity(pkg, label, tv, system)

    @Test fun eachAppAppearsOnceWithItsTvEntryAndWithoutTheLauncherItself() {
        val apps = LauncherCatalog.apps(
            listOf(
                activity("com.example.video", "Video (phone)", tv = false),
                activity("com.example.video", "Video", tv = true),
                activity("app.axon.launcher", "Axon", tv = true),
            ),
            own = "app.axon.launcher",
        )
        assertEquals(listOf("com.example.video"), apps.map { it.appId })
        assertEquals("Video", apps.single().name)
        assertEquals(CatalogEntry.KIND_APP, apps.single().kind)
    }

    @Test fun preinstalledServicesWithoutTvEntryAreLeftOut() {
        val apps = LauncherCatalog.apps(
            listOf(activity("com.vendor.clock", "Clock", tv = false, system = true), activity("org.example.player", "Player", tv = false)),
            own = "app.axon.launcher",
        )
        assertEquals(listOf("org.example.player"), apps.map { it.appId })
    }

    @Test fun appsAreSortedByNameIgnoringCaseAndBlankNamesFallBackToThePackage() {
        val apps = LauncherCatalog.apps(
            listOf(activity("c.c", "zebra", true), activity("a.a", "Apple", true), activity("b.b", "  ", true)),
            own = "x",
        )
        assertEquals(listOf("Apple", "b.b", "zebra"), apps.map { it.name })
    }

    @Test fun onlyHdmiPortsBecomeInputsWithTheirChosenNames() {
        val inputs = LauncherCatalog.inputs(
            listOf(
                LauncherCatalog.Port("com.tv/.HdmiService/HW2", LauncherCatalog.HDMI, "HDMI 2"),
                LauncherCatalog.Port("com.tv/.HdmiService/HW1", LauncherCatalog.HDMI, "HDMI 1"),
                LauncherCatalog.Port("com.tv/.HdmiService/HDMI1001", LauncherCatalog.HDMI, "Console", parent = "com.tv/.HdmiService/HW1"),
                LauncherCatalog.Port("com.tv/.Tuner", 0, "Antenna"),
            ),
            renamed = mapOf("input.hw2" to "  Game console  "),
        )
        assertEquals(listOf("input.hw2", "input.hw1"), inputs.map { it.entry.appId })
        assertEquals(listOf("Game console", "HDMI 1"), inputs.map { it.entry.name })
        assertEquals("com.tv/.HdmiService/HW2", inputs.first().systemId)
        assertTrue(inputs.all { it.entry.kind == CatalogEntry.KIND_INPUT })
    }

    @Test fun inputIdsAreShortAndSafe() {
        assertEquals("input.hw5", LauncherCatalog.inputId("com.mediatek.tvinput/.hdmi.HDMIInputService/HW5"))
        assertEquals("input.hdmi_1", LauncherCatalog.inputId("vendor/HDMI 1"))
        assertEquals("input.hdmi", LauncherCatalog.inputId("vendor/"))
        assertTrue(LauncherCatalog.isInput("input.hw5"))
        assertFalse(LauncherCatalog.isInput("com.netflix.ninja"))
    }

    @Test fun essentialButtonsCanNotBeAssigned() {
        for (code in listOf(3, 4, 19, 20, 21, 22, 23, 24, 25, 26, 66, 164)) assertFalse("$code", RemoteButtons.canAssign(code))
        for (code in listOf(183, 184, 185, 186, 192)) assertTrue("$code", RemoteButtons.canAssign(code))
        assertFalse(RemoteButtons.canAssign(0))
    }

    @Test fun buttonsSurviveARoundTripAndBadEntriesAreDropped() {
        val buttons = mapOf(183 to "com.netflix.ninja", 184 to "input.hw1")
        assertEquals(buttons, RemoteButtons.fromJson(RemoteButtons.toJson(buttons)))
        assertEquals(mapOf(186 to "org.example.app"), RemoteButtons.fromJson("""{"186":" org.example.app ","4":"x","abc":"y","187":""}"""))
        assertEquals(emptyMap<Int, String>(), RemoteButtons.fromJson("not json"))
        assertEquals(emptyMap<Int, String>(), RemoteButtons.fromJson(null))
    }

    @Test fun adbSettingsReadInputNamesAndButtons() {
        val settings = AdbSettings.parse("""{"inputNames":{"input.hw1":"Console"},"buttons":{"183":"com.netflix.ninja"}}""")
        assertEquals(mapOf("input.hw1" to "Console"), settings.inputNames)
        assertEquals(mapOf(183 to "com.netflix.ninja"), settings.buttons)
        assertNull(AdbSettings.parse("""{"inputNames":{}}""").buttons)
    }
}
