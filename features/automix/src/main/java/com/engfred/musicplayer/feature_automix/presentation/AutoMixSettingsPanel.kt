package com.engfred.musicplayer.feature_automix.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import com.engfred.musicplayer.feature_automix.domain.model.TrackMixCues
import kotlin.math.roundToInt

@Composable
fun AutoMixSettingsPanel(
    settings: AutoMixSettings,
    currentTrackTitle: String?,
    currentPositionMs: Long,
    currentCues: TrackMixCues?,
    onSettingsChange: (AutoMixSettings) -> Unit,
    onSetMixIn: () -> Unit,
    onSetMixOut: () -> Unit,
    onClearCues: () -> Unit,
    modifier: Modifier = Modifier
) {
    var transitionBeats by remember(settings.transitionBeats) {
        mutableFloatStateOf(settings.transitionBeats.toFloat())
    }
    var tempoAdjustment by remember(settings.maxTempoAdjustmentPercent) {
        mutableFloatStateOf(settings.maxTempoAdjustmentPercent.toFloat())
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto mix", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Analyze tracks on this device and blend compatible beats.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.enabled,
                onCheckedChange = { onSettingsChange(settings.copy(enabled = it)) }
            )
        }

        Text(
            "Target transition start: ${settings.startAtPercent}% of the current track",
            style = MaterialTheme.typography.bodyMedium
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(50, 70, 80, 90).forEach { percent ->
                FilterChip(
                    selected = settings.startAtPercent == percent,
                    onClick = { onSettingsChange(settings.copy(startAtPercent = percent)) },
                    label = { Text("$percent%") },
                    enabled = settings.enabled
                )
            }
        }

        Text(
            "Transition length: ${settings.transitionBeats / 4} bars (${settings.transitionBeats} beats)",
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = transitionBeats,
            onValueChange = { transitionBeats = it },
            onValueChangeFinished = {
                onSettingsChange(settings.copy(transitionBeats = transitionBeats.roundToInt()))
            },
            valueRange = 4f..64f,
            steps = 14,
            enabled = settings.enabled
        )

        Text(
            "Maximum tempo change: ${settings.maxTempoAdjustmentPercent}%",
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = tempoAdjustment,
            onValueChange = { tempoAdjustment = it },
            onValueChangeFinished = {
                onSettingsChange(settings.copy(maxTempoAdjustmentPercent = tempoAdjustment.roundToInt()))
            },
            valueRange = 0f..10f,
            steps = 9,
            enabled = settings.enabled
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Loudness leveling", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Reduce sudden volume jumps between songs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.normalizeLoudness,
                onCheckedChange = {
                    onSettingsChange(settings.copy(normalizeLoudness = it))
                },
                enabled = settings.enabled
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Track cue points", style = MaterialTheme.typography.titleSmall)
            if (currentTrackTitle == null) {
                Text(
                    "Start a track to set its mix-in and mix-out points.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Playing: $currentTrackTitle • ${formatTime(currentPositionMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "IN ${currentCues?.mixInMs?.let(::formatTime) ?: "Auto"}   ·   " +
                        "OUT ${currentCues?.mixOutMs?.let(::formatTime) ?: "Auto"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onSetMixIn, modifier = Modifier.weight(1f)) {
                        Text("Set IN here")
                    }
                    Button(onClick = onSetMixOut, modifier = Modifier.weight(1f)) {
                        Text("Set OUT here")
                    }
                }
                TextButton(onClick = onClearCues) {
                    Text("Reset this track to automatic cues")
                }
            }
        }
    }
}

private fun formatTime(positionMs: Long): String {
    val totalSeconds = (positionMs / 1_000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}
