package com.reelguard.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Instagram policy
 *   allowed : chats, search, other people's profiles (and their posts)
 *   blocked : Home feed, Reels tab, Explore post feed
 *   chat reels: the reel you opened plays, but swiping to the next one is blocked
 * A blocked action shows the quote popup and sends you to your chats instead of
 * closing the app.
 *
 * YouTube: the Shorts tab is blocked and bounced to Home.
 *
 * Everything runs inside try/catch: an uncaught exception makes Android switch an
 * accessibility service off, which is what "turns itself off" looks like.
 */
class ReelGuardService : AccessibilityService() {

    private val igPkg = "com.instagram.android"
    private val ytPkg = "com.google.android.youtube"
    private val main = Handler(Looper.getMainLooper())

    private var overlay: QuoteOverlay? = null
    private var lastActionAt = 0L
    private var lastBackFallbackAt = 0L
    private var lastDeepLinkAt = 0L
    private var lastScanAt = 0L
    private var scanPending = false

    private var lastTab: String? = null
    private var viewerActive = false
    private var viewerSingle = false
    private var viewerSig: String? = null
    private var viewerLastSeen = 0L

    private class Scan {
        val tabs = HashMap<String, Boolean>()
        var clipsViewer = false
        var exploreHeader = false
        val sig = StringBuilder()
        var nodes = 0
        fun selected(): String? = tabs.entries.firstOrNull { it.value }?.key
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            overlay?.hide()
            viewerActive = false
            viewerSig = null
        }
    }
    private var screenOffRegistered = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay = QuoteOverlay(this)
        if (!screenOffRegistered) {
            ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
            screenOffRegistered = true
        }
        Watchdog.schedule(this)
        Watchdog.cancelNotice(this)
    }

    /** While the popup is up, the system Back key/gesture closes it instead of acting on the app. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        try {
            if (event.keyCode == KeyEvent.KEYCODE_BACK && overlay?.isShowing == true) {
                if (event.action == KeyEvent.ACTION_UP) overlay?.hide()
                return true
            }
        } catch (_: Throwable) {
        }
        return false
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (screenOffRegistered) {
            try { unregisterReceiver(screenOff) } catch (_: Throwable) {}
            screenOffRegistered = false
        }
        overlay?.hide()
        Watchdog.notifyOff(this)
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            handle(event ?: return)
        } catch (t: Throwable) {
            Log.e("ReelGuard", "event failed", t)
        }
    }

    private fun handle(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg != igPkg && pkg != ytPkg) return
        val prefs = Prefs.get(this)
        if (!prefs.getBoolean(Prefs.KEY_MASTER_ENABLED, true)) return

        if (prefs.getBoolean(Prefs.KEY_DUMP_MODE, false)) {
            val root = rootInActiveWindow ?: return
            val sb = StringBuilder("package=").append(pkg).append('\n')
            dumpNode(root, 0, sb)
            prefs.edit().putString(Prefs.KEY_LAST_DUMP, sb.toString()).putBoolean(Prefs.KEY_DUMP_MODE, false).apply()
            return
        }

        val enabled = if (pkg == igPkg) prefs.getBoolean(Prefs.KEY_INSTAGRAM_ENABLED, true)
        else prefs.getBoolean(Prefs.KEY_YOUTUBE_ENABLED, true)
        if (!enabled) return

        if (pkg == igPkg && event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            onInstagramScroll(event)
            return
        }

        // Throttle full-tree scans; a trailing scan catches the final state.
        val now = SystemClock.uptimeMillis()
        if (now - lastScanAt < 250) {
            if (!scanPending) {
                scanPending = true
                main.postDelayed({
                    scanPending = false
                    try { scanNow(pkg) } catch (t: Throwable) { Log.e("ReelGuard", "scan failed", t) }
                }, 300)
            }
            return
        }
        scanNow(pkg)
    }

    private fun scanNow(pkg: String) {
        lastScanAt = SystemClock.uptimeMillis()
        val prefs = Prefs.get(this)
        if (!prefs.getBoolean(Prefs.KEY_MASTER_ENABLED, true)) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        if (pkg == igPkg) {
            if (prefs.getBoolean(Prefs.KEY_INSTAGRAM_ENABLED, true)) checkInstagram(root)
        } else {
            if (prefs.getBoolean(Prefs.KEY_YOUTUBE_ENABLED, true)) checkYoutube(root)
        }
    }

    // ---------------------------------------------------------------- Instagram

    private fun checkInstagram(root: AccessibilityNodeInfo) {
        val reelsLabel = Prefs.get(this).getString(Prefs.KEY_INSTAGRAM_LABEL, "Reels") ?: "Reels"
        val s = Scan()
        scan(root, 0, s, reelsLabel)
        val selected = s.selected()
        if (selected != null) lastTab = selected
        val now = SystemClock.uptimeMillis()

        when {
            selected == "home" || selected == "reels" -> {
                viewerActive = false
                blockToChats(root)
                return
            }
            selected == "search" && s.exploreHeader &&
                !Prefs.get(this).getBoolean(Prefs.KEY_ALLOW_EXPLORE, true) -> {
                blockWithBack()
                return
            }
        }

        // Full-screen reel viewer (no tab bar), e.g. a reel opened from a chat.
        if (s.clipsViewer && selected == null) {
            val sig = s.sig.toString().ifBlank { null }
            if (!viewerActive) {
                viewerActive = true
                viewerSingle = lastTab != "search" && lastTab != "profile"
                viewerSig = sig
            } else if (viewerSingle) {
                if (viewerSig == null) viewerSig = sig
                else if (sig != null && sig != viewerSig) {
                    viewerActive = false
                    blockWithBack()
                    return
                }
            }
            viewerLastSeen = now
        } else if (viewerActive && now - viewerLastSeen > 1500) {
            viewerActive = false
            viewerSig = null
        }
    }

    private fun onInstagramScroll(event: AccessibilityEvent) {
        if (!viewerActive || !viewerSingle) return
        val src = event.source
        val id = src?.viewIdResourceName?.substringAfter('/')?.lowercase() ?: ""
        val cls = event.className?.toString() ?: ""
        if (id.contains("comment") || id.contains("sheet") || id.contains("direct") || id.contains("reply")) return
        val moved = event.scrollDeltaY != 0 || (event.fromIndex >= 0 && event.fromIndex != event.toIndex)
        val pager = id.contains("clips_viewer") || cls.contains("ViewPager") || cls.contains("RecyclerView")
        if (pager && moved) {
            viewerActive = false
            viewerSig = null
            blockWithBack()
        }
    }

    private fun scan(node: AccessibilityNodeInfo, depth: Int, s: Scan, reelsLabel: String) {
        if (depth > 30 || s.nodes > 900) return
        s.nodes++
        val id = node.viewIdResourceName?.substringAfter('/')
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()

        if (id != null) {
            when (id) {
                "feed_tab" -> s.tabs["home"] = node.isSelected
                "search_tab" -> s.tabs["search"] = node.isSelected
                "clips_tab" -> s.tabs["reels"] = node.isSelected
                "direct_tab" -> s.tabs["dm"] = node.isSelected
                "profile_tab" -> s.tabs["profile"] = node.isSelected
                "creation_tab" -> s.tabs["create"] = node.isSelected
            }
            if (id.contains("clips_viewer")) s.clipsViewer = true
            if ((id.contains("clips_author") || id.contains("author_username")) && !text.isNullOrBlank()) {
                s.sig.append(text).append('|')
            }
            if (text == "Explore" && id.contains("title")) s.exploreHeader = true
        }

        // Fallback when ids are hidden: a selected, clickable tab-like node with a known label.
        if (node.isSelected && node.isClickable) {
            val label = (desc ?: text)?.trim()
            if (label != null) {
                when {
                    label.contains(reelsLabel, ignoreCase = true) -> s.tabs.putIfAbsent("reels", true)
                    label.equals("Home", ignoreCase = true) -> s.tabs.putIfAbsent("home", true)
                    label.startsWith("Search", ignoreCase = true) -> s.tabs.putIfAbsent("search", true)
                    label.startsWith("Message", ignoreCase = true) -> s.tabs.putIfAbsent("dm", true)
                    label.equals("Profile", ignoreCase = true) -> s.tabs.putIfAbsent("profile", true)
                }
            }
        }

        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            scan(c, depth + 1, s, reelsLabel)
        }
    }

    // ---------------------------------------------------------------- YouTube

    private class YtScan {
        var shortsTab = false      // "Shorts" pivot is selected
        var player = false         // a full-screen Shorts player is on screen
        var homeNode: AccessibilityNodeInfo? = null
        var nodes = 0
    }

    private var ytLastSeen = 0L
    private var ytBackStreak = 0
    private var ytLastBackAt = 0L

    private fun checkYoutube(root: AccessibilityNodeInfo) {
        val label = Prefs.get(this).getString(Prefs.KEY_YOUTUBE_LABEL, "Shorts") ?: "Shorts"
        val s = YtScan()
        val screenH = resources.displayMetrics.heightPixels
        scanYoutube(root, 0, s, label, screenH)
        val now = SystemClock.uptimeMillis()

        if (!(s.shortsTab || s.player)) {
            if (now - ytLastSeen > 3000) ytBackStreak = 0
            return
        }
        ytLastSeen = now
        if (!startBlock()) return

        // Prefer tapping Home; otherwise go back, but never more than 3 times in a row.
        val home = s.homeNode
        if (home != null && !s.shortsTab && home.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
        if (home != null && s.shortsTab && home.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
        if (ytBackStreak >= 3 && now - ytLastBackAt < 6000) return
        if (now - ytLastBackAt > 6000) ytBackStreak = 0
        ytBackStreak++
        ytLastBackAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun scanYoutube(node: AccessibilityNodeInfo, depth: Int, s: YtScan, label: String, screenH: Int) {
        if (depth > 32 || s.nodes > 1400) return
        s.nodes++
        val id = node.viewIdResourceName?.substringAfter('/')?.lowercase()
        val text = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()

        // Bottom-bar tab
        val name = desc ?: text
        if (name != null) {
            if (name.equals(label, ignoreCase = true) && (node.isSelected || node.isChecked)) s.shortsTab = true
            if (s.homeNode == null && name.equals("Home", ignoreCase = true)) {
                var n: AccessibilityNodeInfo? = node
                while (n != null && !n.isClickable) n = n.parent
                if (n != null) s.homeNode = n
            }
        }

        // Full-screen Shorts player: YouTube names its views reel_* / shorts_*
        if (id != null && !s.player &&
            (id.startsWith("reel_") || id.contains("shorts")) &&
            !id.contains("shelf") && !id.contains("thumbnail")
        ) {
            val r = android.graphics.Rect()
            node.getBoundsInScreen(r)
            if (r.height() >= screenH * 0.55f) s.player = true
        }
        // Shorts action column always has these two buttons side by side
        if (!s.player && desc != null && desc.equals("Remix", ignoreCase = true)) s.player = true

        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            scanYoutube(c, depth + 1, s, label, screenH)
        }
    }

    // ---------------------------------------------------------------- actions

    /** Throttles actions, shows the quote popup, counts the block. Returns false while cooling down. */
    private fun startBlock(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - lastActionAt < 1500) return false
        lastActionAt = now
        val count = Prefs.recordBlock(this)
        overlay?.show(count)
        return true
    }

    private fun blockToChats(root: AccessibilityNodeInfo) {
        if (!startBlock()) return
        val dm = findClickable(root, 0) { n ->
            val id = n.viewIdResourceName?.substringAfter('/')?.lowercase() ?: ""
            val d = (n.contentDescription ?: "").toString().trim()
            id == "direct_tab" || id.contains("inbox") ||
                Regex("^(messages?|direct|messenger|inbox)\\b", RegexOption.IGNORE_CASE).containsMatchIn(d)
        }
        if (dm != null && dm.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return

        val now = SystemClock.uptimeMillis()
        if (now - lastDeepLinkAt > 10_000) {
            lastDeepLinkAt = now
            try {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("instagram://direct_inbox"))
                        .setPackage(igPkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return
            } catch (_: Throwable) {
            }
        }
        fallbackBack()
    }

    /** One step back (e.g. from a chat-opened reel to the chat). */
    private fun blockWithBack() {
        if (!startBlock()) return
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    /** Back only as a rare last resort so a failed redirect can't loop out of the app. */
    private fun fallbackBack() {
        val now = SystemClock.uptimeMillis()
        if (now - lastBackFallbackAt < 5000) return
        lastBackFallbackAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun findClickable(
        node: AccessibilityNodeInfo,
        depth: Int,
        match: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (depth > 30) return null
        if (match(node)) {
            var n: AccessibilityNodeInfo? = node
            while (n != null && !n.isClickable) n = n.parent
            if (n != null) return n
        }
        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            val r = findClickable(c, depth + 1, match)
            if (r != null) return r
        }
        return null
    }

    private fun dumpNode(node: AccessibilityNodeInfo, depth: Int, sb: StringBuilder) {
        if (depth > 25) return
        sb.append("  ".repeat(depth))
            .append(node.className)
            .append(" id=").append(node.viewIdResourceName)
            .append(" text=").append(node.text)
            .append(" desc=").append(node.contentDescription)
            .append(" selected=").append(node.isSelected)
            .append(" clickable=").append(node.isClickable)
            .append('\n')
        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            dumpNode(c, depth + 1, sb)
        }
    }
}
