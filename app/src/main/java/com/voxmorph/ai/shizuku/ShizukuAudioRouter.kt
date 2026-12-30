package com.voxmorph.ai.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.voxmorph.ai.BuildConfig
import com.voxmorph.ai.data.RouteMode
import com.voxmorph.ai.data.RoutingState
import com.voxmorph.ai.data.ShizukuStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

/**
 * Manages the Shizuku lifecycle, permission flow, AIDL UserService binding, and
 * practical Android 13/14 communication audio routing (headset, Bluetooth SCO, speaker).
 */
class ShizukuAudioRouter(private val context: Context) {

    companion object {
        private const val TAG = "ShizukuAudioRouter"
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 4201
        private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

        private val PUBG_PACKAGES = listOf(
            "com.tencent.ig",       // Global
            "com.pubg.imobile",     // BGMI
            "com.pubg.krmobile",    // KR
            "com.vng.pubgmobile",   // VN
            "com.rekoo.pubgm"       // TW
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(
        RoutingState(pubgPackageDetected = detectPubgPackage())
    )
    val state: StateFlow<RoutingState> = _state.asStateFlow()

    @Volatile
    private var userService: IShizukuAudioService? = null
    private var bound = false
    private var listenersRegistered = false

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(context.packageName, ShizukuAudioUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("audio_router")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null || !service.pingBinder()) {
                _state.update {
                    it.copy(
                        shizukuStatus = ShizukuStatus.ERROR,
                        diagnosticLog = "Received dead Shizuku binder."
                    )
                }
                return
            }

            userService = IShizukuAudioService.Stub.asInterface(service)
            bound = true

            scope.launch {
                try {
                    val identity = userService?.processIdentity ?: "Unknown"
                    val pubgPkg = detectPubgPackage() ?: "com.tencent.ig"
                    val report = userService?.configurePrivilegedAudio(
                        context.packageName,
                        pubgPkg
                    ) ?: "Empty report"

                    _state.update {
                        it.copy(
                            shizukuStatus = ShizukuStatus.CONNECTED,
                            shizukuIdentity = identity,
                            pubgPackageDetected = detectPubgPackage(),
                            diagnosticLog = report
                        )
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Error configuring Shizuku audio service", t)
                    _state.update {
                        it.copy(
                            shizukuStatus = ShizukuStatus.ERROR,
                            diagnosticLog = "IPC failed: ${t.message}"
                        )
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            userService = null
            bound = false
            _state.update {
                it.copy(
                    shizukuStatus = ShizukuStatus.NOT_RUNNING,
                    shizukuIdentity = "",
                    diagnosticLog = "Shizuku UserService disconnected."
                )
            }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        userService = null
        bound = false
        _state.update {
            it.copy(
                shizukuStatus = ShizukuStatus.NOT_RUNNING,
                shizukuIdentity = "",
                diagnosticLog = "Shizuku binder died. Restart Shizuku via Wireless Debugging."
            )
        }
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindUserService()
                } else {
                    _state.update {
                        it.copy(
                            shizukuStatus = ShizukuStatus.PERMISSION_REQUIRED,
                            diagnosticLog = "Shizuku permission denied by user."
                        )
                    }
                }
            }
        }

    fun initialize() {
        if (!listenersRegistered) {
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
                listenersRegistered = true
            }.onFailure { err ->
                Log.w(TAG, "Shizuku listener registration failed: ${err.message}")
                _state.update {
                    it.copy(
                        shizukuStatus = ShizukuStatus.ERROR,
                        diagnosticLog = "Shizuku init warning: ${err.message}"
                    )
                }
            }
        }
        refreshStatus()
    }

    fun refreshStatus() {
        val pubg = detectPubgPackage()
        if (!isShizukuInstalled()) {
            _state.update {
                it.copy(
                    shizukuStatus = ShizukuStatus.NOT_INSTALLED,
                    pubgPackageDetected = pubg,
                    diagnosticLog = "Shizuku app is not installed. Install Shizuku to enable ADB-level audio routing diagnostics."
                )
            }
            return
        }

        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            _state.update {
                it.copy(
                    shizukuStatus = ShizukuStatus.NOT_RUNNING,
                    pubgPackageDetected = pubg,
                    diagnosticLog = "Shizuku is installed but not running. Start it via Wireless Debugging or ADB."
                )
            }
            return
        }

        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }

        if (!granted) {
            _state.update {
                it.copy(
                    shizukuStatus = ShizukuStatus.PERMISSION_REQUIRED,
                    pubgPackageDetected = pubg,
                    diagnosticLog = "Shizuku is running. Tap Connect to grant ADB-level permission."
                )
            }
        } else if (!bound) {
            bindUserService()
        } else {
            _state.update {
                it.copy(
                    shizukuStatus = ShizukuStatus.CONNECTED,
                    pubgPackageDetected = pubg
                )
            }
        }
    }

