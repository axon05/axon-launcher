package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun keepsOnlyTheNewestCrashes() {
        val dir = tmp.newFolder("crashes")
        repeat(CrashLog.MAX_CRASHES + 5) { i ->
            CrashLog.write(dir, "crash $i", at = 1_000L + i)
            dir.listFiles()!!.maxByOrNull { it.name }!!.setLastModified(1_000_000L + i * 1000L)
        }
        val files = CrashLog.list(dir)
        assertEquals(CrashLog.MAX_CRASHES, files.size)
        assertEquals("crash ${CrashLog.MAX_CRASHES + 4}", files.first().readText())
    }

    @Test fun reportNamesProcessThreadAndError() {
        val text = CrashLog.report("main", "app.axon.launcher", IllegalStateException("boom"), 0L)
        assertTrue(text.contains("Process: app.axon.launcher, thread: main"))
        assertTrue(text.contains("java.lang.IllegalStateException: boom"))
    }

    @Test fun summaryShowsCountAndLastError() {
        val dir = tmp.newFolder("c")
        assertEquals("none", CrashLog.summary(dir))
        CrashLog.write(dir, CrashLog.report("main", "p", IllegalArgumentException("x"), 0L), at = 5L)
        assertTrue(CrashLog.summary(dir).startsWith("1, last "))
        assertTrue(CrashLog.summary(dir).endsWith(": IllegalArgumentException"))
    }

    @Test fun clearRemovesAll() {
        val dir = tmp.newFolder("d")
        CrashLog.write(dir, "a", at = 1L)
        CrashLog.clear(dir)
        assertEquals("No crashes.\n", CrashLog.dump(dir))
    }
}
