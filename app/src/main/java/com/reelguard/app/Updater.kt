package com.reelguard.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks the latest GitHub Release of the repo below and installs its .apk.
 * Private repos need a read-only token (Prefs.KEY_GITHUB_TOKEN); public repos don't.
 */
object Updater {
    const val REPO = "Endrig7/reel-guard"

    data class Release(val version: String, val notes: String, val assetApiUrl: String, val assetName: String)

    fun currentVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"

    /** Blocking. Call off the main thread. Returns null when no release/apk exists. */
    fun fetchLatest(token: String?): Release? {
        val conn = open("https://api.github.com/repos/$REPO/releases/latest", token, "application/vnd.github+json")
        try {
            if (conn.responseCode == 404) return null
            if (conn.responseCode == 401 || conn.responseCode == 403) {
                throw IllegalStateException("GitHub refused access (${conn.responseCode}). Try again later.")
            }
            if (conn.responseCode != 200) throw IllegalStateException("GitHub error ${conn.responseCode}")
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk", ignoreCase = true)) {
                    return Release(
                        version = json.getString("tag_name").trimStart('v', 'V'),
                        notes = json.optString("body", ""),
                        assetApiUrl = a.getString("url"),
                        assetName = a.getString("name")
                    )
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    /** True when [remote] is a higher dotted version than [local] (e.g. 0.10 > 0.9). */
    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val l = local.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Blocking download to the app cache. Redirects are followed by hand so the token is never sent to the CDN. */
    fun download(context: Context, release: Release, token: String?, onProgress: (Int) -> Unit): File {
        var conn = open(release.assetApiUrl, token, "application/octet-stream")
        conn.instanceFollowRedirects = false
        var hops = 0
        while (conn.responseCode in 300..399 && hops++ < 5) {
            val next = conn.getHeaderField("Location") ?: break
            conn.disconnect()
            conn = URL(next).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
        }
        if (conn.responseCode != 200) throw IllegalStateException("Download failed (${conn.responseCode})")

        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "ReelGuard-update.apk")
        val total = conn.contentLength.toLong()
        conn.inputStream.use { input ->
            out.outputStream().use { output ->
                val buf = ByteArray(16 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    if (total > 0) onProgress((done * 100 / total).toInt())
                }
            }
        }
        conn.disconnect()
        return out
    }

    /** Opens the system installer. Returns false if the user must first allow installs from this app. */
    fun install(context: Context, apk: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }

    private fun open(url: String, token: String?, accept: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        if (!token.isNullOrBlank()) c.setRequestProperty("Authorization", "Bearer ${token.trim()}")
        return c
    }
}
