package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {
    @Test fun keepsOnlyThePartAboveTheRuleAsPlainText() {
        val md = """
            ## What's new
            - **Custom layout** is on by default.
            - See [the README](https://example.com) for details, `code` too.

            ---
            **Install:** adb install
            SHA-256: `abc`
        """.trimIndent()
        assertEquals(
            "# What's new\n• **Custom layout** is on by default.\n• See the README for details, code too.",
            ReleaseNotes.forTv(md),
        )
    }

    @Test fun tagsBecomeChipsAndTheTypeLineGoes() {
        val md = "**Type:** New + Fix\n\n## Moving apps\n- `New` **Arrows** show the way.\n- `Fix` **Home** ends moving."
        assertEquals("# Moving apps\n• [New] **Arrows** show the way.\n• [Fix] **Home** ends moving.", ReleaseNotes.forTv(md))
    }

    @Test fun withoutARuleEverythingIsShown() {
        assertEquals("Just one line.", ReleaseNotes.forTv("\r\nJust one line.\r\n"))
    }
}
