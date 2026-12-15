package app.axon.launcher

import android.app.Application

/** Runs first in every process of the launcher: installs the local crash log (see [CrashLog]). */
class AxonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }
}
