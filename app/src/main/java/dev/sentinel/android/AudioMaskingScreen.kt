package dev.sentinel.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun AudioMaskingScreen(
    state: AudioMaskingUiState,
    onSelectProfile: (MaskingNoiseProfile) -> Unit,
    onCyclePreset: () -> Unit = {},
    onSelectPreset: (MaskingPreset) -> Unit = { _ -> onCyclePreset() },
    onLevelChanged: (Float) -> Unit,
    onToggleAdaptiveVolume: (Boolean) -> Unit = {},
    onAdaptiveMaxGainChanged: (Float) -> Unit = {},
    onNoiseMixChanged: (Float) -> Unit = {},
    onAddTracks: () -> Unit = {},
    onClearTracks: () -> Unit = {},
    onCyclePlaybackOrder: () -> Unit = {},
    onTogglePlayback: () -> Unit,
    onResetMasking: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val profileTitle = when (state.profile) {
        MaskingNoiseProfile.WHITE -> UiText.get(context, "Белый шум", "White noise")
        MaskingNoiseProfile.PINK -> UiText.get(context, "Розовый шум", "Pink noise")
        MaskingNoiseProfile.SPEECH_SHAPED -> UiText.get(context, "Речеподобный", "Speech-shaped")
    }
    val presetTitle = when (state.preset) {
        MaskingPreset.OFFICE_VOICE -> UiText.get(context, "Офис / разговор", "Office / voice")
        MaskingPreset.CAFE_AMBIENT -> UiText.get(context, "Кафе / фон", "Cafe ambient")
        MaskingPreset.SOFT_FOCUS -> UiText.get(context, "Мягкий фокус", "Soft focus")
        MaskingPreset.NIGHT_SOFT -> UiText.get(context, "Тихий ночной", "Soft night")
        MaskingPreset.CUSTOM -> UiText.get(context, "Пользовательский", "Custom")
    }
    val orderTitle = when (state.playbackOrder) {
        MaskingPlaybackOrder.SEQUENTIAL -> UiText.get(context, "По порядку", "Sequential")
        MaskingPlaybackOrder.REPEAT_ONE -> UiText.get(context, "Повтор одного", "Repeat one")
        MaskingPlaybackOrder.SHUFFLE -> UiText.get(context, "Случайно", "Shuffle")
    }
    val percent = (state.levelFraction * 100f).roundToInt()
    val noiseMixPercent = (state.noiseMixRatio * 100f).roundToInt()

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CardHeadingRow(
                title = UiText.get(context, "Акустическое маскирование (локально)", "Acoustic masking (local)"),
                helpTopicId = "masking"
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (state.isPlaying) {
                            UiText.get(context, "Активно · $profileTitle · $percent%", "Active · $profileTitle · $percent%")
                        } else {
                            UiText.get(context, "Остановлено · профиль: $profileTitle", "Stopped · profile: $profileTitle")
                        },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge
                    )
                    state.activeTrackName?.let { trackName ->
                        Text(
                            text = UiText.get(context, "Трек (SAF): $trackName", "Track (SAF): $trackName"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        text = state.status ?: UiText.get(
                            context,
                            "Локальный слышимый шум без записи с микрофона и без ультразвука (ADR-04). Не является гарантией защиты от диктофонов.",
                            "Local audible noise with no microphone recording and no ultrasonic output (ADR-04). Not a guarantee against recorders."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            var presetMenuOpen by remember { mutableStateOf(false) }
            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { presetMenuOpen = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Пресет: $presetTitle ▾", "Preset: $presetTitle ▾"))
                }
                DropdownMenu(
                    expanded = presetMenuOpen,
                    onDismissRequest = { presetMenuOpen = false }
                ) {
                    val options = listOf(
                        MaskingPreset.OFFICE_VOICE to UiText.get(context, "Офис / разговор · речевой 40%", "Office / voice · speech 40%"),
                        MaskingPreset.CAFE_AMBIENT to UiText.get(context, "Кафе / фон · розовый 35%", "Cafe ambient · pink 35%"),
                        MaskingPreset.SOFT_FOCUS to UiText.get(context, "Мягкий фокус · розовый 25%", "Soft focus · pink 25%"),
                        MaskingPreset.NIGHT_SOFT to UiText.get(context, "Тихий ночной · белый 18%", "Soft night · white 18%")
                    )
                    for ((preset, label) in options) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (state.preset == preset) "✓ $label" else label,
                                    color = if (state.preset == preset) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                presetMenuOpen = false
                                onSelectPreset(preset)
                            }
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onSelectProfile(MaskingNoiseProfile.SPEECH_SHAPED) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Речевой", "Speech"))
                }
                OutlinedButton(
                    onClick = { onSelectProfile(MaskingNoiseProfile.PINK) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Розовый", "Pink"))
                }
                OutlinedButton(
                    onClick = { onSelectProfile(MaskingNoiseProfile.WHITE) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Белый", "White"))
                }
            }
            Text(
                text = UiText.get(context, "Общий уровень: $percent% (безопасный предел 85%)", "Master level: $percent% (safe ceiling 85%)"),
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = state.levelFraction,
                onValueChange = onLevelChanged,
                valueRange = 0.10f..NoiseGenerator.MAX_SAFE_GAIN
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Адаптивная громкость маскировки под уровень речи",
                    "Adaptive masking volume (follows room speech level)"
                ),
                checked = state.adaptiveVolumeEnabled,
                onCheckedChange = onToggleAdaptiveVolume
            )
            if (state.adaptiveVolumeEnabled) {
                val minPct = (state.adaptiveMinGain * 100f).roundToInt()
                val maxPct = (state.adaptiveMaxGain * 100f).roundToInt()
                Text(
                    text = UiText.get(
                        context,
                        "Диапазон адаптации: $minPct% – $maxPct% (плавное усиление при речи, спад в паузах)",
                        "Adaptive range: $minPct% – $maxPct% (smooth rise on speech, gentle decay on pauses)"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Slider(
                    value = state.adaptiveMaxGain,
                    onValueChange = onAdaptiveMaxGainChanged,
                    valueRange = 0.25f..NoiseGenerator.MAX_SAFE_GAIN
                )
            }
            OutlinedButton(
                onClick = onAddTracks,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    UiText.get(
                        context,
                        "Добавить свои треки через SAF (${state.tracks.size})",
                        "Add audio tracks via SAF (${state.tracks.size})"
                    )
                )
            }
            if (state.tracks.isNotEmpty()) {
                Text(
                    text = UiText.get(
                        context,
                        "Смесь: шум $noiseMixPercent% / трек ${100 - noiseMixPercent}% (без копирования файлов)",
                        "Mix: noise $noiseMixPercent% / track ${100 - noiseMixPercent}% (SAF links, no file copies)"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = state.noiseMixRatio,
                    onValueChange = onNoiseMixChanged,
                    valueRange = 0f..1f
                )
                OutlinedButton(
                    onClick = onCyclePlaybackOrder,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Порядок треков: $orderTitle · изменить", "Track order: $orderTitle · change"))
                }
                OutlinedButton(
                    onClick = onClearTracks,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Очистить список треков", "Clear track list"))
                }
            }
            Button(
                onClick = onTogglePlayback,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    if (state.isPlaying) UiText.get(context, "Остановить маскирование", "Stop masking")
                    else UiText.get(context, "Запустить маскирование", "Start masking")
                )
            }
            OutlinedButton(
                onClick = onResetMasking,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить настройки маскирования", "Reset masking settings"))
            }
            Text(
                text = UiText.get(
                    context,
                    "Безопасность слуха: избегайте высокой громкости в наушниках и вблизи детей или домашних животных. При запуске захват микрофона автоматически останавливается.",
                    "Hearing safety: avoid high volume on headphones or near children and pets. Starting masking automatically stops microphone capture."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AudioMaskingScreenLightPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        AudioMaskingScreen(
            state = AudioMaskingUiState(isPlaying = true),
            onSelectProfile = {},
            onLevelChanged = {},
            onTogglePlayback = {}
        )
    }
}
