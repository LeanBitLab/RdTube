package com.lean.reddittube.utils

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.lean.reddittube.util.MediaCacheManager

// Simplified media downloader and muxer using entirely native platform APIs and Media3 CacheDataSource.
@OptIn(UnstableApi::class)
object DownloadHelper {
    /** Downloads outlive the player page that started them, so they run here and not in its scope. */
    val scope = kotlinx.coroutines.MainScope()
    /** Progress text by post id while a download runs; Compose state. */
    val running = androidx.compose.runtime.mutableStateMapOf<String, String>()

    suspend fun downloadRedditVideo(
        context: Context,
        fallbackUrl: String,
        dashUrl: String,
        title: String,
        onProgress: (String) -> Unit,
        onComplete: (Boolean, String?) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            var tempVideoFile: File? = null
            var tempAudioFile: File? = null
            var tempOutputFile: File? = null
            var pendingUri: android.net.Uri? = null
            var audioFailed = false
            try {
                onProgress("Downloading video...")
                tempVideoFile = File(context.cacheDir, "temp_video_${System.currentTimeMillis()}.mp4")
                downloadFile(context, fallbackUrl, tempVideoFile)

                if (dashUrl.isNotEmpty()) {
                    onProgress("Checking audio...")
                    try {
                        val dashXml = fetchText(context, dashUrl)
                        val audioFileMatch = Regex("<BaseURL>([^<]*audio[^<]*)</BaseURL>", RegexOption.IGNORE_CASE).find(dashXml)
                        val audioFilename = audioFileMatch?.groupValues?.get(1)?.trim()
                        if (!audioFilename.isNullOrEmpty()) {
                            val audioUrl = if (audioFilename.startsWith("https://")) {
                                audioFilename
                            } else if (audioFilename.contains("://")) {
                                error("Audio link is not https") // caught below: falls back to video only
                            } else {
                                val baseUrl = fallbackUrl.substringBeforeLast("/") + "/"
                                baseUrl + audioFilename
                            }
                            
                            onProgress("Downloading audio...")
                            val audioFile = File(context.cacheDir, "temp_audio_${System.currentTimeMillis()}.mp4")
                            tempAudioFile = audioFile // so a partial file is deleted in finally
                            downloadFile(context, audioUrl, audioFile)
                        }
                    } catch (e: Exception) {
                        Log.e("DownloadHelper", "Audio check failed, falling back to video-only: ${e.message}")
                        tempAudioFile?.delete()
                        tempAudioFile = null // never mux a partial track
                        audioFailed = true
                    }
                }

                onProgress("Saving video...")
                val cleanTitle = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(50)
                val displayName = "RedditTube_${cleanTitle}_${System.currentTimeMillis()}.mp4"

                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/RedditTube")
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                }

                val resolver = context.contentResolver
                val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                }

                val uri = resolver.insert(collection, contentValues)
                if (uri != null) {
                    pendingUri = uri
                    val outputFile = File(context.cacheDir, "temp_output_${System.currentTimeMillis()}.mp4")
                    tempOutputFile = outputFile

                    muxVideoAndAudio(tempVideoFile, tempAudioFile, outputFile)

                    resolver.openFileDescriptor(uri, "w")?.use { pfd ->
                        FileInputStream(outputFile).use { input ->
                            FileOutputStream(pfd.fileDescriptor).use { output ->
                                input.copyTo(output)
                            }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        contentValues.clear()
                        contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                        resolver.update(uri, contentValues, null, null)
                    }
                    pendingUri = null

                    withContext(Dispatchers.Main) {
                        onComplete(true, if (audioFailed) "$displayName (without audio)" else displayName)
                    }
                } else {
                    throw Exception("MediaStore insert failed")
                }
            } catch (e: Exception) {
                Log.e("DownloadHelper", "Download failed: ${e.message}", e)
                pendingUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
                withContext(Dispatchers.Main) {
                    onComplete(false, e.message)
                }
            } finally {
                listOfNotNull(tempVideoFile, tempAudioFile, tempOutputFile).forEach { if (it.exists()) it.delete() }
            }
        }
    }

    private fun downloadFile(context: Context, urlString: String, outputFile: File) {
        val factory = MediaCacheManager.getCacheDataSourceFactory(context)
        val dataSource = factory.createDataSource()
        val dataSpec = DataSpec(Uri.parse(urlString))
        try {
            dataSource.open(dataSpec)
            FileOutputStream(outputFile).use { output ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val read = dataSource.read(buffer, 0, buffer.size)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
            }
        } finally {
            try {
                dataSource.close()
            } catch (_: Exception) {}
        }
    }

    private fun fetchText(context: Context, urlString: String): String {
        val factory = MediaCacheManager.getCacheDataSourceFactory(context)
        val dataSource = factory.createDataSource()
        val dataSpec = DataSpec(Uri.parse(urlString))
        val output = java.io.ByteArrayOutputStream()
        try {
            dataSource.open(dataSpec)
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val read = dataSource.read(buffer, 0, buffer.size)
                if (read <= 0) break
                output.write(buffer, 0, read)
            }
            return output.toString(Charsets.UTF_8.name())
        } finally {
            try {
                dataSource.close()
            } catch (_: Exception) {}
        }
    }

    private fun muxVideoAndAudio(videoFile: File, audioFile: File?, outputFile: File) {
        if (audioFile == null || !audioFile.exists() || audioFile.length() == 0L) {
            videoFile.copyTo(outputFile, overwrite = true)
            return
        }

        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val videoFormatIndex = (0 until videoExtractor.trackCount).firstOrNull {
                videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            }
            val audioFormatIndex = (0 until audioExtractor.trackCount).firstOrNull {
                audioExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            if (videoFormatIndex == null || audioFormatIndex == null) {
                Log.w("DownloadHelper", "Missing track (video=$videoFormatIndex, audio=$audioFormatIndex), saving video file as-is")
                videoFile.copyTo(outputFile, overwrite = true)
                return
            }

            val m = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            videoExtractor.selectTrack(videoFormatIndex)
            val videoTrackIndex = m.addTrack(videoExtractor.getTrackFormat(videoFormatIndex))
            audioExtractor.selectTrack(audioFormatIndex)
            val audioTrackIndex = m.addTrack(audioExtractor.getTrackFormat(audioFormatIndex))
            m.start()

            val buffer = ByteBuffer.allocate(1024 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            for ((extractor, trackIndex) in listOf(videoExtractor to videoTrackIndex, audioExtractor to audioTrackIndex)) {
                while (true) {
                    bufferInfo.offset = 0
                    bufferInfo.size = extractor.readSampleData(buffer, 0)
                    if (bufferInfo.size < 0) break
                    bufferInfo.presentationTimeUs = extractor.sampleTime
                    bufferInfo.flags = extractor.sampleFlags
                    m.writeSampleData(trackIndex, buffer, bufferInfo)
                    extractor.advance()
                }
            }
            // A failed stop() means the output file is unusable: let it fail the download
            m.stop()
        } finally {
            muxer?.release()
            videoExtractor.release()
            audioExtractor.release()
        }
    }
}
