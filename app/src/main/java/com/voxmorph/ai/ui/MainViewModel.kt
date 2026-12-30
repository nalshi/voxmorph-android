package com.voxmorph.ai.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voxmorph.ai.VoxMorphApp
import com.voxmorph.ai.data.AudioParameters
import com.voxmorph.ai.data.RouteMode
import com.voxmorph.ai.data.VoicePreset
import com.voxmorph.ai.data.VoxMorphUiState
import com.voxmorph.ai.service.FloatingOverlayService
import com.voxmorph.ai.service.VoiceForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VoxMorphApp

    private data class PermissionSnapshot(
        val mic: Boolean = false,
        val overlay: Boolean = false,
        val notification: Boolean = true,
        val batteryUnrestricted: Boolean = false
    )

    private val permissionsFlow = MutableStateFlow(readPermissions())

    private val coreFlow = combine(
        app.serviceRunning,
        app.conversionEnabled,
        app.monitorEnabled,
        app.overlayVisible,
        app.activePreset
    ) { running, fxOn, monitor, overlay, preset ->
        CoreState(running, fxOn, monitor, overlay, preset)
    }

    val uiState: StateFlow<VoxMorphUiState> = combine(
        coreFlow,
        app.params,
        app.telemetry,
        app.shizukuRouter.state,
        combine(app.voiceConverter.modelState, permissionsFlow) { ai, perms -> ai to perms }
    ) { core, params, telemetry, routing, (aiModel, perms) ->
        VoxMorphUiState(
            isServiceRunning = core.running,
            isConversionEnabled = core.fxOn,
            isMonitorEnabled = core.monitor,
            isOverlayVisible = core.overlay,
            activePreset = core.preset,
            params = params,
            telemetry = telemetry,
            routing = routing,
            aiModel = aiModel,
            hasMicPermission = perms.mic,
            hasOverlayPermission = perms.overlay,
            hasNotificationPermission = perms.notification,
            isBatteryUnrestricted = perms.batteryUnrestricted
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VoxMorphUiState()
    )

    private data class CoreState(
        val running: Boolean,
        val fxOn: Boolean,
        val monitor: Boolean,
        val overlay: Boolean,
        val preset: VoicePreset
    )

    init {
        app.shizukuRouter.initialize()
        refreshPermissions()
    }

    fun refreshPermissions() {
        permissionsFlow.value = readPermissions()
        app.shizukuRouter.refreshStatus()
    }

    fun toggleEngine() {
        if (app.serviceRunning.value) {
            VoiceForegroundService.stop(app)
        } else {
            VoiceForegroundService.start(app)
        }
    }

    fun toggleConversion(enabled: Boolean) = app.setConversionEnabled(enabled)

    fun toggleMonitor(enabled: Boolean) = app.setMonitorEnabled(enabled)

    fun selectPreset(preset: VoicePreset) = app.selectPreset(preset)

    fun updateParameters(transform: (AudioParameters) -> AudioParameters) {
        app.updateParameters(transform(app.params.value))
    }

    fun toggleOverlay() {
        if (app.overlayVisible.value) {
            FloatingOverlayService.hide(app)
        } else if (Settings.canDrawOverlays(app)) {
            FloatingOverlayService.show(app)
        }
    }

    fun connectShizuku() = app.shizukuRouter.requestPermissionOrBind()

    fun runRoutingDiagnostics() = app.shizukuRouter.runDiagnostics()

    fun selectRouteMode(mode: RouteMode) = app.shizukuRouter.setRouteMode(mode)

    fun importOnnxModel(uri: Uri) {
        viewModelScope.launch {
            val name = queryDisplayName(uri) ?: "custom_rvc.onnx"
            app.voiceConverter.loadModelFromUri(uri, name)
        }
    }

    fun resetToBuiltInDsp() {
        app.voiceConverter.unloadModelToDspFallback()
    }

    private fun readPermissions(): PermissionSnapshot {
        val mic = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                app,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val overlay = Settings.canDrawOverlays(app)
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        val battery = pm.isIgnoringBatteryOptimizations(app.packageName)

        return PermissionSnapshot(mic, overlay, notif, battery)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        permissionsFlow.update { it }
    }
}
