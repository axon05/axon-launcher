package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val prefs = mapOf(
        "themeMode" to "dark",
        "p.1a2b3c.accent" to "VIOLET",
        "p.1a2b3c.pinnedApps" to "[\"com.netflix.ninja\"]",
        "p.1a2b3c.hiddenApps" to "[\"com.example.tool\"]",
        "soundsEnabled" to false,
        "inputName/input.hw1" to "Game console",
        "remoteButtons" to "{\"183\":\"com.netflix.ninja\"}",
        // Never backed up:
        "p.1a2b3c.lastUsed" to "{\"com.netflix.ninja\":1}",
        "searchHistory" to "[\"star wars\"]",
        "weatherLat" to "52.500",
        "developer" to true,
        "updateLastCheck" to 123L,
    )

    @Test fun exportKeepsOnlySettings() {
        val restored = Backup.read(Backup.export(prefs, "1.2.0"))
        assertEquals(
            setOf("themeMode", "p.1a2b3c.accent", "p.1a2b3c.pinnedApps", "p.1a2b3c.hiddenApps", "soundsEnabled", "inputName/input.hw1", "remoteButtons"),
            restored.keys,
        )
        assertEquals(false, restored["soundsEnabled"])
        assertEquals("Game console", restored["inputName/input.hw1"])
    }

    @Test fun privateAndUsageDataStayOut() {
        assertFalse(Backup.included("weatherLat"))
        assertFalse(Backup.included("p.1a2b3c.lastUsed"))
        assertFalse(Backup.included("searchHistory"))
        assertFalse(Backup.included("inputName/"))
        assertTrue(Backup.included("p.1a2b3c.hiddenApps"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun otherDocumentsAreRejected() {
        Backup.read("{\"app\":\"other\",\"format\":1,\"settings\":{}}")
    }

    @Test fun unknownKeysInABackupAreIgnored() {
        val read = Backup.read("{\"app\":\"app.axon.launcher\",\"format\":1,\"settings\":{\"themeMode\":\"light\",\"developer\":true}}")
        assertEquals(mapOf("themeMode" to "light"), read)
    }
}
