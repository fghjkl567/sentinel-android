package dev.sentinel.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

@Composable
internal fun RadioPerimeterScreen(
    state: RadioPerimeterUiState,
    detailedView: Boolean,
    onRefresh: () -> Unit,
    onOpenAirplaneSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenNfcSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    var selectedProfile by remember { mutableStateOf(PrivacyProfile.PRIVATE_MEETING) }
    var profileMenuOpen by remember { mutableStateOf(false) }
    val snapshot = state.snapshot
    val assessment = snapshot?.let { RadioPerimeterEvaluator.evaluate(it, isRussian, selectedProfile) }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CardHeadingRow(
                title = UiText.get(
                    context,
                    "Приватная встреча и радио-периметр",
                    "Private meeting & radio perimeter"
                ),
                helpTopicId = "radio"
            )
            Text(
                text = UiText.get(
                    context,
                    "Пассивный чек-лист радиоинтерфейсов (0 новых разрешений). Sentinel не меняет системные настройки скрытно — кнопки ниже открывают нужные панели Android.",
                    "Passive radio-interface checklist (zero extra permissions). Sentinel never toggles protected settings silently — the buttons below open Android system panels."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (state.refreshFailed) {
                Text(
                    text = UiText.get(
                        context,
                        "Не удалось обновить состояние радио-периметра.",
                        "Could not refresh radio perimeter state."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { profileMenuOpen = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(
                        UiText.get(
                            context,
                            "Профиль приватности: ${selectedProfile.label(true)} ▾",
                            "Privacy profile: ${selectedProfile.label(false)} ▾"
                        )
                    )
                }
                DropdownMenu(
                    expanded = profileMenuOpen,
                    onDismissRequest = { profileMenuOpen = false }
                ) {
                    for (profile in PrivacyProfile.entries) {
                        DropdownMenuItem(
                            text = { Text(profile.label(isRussian)) },
                            onClick = {
                                selectedProfile = profile
                                profileMenuOpen = false
                            }
                        )
                    }
                }
            }
            Text(
                text = selectedProfile.targetDescription(isRussian),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (assessment != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = assessment.summary,
                            color = if (assessment.profileSatisfied) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = UiText.get(
                                context,
                                "Снимок отражает системные флаги ОС, а не физическое отсутствие радиоизлучения модема или сторонних устройств в комнате.",
                                "This reflects Android OS radio flags, not physical RF silence from the baseband or other devices in the room."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                val visibleItems = if (detailedView) {
                    assessment.items
                } else {
                    assessment.items.filter { it.status != RadioPerimeterStatus.QUIET }
                        .ifEmpty { assessment.items.take(2) }
                }
                for (item in visibleItems) {
                    val badge = when (item.status) {
                        RadioPerimeterStatus.QUIET -> UiText.get(context, "[Тихо]", "[Quiet]")
                        RadioPerimeterStatus.ACTIVE -> UiText.get(context, "[Активен]", "[Active]")
                        RadioPerimeterStatus.UNAVAILABLE -> UiText.get(context, "[Н/Д]", "[N/A]")
                    }
                    Text(
                        text = "$badge ${item.title}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (item.status == RadioPerimeterStatus.ACTIVE && item.requiredByProfile) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = item.controlBoundary.label(isRussian),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (detailedView || item.status == RadioPerimeterStatus.ACTIVE) {
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (detailedView && assessment.unavailableActionNotes.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                UiText.get(context, "Границы контроля Android", "Android capability boundaries"),
                                style = MaterialTheme.typography.labelLarge
                            )
                            for (note in assessment.unavailableActionNotes) {
                                Text(note, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onRefresh,
                enabled = !state.isRefreshing,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Обновить радио-периметр", "Refresh radio perimeter"))
            }
            OutlinedButton(
                onClick = onOpenAirplaneSettings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Открыть настройки режима полёта", "Open airplane mode settings"))
            }
            OutlinedButton(
                onClick = onOpenWifiSettings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Открыть настройки Wi-Fi", "Open Wi-Fi settings"))
            }
            OutlinedButton(
                onClick = onOpenBluetoothSettings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Открыть настройки Bluetooth", "Open Bluetooth settings"))
            }
            if (snapshot?.nfcHardwarePresent != false) {
                OutlinedButton(
                    onClick = onOpenNfcSettings,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Открыть настройки NFC", "Open NFC settings"))
                }
            }
            OutlinedButton(
                onClick = onOpenLocationSettings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Открыть настройки геолокации", "Open location settings"))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun RadioPerimeterQuietLightPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        RadioPerimeterScreen(
            state = RadioPerimeterUiState(
                snapshot = RadioPerimeterSnapshot(
                    airplaneModeOn = true,
                    wifiEnabled = false,
                    bluetoothEnabled = false,
                    nfcEnabled = false,
                    locationEnabled = false
                )
            ),
            detailedView = true,
            onRefresh = {},
            onOpenAirplaneSettings = {},
            onOpenWifiSettings = {},
            onOpenBluetoothSettings = {},
            onOpenNfcSettings = {},
            onOpenLocationSettings = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun RadioPerimeterActiveDarkPreview() {
    MaterialTheme(colorScheme = sentinelDark) {
        RadioPerimeterScreen(
            state = RadioPerimeterUiState(
                snapshot = RadioPerimeterSnapshot(
                    airplaneModeOn = false,
                    wifiEnabled = true,
                    bluetoothEnabled = true,
                    nfcEnabled = true,
                    locationEnabled = true
                )
            ),
            detailedView = false,
            onRefresh = {},
            onOpenAirplaneSettings = {},
            onOpenWifiSettings = {},
            onOpenBluetoothSettings = {},
            onOpenNfcSettings = {},
            onOpenLocationSettings = {}
        )
    }
}
