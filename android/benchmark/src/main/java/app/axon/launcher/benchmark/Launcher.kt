package app.axon.launcher.benchmark

import android.content.ComponentName
import android.content.Intent
import android.view.KeyEvent
import androidx.benchmark.macro.MacrobenchmarkScope

const val PACKAGE = "app.axon.launcher"

/** Starts the home screen and waits for its first frame. */
fun MacrobenchmarkScope.startHome() {
    startActivityAndWait(
        Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(PACKAGE, "$PACKAGE.HomeActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    device.waitForIdle()
}

/** Puts another app in front, so the next start is a real start of the launcher (Home would bring Axon back). */
fun MacrobenchmarkScope.leaveLauncher() {
    device.executeShellCommand("am start -W -a android.settings.SETTINGS")
}

/** A remote button, [times] times, with a pause like a person pressing it. */
fun MacrobenchmarkScope.press(keyCode: Int, times: Int = 1, pauseMs: Long = 300) {
    repeat(times) {
        device.pressKeyCode(keyCode)
        Thread.sleep(pauseMs)
    }
}

/** Same as a developer menu entry or ADB command, e.g. `open` → `allApps`. */
fun MacrobenchmarkScope.config(key: String, value: String) {
    device.executeShellCommand("am broadcast -a $PACKAGE.action.CONFIG -p $PACKAGE --es $key $value")
    Thread.sleep(800)
}

/** What people do most: move through the app row, down to the dock and back, all apps and search. */
fun MacrobenchmarkScope.browse() {
    press(KeyEvent.KEYCODE_DPAD_LEFT, 6, 150)
    press(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
    repeat(3) {
        press(KeyEvent.KEYCODE_DPAD_DOWN, 3)
        press(KeyEvent.KEYCODE_DPAD_UP, 3)
    }
    press(KeyEvent.KEYCODE_DPAD_UP)
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    config("open", "allApps")
    press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
    press(KeyEvent.KEYCODE_BACK)
    config("open", "search")
    press(KeyEvent.KEYCODE_BACK)
    config("open", "settings")
    press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
    config("open", "home")
}
