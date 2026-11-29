package app.axon.launcher

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Types a search term into another app's search, for apps that don't accept one in a link.
 *
 * Runs in the key service, one request at a time, only in the app picked in Axon's search and for at most
 * [TIMEOUT_MS]. Each tick checks the app's screen once:
 *  1. text field: set the term (and press Enter for apps that need it);
 *  2. on-screen keyboard with letter buttons: press the letters one by one;
 *  3. otherwise press a "Search" button and try again.
 * Waits through profile pickers and start screens, and stops when the user leaves the app.
 */
internal class SearchTyper(private val service: AccessibilityService, private val handler: Handler) {
    private var pkg = ""
    private var query = ""
    private var until = 0L
    private var searchClicks = 0
    private var typing = false
    private var seen = false
    private var keyCount = 0

    val active get() = pkg.isNotEmpty()

    fun start(app: String, term: String, onSearchScreen: Boolean) {
        cancel()
        if (app.isEmpty() || term.isBlank()) return
        pkg = app
        query = term.trim()
        until = SystemClock.uptimeMillis() + TIMEOUT_MS
        // Already on the search screen: never press anything that looks like a search button.
        searchClicks = if (onSearchScreen) MAX_SEARCH_CLICKS else 0
        seen = false
        Log.i(Axon.TAG, "Search typer: '$query' into $pkg")
        handler.postDelayed(step, FIRST_LOOK_MS)
    }

    fun cancel() {
        handler.removeCallbacks(step)
        pkg = ""
        typing = false
    }

    private val step: Runnable = Runnable { tick() }

    private fun tick() {
        if (!active || typing) return
        if (SystemClock.uptimeMillis() > until) {
            Log.i(Axon.TAG, "Search typer: gave up in $pkg"); cancel(); return
        }
        val root = try { service.rootInActiveWindow } catch (_: Exception) { null }
        val front = root?.packageName?.toString()
        if (root == null || front != pkg) {
            // User switched to another app (not just a system dialog or the IME): stop.
            if (seen && front != null && front !in PASSING) { Log.i(Axon.TAG, "Search typer: left $pkg"); cancel(); return }
            again(); return
        }
        seen = true

        val field = find(root) { it.isEditable && it.isVisibleToUser }
        if (field != null) { fill(field); return }

        val keys = keyboard(root)
        if (DEBUG) Log.i(Axon.TAG, "Search typer: look in $front, keys ${keyCount}")
        if (keys != null) {
            // Keys can't be clicked directly (only the focused one reacts): give up.
            if (keys.values.all { it.actionList.isEmpty() }) cancel() else typeOn(keys)
            return
        }

        if (searchClicks < MAX_SEARCH_CLICKS) {
            val button = find(root) { it.isVisibleToUser && isSearchButton(it) }
            val target = button?.let { clickable(it) }
            if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                searchClicks++
                Log.i(Axon.TAG, "Search typer: opened the search in $pkg")
            }
        }
        again()
    }

    private fun again() = handler.postDelayed(step, LOOK_EVERY_MS)

    /** Sets the term in a text field and confirms it for apps that search on Enter. */
    private fun fill(field: AccessibilityNodeInfo) {
        // Don't focus first: on TV that opens the IME over the results.
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) }
        val ok = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!ok) { again(); return }
        // Confirm for apps that only search on Enter; search-as-you-type apps ignore it.
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            handler.postDelayed({
                runCatching { field.refresh(); field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) }
            }, 300)
        }
        Log.i(Axon.TAG, "Search typer: set the term in $pkg")
        cancel()
    }

    /** The app's own keyboard: one button per letter (text or content description). */
    private fun keyboard(root: AccessibilityNodeInfo): Map<String, AccessibilityNodeInfo>? {
        val keys = HashMap<String, AccessibilityNodeInfo>()
        walk(root) { n ->
            if (!n.isVisibleToUser) return@walk
            // The label is the letter; the first key may be prefixed with the field description.
            val label = (n.text?.takeIf { it.isNotBlank() } ?: n.contentDescription)?.toString()?.substringAfterLast(", ")?.trim().orEmpty()
            when {
                label.length == 1 && label[0].isLetterOrDigit() -> keys.putIfAbsent(label.lowercase(), n)
                label.lowercase() in SPACE_NAMES -> keys.putIfAbsent(" ", n)
            }
        }
        keyCount = ('a'..'z').count { keys.containsKey(it.toString()) }
        return keys.takeIf { keyCount >= 20 }
    }

    /** Presses the letters in order, skipping letters the keyboard doesn't have. */
    private fun typeOn(keys: Map<String, AccessibilityNodeInfo>) {
        typing = true
        val presses = query.lowercase().mapNotNull { c -> keys[c.toString()] ?: keys[plain(c)] }
        presses.forEachIndexed { i, key ->
            // Some keyboards press the focused key on any click, so move focus there first.
            handler.postDelayed({ if (typing) key.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }, i * KEY_EVERY_MS)
            handler.postDelayed({ if (typing) clickable(key)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) }, i * KEY_EVERY_MS + KEY_EVERY_MS / 2)
        }
        handler.postDelayed({ Log.i(Axon.TAG, "Search typer: typed ${presses.size} keys in $pkg"); cancel() }, presses.size * KEY_EVERY_MS)
    }

    private fun isSearchButton(n: AccessibilityNodeInfo): Boolean {
        // A search button is labelled just "Search" (in any language) or has a search id; longer text is content.
        val label = (n.text ?: n.contentDescription)?.toString()?.trim()?.lowercase().orEmpty()
        val id = n.viewIdResourceName?.substringAfterLast('/')?.lowercase().orEmpty()
        val byLabel = label.length <= 12 && SEARCH_WORDS.containsMatchIn(label)
        val byId = SEARCH_WORDS.containsMatchIn(id) && !n.isEditable
        val words = "$label $id"
        return (byLabel || byId) && !words.contains("voice") && !words.contains("sprach") && !words.contains("result")
    }

    private fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = n
        repeat(5) { if (cur == null || cur!!.isClickable) return cur; cur = cur!!.parent }
        return if (n.isFocusable) n else null
    }

    private fun find(root: AccessibilityNodeInfo, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        var hit: AccessibilityNodeInfo? = null
        walk(root) { if (hit == null && test(it)) hit = it }
        return hit
    }

    private fun walk(n: AccessibilityNodeInfo, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Unit) {
        if (depth > 40) return
        visit(n)
        for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1, visit) }
    }

    private fun plain(c: Char): String = when (c) {
        'ä' -> "a"; 'ö' -> "o"; 'ü' -> "u"; 'ß' -> "s"; 'é', 'è' -> "e"; else -> c.toString()
    }

    companion object {
        @Volatile var DEBUG = false
        private const val TIMEOUT_MS = 30_000L
        private const val FIRST_LOOK_MS = 700L
        private const val LOOK_EVERY_MS = 400L
        private const val KEY_EVERY_MS = 220L
        private const val MAX_SEARCH_CLICKS = 2
        private val SEARCH_WORDS = Regex("\\b(such\\w*|search\\w*)|menuitemsuche|search_orb")
        /** Windows that can appear on top without the user leaving the app. */
        private val PASSING = setOf("com.android.systemui", "com.google.android.inputmethod.latin", "com.google.android.tvrecommendations", "android")
        private val SPACE_NAMES = setOf("leerzeichen", "leertaste", "space", "␣")
    }
}
