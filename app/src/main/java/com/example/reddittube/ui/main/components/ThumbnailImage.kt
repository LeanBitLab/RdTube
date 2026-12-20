package com.lean.reddittube.ui.main.components
import com.lean.reddittube.theme.*

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.lean.reddittube.utils.RedditOAuthHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

// Adaptive Cache Engine with heap-aware dynamic sizing and time-decayed eviction score S(i)
private val thumbCache = com.lean.reddittube.util.AdaptiveCacheEngine<String, Bitmap>(
    lowerBound = 32,
    upperBound = 300,
    memoryFraction = 0.15f,
    sizeEstimator = { bmp -> bmp.allocationByteCount.toLong().coerceAtLeast(1024L) }
)

// Few parallel downloads: a fast scroll over a grid would otherwise open one connection per cell
private val thumbDownloads = Semaphore(6)
private const val THUMB_DISK_CACHE_BYTES = 40L * 1024 * 1024
private const val THUMB_MAX_BYTES = 4 * 1024 * 1024

private fun thumbDiskFile(context: Context, url: String): File {
    val name = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
    return File(File(context.cacheDir, "thumbs").apply { mkdirs() }, name)
}

/** Thumbnail bytes from the disk cache, else downloaded and cached (blocking: call on IO). Null on failure. */
private fun loadThumbBytes(context: Context, url: String): ByteArray? {
    val file = thumbDiskFile(context, url)
    if (file.exists()) {
        file.setLastModified(System.currentTimeMillis())
        return file.readBytes()
    }
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        conn.setRequestProperty("User-Agent", RedditOAuthHelper.getUserAgent(context))
        if (conn.responseCode != 200) return null
        val bytes = conn.inputStream.use { it.readNBytesCapped(THUMB_MAX_BYTES) } ?: return null
        // Write to a temp name first so a killed app never leaves a half-written thumbnail behind
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) tmp.delete()
        trimThumbDiskCache(file.parentFile)
        return bytes
    } finally {
        conn.disconnect()
    }
}

private fun java.io.InputStream.readNBytesCapped(max: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = read(buf)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > max) return null
        out.write(buf, 0, n)
    }
}

private fun trimThumbDiskCache(dir: File?) {
    val files = dir?.listFiles() ?: return
    var total = files.sumOf { it.length() }
    if (total <= THUMB_DISK_CACHE_BYTES) return
    for (f in files.sortedBy { it.lastModified() }) {
        if (total <= THUMB_DISK_CACHE_BYTES * 8 / 10) break
        total -= f.length()
        f.delete()
    }
}

private fun decodeThumb(bytes: ByteArray, quality: String, fullSize: Boolean = false): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    opts.inJustDecodeBounds = false
    val targetRes = when {
        fullSize -> 1600f // an image page fills the screen: the thumbnail quality setting does not apply
        quality == "Balanced" -> 400f
        quality == "Data Saver" -> 240f
        else -> 720f
    }
    opts.inPreferredConfig = if (fullSize || quality == "High") Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
    opts.inSampleSize = (opts.outWidth / targetRes).coerceAtLeast(opts.outHeight / targetRes).toInt().coerceAtLeast(1)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

/** Removes the downloaded thumbnails kept on storage (the in-memory cache is cleared by [clearThumbnailCache]). */
fun clearThumbnailDiskCache(context: Context) {
    File(context.cacheDir, "thumbs").deleteRecursively()
}

fun clearThumbnailCache() {
    thumbCache.clear()
}

@Composable
fun ThumbnailImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fullSize: Boolean = false
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val sharedPreferences = remember { context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, android.content.Context.MODE_PRIVATE) }
    var quality by remember {
        mutableStateOf(sharedPreferences.getString("pref_thumbnail_quality", "High") ?: "High")
    }

    DisposableEffect(sharedPreferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == "pref_thumbnail_quality") {
                quality = sp.getString("pref_thumbnail_quality", "High") ?: "High"
            }
        }
        sharedPreferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            sharedPreferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    val cacheKey = if (fullSize) "full:$url" else "$quality:$url"

    var bitmap by remember(cacheKey) { mutableStateOf<Bitmap?>(thumbCache[cacheKey]) }
    var failed by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey) {
        if (url.isBlank()) { failed = true; return@LaunchedEffect }
        if (thumbCache.containsKey(cacheKey)) { bitmap = thumbCache[cacheKey]; return@LaunchedEffect }
        val bmp = try {
            thumbDownloads.withPermit {
                withContext(Dispatchers.IO) { loadThumbBytes(context, url)?.let { decodeThumb(it, quality, fullSize) } }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (bmp != null) { thumbCache.put(cacheKey, bmp); bitmap = bmp } else failed = true
    }

    val currentBitmap = bitmap
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = currentBitmap != null,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(300))
        ) {
            if (currentBitmap != null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        bitmap = currentBitmap.asImageBitmap(),
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = contentScale
                )
                // Subtle dark bottom vignette for high-contrast badge text readability
                if (!fullSize) Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.45f)
                                ),
                                startY = 100f
                            )
                        )
                )
            }
            }
        }
        if (currentBitmap == null) {
            if (!failed) {
                val transition = rememberInfiniteTransition(label = "thumb-pulse")
                val pulseAlpha by transition.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 0.65f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 800, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulseAlpha"
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SurfaceRaised.copy(alpha = pulseAlpha)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 1.5.dp
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SurfaceRaised),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}
