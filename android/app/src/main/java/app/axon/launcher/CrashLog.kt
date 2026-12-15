package app.axon.launcher

import android.content.Context
import android.os.Build
import android.os.Process
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash log that never leaves the TV: an uncaught exception in any of the launcher's processes is written to a
 * file in its private storage, then Android handles the crash as usual. The newest [MAX_CRASHES] are kept and shown
 * in the developer menu, over network debugging (`/api/crashes`) and with `--ez dumpCrashes true`.
 */
object CrashLog {
    const val MAX_CRASHES = 10
    private const val DIR = "crashes"

    /** Installs the handler; call once per process, as early as possible. */
    fun install(context: Context) {
        val dir = dir(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(dir, report(thread.name, processName(context), error, System.currentTimeMillis())) }
            previous?.uncaughtException(thread, error) ?: run { Process.killProcess(Process.myPid()); kotlin.system.exitProcess(10) }
        }
    }

    fun dir(context: Context): File = File(context.filesDir, DIR)

    /** The text of one crash: time, version, device, process, thread and stack trace. */
    fun report(thread: String, process: String, error: Throwable, at: Long): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        return buildString {
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date(at))}")
            appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Process: $process, thread: $thread")
            appendLine()
            append(trace)
        }
    }

    /** Writes [text] as the newest crash and deletes all but the newest [MAX_CRASHES]. */
    fun write(dir: File, text: String, at: Long = System.currentTimeMillis()) {
        dir.mkdirs()
        var file = File(dir, "crash-$at.txt")
        var n = 1
        while (file.exists()) file = File(dir, "crash-$at-${n++}.txt")
        file.writeText(text)
        list(dir).drop(MAX_CRASHES).forEach { it.delete() }
    }

    /** Crash files, newest first. */
    fun list(dir: File): List<File> =
        dir.listFiles { f -> f.name.startsWith("crash-") && f.name.endsWith(".txt") }.orEmpty()
            .sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })

    /** All crashes as one text, newest first. */
    fun dump(dir: File): String = list(dir).joinToString("\n----\n\n") { it.readText() }.ifEmpty { "No crashes.\n" }

    /** "3, last 2026-12-15 22:30: IllegalStateException" for the status card, or "none". */
    fun summary(dir: File): String {
        val files = list(dir)
        val last = files.firstOrNull() ?: return "none"
        val lines = last.readLines()
        val time = lines.firstOrNull()?.removePrefix("Time: ")?.dropLast(3).orEmpty()
        val error = lines.drop(5).firstOrNull { it.isNotBlank() }?.substringBefore(':')?.substringAfterLast('.').orEmpty()
        return "${files.size}, last $time: $error"
    }

    fun clear(dir: File) {
        list(dir).forEach { it.delete() }
    }

    private fun processName(context: Context): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) android.app.Application.getProcessName() else context.packageName
}
