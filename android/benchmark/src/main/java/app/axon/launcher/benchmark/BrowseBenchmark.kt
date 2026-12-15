package app.axon.launcher.benchmark

import android.view.KeyEvent
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Frame times while moving with the remote, 3 runs each, with the Baseline Profile (as installed from a release). */
@RunWith(AndroidJUnit4::class)
class BrowseBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    /** 20 moves to the right in the app row. */
    @Test fun appRow() = measure {
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 20, 250)
    }

    /** 10 times down from the app row and back up. */
    @Test fun rowAndDock() = measure {
        repeat(10) {
            press(KeyEvent.KEYCODE_DPAD_DOWN, 1, 400)
            press(KeyEvent.KEYCODE_DPAD_UP, 1, 400)
        }
    }

    private fun measure(moves: androidx.benchmark.macro.MacrobenchmarkScope.() -> Unit) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.WARM,
        iterations = 3,
        setupBlock = {
            leaveLauncher()
            startHome()
            config("open", "home")
            press(KeyEvent.KEYCODE_DPAD_LEFT, 8, 120)
        },
        measureBlock = moves,
    )
}
