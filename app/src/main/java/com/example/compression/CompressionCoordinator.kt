package com.example.compression

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class CompressionJobState {
    data object Idle : CompressionJobState()

    data class Running(
        val fileName: String,
        val progressPercent: Int,
        val elapsedMs: Long,
        val etaMs: Long?,
        val isPreviewClip: Boolean,
        val codecLabel: String,
        val resolutionLabel: String,
        val targetBitrateLabel: String
    ) : CompressionJobState()

    data class Completed(val result: CompressionResult) : CompressionJobState()

    data class Error(val message: String, val isPreviewClip: Boolean) : CompressionJobState()
}

/**
 * Coordinates compression requests between the Compose UI/ViewModel and
 * the Foreground Service so encoding survives backgrounding.
 */
object CompressionCoordinator {
    private val _jobState = MutableStateFlow<CompressionJobState>(CompressionJobState.Idle)
    val jobState: StateFlow<CompressionJobState> = _jobState.asStateFlow()

    @Volatile
    internal var pendingConfig: CompressionConfig? = null

    @Volatile
    internal var pendingPlan: CompressionPlan? = null

    internal var cancelHandler: (() -> Unit)? = null

    fun startJob(context: Context, config: CompressionConfig, plan: CompressionPlan) {
        pendingConfig = config
        pendingPlan = plan
        _jobState.value = CompressionJobState.Running(
            fileName = config.outputFileName,
            progressPercent = 0,
            elapsedMs = 0L,
            etaMs = null,
            isPreviewClip = config.isPreviewClip,
            codecLabel = plan.effectiveCodec.displayName,
            resolutionLabel = "${plan.targetWidth} × ${plan.targetHeight}",
            targetBitrateLabel = if (plan.useTargetBitrate) {
                plan.presetSummaryLabel
            } else {
                config.qualityPreset.label
            }
        )
        val intent = Intent(context.applicationContext, CompressionForegroundService::class.java).apply {
            action = CompressionForegroundService.ACTION_START
        }
        ContextCompat.startForegroundService(context.applicationContext, intent)
    }

    fun cancelActiveJob(context: Context) {
        cancelHandler?.invoke()
        val intent = Intent(context.applicationContext, CompressionForegroundService::class.java).apply {
            action = CompressionForegroundService.ACTION_CANCEL
        }
        context.applicationContext.startService(intent)
        _jobState.value = CompressionJobState.Idle
    }

    fun updateState(state: CompressionJobState) {
        _jobState.value = state
    }

    fun resetToIdle() {
        _jobState.value = CompressionJobState.Idle
    }
}
