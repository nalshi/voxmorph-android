package com.voxmorph.ai.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.voxmorph.ai.MainActivity
import com.voxmorph.ai.R
import com.voxmorph.ai.VoxMorphApp
import com.voxmorph.ai.audio.DeviceTelemetry
import com.voxmorph.ai.audio.NativeAudioEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground Service keeping the ultra-low latency Oboe audio engine and ONNX AI worker
 * alive during PUBG Mobile sessions, protected by `FOREGROUND_SERVICE_TYPE_MICROPHONE`
 * and a partial WakeLock to survive Motorola MyUX aggressive background limits.
 */
class VoiceForegroundService : Service() {

    companion object {
        private const val TAG = "VoiceFgService"
        private const val CHANNEL_ID = "voxmorph_voice_engine"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.voxmorph.ai.action.START_ENGINE"
        const val ACTION_STOP = "com.voxmorph.ai.action.STOP_ENGINE"
        const val ACTION_TOGGLE_FX = "com.voxmorph.ai.action.TOGGLE_FX"

        fun start(context: Context) {
            val intent = Intent(context, VoiceForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, VoiceForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeLock: PowerManager.WakeLock? = null
    private var telemetryJob: Job? = null

    private val app: VoxMorphApp
        get() = application as VoxMorphApp

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEngineAndSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_FX -> {
                val next = !app.conversionEnabled.value
                app.setConversionEnabled(next)
                updateNotification(next)
                return START_STICKY
            }
            else -> {
                startEngine()
                return START_STICKY
            }
        }
    }

    private fun startEngine() {
        val notification = buildNotification(app.conversionEnabled.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        acquireWakeLock()

        val started = runCatching {
            NativeAudioEngine.applyParameters(app.params.value)
            NativeAudioEngine.setConversionEnabled(app.conversionEnabled.value)
            NativeAudioEngine.setMonitorOutput(app.monitorEnabled.value)
            NativeAudioEngine.start(
                sampleRate = 48000,
                monitorOutput = app.monitorEnabled.value
            )
        }.getOrElse {
            Log.e(TAG, "Failed to start native audio engine", it)
            false
        }

        if (!started) {
            Log.e(TAG, "Native audio engine failed to open streams")
            app.markServiceRunning(false)
            releaseWakeLock()
            stopSelf()
            return
        }

        app.markServiceRunning(true)
        app.voiceConverter.startWorker()
        startTelemetryLoop()
        Log.i(TAG, "VoiceForegroundService started successfully")
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = serviceScope.launch {
            var tick = 0
            var cachedTemp: Float? = DeviceTelemetry.readCpuTempCelsius()
            while (isActive) {
                if (tick % 10 == 0) {
                    cachedTemp = DeviceTelemetry.readCpuTempCelsius()
                }
                val snap = NativeAudioEngine.readTelemetry(
                    cpuTempC = cachedTemp,
                    detectedF0Hz = app.voiceConverter.getLatestF0Hz()
                )
                app.publishTelemetry(snap)
                tick++
                delay(120)
            }
        }
    }

    private fun stopEngineAndSelf() {
        telemetryJob?.cancel()
        telemetryJob = null
        app.voiceConverter.stopWorker()
        runCatching { NativeAudioEngine.stop() }
        app.markServiceRunning(false)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VoxMorphAI::AudioEngineWakeLock")
            .apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L) // 4h max gaming session guard
            }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(fxOn: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(fxOn))
    }

    private fun buildNotification(fxOn: Boolean): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VoiceForegroundService::class.java).setAction(ACTION_TOGGLE_FX),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, VoiceForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val preset = app.activePreset.value.label
        val statusText = if (fxOn) "FX ON · $preset · Low Latency" else "FX Bypassed (Natural Mic)"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic_active)
            .setContentTitle(getString(R.string.notification_title_active))
            .setContentText(statusText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.action_toggle), toggleIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        telemetryJob?.cancel()
        serviceScope.cancel()
        app.voiceConverter.stopWorker()
        runCatching { NativeAudioEngine.stop() }
        app.markServiceRunning(false)
        releaseWakeLock()
        super.onDestroy()
    }
}
