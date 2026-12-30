package com.voxmorph.ai.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.voxmorph.ai.R
import com.voxmorph.ai.VoxMorphApp
import com.voxmorph.ai.data.VoicePreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Lightweight, draggable in-game Floating Overlay Bubble for PUBG Mobile.
 *
 * Uses native Android Views (ultra-low memory & GPU overhead so it never impacts PUBG frame rates)
 * inside a `TYPE_APPLICATION_OVERLAY` window.
 * Provides:
 *  - One-tap voice changer ON/OFF toggle
 *  - Quick preset switcher ("Soft Girl", "Natural Female", "Anime / Cute")
 *  - Live latency (ms) and Snapdragon CPU temperature (°C) readout
 */
class FloatingOverlayService : Service() {

    companion object {
        private const val CHANNEL_ID = "voxmorph_overlay"
        private const val NOTIFICATION_ID = 1002

        fun show(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun hide(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var rootContainer: LinearLayout
    private lateinit var bubbleButton: TextView
    private lateinit var expandedPanel: LinearLayout
    private lateinit var fxToggleBtn: TextView
    private lateinit var metricsLabel: TextView
    private val presetChips = mutableMapOf<VoicePreset, TextView>()
    private lateinit var params: WindowManager.LayoutParams

    private var isExpanded = false

    private val app: VoxMorphApp
        get() = application as VoxMorphApp

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        createChannel()
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        buildOverlayView()
        observeState()
        app.markOverlayVisible(true)
    }

    private fun buildOverlayView() {
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(180)
        }

        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Draggable glowing circular bubble
        bubbleButton = TextView(this).apply {
            text = "VM"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            val size = dp(48)
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = circleDrawable(Color.parseColor("#EC4899"), Color.parseColor("#A855F7"))
            elevation = dp(8).toFloat()
        }

        // Expandable mini gaming HUD card
        expandedPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                dp(188),
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(8)
            }
            background = roundedRect(Color.parseColor("#E6121521"), dp(16), Color.parseColor("#66A855F7"))
            elevation = dp(10).toFloat()
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "VoxMorph"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            setPadding(dp(6), dp(2), dp(4), dp(2))
            setOnClickListener { stopSelf() }
        }

        headerRow.addView(title)
        headerRow.addView(closeBtn)

        fxToggleBtn = TextView(this).apply {
            text = "VOICE FX: ON"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            background = roundedRect(Color.parseColor("#EC4899"), dp(10), null)
            setOnClickListener {
                if (!app.serviceRunning.value) {
                    VoiceForegroundService.start(this@FloatingOverlayService)
                    app.setConversionEnabled(true)
                } else {
                    app.setConversionEnabled(!app.conversionEnabled.value)
                }
            }
        }

        val presetsToShow = listOf(
            VoicePreset.SOFT_GIRL,
            VoicePreset.NATURAL_FEMALE,
            VoicePreset.ANIME_CUTE
        )

        expandedPanel.addView(headerRow)
        expandedPanel.addView(fxToggleBtn)

        presetsToShow.forEach { preset ->
            val chip = TextView(this).apply {
                text = preset.label
                textSize = 11f
                setTextColor(Color.parseColor("#E2E8F0"))
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(6), dp(8), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5) }
                setOnClickListener { app.selectPreset(preset) }
            }
            presetChips[preset] = chip
            expandedPanel.addView(chip)
        }

        metricsLabel = TextView(this).apply {
            text = "Latency: -- ms · CPU: --°C"
            textSize = 10f
            setTextColor(Color.parseColor("#22D3EE"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        expandedPanel.addView(metricsLabel)

        rootContainer.addView(bubbleButton)
        rootContainer.addView(expandedPanel)

        installDragAndTapListener()
        windowManager.addView(rootContainer, params)
    }

    private fun installDragAndTapListener() {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false

        bubbleButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        dragging = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        runCatching { windowManager.updateViewLayout(rootContainer, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        isExpanded = !isExpanded
                        expandedPanel.visibility = if (isExpanded) View.VISIBLE else View.GONE
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun observeState() {
        scope.launch {
            combine(
                app.serviceRunning,
                app.conversionEnabled,
                app.activePreset,
                app.telemetry
            ) { running, fxOn, preset, telem ->
                QuadState(running, fxOn, preset, telem.latencyMs, telem.cpuTempCelsius)
            }.collect { st ->
                val active = st.running && st.fxOn
                bubbleButton.background = circleDrawable(
                    if (active) Color.parseColor("#EC4899") else Color.parseColor("#334155"),
                    if (active) Color.parseColor("#A855F7") else Color.parseColor("#64748B")
                )
                fxToggleBtn.text = when {
                    !st.running -> "TAP TO START ENGINE"
                    st.fxOn -> "VOICE FX: ON"
                    else -> "VOICE FX: BYPASS"
                }
                fxToggleBtn.background = roundedRect(
                    if (active) Color.parseColor("#EC4899") else Color.parseColor("#334155"),
                    dp(10),
                    null
                )
                presetChips.forEach { (preset, view) ->
                    val selected = preset == st.preset
                    view.background = roundedRect(
                        if (selected) Color.parseColor("#4C1D95") else Color.parseColor("#1E2436"),
                        dp(8),
                        if (selected) Color.parseColor("#A855F7") else null
                    )
                    view.setTextColor(if (selected) Color.WHITE else Color.parseColor("#CBD5E1"))
                }
                val latStr = if (st.running) "${st.latencyMs.toInt()}ms" else "--"
                val tempStr = st.tempC?.let { "${it.toInt()}°C" } ?: "--°C"
                metricsLabel.text = "Lat: $latStr · CPU: $tempStr"
            }
        }
    }

    private data class QuadState(
        val running: Boolean,
        val fxOn: Boolean,
        val preset: VoicePreset,
        val latencyMs: Float,
        val tempC: Float?
    )

    private fun circleDrawable(fillColor: Int, strokeColor: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fillColor)
        setStroke(dp(2), strokeColor)
    }

    private fun roundedRect(fillColor: Int, radiusPx: Int, strokeColor: Int?) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx.toFloat()
        setColor(fillColor)
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "In-Game Overlay",
                NotificationManager.IMPORTANCE_MIN
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic_active)
            .setContentTitle("VoxMorph Floating HUD Active")
            .setContentText("Tap the bubble inside PUBG Mobile to switch voice presets.")
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        runCatching {
            if (::rootContainer.isInitialized && rootContainer.isAttachedToWindow) {
                windowManager.removeView(rootContainer)
            }
        }
        app.markOverlayVisible(false)
        super.onDestroy()
    }
}
