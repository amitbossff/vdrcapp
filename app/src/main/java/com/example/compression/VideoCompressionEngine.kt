package com.example.compression

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class CompressionResult(
    val outputFilePath: String,
    val outputFileName: String,
    val originalUri: String,
    val originalFileName: String,
    val originalSizeBytes: Long,
    val compressedSizeBytes: Long,
    val originalWidth: Int,
    val originalHeight: Int,
    val outputWidth: Int,
    val outputHeight: Int,
    val durationMs: Long,
    val codecUsed: String,
    val presetLabel: String,
    val elapsedMs: Long,
    val isPreviewClip: Boolean,
    val equivalentFfmpegCommand: String,
    val historyEntryId: Long? = null,
    val savedToGallery: Boolean = false
) {
    val savedBytes: Long
        get() = (originalSizeBytes - compressedSizeBytes).coerceAtLeast(0L)

    val savingsPercent: Int
        get() = if (originalSizeBytes > 0L) {
            (((originalSizeBytes - compressedSizeBytes).toDouble() / originalSizeBytes.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 99)
        } else 0
}

/**
 * Production FFmpeg video compression engine powered by native libx265 (HEVC), libx264 (AVC),
 * true CRF perceptual rate control, Lanczos downscaling, and AAC audio encoding.
 */
class VideoCompressionEngine(
    private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var activeSessionId: Long? = null

    @Volatile
    private var activeOutputFile: File? = null

    @Volatile
    private var tempInputFile: File? = null

    private val isCancelledFlag = AtomicBoolean(false)

    // Bundled native libx265 inside ffmpeg-kit-full-gpl works on all Android devices
    fun isHevcEncodingSupported(): Boolean = true

    fun startCompression(
        config: CompressionConfig,
        plan: CompressionPlan,
        onProgress: (progressPercent: Int, elapsedMs: Long, etaMs: Long?) -> Unit,
        onCompleted: (CompressionResult) -> Unit,
        onError: (String) -> Unit
    ) {
        cancel()
        isCancelledFlag.set(false)

        val outputDir = File(
            context.filesDir,
            if (config.isPreviewClip) "previews" else "compressed"
        ).apply { mkdirs() }

        val sanitizedBase = config.outputFileName
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .ifBlank { "compressed_${System.currentTimeMillis()}" }
            .removeSuffix(".mp4")

        val fileName = if (config.isPreviewClip) {
            "${sanitizedBase}_preview_${System.currentTimeMillis()}.mp4"
        } else {
            "${sanitizedBase}_${System.currentTimeMillis() % 100000}.mp4"
        }

        val outputFile = File(outputDir, fileName)
        if (outputFile.exists()) outputFile.delete()
        activeOutputFile = outputFile

        val startTimeMs = System.currentTimeMillis()
        val expectedDurationMs = if (config.isPreviewClip) {
            minOf(4000L, config.source.durationMs).coerceAtLeast(1000L)
        } else {
            config.source.durationMs.coerceAtLeast(1000L)
        }

        ioExecutor.execute {
            if (isCancelledFlag.get()) return@execute

            val resolvedInputPath = resolveFfmpegInputPath(config.source.uri)
            if (resolvedInputPath == null) {
                mainHandler.post {
                    activeOutputFile = null
                    onError("Unable to read the selected video file.")
                }
                return@execute
            }

            if (isCancelledFlag.get()) {
                cleanupTempInput()
                return@execute
            }

            val args = CompressionCalculator.buildFfmpegArguments(
                config = config,
                plan = plan,
                inputPath = resolvedInputPath,
                outputPath = outputFile.absolutePath
            )

            val session = FFmpegKit.executeWithArgumentsAsync(
                args,
                { completedSession ->
                    activeSessionId = null
                    cleanupTempInput()

                    val returnCode = completedSession.returnCode
                    when {
                        ReturnCode.isCancel(returnCode) || isCancelledFlag.get() -> {
                            if (outputFile.exists()) runCatching { outputFile.delete() }
                            activeOutputFile = null
                        }
                        ReturnCode.isSuccess(returnCode) -> {
                            // Clear handle immediately so cancel()/onDestroy() never deletes a finished video
                            activeOutputFile = null
                            val elapsed = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(100L)
                            val outBytes = if (outputFile.exists()) outputFile.length() else 0L
                            val (finalWidth, finalHeight, finalDurationMs) = readOutputMetadata(
                                filePath = outputFile.absolutePath,
                                fallbackWidth = plan.targetWidth,
                                fallbackHeight = plan.targetHeight,
                                fallbackDurationMs = expectedDurationMs
                            )

                            val result = CompressionResult(
                                outputFilePath = outputFile.absolutePath,
                                outputFileName = "$sanitizedBase.mp4",
                                originalUri = config.source.uri,
                                originalFileName = config.source.displayName,
                                originalSizeBytes = config.source.fileSizeBytes,
                                compressedSizeBytes = outBytes,
                                originalWidth = config.source.displayWidth,
                                originalHeight = config.source.displayHeight,
                                outputWidth = finalWidth,
                                outputHeight = finalHeight,
                                durationMs = finalDurationMs,
                                codecUsed = plan.effectiveCodec.displayName,
                                presetLabel = plan.presetSummaryLabel,
                                elapsedMs = elapsed,
                                isPreviewClip = config.isPreviewClip,
                                equivalentFfmpegCommand = plan.equivalentFfmpegCommand
                            )
                            mainHandler.post { onCompleted(result) }
                        }
                        else -> {
                            activeOutputFile = null
                            if (outputFile.exists()) runCatching { outputFile.delete() }
                            val rawLogs = completedSession.allLogsAsString.orEmpty()
                            android.util.Log.e("CoreCompress", "Compression failed (code=${returnCode?.value}): $rawLogs")
                            val errMsg = "Could not compress this video with the selected settings. Please try Standard mode or a different resolution."
                            mainHandler.post { onError(errMsg) }
                        }
                    }
                },
                { _ -> /* logs captured in session */ },
                { statistics ->
                    if (isCancelledFlag.get()) return@executeWithArgumentsAsync
                    val encodedTimeMs = statistics.time.toLong().coerceAtLeast(0L)
                    val pct = ((encodedTimeMs.toDouble() / expectedDurationMs.toDouble()) * 100.0)
                        .toInt()
                        .coerceIn(0, 99)
                    val elapsed = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(1L)
                    val eta = if (pct >= 2) {
                        val estTotal = (elapsed.toDouble() / pct.toDouble()) * 100.0
                        (estTotal - elapsed).toLong().coerceAtLeast(0L)
                    } else null
                    mainHandler.post { onProgress(pct, elapsed, eta) }
                }
            )

            activeSessionId = session.sessionId
        }
    }

    /**
     * Resolves any content:// or file:// URI into a path readable by native FFmpeg.
     * Prefers zero-copy SAF file descriptors via FFmpegKitConfig.getSafParameterForRead,
     * falling back to a temporary cache copy if needed.
     */
    private fun resolveFfmpegInputPath(uriString: String): String? {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file" || uriString.startsWith("/")) {
            val path = if (uri.scheme == "file") uri.path else uriString
            if (!path.isNullOrBlank() && File(path).exists()) return path
        }

        // Preferred zero-copy SAF descriptor for Android Photo Picker & Document URIs
        val safPath = runCatching {
            FFmpegKitConfig.getSafParameterForRead(context, uri)
        }.getOrNull()
        if (!safPath.isNullOrBlank()) {
            return safPath
        }

        // Fallback: stream into app cache if SAF descriptor isn't supported for this URI
        return runCatching {
            val cacheDir = File(context.cacheDir, "input_staging").apply { mkdirs() }
            val staged = File(cacheDir, "in_${System.currentTimeMillis()}.mp4")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(staged).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: return null
            tempInputFile = staged
            staged.absolutePath
        }.getOrNull()
    }

    private fun readOutputMetadata(
        filePath: String,
        fallbackWidth: Int,
        fallbackHeight: Int,
        fallbackDurationMs: Long
    ): Triple<Int, Int, Long> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: fallbackDurationMs
            val (dw, dh) = if (w != null && h != null) {
                if (rot == 90 || rot == 270) h to w else w to h
            } else {
                fallbackWidth to fallbackHeight
            }
            Triple(dw, dh, dur.coerceAtLeast(1000L))
        } catch (_: Exception) {
            Triple(fallbackWidth, fallbackHeight, fallbackDurationMs)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun cleanupTempInput() {
        tempInputFile?.let { file ->
            if (file.exists()) runCatching { file.delete() }
        }
        tempInputFile = null
    }

    fun cancel() {
        isCancelledFlag.set(true)
        val sessionId = activeSessionId
        activeSessionId = null
        if (sessionId != null) {
            runCatching { FFmpegKit.cancel(sessionId) }
            activeOutputFile?.let { file ->
                if (file.exists()) runCatching { file.delete() }
            }
        }
        activeOutputFile = null
        cleanupTempInput()
    }
}
