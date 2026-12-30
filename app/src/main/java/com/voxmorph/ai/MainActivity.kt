package com.voxmorph.ai

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voxmorph.ai.ui.MainScreen
import com.voxmorph.ai.ui.MainViewModel
import com.voxmorph.ai.ui.theme.VoxMorphTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
        if (viewModel.uiState.value.hasMicPermission && !viewModel.uiState.value.isServiceRunning) {
            viewModel.toggleEngine()
        }
    }

    private val overlaySettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissions()
        if (Settings.canDrawOverlays(this)) {
            viewModel.toggleOverlay()
        }
    }

    private val onnxPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importOnnxModel(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            VoxMorphTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle(
                    lifecycleOwner = this@MainActivity
                )

                MainScreen(
                    state = state,
                    onToggleEngine = { handleToggleEngine() },
                    onToggleFx = { viewModel.toggleConversion(it) },
                    onToggleMonitor = { viewModel.toggleMonitor(it) },
                    onToggleOverlay = { handleToggleOverlay() },
                    onRequestBatteryOptimization = { requestIgnoreBatteryOptimizations() },
                    onSelectPreset = { viewModel.selectPreset(it) },
                    onUpdateParams = { viewModel.updateParameters(it) },
                    onConnectShizuku = { viewModel.connectShizuku() },
                    onRunDiagnostics = { viewModel.runRoutingDiagnostics() },
                    onSelectRoute = { viewModel.selectRouteMode(it) },
                    onImportOnnx = { onnxPickerLauncher.launch(arrayOf("*/*")) },
                    onResetDsp = { viewModel.resetToBuiltInDsp() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    private fun handleToggleEngine() {
        val st = viewModel.uiState.value
        if (!st.isServiceRunning && !st.hasMicPermission) {
            val perms = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }.toTypedArray()
            permissionLauncher.launch(perms)
            return
        }
        viewModel.toggleEngine()
    }

    private fun handleToggleOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlaySettingsLauncher.launch(intent)
        } else {
            viewModel.toggleOverlay()
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(intent) }
        }
    }
}
