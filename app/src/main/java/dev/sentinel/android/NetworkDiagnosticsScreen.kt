package dev.sentinel.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun NetworkDiagnosticsScreen(
    state: NetworkDiagnosticsUiState,
    detailedView: Boolean,
    offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY,
    onRefreshLink: () -> Unit,
    onToggleDnsVpn: () -> Unit,
    onExportJson: () -> Unit,
    onExportPcap: () -> Unit,
    onCycleMaxEntries: () -> Unit,
    onClearLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val snap = state.snapshot

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Локальная диагностика сети и DNS", "Local network & DNS diagnostics"),
                helpTopicId = "network"
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (state.isVpnInspectorActive) {
                            UiText.get(
                                context,
                                "Локальный DNS-VPN активен · записей: ${state.entries.size} · доменов: ${state.uniqueDomainsCount}",
                                "Local DNS VPN active · entries: ${state.entries.size} · domains: ${state.uniqueDomainsCount}"
                            )
                        } else {
                            UiText.get(
                                context,
                                "Локальный DNS-VPN выключен · транспорт: ${snap?.activeTransport ?: "—"}",
                                "Local DNS VPN off · transport: ${snap?.activeTransport ?: "—"}"
                            )
                        },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge
                    )
                    snap?.let {
                        Text(
                            UiText.get(
                                context,
                                "Private DNS: ${it.privateDnsMode} · DNS: ${it.dnsServers.ifEmpty { listOf("—") }.joinToString()}",
                                "Private DNS: ${it.privateDnsMode} · DNS: ${it.dnsServers.ifEmpty { listOf("—") }.joinToString()}"
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    state.status?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            OutlinedButton(
                onClick = onRefreshLink,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Обновить состояние сети и DNS", "Refresh network & DNS status"))
            }
            if (!offlineOnly) {
                Button(
                    onClick = onToggleDnsVpn,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(
                        if (state.isVpnInspectorActive) {
                            UiText.get(context, "Остановить локальный DNS-инспектор (VPN)", "Stop local DNS inspector (VPN)")
                        } else {
                            UiText.get(context, "Запустить локальный DNS-инспектор (opt-in VPN)", "Start local DNS inspector (opt-in VPN)")
                        }
                    )
                }
            }
            if (state.entries.isNotEmpty()) {
                OutlinedButton(
                    onClick = onExportJson,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Экспорт метаданных в JSON (SAF)", "Export redacted metadata JSON (SAF)"))
                }
                OutlinedButton(
                    onClick = onExportPcap,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Экспорт метаданных в PCAP (SAF)", "Export redacted metadata PCAP (SAF)"))
                }
                OutlinedButton(
                    onClick = onClearLog,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Очистить журнал DNS-метаданных", "Clear DNS metadata log"))
                }
            }
            if (detailedView) {
                val capLabel = state.maxEntries?.toString() ?: UiText.get(context, "Без лимита", "Unlimited")
                OutlinedButton(
                    onClick = onCycleMaxEntries,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Лимит записей DNS: $capLabel · изменить", "DNS log limit: $capLabel · change"))
                }
                for (entry in state.entries.takeLast(8).asReversed()) {
                    val label = entry.dnsQueryName?.let { "$it (${entry.dnsRecordType ?: "DNS"})" }
                        ?: "${entry.protocol.name} :${entry.destinationPort}"
                    Text("$label · ${entry.byteLength} B", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                UiText.get(
                    context,
                    "Ограничения: анализируются только локальные DNS-заголовки с явного согласия Android VPN; содержимое трафика не расшифровывается. Запрос домена не доказывает, какое приложение или кто именно его инициировал.",
                    "Limitations: inspects local DNS headers only after explicit Android VPN consent; traffic payloads are never decrypted. A DNS query alone does not prove attribution or malicious intent."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NetworkDiagnosticsScreenPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        NetworkDiagnosticsScreen(
            state = NetworkDiagnosticsUiState(
                snapshot = NetworkLinkSnapshot("Wi-Fi", listOf("9.9.9.9"), "Automatic (DoT)", false, false)
            ),
            detailedView = true,
            onRefreshLink = {},
            onToggleDnsVpn = {},
            onExportJson = {},
            onExportPcap = {},
            onCycleMaxEntries = {},
            onClearLog = {}
        )
    }
}
