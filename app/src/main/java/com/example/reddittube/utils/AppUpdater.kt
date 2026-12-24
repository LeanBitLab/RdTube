package com.lean.reddittube.utils

import android.content.Context
import android.content.Intent
import android.util.Log
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lean.reddittube.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private const val PREF_FOUND = "update_found"
    const val PREF_AUTO = "pref_update_auto"
    const val PREF_FREQUENCY = "pref_update_frequency"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val RETRY_MS = 6L * 60 * 60 * 1000

    /** How often the automatic check may run, in the order the settings cycle through them. */
    val frequencies = listOf("Daily", "Weekly", "Monthly")
    const val DEFAULT_FREQUENCY = "Daily"
    internal fun intervalMs(frequency: String): Long = when (frequency) {
        "Weekly" -> 7 * DAY_MS
        "Monthly" -> 30 * DAY_MS
        else -> DAY_MS
    }

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    /** The newer release found by the last check, or null: the Settings icon shows a dot while it is set. */
    val available: StateFlow<UpdateInfo?> = _available.asStateFlow()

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

    /** The release body as plain text: no sponsor block, headings, bold marks, links or download table. */
    internal fun cleanNotes(body: String): String {
        val fromTitle = if (body.startsWith("## ")) 0 else body.indexOf("\n## ").let { if (it >= 0) it + 1 else 0 }
        return body.substring(fromTitle).substringBefore("### Downloads")
            .lines().drop(1) // the "## RdTube x.y.z" title: the dialog title already says it
            .joinToString("\n")
            .replace(Regex("(?m)^-{3,}\\s*$"), "")
            .replace(Regex("(?m)^#+\\s*"), "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace("**", "")
            .replace(Regex("(?m)^- "), "\u2022 ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    internal fun isDue(auto: Boolean, frequency: String, lastCheck: Long, now: Long): Boolean =
        auto && now - lastCheck > intervalMs(frequency)

    /** Brings back an update found by an earlier check, so the dot survives a restart until the app is updated. */
    private fun restoreFound(prefs: android.content.SharedPreferences) {
        val raw = prefs.getString(PREF_FOUND, null) ?: return
        val json = runCatching { JSONObject(raw) }.getOrNull()
        val version = json?.optString("v").orEmpty()
        if (json != null && isNewer(version, BuildConfig.VERSION_NAME) && json.optString("u").startsWith(DOWNLOAD_PREFIX)) {
            _available.value = UpdateInfo(version, json.optString("n"), json.optString("u"))
        } else {
            prefs.edit().remove(PREF_FOUND).apply() // corrupt, or the app has caught up
        }
    }

    /** Runs the check when the toggle is on and the chosen frequency has passed. */
    suspend fun autoCheck(context: Context) {
        val prefs = context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
        if (_available.value == null) restoreFound(prefs)
        val due = isDue(
            prefs.getBoolean(PREF_AUTO, true), prefs.getString(PREF_FREQUENCY, DEFAULT_FREQUENCY) ?: DEFAULT_FREQUENCY,
            prefs.getLong(PREF_LAST_CHECK, 0L), System.currentTimeMillis()
        )
        if (!due) return
        try {
            check(context)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AppUpdater", "update check failed: ${e.message}")
            // A success saves the time itself; after a failure (offline, GitHub rate limit) try again in a few hours, not on every launch
            prefs.edit().putLong(PREF_LAST_CHECK, System.currentTimeMillis() - (intervalMs(prefs.getString(PREF_FREQUENCY, DEFAULT_FREQUENCY) ?: DEFAULT_FREQUENCY) - RETRY_MS)).apply()
        }
    }

    /** The newer release, or null when up to date. Throws on a network or parse failure. */
    suspend fun check(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val conn = URL(LATEST).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000; conn.readTimeout = 15_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val prefs = context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
            prefs.edit().putLong(PREF_LAST_CHECK, System.currentTimeMillis()).apply()
            val tag = json.getString("tag_name")
            if (!isNewer(tag, BuildConfig.VERSION_NAME)) {
                _available.value = null
                prefs.edit().remove(PREF_FOUND).apply()
                return@withContext null
            }
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return@withContext null
            val url = apk.getString("browser_download_url")
            // Android also rejects an APK signed by someone else; this keeps the download on our repo
            if (!url.startsWith(DOWNLOAD_PREFIX)) return@withContext null
            UpdateInfo(tag.removePrefix("v"), cleanNotes(json.optString("body")), url).also {
                _available.value = it
                prefs.edit().putString(PREF_FOUND, JSONObject().put("v", it.version).put("n", it.notes).put("u", it.apkUrl).toString()).apply()
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads the APK into the cache, reporting 0..1 progress. Cancelling the coroutine stops it. */
    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "RdTube-${info.version}-${System.currentTimeMillis()}.apk") // a cancelled attempt may still delete its own file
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

    /**
     * Opens the system installer. If the "install unknown apps" switch is off it opens that switch instead and
     * returns false: the caller must offer the install again. Before Android 8 the installer asks by itself.
     */
    fun install(context: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