    fun requestPermissionOrBind() {
        if (!isShizukuInstalled()) {
            refreshStatus()
            return
        }
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            refreshStatus()
            return
        }

        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }

        if (granted) {
            bindUserService()
        } else {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
        }
    }

    private fun bindUserService() {
        _state.update {
            it.copy(
                shizukuStatus = ShizukuStatus.CONNECTING,
                diagnosticLog = "Binding ShizukuAudioUserService..."
            )
        }
        try {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to bind Shizuku UserService", t)
            _state.update {
                it.copy(
                    shizukuStatus = ShizukuStatus.ERROR,
                    diagnosticLog = "Bind failed: ${t.message}"
                )
            }
        }
    }

    fun runDiagnostics() {
        scope.launch {
            val svc = userService
            val report = if (svc != null && bound) {
                runCatching {
                    val pubg = detectPubgPackage() ?: "com.tencent.ig"
                    buildString {
                        appendLine(svc.inspectAudioCapabilities(context.packageName))
                        appendLine()
                        appendLine(svc.configurePrivilegedAudio(context.packageName, pubg))
                        appendLine()
                        appendLine(svc.queryAudioRoutingStatus())
                    }
                }.getOrElse { "Diagnostic IPC error: ${it.message}" }
            } else {
                buildLocalAudioReport()
            }

            _state.update { it.copy(diagnosticLog = report) }
        }
    }

    fun setRouteMode(mode: RouteMode) {
        _state.update { it.copy(routeMode = mode) }
        applyLocalCommunicationRoute(mode)

        scope.launch {
            val shizukuNote = runCatching {
                userService?.setCommunicationRoute(mode.code)
            }.getOrNull()

            if (!shizukuNote.isNullOrBlank()) {
                _state.update { it.copy(diagnosticLog = shizukuNote) }
            }
        }
    }

    private fun applyLocalCommunicationRoute(mode: RouteMode) {
        try {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (mode) {
                    RouteMode.MONITOR_HEADSET -> {
                        val wired = audioManager.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        }
                        if (wired != null) {
                            audioManager.setCommunicationDevice(wired)
                        } else {
                            audioManager.clearCommunicationDevice()
                        }
                    }
                    RouteMode.BLUETOOTH_SCO -> {
                        val bt = audioManager.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                        }
                        if (bt != null) {
                            audioManager.setCommunicationDevice(bt)
                        }
                    }
                    RouteMode.SPEAKER_LOOPBACK -> {
                        val spk = audioManager.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        }
                        if (spk != null) {
                            audioManager.setCommunicationDevice(spk)
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                when (mode) {
                    RouteMode.MONITOR_HEADSET -> {
                        audioManager.isSpeakerphoneOn = false
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                    }
                    RouteMode.BLUETOOTH_SCO -> {
                        audioManager.isSpeakerphoneOn = false
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                    RouteMode.SPEAKER_LOOPBACK -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = true
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to change local audio route", t)
        }
    }

    private fun buildLocalAudioReport(): String {
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .joinToString { "${it.productName}(type=${it.type})" }
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .joinToString { "${it.productName}(type=${it.type})" }
        val lowLatency = context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)
        val proAudio = context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)
        return """
            [Local Audio Snapshot — Shizuku not bound]
            Low Latency Audio: $lowLatency | Pro Audio: $proAudio
            Audio Mode: ${audioManager.mode}
            PUBG Detected: ${detectPubgPackage() ?: "none"}
            Inputs: ${inputs.ifEmpty { "none" }}
            Outputs: ${outputs.ifEmpty { "none" }}
        """.trimIndent()
    }

    private fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun detectPubgPackage(): String? {
        for (pkg in PUBG_PACKAGES) {
            val found = runCatching {
                context.packageManager.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)
            if (found) return pkg
        }
        return null
    }

    fun release() {
        if (listenersRegistered) {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            listenersRegistered = false
        }
        if (bound) {
            runCatching { Shizuku.unbindUserService(userServiceArgs, serviceConnection, true) }
            bound = false
            userService = null
        }
    }
}
