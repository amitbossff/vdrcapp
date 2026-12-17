package com.example.compression

import androidx.media3.common.MimeTypes
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class VideoMetadata(
    val uri: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bitrateBps: Long,
    val rotationDegrees: Int,
    val frameRate: Float,
    val hasAudio: Boolean,
    val mimeType: String?
) {
    val displayWidth: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) height else width

    val displayHeight: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) width else height

    val shortEdge: Int
        get() = min(displayWidth, displayHeight).coerceAtLeast(1)

    val longEdge: Int
        get() = max(displayWidth, displayHeight).coerceAtLeast(1)

    val durationSeconds: Double
        get() = (durationMs / 1000.0).coerceAtLeast(1.0)

    val baseFileNameWithoutExtension: String
        get() {
            val dotIndex = displayName.lastIndexOf('.')
            return if (dotIndex > 0) displayName.substring(0, dotIndex) else displayName
        }

    val effectiveBitrateBps: Long
        get() = if (bitrateBps > 0L) {
            bitrateBps
        } else if (fileSizeBytes > 0L && durationMs > 0L) {
            ((fileSizeBytes * 8.0) / durationSeconds).toLong()
        } else {
            4_000_000L
        }
}

enum class VideoCodec(
    val mimeType: String,
    val shortLabel: String,
    val displayName: String,
    val ffmpegCodec: String,
    val subtitle: String
) {
    H264_AVC(
        mimeType = MimeTypes.VIDEO_H264,
        shortLabel = "standard",
        displayName = "Standard",
        ffmpegCodec = "libx264",
        subtitle = "Fast & plays everywhere"
    ),
    H265_HEVC(
        mimeType = MimeTypes.VIDEO_H265,
        shortLabel = "ultra",
        displayName = "Ultra Saver",
        ffmpegCodec = "libx265",
        subtitle = "Smallest file size"
    )
}

enum class QualityPreset(
    val label: String,
    val crf: Int,
    val audioBitrateKbps: Int,
    val subtitle: String
) {
    SMALL_FILE("Small Size", 30, 48, "Maximum space saving"),
    BALANCED("Balanced", 27, 64, "Best size & clarity"),
    HIGH_QUALITY("High Quality", 22, 128, "Sharpest visuals"),
    CUSTOM("Custom", 27, 64, "Adjust level & sound")
}

sealed class ResolutionOption {
    data object Original : ResolutionOption()
    data class Custom(val width: Int, val height: Int, val scalePercent: Int) : ResolutionOption()
    data class CustomFileSize(val targetMb: Float) : ResolutionOption()
    data class Preset(
        val label: String,
        val width: Int,
        val height: Int,
        val shortEdge: Int
    ) : ResolutionOption()

    fun idKey(): String = when (this) {
        Original -> "original"
        is Custom -> "custom"
        is CustomFileSize -> "custom_size"
        is Preset -> "preset_${shortEdge}"
    }
}

data class CompressionConfig(
    val source: VideoMetadata,
    val outputFileName: String,
    val copyMetadata: Boolean = true,
    val removeAudio: Boolean = false,
    val audioVolumePercent: Int = 100,
    val codec: VideoCodec = VideoCodec.H264_AVC,
    val qualityPreset: QualityPreset = QualityPreset.BALANCED,
    val customCrf: Int = 27,
    val customAudioBitrateKbps: Int = 64,
    val resolutionOption: ResolutionOption = ResolutionOption.Original,
    val isPreviewClip: Boolean = false
) {
    val effectiveCrf: Int
        get() = if (qualityPreset == QualityPreset.CUSTOM) customCrf else qualityPreset.crf

    val effectiveAudioBitrateKbps: Int
        get() = when {
            removeAudio || !source.hasAudio -> 0
            qualityPreset == QualityPreset.CUSTOM -> customAudioBitrateKbps
            else -> qualityPreset.audioBitrateKbps
        }
}

data class CompressionPlan(
    val targetWidth: Int,
    val targetHeight: Int,
    val targetShortEdge: Int,
    val shouldResize: Boolean,
    val useTargetBitrate: Boolean,
    val effectiveCrf: Int,
    val effectiveCodec: VideoCodec,
    val targetVideoBitrateBps: Int,
    val targetAudioBitrateBps: Int,
    val estimatedOutputBytes: Long,
    val estimatedSavingsPercent: Int,
    val presetSummaryLabel: String,
    val equivalentFfmpegCommand: String
)

object CompressionCalculator {
    private val standardShortEdges = listOf(1080, 720, 480, 360, 240, 160, 128)

