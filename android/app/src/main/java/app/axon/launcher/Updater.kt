package app.axon.launcher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A newer release on GitHub, where to download its APK, and what's new (plain text, see [ReleaseNotes]). */
data class UpdateInfo(val version: String, val apkUrl: String, val notes: String = "")

/**
 * Turns a release description (Markdown) into plain lines for the TV. Only the part above the first "---" line
 * is shown; install hints and checksums go below it. "## " lines become headings, "- " lines bullets, and
 * **bold** stays marked for the update window. An entry's `New` or `Fix` tag becomes "[New]" / "[Fix]" after the
 * bullet, shown as a chip; the "**Type:**" line is left out, as the chips already say it.
 * No Android types, so it's unit tested.
 */
object ReleaseNotes {
    fun forTv(markdown: String): String =
        markdown.replace("\r", "")
            .substringBefore("\n---")
            .lines()
            .map { it.trim() }
            .filterNot { it.startsWith("**Type:**") }
            .map { line ->
                line.replace(Regex("^[-*] `(New|Fix)` "), "• [$1] ")
                    .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")   // [text](url) -> text
                    .replace("__", "").replace("`", "")   // **bold** stays for the update window
                    .replace(Regex("^[-*] "), "• ")
                    .replace(Regex("^#+ "), "# ")
            }
            .dropWhile { it.isEmpty() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
}

/** Compares release versions like "1.0.2" or "v1.1". No Android types, so it's unit tested. */
object Versions {
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parts(version: String): List<Int> =
        version.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
}

/**
 * Checks GitHub for a newer release and installs it through Android's package installer. The user confirms the
 * install; Android refuses APKs signed with a different key. All calls block, so run them off the main thread.
 */
class Updater(private val context: Context) {
    private val prefs = context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE)

    /** True when the last request to GitHub failed. */
    @Volatile var lastCheckFailed = false
        private set

