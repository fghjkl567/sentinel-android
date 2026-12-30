package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
internal fun JournalScreen(
    events: List<EventLogger.Event>,
    journalStatus: String?,
    pinBoundJournal: Boolean,
    journalPrefs: JournalPreferencesConfig = JournalPreferencesConfig.Defaults,
    exportStatus: String?,
    onSelectCategory: (JournalCategoryFilter) -> Unit,
    onOpenJournalSettings: () -> Unit = {},
    onExportReport: () -> Unit,
    onCopyReport: () -> Unit,
    onCopySingleEvent: (EventLogger.Event) -> Unit = {},
    onJumpToEventSection: (String) -> Unit = {},
    onShowEventOnMap: (MapPin) -> Unit = {},
    mapProvider: MapProvider = MapProvider.OPEN_STREET_MAP,
    onlineTilesEnabled: Boolean = !BuildConfig.OFFLINE_ONLY,
    onClearJournalEntries: () -> Unit = {},
    onResetJournalFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val stack = LocalDensity.current.fontScale > 1.3f
    val categoryFilter = journalPrefs.safeSelectedCategory
    val retentionWindow = journalPrefs.retentionWindow
    val nowMs = remember(events, retentionWindow) { System.currentTimeMillis() }

    val windowEvents = remember(events, journalPrefs, nowMs) {
        events.filter { event ->
            retentionWindow.includes(event.timestampMs, nowMs) &&
                journalPrefs.isCategoryVisible(event.category)
        }
    }
    val visibleCategories = remember(journalPrefs) { journalPrefs.visibleCategories() }
    val typeCounts = remember(windowEvents, visibleCategories) {
        visibleCategories.associateWith { filter ->
            windowEvents.count { event -> filter.matchesCategory(event.category) }
        }
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val categoryFiltered = remember(windowEvents, categoryFilter) {
        windowEvents.filter { event -> categoryFilter.matchesCategory(event.category) }
    }
    val filtered = remember(categoryFiltered, searchQuery) {
        if (searchQuery.isBlank()) {
            categoryFiltered
        } else {
            categoryFiltered.filter { event ->
                TabSearchEngine.matchesJournalEvent(event.category, event.message, searchQuery)
            }
        }
    }
    val formatter = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.US) }
    val utcFormatter = remember {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    var selectedEvent by remember { mutableStateOf<EventLogger.Event?>(null) }
    var confirmClearOpen by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CardHeadingRow(
                    title = UiText.get(context, "Зашифрованный журнал", "Encrypted journal"),
                    helpTopicId = "journal",
                    trailing = {
                        StatusPill(
                            text = if (pinBoundJournal) "AES + PIN" else "AES-256-GCM",
                            tone = if (pinBoundJournal) StatusTone.OK else StatusTone.NEUTRAL
                        )
                    }
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val hiddenCount = journalPrefs.safeHiddenCategories.size
                        val hiddenSuffix = if (hiddenCount > 0) {
                            UiText.get(context, " · скрыто типов: $hiddenCount", " · hidden types: $hiddenCount")
                        } else ""
                        Text(
                            UiText.get(
                                context,
                                "Показано: ${filtered.size} из ${events.size} · ${retentionWindow.label(true)}$hiddenSuffix",
                                "Showing: ${filtered.size} of ${events.size} · ${retentionWindow.label(false)}$hiddenSuffix"
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            journalStatus ?: UiText.get(
                                context,
                                "Нажмите на любую запись ниже для подробного разбора и карты. Фильтры запоминаются автоматически.",
                                "Tap any entry below for details & map. Filter choices are remembered automatically."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                TabSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = UiText.get(
                        context,
                        "Поиск по журналу: сота, УЗ, OpenCellID, VPN…",
                        "Search journal: cell, US, OpenCellID, VPN…"
                    )
                )

                if (journalPrefs.showFilterChipsInJournal) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (cat in visibleCategories) {
                            val selected = categoryFilter == cat
                            val count = typeCounts[cat] ?: 0
                            val chipLabel = if (count > 0 || cat == JournalCategoryFilter.ALL) {
                                "${cat.label(isRussian)} ($count)"
                            } else {
                                cat.label(isRussian)
                            }
                            if (selected) {
                                Button(onClick = { onSelectCategory(cat) }, modifier = Modifier.heightIn(min = 44.dp)) {
                                    Text(chipLabel)
                                }
                            } else {
                                OutlinedButton(onClick = { onSelectCategory(cat) }, modifier = Modifier.heightIn(min = 44.dp)) {
                                    Text(chipLabel)
                                }
                            }
                        }
                    }
                }

                if (stack) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = onExportReport, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)) {
                            Text(UiText.get(context, "Экспорт отчёта (SAF)", "Export report (SAF)"))
                        }
                        OutlinedButton(onClick = onCopyReport, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)) {
                            Text(UiText.get(context, "Копировать защищённо", "Sensitive copy"))
                        }
                        OutlinedButton(onClick = onOpenJournalSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)) {
                            Text(UiText.get(context, "Фильтры и настройки журнала →", "Journal filters & settings →"))
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                    ) {
                        Button(onClick = onExportReport, modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 46.dp)) {
                            Text(UiText.get(context, "Экспорт", "Export"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = onCopyReport, modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 46.dp)) {
                            Text(UiText.get(context, "Копия", "Copy"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = onOpenJournalSettings, modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 46.dp)) {
                            Text(UiText.get(context, "Фильтры", "Filters"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                exportStatus?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }

                val hasActiveFilters = searchQuery.isNotBlank() ||
                    categoryFilter != JournalCategoryFilter.ALL ||
                    retentionWindow != JournalRetentionWindow.ALL ||
                    journalPrefs.safeHiddenCategories.isNotEmpty()
                if (hasActiveFilters || events.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                    ) {
                        if (hasActiveFilters) {
                            OutlinedButton(
                                onClick = {
                                    searchQuery = ""
                                    onResetJournalFilters()
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                            ) {
                                Text(UiText.get(context, "Сбросить фильтр", "Reset filter"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (events.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { confirmClearOpen = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                            ) {
                                Text(UiText.get(context, "Очистить (${events.size})", "Clear (${events.size})"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    if (searchQuery.isNotBlank()) {
                        UiText.get(
                            context,
                            "По запросу «${searchQuery.trim()}» записей в журнале не найдено.",
                            "No journal entries match \"${searchQuery.trim()}\"."
                        )
                    } else {
                        UiText.get(
                            context,
                            "Записей по выбранному фильтру пока нет. События диагностики, проверок и триггеров появятся здесь автоматически.",
                            "No entries match the current filter yet. Diagnostic, scan and trigger events will appear here automatically."
                        )
                    },
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            for (event in filtered.asReversed().take(journalPrefs.safeMaxVisibleEntries)) {
                val parsed = remember(event.message) { JournalEventContextCodec.parse(event.message) }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { selectedEvent = event },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val matchedType = JournalCategoryFilter.fromCategory(event.category)
                            val pillLabel = matchedType?.label(isRussian) ?: event.category
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = pillLabel,
                                    tone = when (event.category.uppercase(Locale.US)) {
                                        "BEACON", "TRIGGER", "CAMERA", "USB", "TAMPER" -> StatusTone.ALERT
                                        "CELL", "NETWORK" -> StatusTone.WARN
                                        "AUDIO", "SPECTRUM" -> StatusTone.OK
                                        else -> StatusTone.NEUTRAL
                                    }
                                )
                                if (parsed.hasLocation) {
                                    StatusPill(
                                        text = UiText.get(context, "Карта", "Map"),
                                        tone = StatusTone.OK
                                    )
                                }
                            }
                            Text(
                                text = formatter.format(Date(event.timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = parsed.cleanMessage,
                            style = MaterialTheme.typography.bodySmall
                        )
                        val metaLine = buildList {
                            parsed.geoPoint?.let { g ->
                                val acc = g.accuracyMeters?.let { " ±${it}м" } ?: ""
                                add("${g.formatCoordinates()}$acc")
                            }
                            parsed.cellRef?.let { c -> add(c.shortLabel()) }
                        }.joinToString(" · ")
                        if (metaLine.isNotEmpty()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = UiText.get(context, "Нажмите для подробностей →", "Tap for details →"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    selectedEvent?.let { ev ->
        val parsed = remember(ev.message) { JournalEventContextCodec.parse(ev.message) }
        val insight = remember(ev, parsed.cleanMessage, isRussian) {
            JournalEventInspector.inspect(ev.category, parsed.cleanMessage, isRussian)
        }
        val eventPin = remember(ev, parsed) {
            parsed.geoPoint?.let { geo ->
                MapPin(
                    id = "journal_ev_${ev.timestampMs}",
                    latitude = geo.latitude,
                    longitude = geo.longitude,
                    accuracyMeters = geo.accuracyMeters,
                    kind = MapPinKind.USER_ANNOTATION,
                    label = "[${ev.category}] ${parsed.cleanMessage.take(64)}",
                    timestampMs = ev.timestampMs,
                    towerRisk = when (ev.category.uppercase(Locale.US)) {
                        "BEACON", "TRIGGER", "CAMERA", "USB", "TAMPER", "CELL" -> MapTowerRisk.SUSPICIOUS_DANGEROUS
                        else -> MapTowerRisk.NONE
                    }
                )
            }
        }
        AlertDialog(
            onDismissRequest = { selectedEvent = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(text = ev.category, tone = StatusTone.OK)
                    Text(insight.title, style = MaterialTheme.typography.titleMedium)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        UiText.get(
                            context,
                            "Когда: ${formatter.format(Date(ev.timestampMs))} (${utcFormatter.format(Date(ev.timestampMs))})",
                            "When: ${formatter.format(Date(ev.timestampMs))} (${utcFormatter.format(Date(ev.timestampMs))})"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = UiText.get(context, "Что зафиксировано", "What was observed"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = parsed.cleanMessage,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                            )
                            parsed.acoustic?.let { ac ->
                                val parts = buildList {
                                    ac.frequencyHz?.let { f ->
                                        add(if (f >= 1000.0) String.format(Locale.US, "%.2f кГц", f / 1000.0) else "${f.toInt()} Гц")
                                    }
                                    ac.levelDbfs?.let { d -> add(String.format(Locale.US, "%.1f dBFS", d)) }
                                }
                                if (parts.isNotEmpty()) {
                                    Text(
                                        text = UiText.get(context, "Сигнал: ", "Signal: ") + parts.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            parsed.cellRef?.let { cell ->
                                Text(
                                    text = UiText.get(context, "Базовая станция: ", "Base station: ") + cell.shortLabel(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Where section: inline map preview + full map jump when geo context exists
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = UiText.get(context, "Где это произошло (карта и БС)", "Where it happened (map & cell)"),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            val geo = parsed.geoPoint
                            if (eventPin != null && geo != null) {
                                val accTxt = geo.accuracyMeters?.let { " (±${it} м)" } ?: ""
                                Text(
                                    text = "${geo.formatCoordinates()}$accTxt · ${geo.sourceLabel(isRussian)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                TacticalMapViewport(
                                    pins = listOf(eventPin),
                                    provider = mapProvider,
                                    safeTowerCount = 0,
                                    dangerousTowerCount = if (eventPin.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS) 1 else 0,
                                    onlineTilesEnabled = onlineTilesEnabled,
                                    zoom = 15,
                                    preferredTileSourceIdx = 0,
                                    compact = true
                                )
                                Button(
                                    onClick = {
                                        selectedEvent = null
                                        onShowEventOnMap(eventPin)
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                ) {
                                    Text(UiText.get(context, "Показать точку на карте Sentinel →", "Show point on Sentinel map →"))
                                }
                            } else {
                                Text(
                                    text = UiText.get(
                                        context,
                                        "В момент записи локальные координаты были недоступны (GPS/триангуляция не были активны). Чтобы новые события автоматически привязывались к карте, запросите разовую точку на карте или обновите базу БС.",
                                        "No local coordinates were available when this entry was logged (GPS/triangulation inactive). Request a single map fix or refresh cached cell towers so new events attach to the map."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = UiText.get(context, "Как это понимать: ", "What it means: ") + insight.explanation,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        UiText.get(context, "Что делать: ", "Recommended action: ") + insight.recommendation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedButton(
                        onClick = { onCopySingleEvent(ev) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text(UiText.get(context, "Копировать запись (EXTRA_IS_SENSITIVE)", "Copy entry (EXTRA_IS_SENSITIVE)"))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = insight.targetSection
                        selectedEvent = null
                        onJumpToEventSection(target)
                    }
                ) {
                    Text(UiText.get(context, "Открыть раздел →", "Open section →"))
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedEvent = null }) {
                    Text(UiText.get(context, "Закрыть", "Close"))
                }
            }
        )
    }

    if (confirmClearOpen) {
        AlertDialog(
            onDismissRequest = { confirmClearOpen = false },
            title = { Text(UiText.get(context, "Очистить журнал?", "Clear journal?")) },
            text = {
                Text(
                    UiText.get(
                        context,
                        "Будут удалены все ${events.size} записей журнала. Ключи шифрования Android Keystore и PIN-защита останутся нетронутыми.",
                        "All ${events.size} journal entries will be removed. Android Keystore keys and PIN protection remain intact."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearOpen = false
                        onClearJournalEntries()
                    }
                ) {
                    Text(UiText.get(context, "Очистить", "Clear"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearOpen = false }) {
                    Text(UiText.get(context, "Отмена", "Cancel"))
                }
            }
        )
    }
}
