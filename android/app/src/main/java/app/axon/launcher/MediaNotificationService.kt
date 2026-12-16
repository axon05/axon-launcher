package app.axon.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Follows active media sessions (Spotify, YouTube, Plex, casts...) and provides artwork, state and controls for the player. */
class MediaNotificationService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaBridge.onServiceConnected(applicationContext)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        MediaBridge.onServiceDisconnected()
    }
}

object MediaBridge {
    private val mainHandler = Handler(Looper.getMainLooper())
    /* Background priority, so media work never competes with input or drawing. */
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "axon-media").apply { isDaemon = true }
    }
    @Volatile private var appContext: Context? = null
    @Volatile private var sessionManager: MediaSessionManager? = null
    @Volatile private var controllers: List<MediaController> = emptyList()
    @Volatile private var onChange: (() -> Unit)? = null

    @Volatile private var currentTrackKey: String = ""
    @Volatile private var currentBmpSig: String = ""
    @Volatile private var currentCoverKey: Int = 0
    @Volatile private var lastCoverHash: Int = 0
    @Volatile private var lastCoverPath: String = ""
    @Volatile private var lastAccent: String = "#2b3540"
    @Volatile private var downloadingHash: Int = 0

    private val delayedRefreshA = Runnable { notifyChange() }
    private val delayedRefreshB = Runnable { notifyChange() }
    private val delayedRefreshC = Runnable { notifyChange() }

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        bindControllers(list ?: emptyList())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            notifyChange()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            notifyChange()
            // Many apps send the new title first and the artwork 150-800 ms later, so check again shortly after.
            mainHandler.removeCallbacks(delayedRefreshA)
            mainHandler.removeCallbacks(delayedRefreshB)
            mainHandler.removeCallbacks(delayedRefreshC)
            mainHandler.postDelayed(delayedRefreshA, 220)
            mainHandler.postDelayed(delayedRefreshB, 600)
            mainHandler.postDelayed(delayedRefreshC, 1300)
        }

        override fun onSessionDestroyed() = refreshSessions(force = true)
    }

    fun attach(context: Context, listener: () -> Unit) {
        // The application context: a manager from the activity would keep it (and its listener) alive after recreation.
        val app = context.applicationContext
        appContext = app
        onChange = listener
        mainHandler.post {
            try {
                val mgr = sessionManager ?: app.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return@post
                sessionManager = mgr
                val cn = ComponentName(app, MediaNotificationService::class.java)
                try {
                    mgr.removeOnActiveSessionsChangedListener(sessionListener)
                } catch (_: Exception) {}
                mgr.addOnActiveSessionsChangedListener(sessionListener, cn, mainHandler)
                sessionListenerRegistered = true
                bindControllers(mgr.getActiveSessions(cn))
            } catch (e: SecurityException) {
                Log.w(Axon.TAG, "Notification listener not yet granted for MediaSessionManager: ${e.message}")
            } catch (e: Exception) {
                Log.w(Axon.TAG, "Failed to attach MediaSessionManager", e)
            }
        }
    }

    /** The activity is gone: drop its callback so it can be freed. */
    fun detach(listener: () -> Unit) {
        if (onChange === listener) onChange = null
    }

    /** True while the notification listener is bound by the system. */
    @Volatile var listenerConnected = false
        private set

    fun onServiceConnected(context: Context) {
        listenerConnected = true
        appContext = context.applicationContext
        refreshSessions(force = true)
    }

    /**
     * The system sometimes doesn't rebind the listener after an app update, even though access is still granted,
     * and then the player stays empty. Ask for a rebind in that case.
     */
    fun ensureListener(context: Context) {
        if (listenerConnected) return
        val granted = androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        if (!granted) return
        runCatching {
            NotificationListenerService.requestRebind(android.content.ComponentName(context, MediaNotificationService::class.java))
        }.onFailure { Log.w(Axon.TAG, "Notification listener rebind failed", it) }
    }

    fun onServiceDisconnected() {
        listenerConnected = false
        unbindControllers()
        notifyChange()
    }

    @Volatile private var lastRefresh = 0L
    /** Re-reads the active sessions. Throttled to once every 5 s unless [force]d by a system event. */
    fun refreshSessions(force: Boolean = false) {
        val ctx = appContext ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && now - lastRefresh < 5000) return
        lastRefresh = now
        mainHandler.post {
            try {
                val mgr = sessionManager ?: (ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager) ?: return@post
                sessionManager = mgr
                val cn = ComponentName(ctx, MediaNotificationService::class.java)
                // attach() may have run before the listener was granted, so register the sessions listener now.
                if (!sessionListenerRegistered) {
                    mgr.addOnActiveSessionsChangedListener(sessionListener, cn, mainHandler)
                    sessionListenerRegistered = true
                }
                bindControllers(mgr.getActiveSessions(cn))
            } catch (_: Exception) {}
        }
    }
    @Volatile private var sessionListenerRegistered = false

    private fun bindControllers(list: List<MediaController>) {
        // Same sessions as before: nothing to do.
        if (list.map { it.sessionToken } == controllers.map { it.sessionToken }) return
        unbindControllersOnly(list)
        for (c in controllers) {
            try { c.registerCallback(controllerCallback, mainHandler) } catch (_: Exception) {}
        }
        notifyChange()
    }

    private fun unbindControllersOnly(next: List<MediaController>) {
        for (c in controllers) {
            try { c.unregisterCallback(controllerCallback) } catch (_: Exception) {}
        }
        controllers = next
    }

    private fun unbindControllers() {
        for (c in controllers) {
            try { c.unregisterCallback(controllerCallback) } catch (_: Exception) {}
        }
        controllers = emptyList()
    }

    /*
     * Changes are batched briefly and only reported when something visible changed (track, state, cover).
     * Reporting every raw callback caused a feedback loop with hundreds of events per second.
     */
    @Volatile private var lastNotified = ""
    private val notifyRunnable = Runnable {
        val c = activeController()
        val sig = if (c == null) "" else listOf(c.packageName, c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
            c.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST), c.playbackState?.state, bitmapSignature(c.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: c.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: c.metadata?.description?.iconBitmap), c.metadata?.description?.iconUri, lastCoverPath).joinToString("|")
        if (sig != lastNotified) { lastNotified = sig; onChange?.invoke() }
    }
    private fun notifyChange() {
        mainHandler.removeCallbacks(notifyRunnable)
        mainHandler.postDelayed(notifyRunnable, 150)
    }

    /** The controller that's playing, or the most recently paused one. */
    private fun activeController(): MediaController? {
        val list = controllers
        if (list.isEmpty()) return null
        val playing = list.firstOrNull { c ->
            val st = c.playbackState?.state ?: PlaybackState.STATE_NONE
            (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) && hasTitle(c.metadata)
        }
        if (playing != null) return playing
        val anyPlaying = list.firstOrNull { c ->
            val st = c.playbackState?.state ?: PlaybackState.STATE_NONE
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
        }
        if (anyPlaying != null) return anyPlaying
        return list.firstOrNull { c ->
            val st = c.playbackState?.state ?: PlaybackState.STATE_NONE
            st == PlaybackState.STATE_PAUSED && hasTitle(c.metadata)
        }
    }

    private fun hasTitle(meta: MediaMetadata?): Boolean {
        if (meta == null) return false
        val t = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: meta.description?.title?.toString()
        return !t.isNullOrBlank()
    }

    /*
     * Recently played: the last tracks seen in media sessions, stored on the TV only. Each entry keeps its own
     * copy of the cover because the live cover file is replaced on every track change.
     */
    private const val HISTORY = "mediaHistory"
    private const val HISTORY_MAX = 12
    @Volatile private var lastRemembered = ""
    @Volatile private var lastRememberedCover = ""

    private fun remember(context: Context, pkg: String, title: String, artist: String, album: String, coverUrl: String) {
        val key = "$pkg|$title|$artist"
        // Apps often send the title before the artwork, so save the track again when its cover changes.
        if ((key == lastRemembered && coverUrl == lastRememberedCover) || coverUrl.isEmpty()) return
        lastRemembered = key
        lastRememberedCover = coverUrl
        ioExecutor.execute {
            try {
                val dir = java.io.File(context.filesDir, "icons")
                val src = java.io.File(dir, coverUrl.substringAfter("/icons/").substringBefore("?"))
                val name = "hist-" + Integer.toHexString(key.hashCode()) + ".jpg"
                val bmp = android.graphics.BitmapFactory.decodeFile(src.path) ?: return@execute
                val small = Bitmap.createScaledBitmap(bmp, 240, 240 * bmp.height / maxOf(1, bmp.width), true)
                java.io.FileOutputStream(java.io.File(dir, name)).use { small.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                val prefs = context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE)
                val old = try { org.json.JSONArray(prefs.getString(HISTORY, "[]")) } catch (e: Exception) { org.json.JSONArray() }
                val next = org.json.JSONArray().put(org.json.JSONObject().put("app", pkg).put("title", title).put("artist", artist)
                    .put("album", album).put("cover", "/icons/$name").put("key", key))
                val keep = HashSet<String>().apply { add(name) }
                for (i in 0 until old.length()) {
                    val o = old.getJSONObject(i)
                    if (o.optString("key") == key || next.length() >= HISTORY_MAX) continue
                    next.put(o); keep.add(o.optString("cover").substringAfter("/icons/"))
                }
                prefs.edit().putString(HISTORY, next.toString()).apply()
                dir.listFiles { f -> f.name.startsWith("hist-") && f.name !in keep }?.forEach { it.delete() }
            } catch (e: Exception) { Log.w(Axon.TAG, "History not saved", e) }
        }
    }

    /** Recently played tracks as JSON, newest first, optionally filtered by [appId]. */
    fun historyJson(context: Context, appId: String): String {
        val all = try { org.json.JSONArray(context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE).getString(HISTORY, "[]")) } catch (e: Exception) { return "[]" }
        if (appId.isEmpty()) return all.toString()
        val out = org.json.JSONArray()
        for (i in 0 until all.length()) if (all.getJSONObject(i).optString("app") == appId) out.put(all.getJSONObject(i))
        return out.toString()
    }

    fun nowPlayingJson(context: Context): String {
        val c = activeController() ?: return "{}"

        val meta = c.metadata
        val st = c.playbackState
        val stateCode = st?.state ?: PlaybackState.STATE_NONE
        if (stateCode != PlaybackState.STATE_PLAYING && stateCode != PlaybackState.STATE_PAUSED && stateCode != PlaybackState.STATE_BUFFERING) {
            return "{}"
        }

        val pkg = c.packageName.orEmpty()
        val appName = appLabel(context, pkg)
        val playing = stateCode == PlaybackState.STATE_PLAYING || stateCode == PlaybackState.STATE_BUFFERING

        val rawTitle = (meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: meta?.description?.title?.toString()).orEmpty().trim()
        val title = when {
            rawTitle.isNotEmpty() -> rawTitle
            pkg == "com.google.android.apps.mediashell" && playing -> context.getString(R.string.casting)
            else -> return "{}"
        }

        val artist = (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: meta?.description?.subtitle?.toString()).orEmpty().trim()
        val album = (meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION)
            ?: meta?.description?.description?.toString()).orEmpty().trim()

        val coverUrl = resolveCover(context, meta, pkg, title, artist, album)
        remember(context, pkg, title, artist, album, coverUrl)
        // Progress: current position, duration and playback speed.
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val speed = if (playing) (st?.playbackSpeed ?: 1f) else 0f
        val position = st?.let { s0 -> s0.position + ((android.os.SystemClock.elapsedRealtime() - s0.lastPositionUpdateTime) * speed).toLong() }?.coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE) ?: 0L
        return """{"active":true,"playing":$playing,"position":$position,"duration":$duration,"speed":$speed,"title":${org.json.JSONObject.quote(title)},"artist":${org.json.JSONObject.quote(artist)},"album":${org.json.JSONObject.quote(album)},"appId":${org.json.JSONObject.quote(pkg)},"appName":${org.json.JSONObject.quote(appName)},"cover":${org.json.JSONObject.quote(coverUrl)},"accent":${org.json.JSONObject.quote(lastAccent)}}"""
    }

    private fun bitmapSignature(bmp: Bitmap?): String {
        if (bmp == null || bmp.isRecycled || bmp.width <= 4 || bmp.height <= 4) return "none"
        val w = bmp.width
        val h = bmp.height
        // Size and pixels only: sessions return a new bitmap copy (new generationId) on every read, which used
        // to look like a new cover each time and caused an endless refresh loop.
        var acc = w * 17 + h
        for (gy in 1..4) {
            for (gx in 1..4) {
                acc = acc * 31 + bmp.getPixel((w * gx) / 5, (h * gy) / 5)
            }
        }
        return "${w}x${h}_$acc"
    }

    private fun resolveCover(context: Context, meta: MediaMetadata?, pkg: String, title: String, artist: String, album: String): String {
        if (meta == null) return ""
        val trackKey = "$pkg|$title|$artist|$album"
        val artUri = (meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            ?: meta.description?.iconUri?.toString()).orEmpty().trim()
        val bmp = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: meta.description?.iconBitmap

        val bmpSig = bitmapSignature(bmp)

        if (trackKey != currentTrackKey) {
            currentTrackKey = trackKey
            lastCoverHash = 0
            lastCoverPath = ""
        }
        // Adjacent tracks may share the same album cover.
        currentBmpSig = bmpSig

        val dir = File(context.filesDir, "icons").apply { mkdirs() }
        val keyHash = ("$trackKey|$artUri|$bmpSig").hashCode()
        currentCoverKey = keyHash
        if (keyHash == lastCoverHash && lastCoverPath.isNotEmpty()) {
            return lastCoverPath
        }

        if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
            val path = saveCoverBitmap(dir, keyHash, bmp)
            lastCoverHash = keyHash
            lastCoverPath = path
            if ((bmp.width < 320 || bmp.height < 320) && artUri.isNotEmpty()) {
                fetchHighResUriAsync(context, dir, keyHash, trackKey, artUri)
            }
            return path
        }

        if (artUri.isNotEmpty()) {
            fetchHighResUriAsync(context, dir, keyHash, trackKey, artUri)
        }
        return lastCoverPath
    }

    private fun saveCoverBitmap(dir: File, hash: Int, bmp: Bitmap): String {
        val hex = Integer.toHexString(hash)
        val fileName = "media-cover-$hex.png"
        val file = File(dir, fileName)
        if (!file.isFile) {
            try {
                dir.listFiles()?.filter { it.name.startsWith("media-cover-") && it.name != fileName &&
                    System.currentTimeMillis() - it.lastModified() > 60_000 }?.forEach { it.delete() }
                val tmp = File(dir, "$fileName.tmp")
                FileOutputStream(tmp).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                tmp.renameTo(file)
                val px = Bitmap.createScaledBitmap(bmp, 1, 1, true).getPixel(0, 0)
                lastAccent = String.format("#%02x%02x%02x", Color.red(px), Color.green(px), Color.blue(px))
            } catch (e: Exception) {
                Log.w(Axon.TAG, "Failed saving media cover", e)
            }
        }
        return "/icons/$fileName?v=$hex"
    }

    private fun fetchHighResUriAsync(context: Context, dir: File, hash: Int, trackKey: String, uriStr: String) {
        if (downloadingHash == hash) return
        downloadingHash = hash
        ioExecutor.execute {
            try {
                val bytes: ByteArray? = when {
                    uriStr.startsWith("content://") -> {
                        context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { it.readBytes() }
                    }
                    uriStr.startsWith("http://") || uriStr.startsWith("https://") -> {
                        val conn = (URL(uriStr).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 4000
                            readTimeout = 4000
                            doInput = true
                        }
                        try { conn.inputStream.use { it.readBytes() } } finally { conn.disconnect() }
                    }
                    else -> null
                }
                // Decode at most ~1024 px wide so huge artwork can't run the TV out of memory.
                val bmp: Bitmap? = bytes?.let { data ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= 1024) sample *= 2
                    BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                if (bmp != null && bmp.width > 0 && bmp.height > 0 && trackKey == currentTrackKey && hash == currentCoverKey) {
                    val hex = Integer.toHexString(hash)
                    val fileName = "media-cover-hi-$hex.png"
                    val tmp = File(dir, "$fileName.tmp")
                    val file = File(dir, fileName)
                    FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    tmp.renameTo(file)
                    val px = Bitmap.createScaledBitmap(bmp, 1, 1, true).getPixel(0, 0)
                    lastAccent = String.format("#%02x%02x%02x", Color.red(px), Color.green(px), Color.blue(px))
                    currentBmpSig = bitmapSignature(bmp)
                    bmp.recycle()
                    lastCoverHash = hash
                    lastCoverPath = "/icons/$fileName?v=$hex"
                    mainHandler.post { notifyChange() }
                } else {
                    bmp?.recycle()
                }
            } catch (_: Throwable) {} finally {
                if (downloadingHash == hash) downloadingHash = 0
            }
        }
    }

    fun action(context: Context, cmd: String): String {
        val c = activeController() ?: return ""
        return try {
            when (cmd) {
                "toggle" -> {
                    val st = c.playbackState?.state ?: PlaybackState.STATE_NONE
                    if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) c.transportControls.pause()
                    else c.transportControls.play()
                }
                "play" -> c.transportControls.play()
                "pause" -> c.transportControls.pause()
                "next" -> c.transportControls.skipToNext()
                "prev" -> c.transportControls.skipToPrevious()
                "open" -> {
                    val launchedSession = try {
                        // Android 14+: the PendingIntent belongs to a background app, so we have to allow
                        // the activity start explicitly.
                        c.sessionActivity?.let { pi ->
                            val opts = android.app.ActivityOptions.makeBasic()
                            if (android.os.Build.VERSION.SDK_INT >= 34) opts.setPendingIntentBackgroundActivityStartMode(
                                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                            )
                            pi.send(context, 0, null, null, null, null, opts.toBundle()); true
                        } ?: false
                    } catch (_: Exception) {
                        false
                    }
                    if (!launchedSession) {
                        val pkg = c.packageName
                        if (!pkg.isNullOrBlank()) return DeviceCatalog(context).launch(pkg)
                    }
                }
            }
            ""
        } catch (e: Exception) {
            Log.w(Axon.TAG, "Media action failed: $cmd", e)
            ""
        }
    }

    private fun appLabel(context: Context, pkg: String): String {
        if (pkg.isBlank()) return ""
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) { pkg }
    }
}
