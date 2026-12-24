package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.sentinel.android.cell.CellVerificationResult

@Composable
internal fun CellularScreen(
    state: CellularUiState,
    detailedView: Boolean,
    openCellIdEnabled: Boolean = true,
    offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY,
    neighborSpoilerThreshold: Int? = StorageBudgetCatalog.DEFAULT_NEIGHBOR_SPOILER_THRESHOLD,
    onRequestPermissionOrRefresh: () -> Unit,
    onOpenCellIdKeyChanged: (String) -> Unit,
    onLookupOpenCellId: () -> Unit,
    onUnwiredLabsTokenChanged: (String) -> Unit = {},
    onVerifyHybrid: (Boolean) -> Unit = {},
    onImportCellDump: () -> Unit = {},
    onClearLocalCellCaches: () -> Unit = {},
    onOpenNetworkModeSettings: () -> Unit = {},
    onOpenApiKeySettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val observations = state.snapshot.cells
    val cellStatusText = state.cellStatus ?: UiText.get(context, "Сведения о сотовой сети ещё не запрошены")
    val openCellIdStatusText = state.openCellIdStatus ?: UiText.get(context, "Внешняя проверка выключена до явного запроса.")

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CardHeadingRow(
                    title = UiText.get(context, "Безопасность сотовой сети", "Cellular security"),
                    helpTopicId = "cellular"
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            UiText.get(context, "Локальные данные · без отправки в сеть", "Local data · stays on this device"),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            UiText.cellularReadout(context, state.permissionGranted, state.isReadingCells, observations),
                            style = if (observations.isEmpty()) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium
                        )
                        state.activeRegion?.let { region ->
                            Text(
                                UiText.get(
                                    context,
                                    "Регион: ${region.displayName(true)} · MCC ${region.mcc} · ITU-${region.ituRegion.number} · ${region.mainsHz} Гц",
                                    "Region: ${region.displayName(false)} · MCC ${region.mcc} · ITU-${region.ituRegion.number} · ${region.mainsHz} Hz"
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        state.baselineAssessment?.let { baseline ->
                            Text(
                                baseline.summary(isRussian),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (detailedView) {
                            val serving = state.snapshot.serving
                            val verifiedPoint = (state.hybridResult as? CellVerificationResult.Verified)?.let {
                                GeoPoint(it.latitude, it.longitude)
                            } ?: state.snapshot.result?.let { r ->
                                if (r.latitude != null && r.longitude != null) GeoPoint(r.latitude, r.longitude) else null
                            }
                            val locManager = context.getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
                            val gnssEnabled = runCatching {
                                locManager?.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) == true
                            }.getOrDefault(false)
                            val wifiManager = context.applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                            val wifiEnabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
                            val contextAssessment = LocationContextEvaluator.evaluate(
                                LocationContextInput(
                                    cellAvailable = serving != null,
                                    cellAgeSeconds = serving?.ageSeconds,
                                    cellTowerPoint = verifiedPoint,
                                    wifiEnabled = wifiEnabled,
                                    wifiVisibleNetworks = if (wifiEnabled) 1 else 0,
                                    gnssProviderEnabled = gnssEnabled
                                )
                            )
                            Text(contextAssessment.summary(isRussian), style = MaterialTheme.typography.bodySmall)
                        }
                        Text(cellStatusText, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(
                    UiText.get(context, "Снимок доступных serving/neighbor cell metadata. Никакого сканирования диапазонов и сетевой передачи данных."),
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = onRequestPermissionOrRefresh,
                    enabled = !state.isReadingCells,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(
                        if (state.permissionGranted) UiText.get(context, "Обновить сведения о сотах")
                        else UiText.get(context, "Разрешить доступ к параметрам соты")
                    )
                }
                Text(
                    UiText.get(context, "Android относит доступ к идентификаторам сот к разрешению точного местоположения. Sentinel не запрашивает GPS, не запускает сканирование и не отправляет эти данные наружу."),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = onOpenNetworkModeSettings,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    val modeText = state.snapshot.serving?.technology ?: UiText.get(context, "не определён", "unknown")
                    Text(
                        UiText.get(
                            context,
                            "Режим сети ($modeText) · настройки 2G/LTE/5G",
                            "Network mode ($modeText) · 2G/LTE/5G settings"
                        )
                    )
                }
                if (detailedView && state.timeline.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                UiText.get(
                                    context,
                                    "История изменений БС (${state.timeline.size})",
                                    "Serving-cell change timeline (${state.timeline.size})"
                                ),
                                style = MaterialTheme.typography.titleSmall
                            )
                            for (entry in state.timeline.takeLast(5).asReversed()) {
                                Text(entry.formatSummary(isRussian), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    val cipherAssessment = state.cipherAssessment
                    var cipherReferenceExpanded by remember(detailedView) { mutableStateOf(detailedView) }
                    val observedTimeLabel = remember(cipherAssessment.observedAtMs, isRussian) {
                        val ts = cipherAssessment.observedAtMs
                        if (ts != null && ts > 0L) {
                            java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(ts))
                        } else {
                            if (isRussian) "ещё не проверялось" else "not checked yet"
                        }
                    }
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                UiText.get(context, "Согласованный алгоритм шифрования", "Negotiated air-interface cipher"),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            HelpIconButton(topicId = "cellular_cipher", compact = true)
                        }
                        Text(
                            cipherAssessment.statusLabel(isRussian),
                            style = MaterialTheme.typography.bodyMedium,
                            color = when (cipherAssessment.status) {
                                CellularCipherAssessment.Status.UNENCRYPTED,
                                CellularCipherAssessment.Status.WEAK_LEGACY -> MaterialTheme.colorScheme.error
                                CellularCipherAssessment.Status.LEGACY_CIPHER -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                        cipherAssessment.algorithm?.takeIf { it.isNotBlank() }?.let { algorithm ->
                            Text(
                                UiText.get(context, "Алгоритм: $algorithm", "Algorithm: $algorithm"),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        Text(
                            UiText.get(
                                context,
                                "Доступность: ${cipherAssessment.availabilityLabel(true)}\nИсточник: ${cipherAssessment.sourceLabel(true)}\nВремя наблюдения: $observedTimeLabel" +
                                    (cipherAssessment.observedTechnology?.let { "\nТехнология снимка: $it (не определяет шифр)" } ?: ""),
                                "Availability: ${cipherAssessment.availabilityLabel(false)}\nSource: ${cipherAssessment.sourceLabel(false)}\nObserved at: $observedTimeLabel" +
                                    (cipherAssessment.observedTechnology?.let { "\nSnapshot RAT: $it (does not identify cipher)" } ?: "")
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            cipherAssessment.localizedExplanation(isRussian),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            CellularCipherAssessment.scopeDisclaimer(isRussian),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { cipherReferenceExpanded = !cipherReferenceExpanded },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(
                                if (cipherReferenceExpanded) {
                                    UiText.get(
                                        context,
                                        "Скрыть справку A5/0–A5/4 и слои шифрования ▲",
                                        "Hide A5/0–A5/4 & encryption layers reference ▲"
                                    )
                                } else {
                                    UiText.get(
                                        context,
                                        "Справка: A5/0–A5/4, 3G/4G/5G и E2EE ▼",
                                        "Reference: A5/0–A5/4, 3G/4G/5G & E2EE ▼"
                                    )
                                }
                            )
                        }
                        if (cipherReferenceExpanded) {
                            Text(
                                UiText.get(
                                    context,
                                    "Справка GSM (A5/0–A5/4) — это не результат измерения:",
                                    "GSM reference (A5/0–A5/4) — not a live measurement:"
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            val gsmRefs = remember(isRussian) { CellularCipherAssessment.gsmCipherReference(isRussian) }
                            for (ref in gsmRefs) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "${ref.code} · ${ref.securityLevel} (${ref.era})",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        Text(ref.summary, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            Text(
                                UiText.get(
                                    context,
                                    "Различие уровней защиты (GSM vs UMTS/LTE/5G vs E2EE):",
                                    "Distinct protection layers (GSM vs UMTS/LTE/5G vs E2EE):"
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            val layers = remember(isRussian) { CellularCipherAssessment.protectionLayers(isRussian) }
                            for (layer in layers) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(layer.layer, style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            "${layer.algorithms} · ${layer.scope}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(layer.note, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
                for (finding in state.findings) {
                    val severity = when (finding.severity) {
                        CellularRiskAnalyzer.Severity.INFO -> UiText.get(context, "Информация", "Info")
                        CellularRiskAnalyzer.Severity.LOW -> UiText.get(context, "Низкий", "Low")
                        CellularRiskAnalyzer.Severity.MODERATE -> UiText.get(context, "Умеренный риск", "Moderate risk")
                    }
                    val titleColor = when (finding.severity) {
                        CellularRiskAnalyzer.Severity.MODERATE -> MaterialTheme.colorScheme.error
                        CellularRiskAnalyzer.Severity.LOW -> MaterialTheme.colorScheme.tertiary
                        CellularRiskAnalyzer.Severity.INFO -> MaterialTheme.colorScheme.onSurface
                    }
                    Text("$severity: ${finding.title}", style = MaterialTheme.typography.labelLarge, color = titleColor)
                    Text(finding.explanation, style = MaterialTheme.typography.bodySmall)
                }
                val servingCells = remember(observations) { observations.filter { it.registered } }
                val neighborCells = remember(observations) { observations.filterNot { it.registered } }
                val shouldAutoCollapse = remember(neighborCells.size, neighborSpoilerThreshold) {
                    StorageLimitsConfig(neighborCellSpoilerThreshold = neighborSpoilerThreshold)
                        .shouldCollapseNeighbors(neighborCells.size)
                }
                var neighborsExpanded by remember(neighborCells.size, neighborSpoilerThreshold) {
                    mutableStateOf(!shouldAutoCollapse)
                }

                @Composable
                fun CellObservationRow(indexLabel: String, cell: CellularDiagnostics.CellObservation) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = if (cell.registered) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "$indexLabel · ${cell.technology}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                UiText.get(context, "Сигнал: ", "Signal: ") + DiagnosticsDisplay.signalLabel(cell.signalDbm, isRussian) +
                                    " · " + UiText.get(context, "возраст: ", "age: ") + DiagnosticsDisplay.observationAge(cell.ageSeconds, isRussian),
                                style = MaterialTheme.typography.bodySmall
                            )
                            RadioChannelDecoder.decode(cell.technology, cell.channelNumber, state.activeRegion?.ituRegion)?.let { decoded ->
                                Text(
                                    UiText.get(context, "Диапазон: ", "Band: ") + DiagnosticsDisplay.decodedChannel(decoded, isRussian),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (detailedView) {
                                Text(cell.identity, style = MaterialTheme.typography.bodySmall)
                                if (DiagnosticsDisplay.hasUnavailableField(cell.identity)) {
                                    Text(
                                        UiText.get(context, "«?» или N/A — значение недоступно в Android.", "'?' or N/A means the value is unavailable from Android."),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Text(
                                    UiText.get(context, "Время измерения: ", "Observation timestamp: ") + DiagnosticsDisplay.observationTime(cell.timestampNanos, isRussian),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                servingCells.forEachIndexed { idx, cell ->
                    CellObservationRow(
                        indexLabel = UiText.get(context, "Обслуживающая #${idx + 1}", "Serving #${idx + 1}"),
                        cell = cell
                    )
                }

                if (neighborCells.isNotEmpty()) {
                    val techBreakdown = neighborCells
                        .groupingBy { it.technology }
                        .eachCount()
                        .entries
                        .joinToString(" · ") { "${it.key} ×${it.value}" }
                    val bestSignal = neighborCells.mapNotNull { it.signalDbm }.maxOrNull()
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { neighborsExpanded = !neighborsExpanded }
                            .heightIn(min = 48.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Соседние соты (${neighborCells.size})",
                                        "Neighbor cells (${neighborCells.size})"
                                    ),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val bestPart = bestSignal?.let { " · max $it dBm" } ?: ""
                                Text(
                                    "$techBreakdown$bestPart",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = if (neighborsExpanded) UiText.get(context, "Скрыть", "Hide") else UiText.get(context, "Показать", "Show"),
                                tone = StatusTone.NEUTRAL
                            )
                        }
                    }
                    if (neighborsExpanded) {
                        neighborCells.forEachIndexed { idx, cell ->
                            CellObservationRow(
                                indexLabel = UiText.get(context, "Соседняя #${idx + 1}", "Neighbor #${idx + 1}"),
                                cell = cell
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            UiText.get(
                                context,
                                "Гибридная проверка БС (Offline-First · Room: ${state.cachedTowerCount})",
                                "Hybrid cell check (Offline-First · Room: ${state.cachedTowerCount})"
                            ),
                            style = MaterialTheme.typography.titleSmall
                        )
                        state.hybridStatus?.let { statusText ->
                            val isAlert = state.hybridResult is CellVerificationResult.Downgrade2GAlert ||
                                state.hybridResult is CellVerificationResult.UnknownSuspicious
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        if (detailedView && !offlineOnly) {
                            Text(
                                if (state.unwiredLabsToken.isNotBlank()) {
                                    UiText.get(context, "Токен Unwired Labs сохранён зашифрованно (AES-256-GCM / Keystore).", "Unwired Labs token stored encrypted (AES-256-GCM / Keystore).")
                                } else {
                                    UiText.get(context, "Резервный токен Unwired Labs можно задать в «Настройках».", "Optional Unwired Labs token can be configured in Settings.")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { onVerifyHybrid(!offlineOnly) },
                            enabled = !state.isReadingCells && !state.isVerifyingHybrid,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(
                                if (offlineOnly) {
                                    UiText.get(context, "Проверить соту в локальной базе Room", "Verify cell in local Room cache")
                                } else {
                                    UiText.get(context, "Проверить: Room → BeaconDB → Unwired Labs", "Verify: Room → BeaconDB → Unwired Labs")
                                }
                            )
                        }
                        OutlinedButton(
                            onClick = onImportCellDump,
                            enabled = !state.isImportingDump,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(UiText.get(context, "Импорт дампа OpenCelliD / MLS (CSV)", "Import OpenCelliD / MLS dump (CSV)"))
                        }
                        if (state.cachedTowerCount > 0 || state.trackedBaselineCount > 0) {
                            OutlinedButton(
                                onClick = onClearLocalCellCaches,
                                enabled = !state.isImportingDump && !state.isVerifyingHybrid,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Очистить кэш сот и базу знакомых БС (${state.trackedBaselineCount})",
                                        "Clear cell cache & familiar baseline (${state.trackedBaselineCount})"
                                    )
                                )
                            }
                        }
                        state.importStatus?.let { imp ->
                            Text(imp, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (openCellIdEnabled) {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardHeadingRow(
                        title = UiText.get(context, "OpenCellID · внешняя сверка"),
                        helpTopicId = "open_cell_id"
                    )
                    val ocidNotFound = state.snapshot.result?.notFoundInDatabase == true
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = if (ocidNotFound) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val boxFg = if (ocidNotFound) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                            Text(
                                if (ocidNotFound) {
                                    UiText.get(context, "Внимание · сота отсутствует в OpenCellID (фактор сомнительной БС)", "Warning · cell missing from OpenCellID (suspicious BS factor)")
                                } else {
                                    UiText.get(context, "Внешний сетевой запрос · по желанию", "External network request · optional")
                                },
                                color = boxFg,
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                UiText.openCellIdReadiness(context, state.snapshot.serving),
                                color = boxFg,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            UiText.openCellIdPayloadPreview(context, state.snapshot.serving)?.let { preview ->
                                Text(
                                    preview,
                                    color = boxFg,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                openCellIdStatusText,
                                color = boxFg,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            if (state.openCellIdKey.isNotBlank()) {
                                UiText.get(context, "API-ключ OpenCellID сохранён зашифрованно (AES-256-GCM / Keystore).", "OpenCellID API key stored encrypted (AES-256-GCM / Keystore).")
                            } else {
                                UiText.get(context, "API-ключ OpenCellID настраивается и хранится зашифрованно в «Настройки → API-ключи».", "OpenCellID API key is configured and stored encrypted in Settings → API keys.")
                            },
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenApiKeySettings,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            if (state.openCellIdKey.isNotBlank()) UiText.get(context, "Изменить API-ключ в Настройках", "Edit API key in Settings")
                            else UiText.get(context, "Задать API-ключ OpenCellID в Настройках", "Set OpenCellID API key in Settings")
                        )
                    }
                    state.snapshot.result?.let { result ->
                        if (result.latitude != null && result.longitude != null) {
                            Text(UiText.get(context, "Координаты из базы: ${result.latitude}, ${result.longitude}", "Database coordinates: ${result.latitude}, ${result.longitude}"))
                            Text(
                                UiText.get(
                                    context,
                                    "Оценочный радиус: ${DiagnosticsDisplay.optionalMeters(result.rangeMeters, true)} · наблюдений: ${DiagnosticsDisplay.optionalCount(result.samples, true)}",
                                    "Estimated range: ${DiagnosticsDisplay.optionalMeters(result.rangeMeters, false)} · samples: ${DiagnosticsDisplay.optionalCount(result.samples, false)}"
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                UiText.get(
                                    context,
                                    "Радиотехнология: ${DiagnosticsDisplay.optionalValue(result.radio, true)} · источник: ${if (result.fromCache) "кэш сеанса" else "сеть OpenCellID"}",
                                    "Radio technology: ${DiagnosticsDisplay.optionalValue(result.radio, false)} · source: ${if (result.fromCache) "session cache" else "OpenCellID network"}"
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Button(
                        onClick = onLookupOpenCellId,
                        enabled = !state.isReadingCells && !state.isLookingUpOpenCellId && state.openCellIdKey.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            if (state.isLookingUpOpenCellId) UiText.get(context, "Проверка…")
                            else UiText.get(context, "Сверить serving cell с OpenCellID")
                        )
                    }
                    Text(
                        UiText.get(context, "Не нужен для локальной диагностики. Только после нажатия отправляются MCC/MNC, TAC/LAC, Cell ID, тип сети и API-ключ в OpenCellID. GPS-координаты не отправляются. Ключ хранится зашифрованно в Android Keystore и выгружается из памяти при блокировке."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        UiText.get(context, "Источник данных: OpenCellID · CC BY-SA 4.0 · https://opencellid.org"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CellularScreenLightPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        CellularScreen(
            state = CellularUiState(),
            detailedView = false,
            onRequestPermissionOrRefresh = {},
            onOpenCellIdKeyChanged = {},
            onLookupOpenCellId = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CellularScreenDarkPreview() {
    MaterialTheme(colorScheme = sentinelDark) {
        CellularScreen(
            state = CellularUiState(permissionGranted = true),
            detailedView = true,
            onRequestPermissionOrRefresh = {},
            onOpenCellIdKeyChanged = {},
            onLookupOpenCellId = {}
        )
    }
}
