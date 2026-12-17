package com.example.recorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.MainActivity
import com.example.R
import com.example.compression.CompressionCalculator
import com.example.compression.QualityPreset
import com.example.compression.VideoCodec
import com.example.data.SavedCompressionPreferences
import com.example.data.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

private data class RecordedSegment(
    val index: Int,
    val file: File,
    val durationMs: Long
)

/**
 * Foreground service (mediaProjection) using MediaCodec + MediaMuxer.
 *
 * When Live Compression While Recording is enabled:
 * - Rotates MediaMuxer cleanly on IDR keyframes every ~3.5 seconds without restarting VirtualDisplay.
 * - Immediately feeds closed segments to a concurrent FFmpeg worker (libx264 / libx265).
 * - Broadcasts live compression % to the floating Recorder Bubble and notification while recording.
 * - Losslessly concatenates all already-compressed segments right when recording ends so the
 *   compressed video finishes practically alongside the recording itself.
 */
class ScreenRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var videoEncoder: MediaCodec? = null
    private var encoderInputSurface: Surface? = null

    private var encoderDrainJob: Job? = null
    private var compressionWorkerJob: Job? = null
    private var timerJob: Job? = null

    private var singleRawOutputFile: File? = null
    private var sessionWorkDir: File? = null
    private var segmentChannel: Channel<RecordedSegment>? = null
    private val rawSegments = mutableListOf<File>()
    private val compressedSegments = mutableListOf<File>()

    private var activePreset: ScreenRecordResolution = ScreenRecordResolution.P360
    private var activeSizeRate: ScreenRecordSizeRate = ScreenRecordResolution.P360.defaultSizeRate
    private var activeLiveCompress: Boolean = true
    private var activePrefs: SavedCompressionPreferences = SavedCompressionPreferences()
    private var recordWidth: Int = 360
    private var recordHeight: Int = 640

    private var recordingStartMs: Long = 0L
    private val recordedTotalDurationMs = AtomicLong(0L)
    private val completedCompressedMs = AtomicLong(0L)
    private val activeSegmentEncodedMs = AtomicLong(0L)
    private val isFfmpegBusy = AtomicBoolean(false)
    @Volatile
    private var highestShownPercent: Int = 0
    @Volatile
    private var activeFfmpegSessionId: Long? = null

    private val isRecordingActive = AtomicBoolean(false)
    private val isStopping = AtomicBoolean(false)

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopRecordingAndSave(fromSystemCallback = true)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Int.MIN_VALUE)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultCode == Int.MIN_VALUE || resultData == null) {
                    ScreenRecorderCoordinator.setIdle()
                    stopSelf()
                    return START_NOT_STICKY
                }

                activePreset = ScreenRecorderCoordinator.selectedResolution.value
                activeSizeRate = ScreenRecorderCoordinator.selectedSizeRate.value
                activeLiveCompress = ScreenRecorderCoordinator.liveCompressEnabled.value

                ensureChannel()
                // Mandatory on Android 14+: enter foreground with MEDIA_PROJECTION BEFORE getMediaProjection()
                val initialSubtitle = if (activeLiveCompress) {
                    "${activePreset.label} • Live Compress 0%"
                } else {
                    "${activePreset.label} • ${activeSizeRate.label}"
                }
                val notification = buildNotification("00:00", initialSubtitle)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (_: Exception) {
                    showToast("Unable to start screen recording service")
                    ScreenRecorderCoordinator.setIdle()
                    stopSelf()
                    return START_NOT_STICKY
                }

                serviceScope.launch {
                    val savedPrefs = runCatching {
                        UserPreferencesRepository(applicationContext).getSavedPreferences()
                    }.getOrDefault(SavedCompressionPreferences())
                    activePrefs = savedPrefs
                    activeLiveCompress = savedPrefs.liveCompressWhileRecording
                    activePreset = savedPrefs.screenRecordResolution
                    activeSizeRate = savedPrefs.screenRecordSizeRate
                    startRecording(resultCode, resultData)
                }
            }

            ACTION_STOP -> {
                stopRecordingAndSave(fromSystemCallback = false)
            }
        }
        return START_NOT_STICKY
    }

    private fun startRecording(resultCode: Int, resultData: Intent) {
        isStopping.set(false)
        completedCompressedMs.set(0L)
        activeSegmentEncodedMs.set(0L)
        recordedTotalDurationMs.set(0L)
        isFfmpegBusy.set(false)
        highestShownPercent = 0
        rawSegments.clear()
        compressedSegments.clear()

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        val projection = runCatching {
            projectionManager?.getMediaProjection(resultCode, resultData)
        }.getOrNull()

        if (projection == null) {
            showToast("Screen capture permission expired — tap again")
            cleanupAndStopSelf()
            return
        }

        mediaProjection = projection
        // Mandatory on Android 14+: register callback BEFORE creating VirtualDisplay
        projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))

        val (screenW, screenH, densityDpi) = getDisplayMetricsInfo()
        val (recW, recH) = ScreenRecorderCoordinator.computeRecordingSize(
            screenWidth = screenW,
            screenHeight = screenH,
            targetShortSide = activePreset.shortSide
        )
        recordWidth = recW
        recordHeight = recH

        val workDir = File(cacheDir, "rec_session_${System.currentTimeMillis()}").apply { mkdirs() }
        sessionWorkDir = workDir
        singleRawOutputFile = if (!activeLiveCompress) File(workDir, "raw_full.flv") else null

        // Capture crisp Original-quality frames when Live Compression is ON so both Original & Compressed look sharp
        val captureBitrateBps = if (activeLiveCompress) {
            when (activePreset) {
                ScreenRecordResolution.P240 -> 900_000
                ScreenRecordResolution.P360 -> 1_500_000
                ScreenRecordResolution.P480 -> 2_400_000
            }
        } else {
            activeSizeRate.bitrateBps
        }
        val iFrameIntervalSec = if (activeLiveCompress) 1 else 3

        val initialized = initializeCodec(
            width = recW,
            height = recH,
            bitrateBps = captureBitrateBps,
            iFrameIntervalSec = iFrameIntervalSec
        )

        if (!initialized) {
            showToast("Could not initialize video encoder on this device")
            cleanupAndStopSelf()
            return
        }

        val inputSurface = encoderInputSurface
        val codec = videoEncoder
        if (inputSurface == null || codec == null) {
            cleanupAndStopSelf()
            return
        }

        // Scale VirtualDisplay density cleanly so screen text stays sharp
        val scaledDpi = ((densityDpi.toLong() * minOf(recW, recH)) / minOf(screenW, screenH).coerceAtLeast(1))
            .toInt()
            .coerceIn(120, densityDpi)

        val started = runCatching {
            virtualDisplay = projection.createVirtualDisplay(
                "CoreCompressScreenRec",
                recW,
                recH,
                scaledDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                null
            )
            codec.start()
            true
        }.getOrDefault(false)

        if (!started) {
            showToast("Failed to start screen recording")
            cleanupAndStopSelf()
            return
        }

        isRecordingActive.set(true)
        recordingStartMs = System.currentTimeMillis()
        ScreenRecorderCoordinator.setRecording(
            elapsedSeconds = 0L,
            liveCompressEnabled = activeLiveCompress,
            compressPercent = 0
        )

        if (activeLiveCompress) {
            val channel = Channel<RecordedSegment>(Channel.UNLIMITED)
            segmentChannel = channel
            compressionWorkerJob = serviceScope.launch(Dispatchers.IO) {
                runLiveCompressionWorker(channel, workDir)
            }
        }

        // Start dedicated encoder drain loop on IO dispatcher
        encoderDrainJob = serviceScope.launch(Dispatchers.IO) {
            if (activeLiveCompress) {
                drainSegmentedEncoderLoop(workDir)
            } else {
                drainSingleFileEncoderLoop(singleRawOutputFile!!)
            }
        }

        // Update floating bubble timer, live % & notification every second
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive && isRecordingActive.get()) {
                publishLiveState(isRecording = true)
                delay(1000L)
            }
        }
    }

    private fun initializeCodec(
        width: Int,
        height: Int,
        bitrateBps: Int,
        iFrameIntervalSec: Int
    ): Boolean {
        val profileAttempts = listOf(
            Pair(MediaCodecInfo.CodecProfileLevel.AVCProfileHigh, MediaCodecInfo.CodecProfileLevel.AVCLevel31),
            Pair(MediaCodecInfo.CodecProfileLevel.AVCProfileMain, MediaCodecInfo.CodecProfileLevel.AVCLevel31),
            null
        )

        for (profileLevel in profileAttempts) {
            var codec: MediaCodec? = null
            var surface: Surface? = null
            val ok = runCatching {
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(
                        MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                    setInteger(MediaFormat.KEY_FRAME_RATE, ScreenRecorderCoordinator.TARGET_FPS)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iFrameIntervalSec)
                    setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
                    setInteger(
                        MediaFormat.KEY_BITRATE_MODE,
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, ScreenRecorderCoordinator.TARGET_FPS.toFloat())
                    }
                    if (profileLevel != null) {
                        setInteger(MediaFormat.KEY_PROFILE, profileLevel.first)
                        setInteger(MediaFormat.KEY_LEVEL, profileLevel.second)
                    }
                }

                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                codec!!.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = codec!!.createInputSurface()
                true
            }.getOrDefault(false)

            if (ok && codec != null && surface != null) {
                videoEncoder = codec
                encoderInputSurface = surface
                return true
            } else {
                runCatching { surface?.release() }
                runCatching { codec?.release() }
            }
        }
        return false
    }

    /**
     * Rotates FlvH264SegmentWriter cleanly on IDR keyframes every ~3.5 seconds without interrupting
     * VirtualDisplay or MediaCodec, and without triggering native MPEG4Writer stop/release errors.
     */
    private fun drainSegmentedEncoderLoop(workDir: File) {
        val codec = videoEncoder ?: return
        val channel = segmentChannel ?: return
        val bufferInfo = MediaCodec.BufferInfo()

        var encoderOutputFormat: MediaFormat? = null
        var currentWriter: FlvH264SegmentWriter? = null

        var segIndex = 0
        var currentSegFile = File(workDir, "raw_0.flv")
        var segFirstPtsUs = -1L
        var segLastPtsUs = -1L
        var segFrameCount = 0
        var syncRequested = false
        var endSignalSentAtMs = 0L

        fun closeCurrentSegmentAndEmit() {
            currentWriter?.close()
            currentWriter = null

            if (segFrameCount > 0 && currentSegFile.exists() && currentSegFile.length() > 512L) {
                val durMs = segLastPtsUs.coerceAtLeast(100_000L) / 1000L
                channel.trySend(RecordedSegment(segIndex, currentSegFile, durMs))
            } else {
                runCatching { currentSegFile.delete() }
            }
        }

        try {
            while (true) {
                if (!isRecordingActive.get() && endSignalSentAtMs == 0L) {
                    endSignalSentAtMs = System.currentTimeMillis()
                    runCatching { codec.signalEndOfInputStream() }
                }

                if (endSignalSentAtMs > 0L && System.currentTimeMillis() - endSignalSentAtMs > 2000L) {
                    break
                }

                val outputIndex = try {
                    codec.dequeueOutputBuffer(bufferInfo, 25_000L)
                } catch (_: Exception) {
                    break
                }

                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit

                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (encoderOutputFormat == null) {
                            encoderOutputFormat = codec.outputFormat
                            currentWriter = FlvH264SegmentWriter(currentSegFile, encoderOutputFormat!!)
                        }
                    }

                    outputIndex >= 0 -> {
                        val encodedData = codec.getOutputBuffer(outputIndex)
                        val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

                        if (encodedData != null && bufferInfo.size > 0 && isCodecConfig) {
                            val dup = encodedData.duplicate()
                            dup.position(bufferInfo.offset)
                            dup.limit(bufferInfo.offset + bufferInfo.size)
                            val cfgBytes = ByteArray(bufferInfo.size)
                            dup.get(cfgBytes)
                            currentWriter?.ingestCodecConfigBytes(cfgBytes)
                        } else if (encodedData != null && bufferInfo.size > 0 && !isCodecConfig && currentWriter != null) {
                            if (segFirstPtsUs < 0L) {
                                segFirstPtsUs = bufferInfo.presentationTimeUs
                            }
                            val segElapsedUs = (bufferInfo.presentationTimeUs - segFirstPtsUs).coerceAtLeast(0L)

                            if (isRecordingActive.get() && segElapsedUs >= SEGMENT_REQUEST_SYNC_US && !syncRequested) {
                                syncRequested = true
                                runCatching {
                                    val params = Bundle().apply {
                                        putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
                                    }
                                    codec.setParameters(params)
                                }
                            }

                            if (isRecordingActive.get() &&
                                segElapsedUs >= SEGMENT_ROTATE_MIN_US &&
                                isKeyFrame &&
                                segFrameCount > 0 &&
                                encoderOutputFormat != null
                            ) {
                                closeCurrentSegmentAndEmit()
                                segIndex++
                                currentSegFile = File(workDir, "raw_$segIndex.flv")
                                currentWriter = FlvH264SegmentWriter(currentSegFile, encoderOutputFormat!!)
                                segFirstPtsUs = bufferInfo.presentationTimeUs
                                segLastPtsUs = -1L
                                segFrameCount = 0
                                syncRequested = false
                            }

                            var normalizedPts = (bufferInfo.presentationTimeUs - segFirstPtsUs).coerceAtLeast(0L)
                            if (normalizedPts <= segLastPtsUs) {
                                normalizedPts = segLastPtsUs + 1000L
                            }
                            segLastPtsUs = normalizedPts

                            currentWriter?.writeSample(
                                encodedData = encodedData,
                                offset = bufferInfo.offset,
                                size = bufferInfo.size,
                                ptsUs = normalizedPts,
                                isKeyFrame = isKeyFrame
                            )
                            segFrameCount++
                        }

                        runCatching { codec.releaseOutputBuffer(outputIndex, false) }
                        if (isEos) break
                    }
                }
            }
        } catch (_: Exception) {
            // Gracefully finalize
        } finally {
            closeCurrentSegmentAndEmit()
            channel.close()

            runCatching { codec.stop() }
            runCatching { codec.release() }
            videoEncoder = null

            runCatching { encoderInputSurface?.release() }
            encoderInputSurface = null
        }
    }

    /**
     * Single-file encoder loop when Live Compression While Recording is turned OFF.
     */
    private fun drainSingleFileEncoderLoop(outputFile: File) {
        val codec = videoEncoder ?: return
        val bufferInfo = MediaCodec.BufferInfo()
        var writer: FlvH264SegmentWriter? = null
        var firstPtsUs = -1L
        var lastWrittenPtsUs = -1L
        var endSignalSentAtMs = 0L

        try {
            while (true) {
                if (!isRecordingActive.get() && endSignalSentAtMs == 0L) {
                    endSignalSentAtMs = System.currentTimeMillis()
                    runCatching { codec.signalEndOfInputStream() }
                }

                if (endSignalSentAtMs > 0L && System.currentTimeMillis() - endSignalSentAtMs > 2000L) {
                    break
                }

                val outputIndex = try {
                    codec.dequeueOutputBuffer(bufferInfo, 25_000L)
                } catch (_: Exception) {
                    break
                }

                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit

                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (writer == null) {
                            writer = FlvH264SegmentWriter(outputFile, codec.outputFormat)
                        }
                    }

                    outputIndex >= 0 -> {
                        val encodedData = codec.getOutputBuffer(outputIndex)
                        val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

                        if (encodedData != null && bufferInfo.size > 0 && isCodecConfig) {
                            val dup = encodedData.duplicate()
                            dup.position(bufferInfo.offset)
                            dup.limit(bufferInfo.offset + bufferInfo.size)
                            val cfgBytes = ByteArray(bufferInfo.size)
                            dup.get(cfgBytes)
                            writer?.ingestCodecConfigBytes(cfgBytes)
                        } else if (encodedData != null && bufferInfo.size > 0 && !isCodecConfig && writer != null) {
                            if (firstPtsUs < 0L) {
                                firstPtsUs = bufferInfo.presentationTimeUs
                            }
                            var normalizedPts = (bufferInfo.presentationTimeUs - firstPtsUs).coerceAtLeast(0L)
                            if (normalizedPts <= lastWrittenPtsUs) {
                                normalizedPts = lastWrittenPtsUs + 1000L
                            }
                            lastWrittenPtsUs = normalizedPts

                            writer?.writeSample(
                                encodedData = encodedData,
                                offset = bufferInfo.offset,
                                size = bufferInfo.size,
                                ptsUs = normalizedPts,
                                isKeyFrame = isKeyFrame
                            )
                        }

                        runCatching { codec.releaseOutputBuffer(outputIndex, false) }
                        if (isEos) break
                    }
                }
            }
        } catch (_: Exception) {
            // Gracefully finalize
        } finally {
            writer?.close()

            runCatching { codec.stop() }
            runCatching { codec.release() }
            videoEncoder = null

            runCatching { encoderInputSurface?.release() }
            encoderInputSurface = null
        }
    }

    /**
     * Runs concurrently on IO while ScreenRecordingService is capturing the screen.
     * Compresses each finalized ~3.5s segment with FFmpeg and updates live % immediately.
     */
    private suspend fun runLiveCompressionWorker(
        channel: Channel<RecordedSegment>,
        workDir: File
    ) {
        val prefs = activePrefs
        val targetKbps = (activeSizeRate.bitrateBps / 1000).coerceIn(90, 600)
        val crf = when (prefs.qualityPreset) {
            QualityPreset.SMALL_FILE -> 29
            QualityPreset.BALANCED -> 26
            QualityPreset.HIGH_QUALITY -> 22
            QualityPreset.CUSTOM -> prefs.customCrf.coerceIn(18, 32)
        }
        val effectiveCodec = if (prefs.codec == VideoCodec.H265_HEVC && minOf(recordWidth, recordHeight) < 320) {
            VideoCodec.H264_AVC
        } else {
            prefs.codec
        }

        for (segment in channel) {
            synchronized(rawSegments) {
                rawSegments.add(segment.file)
            }
            isFfmpegBusy.set(true)
            activeSegmentEncodedMs.set(0L)

            val compFile = File(workDir, "cmp_${segment.index}.mp4")
            val success = compressSegmentWithFfmpeg(
                segment = segment,
                outputFile = compFile,
                codec = effectiveCodec,
                crf = crf,
                targetKbps = targetKbps
            )

            activeSegmentEncodedMs.set(0L)
            isFfmpegBusy.set(false)

            if (success && compFile.exists() && compFile.length() > 512L) {
                synchronized(compressedSegments) {
                    compressedSegments.add(compFile)
                }
                completedCompressedMs.addAndGet(segment.durationMs)
            } else {
                // Retry fallback with fast H.264 if HEVC failed on a tiny/odd segment, or keep raw copy
                runCatching { compFile.delete() }
                val fallbackComp = File(workDir, "cmp_${segment.index}.mp4")
                val fallbackOk = if (effectiveCodec != VideoCodec.H264_AVC) {
                    compressSegmentWithFfmpeg(
                        segment = segment,
                        outputFile = fallbackComp,
                        codec = VideoCodec.H264_AVC,
                        crf = crf,
                        targetKbps = targetKbps
                    )
                } else false

                if (fallbackOk && fallbackComp.exists() && fallbackComp.length() > 512L) {
                    synchronized(compressedSegments) {
                        compressedSegments.add(fallbackComp)
                    }
                    completedCompressedMs.addAndGet(segment.durationMs)
                } else {
                    runCatching { fallbackComp.delete() }
                    synchronized(compressedSegments) {
                        compressedSegments.add(segment.file)
                    }
                    completedCompressedMs.addAndGet(segment.durationMs)
                }
            }

            publishLiveState(isRecording = isRecordingActive.get())
        }
    }

    private suspend fun compressSegmentWithFfmpeg(
        segment: RecordedSegment,
        outputFile: File,
        codec: VideoCodec,
        crf: Int,
        targetKbps: Int
    ): Boolean = suspendCancellableCoroutine { continuation ->
        val isHevc = codec == VideoCodec.H265_HEVC
        val maxRateKbps = (targetKbps * 1.15).toInt().coerceAtLeast(targetKbps + 15)
        val bufSizeKbps = (targetKbps * 2).coerceAtLeast(maxRateKbps * 2)

        val args = mutableListOf(
            "-y",
            "-i", segment.file.absolutePath,
            "-map", "0:v:0",
            "-an",
            "-c:v", codec.ffmpegCodec,
            "-preset", if (isHevc) "ultrafast" else "veryfast",
            "-crf", crf.toString(),
            "-maxrate", "${maxRateKbps}k",
            "-bufsize", "${bufSizeKbps}k",
            "-r", ScreenRecorderCoordinator.TARGET_FPS.toString(),
            "-fps_mode", "cfr",
            "-video_track_timescale", "90000",
            "-pix_fmt", "yuv420p"
        )

        if (isHevc) {
            args.addAll(listOf("-tag:v", "hvc1"))
            args.addAll(listOf("-x265-params", "open-gop=0:repeat-headers=1:aud=1:bframes=0:log-level=error"))
        } else {
            args.addAll(listOf("-profile:v", "main", "-level:v", "4.0", "-bf", "0"))
        }

        args.addAll(listOf("-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2"))
        args.addAll(listOf("-movflags", "+faststart"))
        args.add(outputFile.absolutePath)

        val session = FFmpegKit.executeWithArgumentsAsync(
            args.toTypedArray(),
            { completed ->
                activeFfmpegSessionId = null
                val ok = ReturnCode.isSuccess(completed.returnCode)
                if (continuation.isActive) {
                    continuation.resume(ok)
                }
            },
            { _ -> },
            { statistics ->
                val encodedMs = statistics.time.toLong().coerceIn(0L, segment.durationMs)
                activeSegmentEncodedMs.set(encodedMs)
                publishLiveState(isRecording = isRecordingActive.get())
            }
        )
        activeFfmpegSessionId = session.sessionId

        continuation.invokeOnCancellation {
            activeFfmpegSessionId?.let { id ->
                runCatching { FFmpegKit.cancel(id) }
            }
            activeFfmpegSessionId = null
        }
    }

    private fun concatenateSegments(
        segments: List<File>,
        workDir: File,
        listFileName: String,
        finalFile: File,
        isOriginalRaw: Boolean
    ): Boolean {
        if (segments.isEmpty()) return false
        if (segments.size == 1) {
            val single = segments.first()
            return if (single.extension.equals("mp4", ignoreCase = true)) {
                runCatching {
                    single.copyTo(finalFile, overwrite = true)
                    finalFile.exists() && finalFile.length() > 4096L
                }.getOrDefault(false)
            } else {
                // Remux single .flv segment cleanly to .mp4 with zero re-encoding
                val remuxSession = FFmpegKit.executeWithArguments(
                    arrayOf(
                        "-y",
                        "-i", single.absolutePath,
                        "-c", "copy",
                        "-movflags", "+faststart",
                        finalFile.absolutePath
                    )
                )
                ReturnCode.isSuccess(remuxSession.returnCode) && finalFile.exists() && finalFile.length() > 4096L
            }
        }

        val listFile = File(workDir, listFileName)
        val listContent = buildString {
            segments.forEach { seg ->
                val escapedPath = seg.absolutePath.replace("'", "'\\''")
                append("file '").append(escapedPath).append("'\n")
            }
        }
        listFile.writeText(listContent)

        val args = arrayOf(
            "-y",
            "-f", "concat",
            "-safe", "0",
            "-i", listFile.absolutePath,
            "-c", "copy",
            "-movflags", "+faststart",
            finalFile.absolutePath
        )

        val session = FFmpegKit.executeWithArguments(args)
        if (ReturnCode.isSuccess(session.returnCode) && finalFile.exists() && finalFile.length() > 4096L) {
            return true
        }

        // Safe fallback if stream concat encountered any container mismatch
        val fallbackArgs = if (isOriginalRaw) {
            arrayOf(
                "-y",
                "-f", "concat",
                "-safe", "0",
                "-i", listFile.absolutePath,
                "-an",
                "-c:v", "libx264",
                "-preset", "veryfast",
                "-crf", "20",
                "-pix_fmt", "yuv420p",
                "-movflags", "+faststart",
                finalFile.absolutePath
            )
        } else {
            val targetKbps = (activeSizeRate.bitrateBps / 1000).coerceIn(90, 600)
            arrayOf(
                "-y",
                "-f", "concat",
                "-safe", "0",
                "-i", listFile.absolutePath,
                "-an",
                "-c:v", "libx264",
                "-preset", "veryfast",
                "-crf", "26",
                "-maxrate", "${(targetKbps * 1.15).toInt()}k",
                "-bufsize", "${targetKbps * 2}k",
                "-pix_fmt", "yuv420p",
                "-movflags", "+faststart",
                finalFile.absolutePath
            )
        }
        val fallbackSession = FFmpegKit.executeWithArguments(fallbackArgs)
        return ReturnCode.isSuccess(fallbackSession.returnCode) && finalFile.exists() && finalFile.length() > 4096L
    }

    private val lastNotifyMs = AtomicLong(0L)

    @Synchronized
    private fun computeLivePercent(isRecording: Boolean, totalRecordedMs: Long): Int {
        val safeTotal = totalRecordedMs.coerceAtLeast(1000L)
        val compressedSoFar = (completedCompressedMs.get() + activeSegmentEncodedMs.get()).coerceAtMost(safeTotal)
        val rawPct = ((compressedSoFar.toDouble() / safeTotal.toDouble()) * 100.0).toInt().coerceIn(0, 99)

        val result = if (isRecording) {
            if (!isFfmpegBusy.get()) {
                maxOf(highestShownPercent, rawPct)
            } else {
                if (highestShownPercent - rawPct <= 8) maxOf(highestShownPercent, rawPct) else rawPct
            }
        } else {
            maxOf(highestShownPercent, rawPct)
        }

        highestShownPercent = result.coerceIn(0, 99)
        return highestShownPercent
    }

    private fun publishLiveState(isRecording: Boolean) {
        val elapsedMs = if (isRecording && recordingStartMs > 0L) {
            (System.currentTimeMillis() - recordingStartMs).coerceAtLeast(0L)
        } else {
            recordedTotalDurationMs.get().coerceAtLeast(0L)
        }
        val elapsedSec = elapsedMs / 1000L
        val timerText = ScreenRecorderCoordinator.formatTimer(elapsedSec)

        val subtitle: String
        val finalizingFlag: Boolean

        if (isRecording) {
            finalizingFlag = false
            if (activeLiveCompress) {
                val pct = computeLivePercent(isRecording = true, totalRecordedMs = elapsedMs)
                ScreenRecorderCoordinator.setRecording(
                    elapsedSeconds = elapsedSec,
                    liveCompressEnabled = true,
                    compressPercent = pct
                )
                subtitle = "${activePreset.label} • Live Compress $pct%"
            } else {
                ScreenRecorderCoordinator.setRecording(
                    elapsedSeconds = elapsedSec,
                    liveCompressEnabled = false,
                    compressPercent = 0
                )
                subtitle = "${activePreset.label} • ${activeSizeRate.label}"
            }
        } else {
            finalizingFlag = true
            if (activeLiveCompress) {
                val pct = computeLivePercent(isRecording = false, totalRecordedMs = elapsedMs)
                ScreenRecorderCoordinator.setFinalizing(liveCompressEnabled = true, compressPercent = pct)
                subtitle = "Finalizing compression • $pct%"
            } else {
                ScreenRecorderCoordinator.setFinalizing(liveCompressEnabled = false, compressPercent = 99)
                subtitle = "Saving recording..."
            }
        }

        val now = System.currentTimeMillis()
        val prev = lastNotifyMs.get()
        if (!isRecording || now - prev >= 900L) {
            if (lastNotifyMs.compareAndSet(prev, now)) {
                updateNotification(timerText, subtitle, isFinalizing = finalizingFlag)
            }
        }
    }

    private fun getDisplayMetricsInfo(): Triple<Int, Int, Int> {
        val densityDpi = resources.displayMetrics.densityDpi.coerceAtLeast(160)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = getSystemService(WindowManager::class.java)
            val bounds = wm.maximumWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            val dm = resources.displayMetrics
            Triple(dm.widthPixels, dm.heightPixels, densityDpi)
        }
    }

    private fun stopRecordingAndSave(fromSystemCallback: Boolean) {
        if (!isStopping.compareAndSet(false, true)) return

        timerJob?.cancel()
        timerJob = null

        val durationMs = if (recordingStartMs > 0L) {
            (System.currentTimeMillis() - recordingStartMs).coerceAtLeast(0L)
        } else {
            0L
        }
        recordedTotalDurationMs.set(durationMs)

        // Release VirtualDisplay immediately so Android stops capture frames right away
        isRecordingActive.set(false)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        publishLiveState(isRecording = false)

        val drainJob = encoderDrainJob
        encoderDrainJob = null
        val workerJob = compressionWorkerJob
        compressionWorkerJob = null
        val workDir = sessionWorkDir
        sessionWorkDir = null
        val singleFile = singleRawOutputFile
        singleRawOutputFile = null

        serviceScope.launch {
            // Wait for MediaCodec + MediaMuxer to flush final frame cleanly
            runCatching { drainJob?.join() }
            // Stop MediaProjection immediately so system screen-cast icon clears right on Stop tap
            releaseProjection(stopProjection = !fromSystemCallback)

            // Wait for remaining tail segment compression while building both Original and Compressed MP4s
            var finalCompressedFile: File? = null
            var finalOriginalFile: File? = null

            if (activeLiveCompress) {
                runCatching { workerJob?.join() }
                val readyCompressed = synchronized(compressedSegments) { compressedSegments.toList() }
                val readyRaw = synchronized(rawSegments) { rawSegments.toList() }
                if (workDir != null) {
                    if (readyCompressed.isNotEmpty()) {
                        val mergedComp = File(workDir, "final_compressed.mp4")
                        val ok = withContext(Dispatchers.IO) {
                            concatenateSegments(
                                segments = readyCompressed,
                                workDir = workDir,
                                listFileName = "concat_cmp_list.txt",
                                finalFile = mergedComp,
                                isOriginalRaw = false
                            )
                        }
                        if (ok) finalCompressedFile = mergedComp
                    }
                    if (readyRaw.isNotEmpty()) {
                        val mergedOrig = File(workDir, "final_original.mp4")
                        val ok = withContext(Dispatchers.IO) {
                            concatenateSegments(
                                segments = readyRaw,
                                workDir = workDir,
                                listFileName = "concat_raw_list.txt",
                                finalFile = mergedOrig,
                                isOriginalRaw = true
                            )
                        }
                        if (ok) finalOriginalFile = mergedOrig
                    }
                }
            } else if (singleFile != null && singleFile.exists() && singleFile.length() > 512L && workDir != null) {
                val mergedOrig = File(workDir, "final_original.mp4")
                val ok = withContext(Dispatchers.IO) {
                    concatenateSegments(
                        segments = listOf(singleFile),
                        workDir = workDir,
                        listFileName = "concat_single.txt",
                        finalFile = mergedOrig,
                        isOriginalRaw = true
                    )
                }
                if (ok) finalOriginalFile = mergedOrig
            }

            val hasValidCompressed = finalCompressedFile != null &&
                finalCompressedFile!!.exists() &&
                finalCompressedFile!!.length() > 4096L
            val hasValidOriginal = finalOriginalFile != null &&
                finalOriginalFile!!.exists() &&
                finalOriginalFile!!.length() > 4096L

            if (hasValidCompressed || hasValidOriginal) {
                val timestampLabel = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val origDisplayName = "ScreenRec_${activePreset.label}_$timestampLabel.mp4"
                val compDisplayName = "ScreenCompressed_${activePreset.label}_$timestampLabel.mp4"

                val origSize = if (hasValidOriginal) finalOriginalFile!!.length() else 0L
                val compSize = if (hasValidCompressed) finalCompressedFile!!.length() else 0L

                val savedOriginal = if (hasValidOriginal) {
                    withContext(Dispatchers.IO) {
                        exportRecordingToMediaStore(
                            sourceFile = finalOriginalFile!!,
                            displayName = origDisplayName,
                            durationMs = durationMs,
                            subFolder = "ScreenRecordings"
                        )
                    }
                } else false

                val savedCompressed = if (hasValidCompressed) {
                    withContext(Dispatchers.IO) {
                        exportRecordingToMediaStore(
                            sourceFile = finalCompressedFile!!,
                            displayName = compDisplayName,
                            durationMs = durationMs,
                            subFolder = "CoreCompress"
                        )
                    }
                } else false

                if (savedCompressed) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            UserPreferencesRepository(applicationContext).recordLiveCompressedName(compDisplayName)
                        }
                    }
                }

                withContext(Dispatchers.IO) {
                    runCatching { workDir?.deleteRecursively() }
                }

                if (savedOriginal || savedCompressed) {
                    val durLabel = ScreenRecorderCoordinator.formatTimer(durationMs / 1000L)
                    val origSizeLabel = CompressionCalculator.formatFileSize(origSize)
                    val compSizeLabel = CompressionCalculator.formatFileSize(compSize)

                    if (activeLiveCompress && savedCompressed) {
                        ScreenRecorderCoordinator.setCompressionDone(
                            durationSeconds = durationMs / 1000L,
                            sizeLabel = compSizeLabel
                        )
                        ScreenRecorderCoordinator.notifySaved(
                            fileName = compDisplayName,
                            durationMs = durationMs,
                            sizeBytes = compSize,
                            wasLiveCompressed = true,
                            keepDoneStateBrief = true
                        )
                        val msg = if (savedOriginal) {
                            "Saved Original ($origSizeLabel) & Compressed ($compSizeLabel) • $durLabel"
                        } else {
                            "Recorded & Compressed (100%) • $durLabel • $compSizeLabel"
                        }
                        showToast(msg)
                        delay(1800L)
                        ScreenRecorderCoordinator.setIdle()
                    } else {
                        ScreenRecorderCoordinator.notifySaved(
                            fileName = origDisplayName,
                            durationMs = durationMs,
                            sizeBytes = origSize,
                            wasLiveCompressed = false,
                            keepDoneStateBrief = false
                        )
                        showToast("Saved to ScreenRecordings • $durLabel • $origSizeLabel")
                    }
                } else {
                    ScreenRecorderCoordinator.setIdle()
                    showToast("Failed to save screen recording")
                }
            } else {
                withContext(Dispatchers.IO) {
                    runCatching { workDir?.deleteRecursively() }
                }
                ScreenRecorderCoordinator.setIdle()
                showToast("Recording too short")
            }

            ServiceCompat.stopForeground(this@ScreenRecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /**
     * Exports Original recordings to Movies/ScreenRecordings (clean, no Compressed badge)
     * and live-compressed recordings to Movies/CoreCompress (with Compressed badge).
     */
    private fun exportRecordingToMediaStore(
        sourceFile: File,
        displayName: String,
        durationMs: Long,
        subFolder: String
    ): Boolean {
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.DURATION, durationMs)
                put(MediaStore.Video.Media.SIZE, sourceFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/$subFolder"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            val itemUri = contentResolver.insert(collection, values) ?: return false
            contentResolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            } ?: return false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                    put(MediaStore.Video.Media.DURATION, durationMs)
                    put(MediaStore.Video.Media.SIZE, sourceFile.length())
                }
                contentResolver.update(itemUri, publishValues, null, null)
            }
            true
        }.getOrDefault(false)
    }

    private fun releaseProjection(stopProjection: Boolean) {
        val proj = mediaProjection
        mediaProjection = null
        if (proj != null) {
            runCatching { proj.unregisterCallback(projectionCallback) }
            if (stopProjection) {
                runCatching { proj.stop() }
            }
        }
    }

    private fun cleanupAndStopSelf() {
        isRecordingActive.set(false)
        timerJob?.cancel()
        timerJob = null
        segmentChannel?.close()
        segmentChannel = null
        activeFfmpegSessionId?.let { runCatching { FFmpegKit.cancel(it) } }
        activeFfmpegSessionId = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { encoderInputSurface?.release() }
        encoderInputSurface = null
        runCatching { videoEncoder?.release() }
        videoEncoder = null
        releaseProjection(stopProjection = true)
        runCatching { sessionWorkDir?.deleteRecursively() }
        sessionWorkDir = null
        singleRawOutputFile = null
        ScreenRecorderCoordinator.setIdle()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Screen Recorder",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active screen recording timer and live compression status"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        timerText: String,
        subtitleText: String,
        isFinalizing: Boolean = false
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(
                if (isFinalizing) "Finalizing Screen Recording • $timerText"
                else "Recording Screen • $timerText"
            )
            .setContentText(subtitleText)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)

        if (!isFinalizing) {
            val stopIntent = Intent(this, ScreenRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPending = PendingIntent.getService(
                this,
                102,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Stop & Save", stopPending)
        }

        return builder.build()
    }

    private fun updateNotification(timerText: String, subtitleText: String, isFinalizing: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(timerText, subtitleText, isFinalizing))
    }

    private fun showToast(message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        isRecordingActive.set(false)
        timerJob?.cancel()
        segmentChannel?.close()
        activeFfmpegSessionId?.let { runCatching { FFmpegKit.cancel(it) } }
        runCatching { virtualDisplay?.release() }
        releaseProjection(stopProjection = true)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "screen_recorder_channel"
        private const val NOTIFICATION_ID = 4202
        private const val SEGMENT_REQUEST_SYNC_US = 3_100_000L
        private const val SEGMENT_ROTATE_MIN_US = 3_500_000L

        const val ACTION_START = "com.example.recorder.ACTION_START"
        const val ACTION_STOP = "com.example.recorder.ACTION_STOP"
        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_RESULT_DATA = "extra_result_data"

        fun createStartIntent(context: Context, resultCode: Int, resultData: Intent): Intent {
            return Intent(context, ScreenRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
        }

        fun stopRecording(context: Context) {
            val intent = Intent(context, ScreenRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
