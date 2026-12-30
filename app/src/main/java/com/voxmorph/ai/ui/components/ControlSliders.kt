package com.voxmorph.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voxmorph.ai.data.AudioParameters
import com.voxmorph.ai.ui.theme.VoxColors

@Composable
fun ControlSlidersCard(
    params: AudioParameters,
    onChange: ((AudioParameters) -> AudioParameters) -> Unit,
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
        Text(
            text = "STUDIO DSP TUNING",
            color = VoxColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(12.dp))

        DspSlider(
            label = "Pitch Shift",
            value = params.pitchSemitones,
            valueText = "${if (params.pitchSemitones >= 0) "+" else ""}${"%.1f".format(params.pitchSemitones)} st",
            range = -6f..12f,
            accent = VoxColors.Pink,
            onValueChange = { v -> onChange { it.copy(pitchSemitones = v) } }
        )
        DspSlider(
            label = "Formant / Timbre Smoothness",
            value = params.formantSmoothness,
            valueText = "${(params.formantSmoothness * 100).toInt()}%",
            range = 0f..1f,
            accent = VoxColors.Violet,
            onValueChange = { v -> onChange { it.copy(formantSmoothness = v) } }
        )
        DspSlider(
            label = "Noise Suppression",
            value = params.noiseSuppression,
            valueText = "${(params.noiseSuppression * 100).toInt()}%",
            range = 0f..1f,
            accent = VoxColors.Cyan,
            onValueChange = { v -> onChange { it.copy(noiseSuppression = v) } }
        )
        DspSlider(
            label = "Mic Gain",
            value = params.micGainDb,
            valueText = "${if (params.micGainDb >= 0) "+" else ""}${"%.1f".format(params.micGainDb)} dB",
            range = -6f..12f,
            accent = VoxColors.Emerald,
            onValueChange = { v -> onChange { it.copy(micGainDb = v) } }
        )
        DspSlider(
            label = "Dry / Wet Mix",
            value = params.wetMix,
            valueText = "${(params.wetMix * 100).toInt()}%",
            range = 0f..1f,
            accent = VoxColors.Amber,
            onValueChange = { v -> onChange { it.copy(wetMix = v) } }
        )
    }
}

@Composable
private fun DspSlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, color = VoxColors.TextPrimary, fontSize = 13.sp)
            Text(
                text = valueText,
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = VoxColors.CardSurfaceElevated
            ),
            modifier = Modifier.height(34.dp)
        )
    }
}
