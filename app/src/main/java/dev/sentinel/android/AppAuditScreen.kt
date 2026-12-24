package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Dedicated toggleable module (#12) for offline contextual permission-combination auditing
 * (Data Collection x External Exfiltration Channels). Zero root, zero cloud uploads.
 */
@Composable
internal fun AppAuditScreen(
    report: AppPermissionAuditReport,
    detailedView: Boolean,
    includeSystemApps: Boolean,
    trustedAppCount: Int,
    onRefresh: () -> Unit,
    onToggleIncludeSystemApps: (Boolean) -> Unit,
    onOpenAppPermissions: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onTrustApp: (String) -> Unit,
    onClearTrustedApps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    var filterMode by remember { mutableStateOf(AppAuditFilterMode.ALL) }
    var sortMode by remember { mutableStateOf(AppAuditSortMode.BY_RISK) }
    var selectedFinding by remember { mutableStateOf<AppPermissionAuditFinding?>(null) }

    val visibleList = remember(report, filterMode, sortMode) {
        report.filtered(filterMode, sortMode)
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Аудит шпионских связок прав", "App spyware permission audit"),
                helpTopicId = "app_audit",
                trailing = {
                    StatusPill(
                        text = when {
                            report.criticalRiskCount > 0 -> UiText.get(context, "Крит: ${report.criticalRiskCount}", "Crit: ${report.criticalRiskCount}")
                            report.highRiskCount > 0 -> UiText.get(context, "Выс: ${report.highRiskCount}", "High: ${report.highRiskCount}")
                            else -> UiText.get(context, "ОК · ${report.totalScanned}", "OK · ${report.totalScanned}")
                        },
                        tone = when {
                            report.criticalRiskCount > 0 || report.highRiskCount > 0 -> StatusTone.WARN
                            else -> StatusTone.OK
                        }
                    )
                }
            )

            Text(
                UiText.get(
                    context,
                    "Отдельный оффлайн-модуль: анализирует фактически выданные связки «Сбор данных × Канал передачи (Интернет / SMS / Bluetooth)». Нажмите на любое приложение для подробного разбора. Ограничение Android 11+: без QUERY_ALL_PACKAGES видны приложения с точкой входа в лаунчер (и системные пакеты, доступные ОС).",
                    "Dedicated offline module: analyzes actually GRANTED combinations of Data Collection x Exfiltration Channels (Internet / SMS / Bluetooth). Tap any app for a full breakdown. Android 11+ visibility limit: without QUERY_ALL_PACKAGES, launcher-visible apps (and OS-exposed packages) are audited."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        UiText.get(
                            context,
                            "Проверено: ${report.totalScanned} · Критических: ${report.criticalRiskCount} · Высоких: ${report.highRiskCount} · Средних: ${report.mediumRiskCount}",
                            "Scanned: ${report.totalScanned} · Critical: ${report.criticalRiskCount} · High: ${report.highRiskCount} · Medium: ${report.mediumRiskCount}"
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (report.elevatedRiskCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    Text(
                        UiText.get(
                            context,
                            "Показано по фильтру: ${visibleList.size} из ${report.findings.size}",
                            "Visible after filter: ${visibleList.size} of ${report.findings.size}"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SentinelDropdownButton(
                label = UiText.get(context, "Фильтр риска", "Risk filter"),
                options = AppAuditFilterMode.entries.map { it to it.label(isRussian) },
                selected = filterMode,
                onSelect = { filterMode = it }
            )

            SentinelDropdownButton(
                label = UiText.get(context, "Сортировка", "Sort by"),
                options = AppAuditSortMode.entries.map { it to it.label(isRussian) },
                selected = sortMode,
                onSelect = { sortMode = it }
            )

            RowSwitch(
                label = UiText.get(context, "Включая системные приложения", "Include system apps"),
                checked = includeSystemApps,
                onCheckedChange = onToggleIncludeSystemApps
            )

            Button(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Просканировать права приложений", "Scan installed app permissions"))
            }

            if (visibleList.isEmpty()) {
                Text(
                    UiText.get(
                        context,
                        "Приложений по текущему фильтру не найдено.",
                        "No apps match the current filter."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                val maxShow = if (detailedView) 25 else 8
                for (finding in visibleList.take(maxShow)) {
                    val isSevere = finding.riskLevel == AppPermissionRiskLevel.CRITICAL ||
                        finding.riskLevel == AppPermissionRiskLevel.HIGH
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { selectedFinding = finding },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isSevere) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        )
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    finding.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                StatusPill(
                                    text = "${riskBadge(finding.riskLevel, isRussian)} · ${finding.riskScore}",
                                    tone = if (isSevere) StatusTone.WARN else StatusTone.NEUTRAL
                                )
                            }
                            Text(
                                finding.reasons.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isSevere) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val matrixLine = buildString {
                                if (finding.collectors.isNotEmpty()) {
                                    append(UiText.get(context, "Сбор: ", "Collects: "))
                                    append(finding.collectors.joinToString(", "))
                                }
                                if (finding.exfiltrationChannels.isNotEmpty()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(UiText.get(context, "Канал: ", "Channel: "))
                                    append(finding.exfiltrationChannels.joinToString(", "))
                                }
                            }
                            if (matrixLine.isNotEmpty()) {
                                Text(
                                    matrixLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenAppPermissions(finding.packageName) },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Text(UiText.get(context, "Права →", "Settings →"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { onTrustApp(finding.packageName) },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Text(UiText.get(context, "Доверять", "Trust"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            if (trustedAppCount > 0) {
                OutlinedButton(
                    onClick = onClearTrustedApps,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                ) {
                    Text(
                        UiText.get(
                            context,
                            "Сбросить белый список доверенных ($trustedAppCount)",
                            "Reset trusted allowlist ($trustedAppCount)"
                        )
                    )
                }
            }
        }
    }

    val active = selectedFinding
    if (active != null) {
        AlertDialog(
            onDismissRequest = { selectedFinding = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(active.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        active.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        text = "${riskBadge(active.riskLevel, isRussian)} (${active.riskScore}/100)",
                        tone = if (active.riskLevel == AppPermissionRiskLevel.CRITICAL || active.riskLevel == AppPermissionRiskLevel.HIGH) {
                            StatusTone.WARN
                        } else StatusTone.NEUTRAL
                    )
                    Text(
                        UiText.get(context, "Почему отмечено:", "Why flagged:"),
                        style = MaterialTheme.typography.labelLarge
                    )
                    for (r in active.reasons) {
                        Text("• $r", style = MaterialTheme.typography.bodySmall)
                    }
                    if (active.collectors.isNotEmpty()) {
                        Text(
                            UiText.get(context, "Что собирает: ", "Data collected: ") + active.collectors.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        UiText.get(context, "Каналы передачи: ", "Exfiltration channels: ") +
                            if (active.exfiltrationChannels.isNotEmpty()) active.exfiltrationChannels.joinToString(", ")
                            else UiText.get(context, "не выданы (оффлайн)", "none granted (offline)"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(
                        onClick = {
                            selectedFinding = null
                            onOpenAppPermissions(active.packageName)
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text(UiText.get(context, "Отозвать права в Android →", "Revoke permissions in Android →"))
                    }
                    if (!active.isSystemApp) {
                        OutlinedButton(
                            onClick = {
                                selectedFinding = null
                                onUninstallApp(active.packageName)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text(UiText.get(context, "Удалить приложение (диалог ОС)", "Uninstall app (OS dialog)"))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onTrustApp(active.packageName)
                    selectedFinding = null
                }) {
                    Text(UiText.get(context, "Доверять", "Trust"))
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedFinding = null }) {
                    Text(UiText.get(context, "Закрыть", "Close"))
                }
            }
        )
    }
}

private fun riskBadge(level: AppPermissionRiskLevel, isRussian: Boolean): String = when (level) {
    AppPermissionRiskLevel.CRITICAL -> if (isRussian) "Критический" else "Critical"
    AppPermissionRiskLevel.HIGH -> if (isRussian) "Высокий" else "High"
    AppPermissionRiskLevel.MEDIUM -> if (isRussian) "Средний" else "Medium"
    AppPermissionRiskLevel.LOW -> if (isRussian) "Низкий" else "Low"
}
