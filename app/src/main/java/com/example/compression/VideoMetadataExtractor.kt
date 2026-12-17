package com.example.compression

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object VideoMetadataExtractor {

    suspend fun extract(context: Context, uri: Uri): VideoMetadata = withContext(Dispatchers.IO) {
        var displayName = "video_${System.currentTimeMillis()}.mp4"
        var fileSizeBytes = 0L

        if (uri.scheme == "file") {
            val file = File(uri.path.orEmpty())
            if (file.exists()) {
                displayName = file.name
                fileSizeBytes = file.length()
            }
        } else {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) {
                        cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let {
                            displayName = it
                        }
                    }
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        fileSizeBytes = cursor.getLong(sizeIndex)
                    }
                }
            }

            if (fileSizeBytes <= 0L) {
                runCatching {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length > 0) fileSizeBytes = afd.length
                    }
                }
            }
        }

        val retriever = MediaMetadataRetriever()
        var width = 1080
        var height = 1920
        var durationMs = 0L
        var bitrateBps = 0L
        var rotation = 0
        var frameRate = 30f
        var hasAudio = true
        var mimeType: String? = "video/mp4"

        try {
            retriever.setDataSource(context, uri)
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1080
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 1920
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull() ?: 0L
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val hasAudioFlag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            hasAudio = hasAudioFlag != null && hasAudioFlag.equals("yes", ignoreCase = true)
            mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)

            val captureRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                ?.toFloatOrNull()
            if (captureRate != null && captureRate in 10f..120f) {
                frameRate = captureRate
            } else {
                val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
                    ?.toFloatOrNull()
                if (frameCount != null && durationMs > 500L) {
                    val computed = frameCount / (durationMs / 1000f)
                    if (computed in 10f..120f) frameRate = computed
                }
            }
        } catch (_: Exception) {
            // Fall back to safe defaults if specific metadata tags are missing
        } finally {
            runCatching { retriever.release() }
        }

        VideoMetadata(
            uri = uri.toString(),
            displayName = displayName,
            fileSizeBytes = fileSizeBytes,
            width = width.coerceAtLeast(64),
            height = height.coerceAtLeast(64),
            durationMs = durationMs.coerceAtLeast(1000L),
            bitrateBps = bitrateBps,
            rotationDegrees = rotation,
            frameRate = frameRate,
            hasAudio = hasAudio,
            mimeType = mimeType
        )
    }

    suspend fun extractThumbnail(context: Context, uriString: String): Bitmap? =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                val uri = Uri.parse(uriString)
                if (uri.scheme == "file" || uriString.startsWith("/")) {
                    val path = if (uri.scheme == "file") uri.path.orEmpty() else uriString
                    retriever.setDataSource(path)
                } else {
                    retriever.setDataSource(context, uri)
                }
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val frameTimeUs = if (durationMs > 2000L) 1_000_000L else (durationMs * 500L)
                retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
}
