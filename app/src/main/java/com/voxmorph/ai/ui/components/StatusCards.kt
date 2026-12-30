package com.voxmorph.ai.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voxmorph.ai.data.AiModelState
import com.voxmorph.ai.data.RouteMode
import com.voxmorph.ai.data.RoutingState
import com.voxmorph.ai.data.ShizukuStatus
import com.voxmorph.ai.ui.theme.VoxColors

@Composable
fun ShizukuRoutingCard(
    routing: RoutingState,
    onConnectClick: () -> Unit,
    onDiagnoseClick: () -> Unit,
    onRouteSelect: (RouteMode) -> Unit,
    modifier: Modifier = Modifier
) {
    var expandedLog by remember { mutableStateOf(false) }

    val (statusLabel, statusColor) = when (routing.shizukuStatus) {
        ShizukuStatus.CONNECTED -> "CONNECTED" to VoxColors.Emerald
        ShizukuStatus.CONNECTING -> "CONNECTING..." to VoxColors.Cyan
        ShizukuStatus.PERMISSION_REQUIRED -> "GRANT NEEDED" to VoxColors.Amber
        ShizukuStatus.NOT_RUNNING -> "NOT RUNNING" to VoxColors.Amber
        ShizukuStatus.NOT_INSTALLED -> "NOT INSTALLED" to VoxColors.Rose
        ShizukuStatus.ERROR -> "ERROR" to VoxColors.Rose
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(VoxColors.CardSurface)
            .border(1.dp, VoxColors.Stroke, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SHIZUKU AUDIO ROUTING",
                color = VoxColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusLabel,
                    color = statusColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (routing.pubgPackageDetected != null) {
                "PUBG detected: ${routing.pubgPackageDetected}"
            } else {
                "PUBG package not found (still ready for headset/BT routing)"
            },
            color = VoxColors.TextSecondary,
            fontSize = 11.sp
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RouteMode.entries.forEach { mode ->
                val active = mode == routing.routeMode
                Text(
                    text = mode.label,
                    color = if (active) Color.White else VoxColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) Color(0xFF2D1B4E) else VoxColors.CardSurfaceElevated)
                        .border(
                            1.dp,
                            if (active) VoxColors.Violet else Color.Transparent,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onRouteSelect(mode) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onConnectClick,
                colors = ButtonDefaults.buttonColors(containerColor = VoxColors.Violet),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (routing.shizukuStatus == ShizukuStatus.CONNECTED) "Rebind" else "Connect Shizuku",
                    fontSize = 12.sp
                )
            }
            OutlinedButton(
                onClick = {
                    onDiagnoseClick()
                    expandedLog = true
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(text = "Run Audit", fontSize = 12.sp, color = VoxColors.Cyan)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (expandedLog) "Hide Routing Diagnostics ▲" else "Show Routing Diagnostics ▼",
            color = VoxColors.TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.clickable { expandedLog = !expandedLog }
        )

        AnimatedVisibility(visible = expandedLog) {
            Text(
                text = routing.diagnosticLog,
                color = Color(0xFFCBD5E1),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0A0D14))
                    .padding(10.dp)
            )
        }
    }
}

@Composable
fun AiModelCard(
    aiModel: AiModelState,
    onImportOnnxClick: () -> Unit,
    onResetDspClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(VoxColors.CardSurface)
            .border(1.dp, VoxColors.Stroke, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "AI INFERENCE ENGINE (ONNX / NNAPI)",
                color = VoxColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
            if (aiModel.loaded) {
                Text(
                    text = "${"%.1f".format(aiModel.lastInferenceMs)} ms",
                    color = VoxColors.Emerald,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = aiModel.modelName,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = aiModel.executionProvider,
            color = VoxColors.Cyan,
            fontSize = 11.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = aiModel.statusMessage,
            color = VoxColors.TextSecondary,
            fontSize = 11.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onImportOnnxClick,
                colors = ButtonDefaults.buttonColors(containerColor = VoxColors.Pink),
                modifier = Modifier.weight(1f)
            ) {
                Text("Import .onnx Model", fontSize = 12.sp)
            }
            if (aiModel.loaded) {
                OutlinedButton(
                    onClick = onResetDspClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Use Fast DSP", fontSize = 12.sp, color = VoxColors.TextPrimary)
                }
            }
        }
    }
}
