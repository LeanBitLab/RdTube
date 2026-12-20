package com.lean.reddittube.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lean.reddittube.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** Checks GitHub Releases for a newer RdTube and hands the downloaded APK to the system installer. */
object AppUpdater {
    private const val LATEST = "https://api.github.com/repos/LeanBitLab/RdTube/releases/latest"
    private const val DOWNLOAD_PREFIX = "https://github.com/LeanBitLab/RdTube/releases/download/"
    private const val PREF_LAST_CHECK = "update_last_check"
    private const val DAY_MS = 24L * 60 * 60 * 1000

    data class UpdateInfo(val version: String, val notes: String, val apkUrl: String)

    /** True when [latest] (e.g. "v1.2.0") is a higher dotted version than [current]. */
    internal fun isNewer(latest: String, current: String): Boolean {
        fun parts(v: String) = v.removePrefix("v").split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(latest); val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** At most one automatic check a day. */
    fun autoCheckDue(context: Context): Boolean {
        val prefs = context.getSharedPreferences("rdtube_prefs", Context.MODE_PRIVATE)
        return System.currentTimeMillis() - prefs.getLong(PREF_LAST_CHECK, 0L) > DAY_MS
    }

    /** The newer release, or null when up to date. Throws on a network or parse failure. */
    suspend fun check(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val conn = URL(LATEST).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000; conn.readTimeout = 15_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            context.getSharedPreferences("rdtube_prefs", Context.MODE_PRIVATE).edit()
                .putLong(PREF_LAST_CHECK, System.currentTimeMillis()).apply()
            val tag = json.getString("tag_name")
            if (!isNewer(tag, BuildConfig.VERSION_NAME)) return@withContext null
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return@withContext null
            val url = apk.getString("browser_download_url")
            // Android also rejects an APK signed by someone else; this keeps the download on our repo
            if (!url.startsWith(DOWNLOAD_PREFIX)) return@withContext null
            UpdateInfo(tag.removePrefix("v"), json.optString("body"), url)
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads the APK into the cache, reporting 0..1 progress. Cancelling the coroutine stops it. */
    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "RdTube-${info.version}.apk")
        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000; conn.readTimeout = 20_000
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
            if (total > 0 && done != total) error("Download incomplete")
            file
        } catch (e: Throwable) {
            file.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    /** Opens the system installer; first sends the user to the "install unknown apps" switch if it is off. */
    fun install(context: Context, file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