    /**
     * The latest release if it's newer than this build. Asks GitHub at most every [maxAgeMs], otherwise uses the last
     * answer. Requests are conditional (ETag): an unchanged answer costs GitHub's rate limit nothing, so the launcher
     * can ask every few minutes and a removed or replaced release disappears quickly.
     */
    fun check(maxAgeMs: Long = CHECK_EVERY_MS): UpdateInfo? {
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(LAST_CHECK, 0L) < maxAgeMs) return cached()
        prefs.edit().putLong(LAST_CHECK, now).apply()
        val body = runCatching { latestRelease() }
            .getOrElse { Log.w(Axon.TAG, "Update check failed", it); lastCheckFailed = true; return cached() }
        lastCheckFailed = false
        // 304 Not Modified: same release as last time.
        if (body == null) return cached()
        val release = runCatching { JSONObject(body) }
            .getOrElse { Log.w(Axon.TAG, "Update check failed", it); lastCheckFailed = true; return cached() }
        lastCheckFailed = false
        val version = release.optString("tag_name").removePrefix("v")
        val assets = release.optJSONArray("assets")
        val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk") }
            ?.optString("browser_download_url").orEmpty()
        val notes = ReleaseNotes.forTv(release.optString("body"))
        val update = if (apk.startsWith("https://") && Versions.isNewer(version, BuildConfig.VERSION_NAME)) UpdateInfo(version, apk, notes) else null
        prefs.edit().putString(KNOWN_VERSION, update?.version).putString(KNOWN_URL, update?.apkUrl).putString(KNOWN_NOTES, update?.notes).apply()
        return update
    }

    /**
     * The latest release for the update simulation, whether or not it's newer than this build, with no download URL
     * so nothing can be downloaded. A separate request that leaves the update check's stored answer alone. Null
     * when GitHub can't be reached.
     */
    fun latestForSimulation(): UpdateInfo? = runCatching {
        val release = JSONObject(latestRelease(conditional = false)!!)
        val version = release.optString("tag_name").removePrefix("v")
        if (version.isBlank()) null else UpdateInfo(version, "", ReleaseNotes.forTv(release.optString("body")))
    }.getOrElse { Log.w(Axon.TAG, "Simulated update: GitHub not reachable, using the placeholder", it); null }

    private fun cached(): UpdateInfo? {
        val version = prefs.getString(KNOWN_VERSION, null) ?: return null
        val url = prefs.getString(KNOWN_URL, null) ?: return null
        val notes = prefs.getString(KNOWN_NOTES, null).orEmpty()
        return if (Versions.isNewer(version, BuildConfig.VERSION_NAME)) UpdateInfo(version, url, notes) else null
    }

    /** Whether the user already said "Later" to this version (the settings entry stays). */
    fun postponed(version: String): Boolean = prefs.getString(POSTPONED, null) == version

    fun postpone(version: String) = prefs.edit().putString(POSTPONED, version).apply()

    /** Whether Android allows this app to install packages; if not, the user has to allow it once in settings. */
    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /**
     * Downloads the APK and hands it to the package installer. [onProgress] gets 0..1 while downloading (on this
     * thread). Returns "" when the installer took over, otherwise the reason.
     */
    fun install(update: UpdateInfo, onProgress: (Float) -> Unit = {}): String {
        val file = File(context.cacheDir, "update.apk")
        try {
            download(update.apkUrl, file, onProgress)
            // Only a newer build of this app; the installer itself checks the signature.
            val archive = context.packageManager.getPackageArchiveInfo(file.path, 0) ?: return "The download is not an APK."
            if (archive.packageName != context.packageName) return "The download is a different app."
            if (PackageInfoCompat.getLongVersionCode(archive) <= BuildConfig.VERSION_CODE) return "The download is not newer."
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                .apply { setAppPackageName(context.packageName) }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("axon-launcher.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val status = PendingIntent.getBroadcast(context, sessionId, Intent(context, UpdateReceiver::class.java), flags)
                session.commit(status.intentSender)
            }
            return ""
        } catch (e: Exception) {
            Log.w(Axon.TAG, "Update failed", e)
            return "The update could not be installed."
        } finally {
            file.delete()
        }
    }

    /** Streams [url] into [file], reporting progress from the content length. */
    private fun download(url: String, file: File, onProgress: (Float) -> Unit) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 30000
            connection.setRequestProperty("User-Agent", "AxonLauncher/${BuildConfig.VERSION_NAME}")
            if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            var done = 0L
            onProgress(0f)
            connection.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            onProgress(1f)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * The latest release as JSON, or null when it didn't change since the last answer (HTTP 304). [conditional]
     * false always fetches it and stores nothing.
     */
    private fun latestRelease(conditional: Boolean = true): String? {
        val connection = URL(LATEST_RELEASE).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 8000
            connection.readTimeout = 30000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "AxonLauncher/${BuildConfig.VERSION_NAME}")
            val etag = prefs.getString(ETAG, null)
            // Only trust a 304 when the answer it refers to is still stored.
            if (conditional && etag != null && prefs.contains(KNOWN_VERSION_CHECKED)) connection.setRequestProperty("If-None-Match", etag)
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> null
                in 200..299 -> connection.inputStream.use { it.readBytes() }.decodeToString().also {
                    if (conditional) prefs.edit().putString(ETAG, connection.getHeaderField("ETag")).putBoolean(KNOWN_VERSION_CHECKED, true).apply()
                }
                else -> error("HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val LATEST_RELEASE = "https://api.github.com/repos/axon05/axon-launcher/releases/latest"
        /** While the launcher is visible it asks GitHub every five minutes. */
        const val CHECK_EVERY_MS = 5 * 60 * 1000L
        /** On every start of the launcher and every return to it (e.g. after closing an app). */
        const val ON_RETURN_MS = 60 * 1000L
        private const val ETAG = "updateEtag"
        private const val KNOWN_VERSION_CHECKED = "updateAnswerStored"
        private const val LAST_CHECK = "updateLastCheck"
        private const val KNOWN_VERSION = "updateVersion"
        private const val KNOWN_URL = "updateUrl"
        private const val KNOWN_NOTES = "updateNotes"
        private const val POSTPONED = "updatePostponed"
    }
}

/** Status of an update install: shows Android's confirmation screen when it asks for one. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let {
                    runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { e -> Log.w(Axon.TAG, "Could not show the install confirmation", e) }
                }
            PackageInstaller.STATUS_SUCCESS -> Log.i(Axon.TAG, "Update installed")
            else -> Log.w(Axon.TAG, "Update not installed ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        }
    }
}
