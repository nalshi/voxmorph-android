package com.voxmorph.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voxmorph.ai.data.AudioParameters
import com.voxmorph.ai.data.RouteMode
import com.voxmorph.ai.data.VoicePreset
import com.voxmorph.ai.data.VoxMorphUiState
import com.voxmorph.ai.ui.components.AiModelCard
import com.voxmorph.ai.ui.components.AudioMetersCard
import com.voxmorph.ai.ui.components.ControlSlidersCard
import com.voxmorph.ai.ui.components.PresetSelector
import com.voxmorph.ai.ui.components.ShizukuRoutingCard
import com.voxmorph.ai.ui.theme.VoxColors

@Composable
fun MainScreen(
    state: VoxMorphUiState,
    onToggleEngine: () -> Unit,
    onToggleFx: (Boolean) -> Unit,
    onToggleMonitor: (Boolean) -> Unit,
    onToggleOverlay: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onSelectPreset: (VoicePreset) -> Unit,
    onUpdateParams: ((AudioParameters) -> AudioParameters) -> Unit,
    onConnectShizuku: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onSelectRoute: (RouteMode) -> Unit,
    onImportOnnx: () -> Unit,
    onResetDsp: () -> Unit
) {
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoxColors.Obsidian)
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 18.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "VoxMorph AI",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Snapdragon 8 Gen 1 · Oboe Ultra-Low Latency",
                    color = VoxColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(VoxColors.Pink, VoxColors.Violet))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Master Engine Power Button Card
        val heroBrush = if (state.isServiceRunning) {
            Brush.linearGradient(listOf(Color(0xFF4C1D95), Color(0xFFBE185D)))
        } else {
            Brush.linearGradient(listOf(VoxColors.CardSurfaceElevated, VoxColors.CardSurface))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(heroBrush)
                .border(
                    1.dp,
                    if (state.isServiceRunning) VoxColors.Pink else VoxColors.Stroke,
                    RoundedCornerShape(22.dp)
                )
                .clickable { onToggleEngine() }
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.isServiceRunning) Color(0x33FFFFFF) else Color(0xFF0E111A)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = "Start or Stop Engine",
                        tint = if (state.isServiceRunning) Color.White else VoxColors.Pink,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = if (state.isServiceRunning) "ENGINE ACTIVE" else "START VOICE ENGINE",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.isServiceRunning) {
                            "${state.activePreset.label} · Tap to stop"
                        } else {
                            "Launch Oboe 48kHz duplex microphone pipeline"
                        },
                        color = Color(0xFFE2E8F0),
                        fontSize = 11.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Quick Toggles Row (FX On/Off, Monitor Hear-Yourself, Floating Overlay)
        QuickTogglesRow(
            fxEnabled = state.isConversionEnabled,
            monitorEnabled = state.isMonitorEnabled,
            overlayVisible = state.isOverlayVisible,
            onToggleFx = onToggleFx,
            onToggleMonitor = onToggleMonitor,
            onToggleOverlay = onToggleOverlay
        )

        if (!state.isBatteryUnrestricted) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF281E0E))
                    .border(1.dp, VoxColors.Amber.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .clickable { onRequestBatteryOptimization() }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.BatteryChargingFull,
                    contentDescription = null,
                    tint = VoxColors.Amber,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Tap to disable Motorola MyUX battery optimization so PUBG won't kill the voice engine.",
                    color = Color(0xFFFDE68A),
                    fontSize = 11.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        AudioMetersCard(
            telemetry = state.telemetry,
            isRunning = state.isServiceRunning
        )

        Spacer(modifier = Modifier.height(16.dp))

        PresetSelector(
            activePreset = state.activePreset,
            onSelect = onSelectPreset
        )

        Spacer(modifier = Modifier.height(16.dp))

        ControlSlidersCard(
            params = state.params,
            onChange = onUpdateParams
        )

        Spacer(modifier = Modifier.height(16.dp))

        AiModelCard(
            aiModel = state.aiModel,
            onImportOnnxClick = onImportOnnx,
            onResetDspClick = onResetDsp
        )

        Spacer(modifier = Modifier.height(16.dp))

        ShizukuRoutingCard(
            routing = state.routing,
            onConnectClick = onConnectShizuku,
            onDiagnoseClick = onRunDiagnostics,
            onRouteSelect = onSelectRoute
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Transparent Android 13/14 Note
        Text(
            text = "Note: On non-root Android 13/14, OS SELinux prevents third-party apps from injecting directly into another app's AudioRecord stream. Shizuku configures AppOps & routing diagnostics; for direct PUBG mic feed use a compatible USB/3.5mm loopback splitter, Bluetooth SCO, or hear-yourself monitor mode.",
            color = VoxColors.TextSecondary,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(VoxColors.CardSurface)
                .padding(12.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun QuickTogglesRow(
    fxEnabled: Boolean,
    monitorEnabled: Boolean,
    overlayVisible: Boolean,
    onToggleFx: (Boolean) -> Unit,
    onToggleMonitor: (Boolean) -> Unit,
    onToggleOverlay: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(VoxColors.CardSurface)
                .border(1.dp, VoxColors.Stroke, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Mic, null, tint = VoxColors.Pink, modifier = Modifier.size(16.dp))
                Switch(
                    checked = fxEnabled,
                    onCheckedChange = onToggleFx,
                    colors = SwitchDefaults.colors(checkedTrackColor = VoxColors.Pink)
                )
            }
            Text("Voice FX", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(if (fxEnabled) "Converted" else "Natural", color = VoxColors.TextSecondary, fontSize = 10.sp)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(VoxColors.CardSurface)
                .border(1.dp, VoxColors.Stroke, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Headphones, null, tint = VoxColors.Cyan, modifier = Modifier.size(16.dp))
                Switch(
                    checked = monitorEnabled,
                    onCheckedChange = onToggleMonitor,
                    colors = SwitchDefaults.colors(checkedTrackColor = VoxColors.Cyan)
                )
            }
            Text("Hear Self", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(if (monitorEnabled) "Monitoring" else "Muted", color = VoxColors.TextSecondary, fontSize = 10.sp)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(if (overlayVisible) Color(0xFF2D1B4E) else VoxColors.CardSurface)
                .border(
                    1.dp,
                    if (overlayVisible) VoxColors.Violet else VoxColors.Stroke,
                    RoundedCornerShape(16.dp)
                )
                .clickable { onToggleOverlay() }
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Rounded.Layers,
                null,
                tint = if (overlayVisible) Color.White else VoxColors.Violet,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (overlayVisible) "HUD ON" else "Float HUD",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (overlayVisible) "Tap hide" else "In-game",
                color = VoxColors.TextSecondary,
                fontSize = 10.sp
            )
        }
    }
}
