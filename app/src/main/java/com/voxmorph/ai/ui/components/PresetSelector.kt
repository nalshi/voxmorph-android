package com.voxmorph.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voxmorph.ai.data.VoicePreset
import com.voxmorph.ai.ui.theme.VoxColors

@Composable
fun PresetSelector(
    activePreset: VoicePreset,
    onSelect: (VoicePreset) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "VOICE PRESETS",
            color = VoxColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(10.dp))

        val rows = VoicePreset.entries.chunked(2)
        rows.forEachIndexed { idx, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { preset ->
                    PresetTile(
                        preset = preset,
                        selected = preset == activePreset,
                        onClick = { onSelect(preset) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (idx != rows.lastIndex) {
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun PresetTile(
    preset: VoicePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgBrush = if (selected) {
        Brush.linearGradient(listOf(Color(0xFF3B1A4F), Color(0xFF1F1D3A)))
    } else {
        Brush.linearGradient(listOf(VoxColors.CardSurface, VoxColors.CardSurface))
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bgBrush)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) VoxColors.Pink else VoxColors.Stroke,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = preset.label,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = preset.subtitle,
            color = if (selected) Color(0xFFE2E8F0) else VoxColors.TextSecondary,
            fontSize = 11.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "+${"%.1f".format(preset.pitchSemitones)} st",
            color = if (selected) VoxColors.Cyan else VoxColors.Violet,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
