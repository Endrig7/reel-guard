package com.reelguard.app

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Thin wrapper around SharedPreferences so MainActivity and the
 * AccessibilityService read/write the same config without duplicating keys.
 */
object Prefs {
    private const val FILE = "reelguard_prefs"

    const val KEY_MASTER_ENABLED = "master_enabled"
    const val KEY_INSTAGRAM_ENABLED = "instagram_enabled"
    const val KEY_YOUTUBE_ENABLED = "youtube_enabled"
    const val KEY_INSTAGRAM_LABEL = "instagram_label"
    const val KEY_YOUTUBE_LABEL = "youtube_label"
    const val KEY_DUMP_MODE = "dump_mode"
    const val KEY_LAST_DUMP = "last_dump"
    const val KEY_GITHUB_TOKEN = "github_token"
    const val KEY_BLOCK_TOTAL = "block_total"
    const val KEY_BLOCK_TODAY = "block_today"
    const val KEY_BLOCK_DAY = "block_day"
    const val KEY_NOTIF_ASKED = "notif_asked"
    const val KEY_HISTORY = "block_history"
    const val KEY_ALLOW_EXPLORE = "allow_explore"

    fun get(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    fun blockedToday(context: Context): Int {
        val p = get(context)
        return if (p.getString(KEY_BLOCK_DAY, "") == today()) p.getInt(KEY_BLOCK_TODAY, 0) else 0
    }

    fun blockedTotal(context: Context): Int = get(context).getInt(KEY_BLOCK_TOTAL, 0)

    private val dayFmt get() = SimpleDateFormat("yyyyMMdd", Locale.US)

    private fun readHistory(p: SharedPreferences): MutableMap<String, Int> {
        val m = LinkedHashMap<String, Int>()
        (p.getString(KEY_HISTORY, "") ?: "").split(';').forEach {
            val kv = it.split('=')
            if (kv.size == 2) kv[1].toIntOrNull()?.let { n -> m[kv[0]] = n }
        }
        return m
    }

    /** Blocks per day for the last [days] days, oldest first, zero-filled. */
    fun history(context: Context, days: Int): List<Pair<Date, Int>> {
        val h = readHistory(get(context))
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -(days - 1))
        val out = ArrayList<Pair<Date, Int>>()
        repeat(days) {
            out.add(cal.time to (h[dayFmt.format(cal.time)] ?: 0))
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out
    }

    /** Records one blocked attempt and returns today's count. */
    fun recordBlock(context: Context): Int {
        val p = get(context)
        val n = blockedToday(context) + 1
        val h = readHistory(p)
        val key = today()
        h[key] = (h[key] ?: 0) + 1
        val trimmed = h.entries.sortedBy { it.key }.takeLast(120)
            .joinToString(";") { "${it.key}=${it.value}" }
        p.edit()
            .putString(KEY_BLOCK_DAY, key)
            .putInt(KEY_BLOCK_TODAY, n)
            .putInt(KEY_BLOCK_TOTAL, p.getInt(KEY_BLOCK_TOTAL, 0) + 1)
            .putString(KEY_HISTORY, trimmed)
            .apply()
        return n
    }
}
