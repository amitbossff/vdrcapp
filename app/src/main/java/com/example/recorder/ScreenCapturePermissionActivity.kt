package com.example.recorder

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Lightweight transparent trampoline activity used when the user taps the
 * floating screen recorder bubble from any app (e.g., YouTube or Tasks).
 * Requests Android's full-screen MediaProjection consent seamlessly in-place
 * and hands the result straight to ScreenRecordingService.
 */
class ScreenCapturePermissionActivity : ComponentActivity() {

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val startIntent = ScreenRecordingService.createStartIntent(
                context = this,
                resultCode = result.resultCode,
                resultData = data
            )
            ContextCompat.startForegroundService(this, startIntent)
        } else {
            ScreenRecorderCoordinator.setIdle()
            Toast.makeText(this, "Screen recording cancelled", Toast.LENGTH_SHORT).show()
        }
        finishSilently()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Prevent duplicate prompts if already recording
        if (ScreenRecorderCoordinator.recordingState.value !is ScreenRecordingState.Idle) {
            finishSilently()
            return
        }

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (projectionManager == null) {
            Toast.makeText(this, "Screen recording is not supported on this device", Toast.LENGTH_SHORT).show()
            finishSilently()
            return
        }

        runCatching {
            val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val config = if (ScreenRecorderCoordinator.allowSingleAppCapture.value) {
                    MediaProjectionConfig.createConfigForUserChoice()
                } else {
                    // Disables "A single app" and locks Android's dialog directly to "Entire screen"
                    MediaProjectionConfig.createConfigForDefaultDisplay()
                }
                projectionManager.createScreenCaptureIntent(config)
            } else {
                projectionManager.createScreenCaptureIntent()
            }
            captureLauncher.launch(captureIntent)
        }.onFailure {
            Toast.makeText(this, "Unable to request screen capture permission", Toast.LENGTH_SHORT).show()
            finishSilently()
        }
    }

    private fun finishSilently() {
        finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        fun launch(context: Context) {
            val intent = Intent(context, ScreenCapturePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            context.startActivity(intent)
        }
    }
}
