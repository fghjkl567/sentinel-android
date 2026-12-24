package dev.sentinel.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun WirelessAuditScreen(
    state: WirelessAuditUiState,
    detailedView: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val snapshot = state.snapshot

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Пассивный аудит Wi-Fi и BLE", "Passive Wi-Fi & BLE audit"),
                helpTopicId = "wireless"
            )
            Text(
                text = UiText.get(
                    context,
                    "Пассивный разбор шифрования Wi-Fi (WEP/WPA1/WPA2/WPA3, дубли SSID) и классификатор BLE-трекеров без скрытого фонового сканирования.",
                    "Passive Wi-Fi security review (WEP/WPA1/WPA2/WPA3, duplicate SSIDs) and BLE tracker classifier with no background scanning."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (state.refreshFailed) {
                Text(
                    text = UiText.get(context, "Не удалось обновить пассивный аудит Wi-Fi/BLE.", "Could not refresh passive Wi-Fi/BLE audit."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (snapshot != null) {
                val wifiEval = WifiSecurityEvaluator.evaluate(snapshot.wifiNetworks, isRussian)
                val bleEval = BleTrackerEvaluator.evaluate(snapshot.bleObservations, isRussian)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(wifiEval.summary, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        snapshot.wifiNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Text(bleEval.summary, style = MaterialTheme.typography.bodySmall)
                        snapshot.bleNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                for (finding in wifiEval.findings) {
                    Text(
                        text = finding.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (finding.isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    if (detailedView || finding.isWarning) {
                        Text(finding.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                for (finding in bleEval.trackerFindings) {
                    Text(
                        text = finding.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (finding.persistentNear) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    if (detailedView || finding.persistentNear) {
                        Text(finding.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Button(
                onClick = onRefresh,
                enabled = !state.isRefreshing,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Обновить пассивный снимок Wi-Fi / BLE", "Refresh passive Wi-Fi / BLE snapshot"))
            }
        }
    }
}
