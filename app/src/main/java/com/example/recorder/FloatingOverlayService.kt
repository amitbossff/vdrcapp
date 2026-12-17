package com.example.recorder

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Draggable system-wide floating bubble for 1-tap Screen Recording + Live Compression %:
 * - Idle: compact dark pill [ ● REC | × ] -> tap starts recording immediately.
 * - Recording: live dark pill with red Stop square, live timer & live compression % [ ■ 01:24 | 87% ].
 * - Finalizing: [ ● Compressing | 96% ] -> [ ● Done | 100% ] when recording & compression finish together.
 */
class FloatingOverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var overlayView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var pillBackground: GradientDrawable? = null
    private var badgeBackground: GradientDrawable? = null
    private var iconContainer: FrameLayout? = null
    private var iconInnerShape: View? = null
    private var labelView: TextView? = null
    private var compressPercentView: TextView? = null
    private var compressBadgeBg: GradientDrawable? = null
    private var greenDotView: View? = null
    private var closeView: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                if (ScreenRecorderCoordinator.recordingState.value is ScreenRecordingState.Recording) {
                    ScreenRecordingService.stopRecording(this)
                }
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    ScreenRecorderCoordinator.setOverlayVisible(false)
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureOverlayAttached()
            }
        }
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureOverlayAttached() {
        if (overlayView != null) {
            ScreenRecorderCoordinator.setOverlayVisible(true)
            return
        }

        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(26).toFloat()
            setColor(Color.parseColor("#EB161616"))
            setStroke(dp(1), Color.parseColor("#52FFFFFF"))
        }
        pillBackground = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            elevation = dp(8).toFloat()
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }

        // Left circular badge holding either Record Dot (●), Stop Square (■), or Done/Saving Dot
        val badgeBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#2BE53935"))
            setStroke(dp(1), Color.parseColor("#FFE53935"))
        }
        badgeBackground = badgeBg
        val iconBox = FrameLayout(this).apply {
            background = badgeBg
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
        }
        val innerShape = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(11), dp(11), Gravity.CENTER)
        }
        iconBox.addView(innerShape)
        iconContainer = iconBox
        iconInnerShape = innerShape

        // Center text: "REC" when idle, "00:00" live timer when recording
        val timerLabel = TextView(this).apply {
            text = "REC"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(8), 0, dp(4), 0)
        }
        labelView = timerLabel

        // Live compression percentage pill badge shown during recording & finalizing
        val pctBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(Color.parseColor("#2E4CAF50"))
            setStroke(dp(1), Color.parseColor("#804CAF50"))
        }
        compressBadgeBg = pctBg
        val pctLabel = TextView(this).apply {
            text = "0%"
            background = pctBg
            setTextColor(Color.parseColor("#FF81C784"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(4)
            }
            visibility = View.GONE
        }
        compressPercentView = pctLabel

        // Compact green dot shown instead of % badge when "Show % Progress in Bubble" is OFF
        val greenDotBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#FF4CAF50"))
            setStroke(dp(1), Color.parseColor("#FF81C784"))
        }
        val greenDot = View(this).apply {
            background = greenDotBg
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                marginStart = dp(6)
            }
            visibility = View.GONE
        }
        greenDotView = greenDot

        // Small close button (visible only when idle so user can dismiss the floating pill anytime)
        val closeBtn = TextView(this).apply {
            text = "×"
            setTextColor(Color.parseColor("#B0B0B0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                marginStart = dp(4)
            }
            setOnClickListener {
                stopSelf()
            }
        }
        closeView = closeBtn

        root.addView(iconBox)
        root.addView(timerLabel)
        root.addView(pctLabel)
        root.addView(greenDot)
        root.addView(closeBtn)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(180)
        }

        // Smooth drag + 1-tap Start / Stop toggle
        val dragThresholdPx = dp(9)
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        root.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (initialTouchX - event.rawX).toInt() // Gravity.END -> moving left increases x
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > dragThresholdPx || abs(dy) > dragThresholdPx) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = (initialX + dx).coerceAtLeast(0)
                        params.y = (initialY + dy).coerceAtLeast(dp(28))
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        handleBubbleTap()
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(root, params)
            overlayView = root
            layoutParams = params
            ScreenRecorderCoordinator.setOverlayVisible(true)
        }.onFailure {
            ScreenRecorderCoordinator.setOverlayVisible(false)
            stopSelf()
            return
        }

        // Observe live recording state, timer, live compression %, and bubble % visibility toggle
        serviceScope.launch {
            combine(
                ScreenRecorderCoordinator.recordingState,
                ScreenRecorderCoordinator.showCompressPercentInBubble
            ) { state, showPercent ->
                state to showPercent
            }.collectLatest { (state, showPercent) ->
                renderBubbleState(state, showPercent, density)
            }
        }
    }

    private fun handleBubbleTap() {
        when (ScreenRecorderCoordinator.recordingState.value) {
            is ScreenRecordingState.Idle -> {
                ScreenCapturePermissionActivity.launch(this)
            }
            is ScreenRecordingState.Recording -> {
                ScreenRecordingService.stopRecording(this)
            }
            is ScreenRecordingState.Finalizing,
            is ScreenRecordingState.CompressionDone -> Unit
        }
    }

    private fun renderBubbleState(
        state: ScreenRecordingState,
        showPercent: Boolean,
        density: Float
    ) {
        fun dp(v: Int): Int = (v * density).toInt()
        val bg = pillBackground ?: return
        val badgeBg = badgeBackground ?: return
        val inner = iconInnerShape ?: return
        val label = labelView ?: return
        val pctLabel = compressPercentView ?: return
        val pctBg = compressBadgeBg ?: return
        val greenDot = greenDotView ?: return
        val close = closeView ?: return

        when (state) {
            is ScreenRecordingState.Idle -> {
                bg.setColor(Color.parseColor("#EB161616"))
                bg.setStroke(dp(1), Color.parseColor("#52FFFFFF"))
                badgeBg.setColor(Color.parseColor("#2BE53935"))
                badgeBg.setStroke(dp(1), Color.parseColor("#FFE53935"))
                inner.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#FFE53935"))
                }
                label.text = "REC"
                label.setTextColor(Color.WHITE)
                pctLabel.visibility = View.GONE
                greenDot.visibility = View.GONE
                close.visibility = View.VISIBLE
            }

            is ScreenRecordingState.Recording -> {
                bg.setColor(Color.parseColor("#F2141414"))
                bg.setStroke(dp(2), Color.parseColor("#FFE53935"))
                badgeBg.setColor(Color.parseColor("#2BE53935"))
                badgeBg.setStroke(dp(1), Color.parseColor("#FFE53935"))
                inner.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(2).toFloat()
                    setColor(Color.parseColor("#FFE53935"))
                }
                label.text = ScreenRecorderCoordinator.formatTimer(state.elapsedSeconds)
                label.setTextColor(Color.WHITE)

                if (!state.liveCompressEnabled) {
                    pctLabel.visibility = View.GONE
                    greenDot.visibility = View.GONE
                } else if (showPercent) {
                    pctLabel.visibility = View.VISIBLE
                    greenDot.visibility = View.GONE
                    pctLabel.text = "${state.compressPercent}%"
                    val isWarming = state.compressPercent == 0 && state.elapsedSeconds < 4L
                    pctBg.setColor(Color.parseColor(if (isWarming) "#2BFFA726" else "#2E4CAF50"))
                    pctBg.setStroke(dp(1), Color.parseColor(if (isWarming) "#80FFA726" else "#804CAF50"))
                    pctLabel.setTextColor(Color.parseColor(if (isWarming) "#FFFFCC80" else "#FF81C784"))
                } else {
                    pctLabel.visibility = View.GONE
                    greenDot.visibility = View.VISIBLE
                }
                close.visibility = View.GONE
            }

            is ScreenRecordingState.Finalizing -> {
                bg.setColor(Color.parseColor("#EB1A261B"))
                bg.setStroke(dp(1), Color.parseColor("#FF4CAF50"))
                badgeBg.setColor(Color.parseColor("#2E4CAF50"))
                badgeBg.setStroke(dp(1), Color.parseColor("#FF4CAF50"))
                inner.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#FF4CAF50"))
                }
                label.text = if (state.liveCompressEnabled) "Compressing" else "Saving"
                label.setTextColor(Color.parseColor("#FF81C784"))
                if (!state.liveCompressEnabled) {
                    pctLabel.visibility = View.GONE
                    greenDot.visibility = View.GONE
                } else if (showPercent) {
                    pctLabel.visibility = View.VISIBLE
                    greenDot.visibility = View.GONE
                    pctLabel.text = "${state.compressPercent}%"
                    pctBg.setColor(Color.parseColor("#2E4CAF50"))
                    pctBg.setStroke(dp(1), Color.parseColor("#804CAF50"))
                    pctLabel.setTextColor(Color.parseColor("#FF81C784"))
                } else {
                    pctLabel.visibility = View.GONE
                    greenDot.visibility = View.VISIBLE
                }
                close.visibility = View.GONE
            }

            is ScreenRecordingState.CompressionDone -> {
                bg.setColor(Color.parseColor("#F018301B"))
                bg.setStroke(dp(2), Color.parseColor("#FF4CAF50"))
                badgeBg.setColor(Color.parseColor("#404CAF50"))
                badgeBg.setStroke(dp(1), Color.parseColor("#FF66BB6A"))
                inner.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#FF66BB6A"))
                }
                label.text = "Done"
                label.setTextColor(Color.WHITE)
                if (showPercent) {
                    pctLabel.visibility = View.VISIBLE
                    greenDot.visibility = View.GONE
                    pctLabel.text = "100%"
                    pctBg.setColor(Color.parseColor("#404CAF50"))
                    pctBg.setStroke(dp(1), Color.parseColor("#FF66BB6A"))
                    pctLabel.setTextColor(Color.WHITE)
                } else {
                    pctLabel.visibility = View.GONE
                    greenDot.visibility = View.VISIBLE
                }
                close.visibility = View.GONE
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        overlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlayView = null
        layoutParams = null
        ScreenRecorderCoordinator.setOverlayVisible(false)
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW = "com.example.recorder.ACTION_SHOW_OVERLAY"
        const val ACTION_HIDE = "com.example.recorder.ACTION_HIDE_OVERLAY"

        fun show(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_SHOW
            }
            context.startService(intent)
        }

        fun hide(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_HIDE
            }
            context.startService(intent)
        }
    }
}
