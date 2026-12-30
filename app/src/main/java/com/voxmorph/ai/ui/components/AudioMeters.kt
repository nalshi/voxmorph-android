package com.voxmorph.ai.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voxmorph.ai.data.TelemetrySnapshot
import com.voxmorph.ai.ui.theme.VoxColors

@Composable
fun AudioMetersCard(
    telemetry: TelemetrySnapshot,
    isRunning: Boolean,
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
                text = "REAL-TIME TELEMETRY",
                color = VoxColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
            val backendBadge = when {
                !isRunning -> "STANDBY"
                telemetry.aiBridgeActive -> "ONNX + OBOE"
                telemetry.usingAAudio -> "AAudio LOW-LAT"
                else -> "OpenSL ES"
            }
            Text(
                text = backendBadge,
                color = if (isRunning) VoxColors.Cyan else VoxColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(VoxColors.CardSurfaceElevated)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        MeterBar(
            label = "MIC IN",
            dbValue = if (isRunning) telemetry.inputRmsDb else -60f,
            gradient = Brush.horizontalGradient(listOf(VoxColors.Cyan, VoxColors.Violet))
        )
        Spacer(modifier = Modifier.height(8.dp))
        MeterBar(
            label = "FX OUT",
            dbValue = if (isRunning) telemetry.outputRmsDb else -60f,
            gradient = Brush.horizontalGradient(listOf(VoxColors.Violet, VoxColors.Pink))
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricPill(
                label = "Latency",
                value = if (isRunning) "${"%.1f".format(telemetry.latencyMs)} ms" else "--",
                accent = if (telemetry.latencyMs in 0.1f..25f) VoxColors.Emerald else VoxColors.Amber
            )
            MetricPill(
                label = "F0 Pitch",
                value = if (isRunning && telemetry.detectedF0Hz > 50f) "${telemetry.detectedF0Hz.toInt()} Hz" else "--",
                accent = VoxColors.Pink
            )
            MetricPill(
                label = "XRuns",
                value = if (isRunning) telemetry.xrunCount.toString() else "0",
                accent = if (telemetry.xrunCount == 0) VoxColors.Emerald else VoxColors.Rose
            )
            MetricPill(
                label = "CPU Temp",
                value = telemetry.cpuTempCelsius?.let { "${it.toInt()}°C" } ?: "--",
                accent = VoxColors.Cyan
            )
        }
    }
}

@Composable
private fun MeterBar(
    label: String,
    dbValue: Float,
    gradient: Brush
) {
    val targetFraction = ((dbValue + 60f) / 60f).coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 85),
        label = label
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = VoxColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(end = 10.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF0E111A))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(gradient)
            )
        }
        Text(
            text = "${dbValue.toInt()} dB",
            color = VoxColors.TextPrimary,
            fontSize = 10.sp,
            modifier = Modifier.padding(start = 10.dp)
        )
    }
}

@Composable
private fun MetricPill(label: String, value: String, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, color = VoxColors.TextSecondary, fontSize = 10.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
