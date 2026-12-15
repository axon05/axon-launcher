package app.axon.launcher.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * First start of the home screen in a fresh process, 10 times, as after an update or a restart of the TV.
 *
 * The Home button service runs in the launcher's process, and Android restarts it right after the process is
 * stopped, so the process is never gone (Macrobenchmark's StartupMode.COLD refuses that). Each run stops the
 * launcher, waits until Android has started the service again, then opens the home screen: nothing of the home
 * screen has run in that process yet.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    /** Nothing compiled ahead of time: every method starts interpreted. */
    @Test fun startWithoutCompilation() = start(CompilationMode.None())

    /** As installed from a release: the Baseline Profile in the APK is compiled ahead of time. */
    @Test fun start() = start(CompilationMode.Partial())

    private fun start(mode: CompilationMode) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        startupMode = null,
        iterations = 10,
        setupBlock = {
            leaveLauncher()
            killProcess()
            Thread.sleep(2_000)
        },
    ) {
        startHome()
    }
}
