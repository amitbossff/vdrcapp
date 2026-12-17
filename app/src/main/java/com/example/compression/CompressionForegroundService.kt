package com.example.compression

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppDatabase
import com.example.data.CompressedVideoEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class CompressionForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var engine: VideoCompressionEngine
    private var lastNotifiedPercent = -1
    @Volatile
    private var isEncodingActive = false

    override fun onCreate() {
        super.onCreate()
        engine = VideoCompressionEngine(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                isEncodingActive = false
                engine.cancel()
                CompressionCoordinator.cancelHandler = null
                CompressionCoordinator.updateState(CompressionJobState.Idle)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val config = CompressionCoordinator.pendingConfig
                val plan = CompressionCoordinator.pendingPlan
                if (config == null || plan == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundNotification(
                    title = if (config.isPreviewClip) getString(R.string.title_generating_preview)
                    else getString(R.string.notif_compressing_title),
                    progress = 0,
                    detail = "${config.outputFileName}.mp4"
                )

                isEncodingActive = true
                CompressionCoordinator.cancelHandler = {
                    isEncodingActive = false
                    engine.cancel()
                }

                lastNotifiedPercent = -1
                engine.startCompression(
                    config = config,
                    plan = plan,
                    onProgress = { pct, elapsedMs, etaMs ->
                        CompressionCoordinator.updateState(
                            CompressionJobState.Running(
                                fileName = config.outputFileName,
                                progressPercent = pct,
                                elapsedMs = elapsedMs,
                                etaMs = etaMs,
                                isPreviewClip = config.isPreviewClip,
                                codecLabel = plan.effectiveCodec.displayName,
                                resolutionLabel = "${plan.targetWidth} × ${plan.targetHeight}",
                                targetBitrateLabel = if (plan.useTargetBitrate) {
                                    plan.presetSummaryLabel
                                } else {
                                    config.qualityPreset.label
                                }
                            )
                        )
                        if (pct != lastNotifiedPercent && (pct % 3 == 0 || pct >= 98)) {
                            lastNotifiedPercent = pct
                            updateProgressNotification(
                                title = if (config.isPreviewClip) getString(R.string.title_generating_preview)
                                else "${getString(R.string.title_compressing_video)} ($pct%)",
                                progress = pct,
                                detail = "${config.outputFileName}.mp4"
                            )
                        }
                    },
                    onCompleted = { result ->
                        isEncodingActive = false
                        CompressionCoordinator.cancelHandler = null
                        if (!result.isPreviewClip) {
                            serviceScope.launch {
                                // Auto-save full compressed video to Gallery (Movies/CoreCompress) immediately
                                val galleryExport = MediaStoreExporter.saveVideoToGallery(
                                    context = applicationContext,
                                    sourceFilePath = result.outputFilePath,
                                    displayName = result.outputFileName
                                )
                                val savedUri = galleryExport.getOrNull()?.toString()
                                val wasSaved = savedUri != null

                                val dao = AppDatabase.getInstance(applicationContext).compressedVideoDao()
                                val id = dao.insert(
                                    CompressedVideoEntity(
                                        outputFileName = result.outputFileName,
                                        outputFilePath = result.outputFilePath,
                                        originalUri = result.originalUri,
                                        originalFileName = result.originalFileName,
                                        originalSizeBytes = result.originalSizeBytes,
                                        compressedSizeBytes = result.compressedSizeBytes,
                                        originalWidth = result.originalWidth,
                                        originalHeight = result.originalHeight,
                                        outputWidth = result.outputWidth,
                                        outputHeight = result.outputHeight,
                                        durationMs = result.durationMs,
                                        codecLabel = result.codecUsed,
                                        presetLabel = result.presetLabel,
                                        savedToGallery = wasSaved,
                                        galleryUri = savedUri
                                    )
                                )
                                CompressionCoordinator.updateState(
                                    CompressionJobState.Completed(
                                        result.copy(
                                            historyEntryId = id,
                                            savedToGallery = wasSaved
                                        )
                                    )
                                )
                                stopForegroundCompat()
                                stopSelf()
                            }
                        } else {
                            CompressionCoordinator.updateState(CompressionJobState.Completed(result))
                            stopForegroundCompat()
                            stopSelf()
                        }
                    },
                    onError = { errorMsg ->
                        isEncodingActive = false
                        CompressionCoordinator.cancelHandler = null
                        CompressionCoordinator.updateState(
                            CompressionJobState.Error(errorMsg, config.isPreviewClip)
                        )
                        stopForegroundCompat()
                        stopSelf()
                    }
                )
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification(title: String, progress: Int, detail: String) {
        val notification = buildNotification(title, progress, detail)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateProgressNotification(title: String, progress: Int, detail: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(title, progress, detail))
    }

    private fun buildNotification(title: String, progress: Int, detail: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, CompressionForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, progress == 0)
            .setContentIntent(contentPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.action_cancel),
                cancelPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        if (isEncodingActive) {
            engine.cancel()
        }
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.example.compression.ACTION_START"
        const val ACTION_CANCEL = "com.example.compression.ACTION_CANCEL"
        private const val CHANNEL_ID = "corecompress_encoding"
        private const val NOTIFICATION_ID = 4092
    }
}
