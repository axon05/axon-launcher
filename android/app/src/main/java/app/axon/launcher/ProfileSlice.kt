package app.axon.launcher

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.util.Log
import androidx.core.graphics.drawable.IconCompat
import androidx.slice.Slice
import androidx.slice.SliceItem
import androidx.slice.SliceViewManager
import java.io.File
import java.io.FileOutputStream

/**
 * The active Google TV profile (name and picture), read from Google TV Home's public account slice. Android asks
 * the user once for permission to read the slice; [State.permission] then holds the consent screen.
 */
class ProfileSlice(private val context: Context) {
    data class ProfileEntry(val account: String, val name: String, val avatar: String)
    data class State(
        val name: String,
        val avatar: String,
        val permission: PendingIntent?,
        val account: String = "",
        val accounts: List<ProfileEntry> = emptyList(),
    )

    /** One account from the "general" slice (Settings > Accounts & profiles). */
    private data class Account(val name: String, val icon: IconCompat?)

    @Volatile private var listener: ((State) -> Unit)? = null
    @Volatile private var autoRequestedPermission = false
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val polling = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var closed = false
    private val callbacks = LinkedHashMap<Uri, SliceViewManager.SliceCallback>()
    private val avatars = HashMap<String, String>()
    private val prefs = context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE)

    @Volatile var last: State? = null
        private set

    private fun uri(path: String): Uri = Uri.parse("content://$AUTHORITY/$path")

    /** Watches the account slices and reports the active profile whenever it changes (slices arrive partial first). */
    fun watch(onChange: (State) -> Unit) {
        listener = onChange
        mainHandler.post {
            if (closed) return@post
            val manager = SliceViewManager.getInstance(context)
            for (path in ACTIVE_PATHS + GENERAL) try {
                val callback = SliceViewManager.SliceCallback { slice ->
                    if (slice != null && !slice.hints.contains("partial")) refreshAsync()
                }
                val address = uri(path)
                manager.registerSliceCallback(address, callback)
                callbacks[address] = callback
            } catch (e: Exception) { Log.w(Axon.TAG, "Slice watch failed: $path", e) }
        }
        refreshAsync()
    }

    fun close() {
        closed = true
        listener = null
        mainHandler.removeCallbacksAndMessages(null)
        val manager = SliceViewManager.getInstance(context)
        callbacks.forEach { (address, callback) ->
            try { manager.unregisterSliceCallback(address, callback) } catch (_: Exception) {}
        }
        callbacks.clear()
    }

    /** Re-checks the active profile in the background; overlapping calls are merged. */
    fun refreshAsync() {
        if (closed || !polling.compareAndSet(false, true)) return
        Thread { try { poll() } finally { polling.set(false) } }.start()
    }

    /** Checks now and a few more times while Google TV finishes a profile switch (takes a few seconds). */
    fun refreshSoon() {
        for (delay in longArrayOf(0, 1500, 4000, 8000)) mainHandler.postDelayed({ refreshAsync() }, delay)
    }

    private fun bind(path: String): Slice? = try {
        SliceViewManager.getInstance(context).bindSlice(uri(path))?.takeUnless { it.hints.contains("partial") }
    } catch (e: Exception) { null }

    @Volatile private var lastGoogleActive: String? = null

    /** Switches to one of the system accounts loaded from Google TV. */
    fun selectAccount(email: String) {
        val current = last ?: return
        val match = current.accounts.firstOrNull { it.account.equals(email, ignoreCase = true) } ?: return
        prefs.edit().putString(SELECTED_ACCOUNT, match.account).putString(LAST_ACCOUNT, match.account).apply()
        publish(current.copy(name = match.name, avatar = match.avatar, account = match.account))
    }

    /**
     * "general" lists every account on the TV; the "primary_account_*" slices belong to the active profile.
     * The active account's email selects its name and picture from the list.
     */
    private fun poll() {
        val general = bind(GENERAL)
        if (general != null && general.hints.contains(HINT_PERMISSION)) return publish(State("", "", firstAction(general)))
        val accounts = general?.let { accounts(it) }.orEmpty()
        val active = ACTIVE_PATHS.firstNotNullOfOrNull { path -> bind(path)?.let { email(it) } }
        if (DEBUG) Log.i(Axon.TAG, "Profile: ${accounts.size} accounts, active ${if (active == null) "unknown" else if (active in accounts) "listed" else "not listed"}")

        val allEntries = accounts.entries.map { (mail, acc) ->
            val n = acc.name.takeIf { it.isNotEmpty() } ?: firstName(mail).orEmpty()
            val isGoogleActive = mail.equals(active, ignoreCase = true)
            // Google adds a blue checkmark to the active account's picture. Every source is checked for it: the
            // first one without it becomes the clean picture. Otherwise the clean picture saved while the account
            // was inactive is used, and only as a last resort the badged one is zoomed until the mark is gone.
            val sources = listOfNotNull(
                if (isGoogleActive) detailAvatar(mail) else null,
                if (isGoogleActive) ACTIVE_PATHS.firstNotNullOfOrNull { p -> bind(p)?.let { firstImage(it) } } else null,
                acc.icon,
            )
            val av = cleanAvatar(sources, mail) ?: cleanAvatarPath(mail) ?: sources.firstOrNull()?.let { saveWithoutBadge(it, mail) } ?: avatars[mail].orEmpty()
            ProfileEntry(account = mail, name = n, avatar = av)
        }

        // Follow profile switches made in Google's own switcher.
        if (active != null && lastGoogleActive != null && active != lastGoogleActive) {
            prefs.edit().remove(SELECTED_ACCOUNT).apply()
        }
        if (active != null) lastGoogleActive = active

        val chosen = prefs.getString(SELECTED_ACCOUNT, null)?.takeIf { it in accounts }
        val remembered = prefs.getString(LAST_ACCOUNT, null)
        val email = chosen ?: active ?: accounts.keys.singleOrNull() ?: last?.account?.takeIf { it in accounts } ?: remembered?.takeIf { it in accounts } ?: allEntries.firstOrNull()?.account ?: return
        if (email != remembered) prefs.edit().putString(LAST_ACCOUNT, email).apply()
        val currentEntry = allEntries.firstOrNull { it.account == email }
        val name = currentEntry?.name?.takeIf { it.isNotEmpty() } ?: firstName(email).orEmpty()
        val avatar = currentEntry?.avatar.orEmpty()
        publish(State(name, avatar, null, email, allEntries))
    }

    private fun publish(state: State) {
        if (closed) return
        if (state.permission != null) {
            if (last == null || last?.permission != null) last = state
            if (!autoRequestedPermission) {
                autoRequestedPermission = true
                mainHandler.postDelayed({ try { state.permission.send() } catch (_: Exception) {} }, 600)
            }
            listener?.invoke(state)
            return
        }
        val prev = last
        last = state
        val changed = prev == null || prev.name != state.name || prev.avatar != state.avatar ||
            prev.account != state.account || prev.accounts != state.accounts
        if (DEBUG) Log.i(Axon.TAG, "Profile: name ${state.name.isNotEmpty()}, avatar ${state.avatar.isNotEmpty()}, accounts ${state.accounts.size}, changed $changed")
        if (changed) listener?.invoke(state)
    }

    /** email -> name and picture for each account row in "general". */
    private fun accounts(slice: Slice): Map<String, Account> {
        val out = LinkedHashMap<String, Account>()
        fun visit(s: Slice) {
            for (item in s.items) {
                if (item.format != android.app.slice.SliceItem.FORMAT_SLICE) continue
                val sub = item.slice ?: continue
                if (item.subType == "TYPE_PREFERENCE") {
                    val titles = ArrayList<String>()
                    var plainEmail: String? = null
                    var icon: IconCompat? = null
                    walk(sub) { i ->
                        when (i.format) {
                            android.app.slice.SliceItem.FORMAT_TEXT -> {
                                val t = i.text?.toString()?.trim().orEmpty()
                                if (i.hints.contains("title") && t.isNotEmpty()) titles += t
                                if (plainEmail == null && EMAIL.matches(t)) plainEmail = t
                            }
                            android.app.slice.SliceItem.FORMAT_IMAGE -> if (icon == null) icon = i.icon
                        }
                    }
                    plainEmail?.let { e -> out.putIfAbsent(e.lowercase(), Account(firstName(e, titles).orEmpty(), icon)) }
                } else visit(sub)
            }
        }
        visit(slice)
        return out
    }

    /** The first email address in an active-profile slice (plain or inside a .../general/<email> link). */
    private fun email(slice: Slice): String? {
        var found: String? = null
        walk(slice) { i ->
            if (found == null && i.format == android.app.slice.SliceItem.FORMAT_TEXT) {
                found = EMAIL.find(Uri.decode(i.text?.toString().orEmpty()))?.value?.lowercase()
            }
        }
        return found
    }

    fun read(): State? {
        refreshAsync()
        return last
    }

    /** Loads the account's detail slice to get an avatar without the checkmark, if available. */
    private fun detailAvatar(email: String): IconCompat? {
        for (path in listOf("$GENERAL/${Uri.encode(email)}", "$GENERAL/$email")) {
            val slice = bind(path) ?: continue
            val img = firstImage(slice)
            if (img != null) return img
        }
        return null
    }

    private fun firstImage(slice: Slice): IconCompat? {
        var icon: IconCompat? = null
        walk(slice) { if (icon == null && it.format == android.app.slice.SliceItem.FORMAT_IMAGE) icon = it.icon }
        return icon
    }

    private fun cleanAvatarFile(email: String): File =
        File(File(context.filesDir, "icons").apply { mkdirs() }, "profile-clean-v2-${Integer.toHexString(email.hashCode())}.png")

    private fun cleanAvatarPath(email: String): String? {
        val file = cleanAvatarFile(email)
        return if (file.isFile) "/icons/${file.name}?v=${file.lastModified()}" else null
    }

    /** Draws [icon] into a 192x192 bitmap, or null if it can't be loaded. */
    private fun render(icon: IconCompat): Bitmap? {
        val drawable = icon.loadDrawable(context) ?: return null
        val bmp = Bitmap.createBitmap(AVATAR_PX, AVATAR_PX, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, AVATAR_PX, AVATAR_PX)
        drawable.draw(Canvas(bmp))
        return bmp
    }

    /** Saves the first source without Google's checkmark as the account's clean picture; null if all have it. */
    private fun cleanAvatar(sources: List<IconCompat>, email: String): String? {
        for (icon in sources) {
            val bmp = render(icon) ?: continue
            if (!hasBottomRightBadge(bmp)) return store(bmp, cleanAvatarFile(email), email)
            bmp.recycle()
        }
        return null
    }

    /**
     * Last resort for a picture with the checkmark: zoom into the centre step by step until the mark is no longer
     * detected (it sits on the circle's edge, so a slight zoom moves it out of the round avatar).
     */
    private fun saveWithoutBadge(icon: IconCompat, email: String): String {
        val raw = render(icon) ?: return avatars[email].orEmpty()
        var result = raw
        for (inset in BADGE_INSETS) {
            val cropped = Bitmap.createBitmap(raw, inset, inset, AVATAR_PX - inset * 2, AVATAR_PX - inset * 2)
            val scaled = Bitmap.createScaledBitmap(cropped, AVATAR_PX, AVATAR_PX, true)
            if (scaled !== cropped) cropped.recycle()
            if (result !== raw) result.recycle()
            result = scaled
            if (!hasBottomRightBadge(result)) break
        }
        if (result !== raw) raw.recycle()
        val file = File(File(context.filesDir, "icons").apply { mkdirs() }, "profile-noc-${Integer.toHexString(email.hashCode())}.png")
        return store(result, file, email)
    }

    /** Writes [bitmap] to [file] (when it changed) and returns its path with a content version for caches. */
    private fun store(bitmap: Bitmap, file: File, email: String): String {
        var sig = 17
        for (y in 1..3) for (x in 1..3) sig = sig * 31 + bitmap.getPixel(x * 48, y * 48)
        val path = "/icons/${file.name}?v=${Integer.toHexString(sig)}"
        if (avatars[email] != path || !file.isFile) {
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            avatars[email] = path
        }
        bitmap.recycle()
        return path
    }

    /** Detects Google's blue checkmark in the bottom-right corner of a 192x192 avatar. */
    private fun hasBottomRightBadge(bmp: Bitmap): Boolean {
        var blueCount = 0
        for (y in 140..182 step 6) {
            for (x in 140..182 step 6) {
                val c = bmp.getPixel(x, y)
                val r = android.graphics.Color.red(c)
                val g = android.graphics.Color.green(c)
                val b = android.graphics.Color.blue(c)
                if (b > 170 && b - r > 50 && g > 90) blueCount++
            }
        }
        return blueCount >= 4
    }

    private fun firstAction(slice: Slice): PendingIntent? {
        var action: PendingIntent? = null
        walk(slice) { if (action == null && it.format == android.app.slice.SliceItem.FORMAT_ACTION) action = it.action }
        return action
    }

    private fun walk(slice: Slice, visit: (SliceItem) -> Unit) {
        for (item in slice.items) {
            visit(item)
            if (item.format == android.app.slice.SliceItem.FORMAT_SLICE || item.format == android.app.slice.SliceItem.FORMAT_ACTION) item.slice?.let { walk(it, visit) }
        }
    }

    private fun dump(path: String, slice: Slice, indent: String) {
        Log.i(Axon.TAG, "Slice $path $indent hints=${slice.hints}")
        for (item in slice.items) {
            val value = when (item.format) {
                android.app.slice.SliceItem.FORMAT_TEXT -> item.text
                android.app.slice.SliceItem.FORMAT_IMAGE -> "image"
                android.app.slice.SliceItem.FORMAT_ACTION -> "action"
                else -> ""
            }
            Log.i(Axon.TAG, "Slice $path $indent  ${item.format} ${item.subType ?: ""} ${item.hints} $value")
            if (item.format == android.app.slice.SliceItem.FORMAT_SLICE || item.format == android.app.slice.SliceItem.FORMAT_ACTION) item.slice?.let { dump(path, it, "$indent  ") }
        }
    }

    private val IGNORED_KEYWORDS = listOf(
        "google", "assistant", "konten", "konto", "profil", "profile", "accounts",
        "einstellungen", "settings", "abmelden", "entfernen", "kinder", "kind", "hinzufügen",
        "dienste", "services", "sperre", "lock", "apps", "youtube", "hilfe", "datenschutz", "verwalten"
    )

    /** First name from the slice's display title, or from the email address. */
    private fun firstName(account: String, titles: List<String> = emptyList()): String? {
        for (t in titles) {
            val clean = t.trim()
            val low = clean.lowercase()
            if (clean.isEmpty() || clean.contains('@') || clean.startsWith("content://")) continue
            if (IGNORED_KEYWORDS.any { low.contains(it) }) continue
            val firstWord = clean.split(Regex("\\s+")).firstOrNull()?.filter { it.isLetter() }
            if (firstWord != null && firstWord.length in 2..16) {
                return firstWord.lowercase().replaceFirstChar { it.uppercase() }
            }
        }
        if (account.isBlank()) return null
        val local = account.substringBefore('@').replace(Regex("\\d+$"), "")
        if (local.contains(Regex("[._-]"))) {
            return local.split(Regex("[._-]")).first().filter { it.isLetter() }.takeIf { it.length in 2..16 }?.lowercase()?.replaceFirstChar { it.uppercase() }
        }
        // No separator: the address can't be split into a first name reliably, so show the generic label.
        return null
    }

    companion object {
        private const val AVATAR_PX = 192
        /** Zoom steps for removing the checkmark: pixels cut from each side of the 192 px picture. */
        private val BADGE_INSETS = intArrayOf(20, 26, 32, 38, 44)
        private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
        const val AUTHORITY = "com.google.android.apps.tv.launcherx.sliceprovider"
        /** Settings → Accounts & profiles: every account on the TV with its name and picture. */
        private const val GENERAL = "general"
        private const val LAST_ACCOUNT = "profileAccount"
        private const val SELECTED_ACCOUNT = "selectedProfileAccount"
        /** Slices that belong to the active profile and name its account. */
        private val ACTIVE_PATHS = listOf("primary_account_assistant", "primary_account_purchases")
        private const val HINT_PERMISSION = "permission_request"
        var DEBUG = false
    }
}