    fun roundToEven(value: Int): Int {
        val clamped = value.coerceAtLeast(64)
        return (clamped / 2) * 2
    }

    fun generateDownscalePresets(source: VideoMetadata): List<ResolutionOption.Preset> {
        val origShort = source.shortEdge
        val origW = source.displayWidth.coerceAtLeast(64)
        val origH = source.displayHeight.coerceAtLeast(64)
        val isPortrait = origH >= origW

        return standardShortEdges
            .filter { it < origShort }
            .map { targetShort ->
                val ratio = targetShort.toDouble() / origShort.toDouble()
                val scaledW = roundToEven((origW * ratio).roundToInt())
                val scaledH = roundToEven((origH * ratio).roundToInt())
                val (finalW, finalH) = if (isPortrait) {
                    roundToEven(targetShort) to scaledH
                } else {
                    scaledW to roundToEven(targetShort)
                }
                ResolutionOption.Preset(
                    label = "${targetShort}p",
                    width = finalW,
                    height = finalH,
                    shortEdge = targetShort
                )
            }
    }

    /**
     * Auto-selects 240p when source resolution is above 240p; keeps Original when 240p or lower.
     */
    fun defaultResolutionOption(
        source: VideoMetadata,
        presets: List<ResolutionOption.Preset>
    ): ResolutionOption {
        return if (source.shortEdge > 240) {
            presets.firstOrNull { it.shortEdge == 240 } ?: ResolutionOption.Original
        } else {
            ResolutionOption.Original
        }
    }

    fun computeCustomDimensions(source: VideoMetadata, scalePercent: Int): Pair<Int, Int> {
        val factor = scalePercent.coerceIn(20, 100) / 100.0
        val w = roundToEven((source.displayWidth * factor).roundToInt())
        val h = roundToEven((source.displayHeight * factor).roundToInt())
        return w to h
    }

