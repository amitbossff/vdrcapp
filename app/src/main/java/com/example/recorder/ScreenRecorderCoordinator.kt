package com.example.recorder

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.roundToInt

enum class ScreenRecordSizeRate(
    val shortLabel: String,
    val label: String,
    val bitrateBps: Int
) {
    MB_1_0("1", "1 MB/min", bitrateBps = 135_000),
    MB_1_2("1.2", "1.2 MB/min", bitrateBps = 162_000),
    MB_1_4("1.4", "1.4 MB/min", bitrateBps = 190_000),
    MB_1_6("1.6", "1.6 MB/min", bitrateBps = 218_000),
    MB_2_0("2", "2 MB/min", bitrateBps = 272_000)
}

enum class ScreenRecordResolution(
    val label: String,
    val shortSide: Int,
    val defaultSizeRate: ScreenRecordSizeRate
) {
    P240("240p", shortSide = 240, defaultSizeRate = ScreenRecordSizeRate.MB_1_2),
    P360("360p", shortSide = 360, defaultSizeRate = ScreenRecordSizeRate.MB_1_6),
    P480("480p", shortSide = 480, defaultSizeRate = ScreenRecordSizeRate.MB_2_0)
}

sealed class ScreenRecordingState {
    data object Idle : ScreenRecordingState()
    data class Recording(
        val elapsedSeconds: Long,
        val liveCompressEnabled: Boolean = false,
        val compressPercent: Int = 0
    ) : ScreenRecordingState()

    data class Finalizing(
        val liveCompressEnabled: Boolean = false,
        val compressPercent: Int = 99
    ) : ScreenRecordingState()

    data class CompressionDone(
        val durationSeconds: Long,
        val sizeLabel: String
    ) : ScreenRecordingState()
}

data class SavedRecordingEvent(
    val fileName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val wasLiveCompressed: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

object ScreenRecorderCoordinator {
    const val TARGET_FPS = 30

    private val _selectedResolution = MutableStateFlow(ScreenRecordResolution.P360)
    val selectedResolution: StateFlow<ScreenRecordResolution> = _selectedResolution.asStateFlow()

    private val _selectedSizeRate = MutableStateFlow(ScreenRecordResolution.P360.defaultSizeRate)
    val selectedSizeRate: StateFlow<ScreenRecordSizeRate> = _selectedSizeRate.asStateFlow()

    private val _allowSingleAppCapture = MutableStateFlow(false)
    val allowSingleAppCapture: StateFlow<Boolean> = _allowSingleAppCapture.asStateFlow()

    private val _liveCompressEnabled = MutableStateFlow(true)
    val liveCompressEnabled: StateFlow<Boolean> = _liveCompressEnabled.asStateFlow()

    private val _showCompressPercentInBubble = MutableStateFlow(true)
    val showCompressPercentInBubble: StateFlow<Boolean> = _showCompressPercentInBubble.asStateFlow()

    private val _isOverlayVisible = MutableStateFlow(false)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

    private val _recordingState = MutableStateFlow<ScreenRecordingState>(ScreenRecordingState.Idle)
    val recordingState: StateFlow<ScreenRecordingState> = _recordingState.asStateFlow()

    private val _lastSavedEvent = MutableStateFlow<SavedRecordingEvent?>(null)
    val lastSavedEvent: StateFlow<SavedRecordingEvent?> = _lastSavedEvent.asStateFlow()

    fun setSelectedResolution(resolution: ScreenRecordResolution) {
        _selectedResolution.value = resolution
    }

    fun setSelectedSizeRate(rate: ScreenRecordSizeRate) {
        _selectedSizeRate.value = rate
    }

    fun setAllowSingleAppCapture(allow: Boolean) {
        _allowSingleAppCapture.value = allow
    }

    fun setLiveCompressEnabled(enabled: Boolean) {
        _liveCompressEnabled.value = enabled
    }

    fun setShowCompressPercentInBubble(show: Boolean) {
        _showCompressPercentInBubble.value = show
    }

    fun setOverlayVisible(visible: Boolean) {
        _isOverlayVisible.value = visible
    }

    fun setRecording(
        elapsedSeconds: Long,
        liveCompressEnabled: Boolean = false,
        compressPercent: Int = 0
    ) {
        _recordingState.value = ScreenRecordingState.Recording(
            elapsedSeconds = elapsedSeconds,
            liveCompressEnabled = liveCompressEnabled,
            compressPercent = compressPercent.coerceIn(0, 99)
        )
    }

    fun setFinalizing(
        liveCompressEnabled: Boolean = false,
        compressPercent: Int = 99
    ) {
        _recordingState.value = ScreenRecordingState.Finalizing(
            liveCompressEnabled = liveCompressEnabled,
            compressPercent = compressPercent.coerceIn(0, 100)
        )
    }

    fun setCompressionDone(durationSeconds: Long, sizeLabel: String) {
        _recordingState.value = ScreenRecordingState.CompressionDone(
            durationSeconds = durationSeconds,
            sizeLabel = sizeLabel
        )
    }

    fun setIdle() {
        _recordingState.value = ScreenRecordingState.Idle
    }

    fun notifySaved(
        fileName: String,
        durationMs: Long,
        sizeBytes: Long,
        wasLiveCompressed: Boolean = false,
        keepDoneStateBrief: Boolean = false
    ) {
        _lastSavedEvent.value = SavedRecordingEvent(
            fileName = fileName,
            durationMs = durationMs,
            sizeBytes = sizeBytes,
            wasLiveCompressed = wasLiveCompressed
        )
        if (!keepDoneStateBrief) {
            _recordingState.value = ScreenRecordingState.Idle
        }
    }

    fun consumeSavedEvent() {
        _lastSavedEvent.value = null
    }

    /**
     * Computes a crisp recording resolution matching the device's exact aspect ratio,
     * with both width and height aligned to multiples of 16 for universal hardware encoder support.
     */
    fun computeRecordingSize(
        screenWidth: Int,
        screenHeight: Int,
        targetShortSide: Int
    ): Pair<Int, Int> {
        val safeW = screenWidth.coerceAtLeast(1)
        val safeH = screenHeight.coerceAtLeast(1)
        val alignedShort = alignTo16(targetShortSide.coerceAtLeast(160))

        return if (safeH >= safeW) {
            val aspect = safeH.toFloat() / safeW.toFloat()
            val longSide = alignTo16((alignedShort * aspect).roundToInt())
            alignedShort to longSide
        } else {
            val aspect = safeW.toFloat() / safeH.toFloat()
            val longSide = alignTo16((alignedShort * aspect).roundToInt())
            longSide to alignedShort
        }
    }

    private fun alignTo16(value: Int): Int {
        val rounded = ((value + 8) / 16) * 16
        return rounded.coerceAtLeast(160)
    }

    fun formatTimer(elapsedSeconds: Long): String {
        val safe = elapsedSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val seconds = safe % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