    fun buildPlan(config: CompressionConfig): CompressionPlan {
        val src = config.source
        val durationSec = src.durationSeconds
        var audioKbps = config.effectiveAudioBitrateKbps
        val fps = src.frameRate.coerceIn(15f, 60f)

        var targetW = roundToEven(src.displayWidth)
        var targetH = roundToEven(src.displayHeight)
        var shouldResize = false
        var targetFileSizeMb: Double? = null
        var presetLabel = "Original (${targetW}×${targetH})"

        when (val opt = config.resolutionOption) {
            ResolutionOption.Original -> {
                presetLabel = "Original (${targetW}×${targetH})"
            }
            is ResolutionOption.Custom -> {
                targetW = roundToEven(opt.width)
                targetH = roundToEven(opt.height)
                shouldResize = targetW != roundToEven(src.displayWidth) || targetH != roundToEven(src.displayHeight)
                presetLabel = "Custom (${targetW}×${targetH})"
            }
            is ResolutionOption.CustomFileSize -> {
                targetFileSizeMb = (opt.targetMb * 0.94).coerceAtLeast(0.4)
                presetLabel = "Target ${formatDecimal(opt.targetMb.toDouble())} MB"
            }
            is ResolutionOption.Preset -> {
                targetW = opt.width
                targetH = opt.height
                shouldResize = true
                presetLabel = "${opt.label} (${targetW}×${targetH})"
            }
        }

        val useTargetBitrate = targetFileSizeMb != null
        val crf = config.effectiveCrf
        val shortEdgeTarget = min(targetW, targetH)
        // Mobile hardware HEVC decoders reject tiny <320px HEVC frames.
        // Automatically use H.264 Main Profile below 320p for 100% Gallery playback compatibility.
        val effectiveCodec = if (config.codec == VideoCodec.H265_HEVC && shortEdgeTarget < 320) {
            VideoCodec.H264_AVC
        } else {
            config.codec
        }
        val isHevc = effectiveCodec == VideoCodec.H265_HEVC

        val targetVideoBps: Int = if (targetFileSizeMb != null) {
            // Exact target-size bitrate math: ((Target_MB * 8192) / Duration_Seconds) - Audio_Bitrate_Kbps
            val totalKbps = (targetFileSizeMb * 8192.0) / durationSec
            if (audioKbps > 0 && totalKbps < 260.0) {
                audioKbps = min(audioKbps, 48)
            }
            val videoKbps = (totalKbps - audioKbps).coerceIn(80.0, 18_000.0)

            // Smart auto-downscale only when target MB is super tight for high-res sources
            val pixelsPerSec = targetW.toDouble() * targetH.toDouble() * fps
            val bppAtOriginal = (videoKbps * 1000.0) / pixelsPerSec.coerceAtLeast(1.0)
            val minCleanBpp = if (isHevc) 0.015 else 0.025
            if (bppAtOriginal < minCleanBpp && min(targetW, targetH) > 360) {
                val scaleDown = kotlin.math.sqrt(bppAtOriginal / minCleanBpp).coerceIn(0.35, 1.0)
                val newW = roundToEven((targetW * scaleDown).roundToInt()).coerceAtLeast(240)
                val newH = roundToEven((targetH * scaleDown).roundToInt()).coerceAtLeast(240)
                if (newW < targetW && newH < targetH) {
                    targetW = newW
                    targetH = newH
                    shouldResize = true
                }
            }
            (videoKbps * 1000.0).toInt()
        } else {
            // Estimation model for real x265/x264 CRF mode (actual encoder adapts dynamically per frame!)
            val baseBpp = if (isHevc) 0.018 else 0.030
            val crfScale = 2.0.pow((27.0 - crf) / 6.0)
            val estimatedBps = (targetW.toDouble() * targetH.toDouble() * fps * baseBpp * crfScale).toLong()
            val audioBpsEst = audioKbps * 1000L
            val sourceVideoBps = (src.effectiveBitrateBps - audioBpsEst).coerceAtLeast(120_000L)
            val capRatio = when {
                crf >= 29 -> if (isHevc) 0.14 else 0.20
                crf >= 25 -> if (isHevc) 0.22 else 0.30
                else -> if (isHevc) 0.42 else 0.55
            }
            val pixelRatio = if (shouldResize) {
                (targetW.toDouble() * targetH.toDouble()) /
                    (src.displayWidth.toDouble() * src.displayHeight.toDouble()).coerceAtLeast(1.0)
            } else 1.0
            val capBps = (sourceVideoBps * pixelRatio * capRatio).toLong().coerceAtLeast(60_000L)
            min(estimatedBps, capBps).coerceIn(60_000L, 12_000_000L).toInt()
        }

        val audioBps = audioKbps * 1000
        val estimatedTotalBytes = if (targetFileSizeMb != null) {
            min(
                src.fileSizeBytes,
                ((targetVideoBps.toLong() + audioBps.toLong()) * durationSec / 8.0 * 1.03).toLong()
            ).coerceAtLeast(32_768L)
        } else {
            (((targetVideoBps.toLong() + audioBps.toLong()) * durationSec) / 8.0 * 1.03)
                .toLong()
                .coerceAtLeast(32_768L)
        }

        val savingsPct = if (src.fileSizeBytes > 0L) {
            (((src.fileSizeBytes - estimatedTotalBytes).toDouble() / src.fileSizeBytes.toDouble()) * 100.0)
                .roundToInt()
                .coerceIn(0, 98)
        } else 0

        val plan = CompressionPlan(
            targetWidth = targetW,
            targetHeight = targetH,
            targetShortEdge = shortEdgeTarget,
            shouldResize = shouldResize,
            useTargetBitrate = useTargetBitrate,
            effectiveCrf = crf,
            effectiveCodec = effectiveCodec,
            targetVideoBitrateBps = targetVideoBps,
            targetAudioBitrateBps = audioBps,
            estimatedOutputBytes = estimatedTotalBytes,
            estimatedSavingsPercent = savingsPct,
            presetSummaryLabel = presetLabel,
            equivalentFfmpegCommand = ""
        )

        val displayCommand = buildDisplayFfmpegCommand(config, plan)
        return plan.copy(equivalentFfmpegCommand = displayCommand)
    }

    /**
     * Exact native FFmpeg argument array passed directly to FFmpegKit.executeWithArgumentsAsync.
     * Uses real libx265/libx264 CRF + Lanczos scaling + low-bitrate AAC for Proton-caliber sharpness & MB savings.
     */
    fun buildFfmpegArguments(
        config: CompressionConfig,
        plan: CompressionPlan,
        inputPath: String,
        outputPath: String
    ): Array<String> {
        val args = mutableListOf<String>()
        args.add("-y")
        args.addAll(listOf("-i", inputPath))

        // SAF-safe 4-second sample clip for Preview button
        if (config.isPreviewClip && config.source.durationMs > 4500L) {
            val startSec = minOf(2.0, (config.source.durationMs - 4000L) / 1000.0).coerceAtLeast(0.0)
            args.addAll(listOf("-ss", String.format(Locale.US, "%.2f", startSec)))
            args.addAll(listOf("-t", "4"))
        }

        // Map primary video track and optional audio track cleanly
        args.addAll(listOf("-map", "0:v:0"))
        if (!config.removeAudio && config.source.hasAudio) {
            args.addAll(listOf("-map", "0:a:0?"))
        }

        // Video encoder: hardware-decoder-compatible libx265 (Main/Closed-GOP/Level 4.1) or libx264 (Main/Level 4.0)
        val isHevc = plan.effectiveCodec == VideoCodec.H265_HEVC
        args.addAll(listOf("-c:v", plan.effectiveCodec.ffmpegCodec))
        args.addAll(listOf("-preset", "fast"))
        // Normalize variable-frame-rate screen recordings to clean CFR timestamps for Android Gallery & ExoPlayer
        args.addAll(listOf("-fps_mode", "cfr"))

        if (plan.useTargetBitrate) {
            val videoKbps = (plan.targetVideoBitrateBps / 1000).coerceAtLeast(80)
            val maxRateKbps = (videoKbps * 1.25).roundToInt().coerceAtLeast(videoKbps + 20)
            val bufSizeKbps = (videoKbps * 2).coerceAtLeast(maxRateKbps * 2)
            args.addAll(listOf("-b:v", "${videoKbps}k"))
            args.addAll(listOf("-maxrate", "${maxRateKbps}k"))
            args.addAll(listOf("-bufsize", "${bufSizeKbps}k"))
        } else {
            // True CRF (Constant Rate Factor): crisp text & edges, tiny static frames!
            args.addAll(listOf("-crf", plan.effectiveCrf.toString()))
        }

        args.addAll(listOf("-pix_fmt", "yuv420p"))
        if (isHevc) {
            // yuv420p (8-bit 4:2:0) natively encodes HEVC Main Profile in libx265 without -profile:v conflicts
            args.addAll(listOf("-tag:v", "hvc1"))
            args.addAll(
                listOf(
                    "-x265-params",
                    "open-gop=0:repeat-headers=1:aud=1:bframes=2:ref=2:log-level=error"
                )
            )
        } else {
            args.addAll(listOf("-profile:v", "main", "-level:v", "4.0"))
        }

        // High-precision Lanczos downscaling (or even-dimension guard for odd screen recordings)
        if (plan.shouldResize) {
            args.addAll(
                listOf(
                    "-vf",
                    "scale=${plan.targetWidth}:${plan.targetHeight}:flags=lanczos"
                )
            )
        } else {
            args.addAll(listOf("-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2"))
        }

        // Metadata preservation or stripping
        if (config.copyMetadata) {
            args.addAll(listOf("-map_metadata", "0"))
        } else {
            args.addAll(listOf("-map_metadata", "-1"))
        }

        // Audio encoding: universal AAC-LC at 44.1kHz + controlled bitrate + 0-300% volume gain
        if (config.removeAudio || !config.source.hasAudio) {
            args.add("-an")
        } else {
            val audioKbps = (plan.targetAudioBitrateBps / 1000).coerceIn(32, 192)
            args.addAll(listOf("-c:a", "aac", "-profile:a", "aac_low", "-ar", "44100", "-b:a", "${audioKbps}k"))
            if (audioKbps <= 48) {
                args.addAll(listOf("-ac", "1"))
            }
            if (config.audioVolumePercent != 100) {
                val vol = String.format(Locale.US, "%.2f", config.audioVolumePercent / 100.0)
                args.addAll(listOf("-af", "volume=$vol"))
            }
        }

        args.addAll(listOf("-movflags", "+faststart"))
        args.add(outputPath)
        return args.toTypedArray()
    }

    private fun buildDisplayFfmpegCommand(
        config: CompressionConfig,
        plan: CompressionPlan
    ): String {
        val safeName = config.outputFileName.ifBlank { "compressed_video" }
        val args = buildFfmpegArguments(
            config = config,
            plan = plan,
            inputPath = "\"${config.source.displayName}\"",
            outputPath = "\"$safeName.mp4\""
        )
        return "ffmpeg " + args.joinToString(" ")
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 10.0 -> String.format(Locale.US, "%.1f MB", mb)
            mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb)
        }
    }

    fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatBitrate(bps: Long): String {
        val kbps = bps / 1000.0
        return if (kbps >= 1000.0) {
            String.format(Locale.US, "%.1f Mbps", kbps / 1000.0)
        } else {
            String.format(Locale.US, "%.0f kbps", kbps)
        }
    }

    private fun formatDecimal(value: Double): String {
        return if (value % 1.0 == 0.0) value.toInt().toString()
        else String.format(Locale.US, "%.1f", value)
    }
}
