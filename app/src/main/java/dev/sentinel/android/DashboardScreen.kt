package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class DashboardTileItem(
    val id: String,
    val title: String,
    val metric: String,
    val subtitle: String,
    val tone: StatusTone,
    val targetTab: SentinelTab,
    val targetSection: String
)

@Composable
internal fun DashboardScreen(
    headingFocus: FocusRequester,
    moduleConfig: ModuleConfig,
    detailedView: Boolean,
    overviewHeaderStyle: OverviewHeaderStyle = OverviewHeaderStyle.TACTICAL_BAR,
    quickMaskingActive: Boolean = false,
    onlineTilesEnabled: Boolean = !BuildConfig.OFFLINE_ONLY,
    monitorRunning: Boolean = false,
    trafficLight: PrivacyTrafficLightStatus? = null,
    acousticState: AcousticUiState?,
    mapState: MapLayerUiState?,
    tiles: List<DashboardTileItem>,
    onToggleDetailed: () -> Unit,
    onOpenSettings: () -> Unit,
    activeProfileId: String? = null,
    autoProfileConfig: AutoProfileConfig = AutoProfileConfig.Defaults,
    customProfiles: List<AppEnvironmentProfile> = emptyList(),
    profileStatusHint: String? = null,
    onApplyProfile: (AppEnvironmentProfile) -> Unit = {},
    onToggleAutoProfile: (Boolean) -> Unit = {},
    onPauseAutoProfile1h: () -> Unit = {},
    onResumeAutoProfile: () -> Unit = {},
    onSelectAutoDefenseLevel: (AutoTriggerDefenseLevel) -> Unit = {},
    onCycleAutoDefenseLevel: () -> Unit = {},
    onToggleQuickMasking: () -> Unit = {},
    onCalibrateAutoProfileNow: () -> Unit = {},
    onOpenProfileSettings: () -> Unit = onOpenSettings,
    onOpenPrivacyDashboard: () -> Unit = {},
    onOpenAppAudit: () -> Unit = {},
    onAcousticPrimaryAction: () -> Unit,
    onOpenAcousticTab: () -> Unit,
    onOpenSpectrumJournal: () -> Unit = {},
    onMapRequestFix: () -> Unit,
    onMapLoadRoom: () -> Unit,
    onOpenMapTab: () -> Unit,
    onTileClick: (DashboardTileItem) -> Unit,
    cardOrder: List<String> = ReorderableTab.OVERVIEW.defaultCardIds(),
    showInlineReorderButtons: Boolean = false,
    onMoveCardUp: (String) -> Unit = {},
    onMoveCardDown: (String) -> Unit = {},
    movableTargetsForCard: (String) -> List<ReorderableTab> = { emptyList() },
    onMoveCardToTab: (String, ReorderableTab) -> Unit = { _, _ -> },
    isCardCollapsed: (String) -> Boolean = { false },
    onToggleCardCollapsed: (String) -> Unit = {},
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    otherTabSearchHits: List<CrossTabSearchHit> = emptyList(),
    onSelectOtherTabHit: (CrossTabSearchHit) -> Unit = {},
    extraCardVisible: (String) -> Boolean = { false },
    extraCardContent: @Composable (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val stackLayout = LocalDensity.current.fontScale > 1.3f

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Modern Hero Header
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SentinelHeading(Modifier.focusRequester(headingFocus).focusable())
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (overviewHeaderStyle != OverviewHeaderStyle.COMPACT_ROW) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (detailedView) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    1.dp,
                                    if (detailedView) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable(onClick = onToggleDetailed)
                            ) {
                                Text(
                                    text = if (detailedView) UiText.get(context, "Подробно", "Detailed")
                                    else UiText.get(context, "Кратко", "Brief"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (detailedView) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        StatusPill(
                            text = "${moduleConfig.activeCount}/${moduleConfig.totalCount}",
                            tone = if (moduleConfig.anyEnabled) StatusTone.OK else StatusTone.NEUTRAL
                        )
                    }
                }
                Text(
                    UiText.get(
                        context,
                        "v${BuildConfig.VERSION_NAME} · Локальная защита приватности",
                        "v${BuildConfig.VERSION_NAME} · Local privacy shield"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Quick Environment & Auto-Profile control bar right at top of Overview
                val allProfiles = remember(customProfiles) {
                    AppEnvironmentProfileCatalog.builtIns + customProfiles
                }
                val currentProfile = allProfiles.firstOrNull { it.id == activeProfileId }
                var profileMenuOpen by remember { mutableStateOf(false) }
                val shortProfileName = when (currentProfile?.id) {
                    AppEnvironmentProfileCatalog.INDOOR.id -> if (isRussian) "Дома" else "Home"
                    AppEnvironmentProfileCatalog.OUTDOOR.id -> if (isRussian) "Улица" else "Outdoors"
                    AppEnvironmentProfileCatalog.OFFICE.id -> if (isRussian) "Офис" else "Office"
                    AppEnvironmentProfileCatalog.TRAVEL.id -> if (isRussian) "Дорога" else "Travel"
                    AppEnvironmentProfileCatalog.STEALTH.id -> if (isRussian) "Тишина" else "Stealth"
                    else -> currentProfile?.displayName(isRussian)
                }
                val nowMs = System.currentTimeMillis()
                val autoPaused = autoProfileConfig.enabled && autoProfileConfig.isPaused(nowMs)
                val pauseRemainMin = autoProfileConfig.remainingPauseMinutes(nowMs)
                val activeProfileLabel = when {
                    overviewHeaderStyle == OverviewHeaderStyle.COMPACT_ROW -> when {
                        autoPaused -> UiText.get(context, "Пауза", "Paused")
                        autoProfileConfig.enabled -> UiText.get(context, "Авто", "Auto")
                        shortProfileName != null -> shortProfileName
                        else -> UiText.get(context, "Профиль", "Profile")
                    }
                    autoPaused ->
                        UiText.get(context, "Авто · пауза ${pauseRemainMin}м", "Auto · paused ${pauseRemainMin}m")
                    autoProfileConfig.enabled && shortProfileName != null ->
                        UiText.get(context, "Авто · $shortProfileName", "Auto · $shortProfileName")
                    autoProfileConfig.enabled ->
                        UiText.get(context, "Авто-профиль", "Auto profile")
                    shortProfileName != null ->
                        UiText.get(context, "Профиль: $shortProfileName", "Profile: $shortProfileName")
                    else ->
                        UiText.get(context, "Профиль", "Profile")
                }

                @Composable
                fun ProfileDropdownBox(modifier: Modifier) {
                    Box(modifier = modifier) {
                        OutlinedButton(
                            onClick = { profileMenuOpen = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                        ) {
                            Text(
                                text = "$activeProfileLabel ▾",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(
                            expanded = profileMenuOpen,
                            onDismissRequest = { profileMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (autoProfileConfig.enabled) {
                                            UiText.get(context, "✓ Авто-профиль (выключить)", "✓ Auto profile (turn off)")
                                        } else {
                                            UiText.get(context, "Авто-профиль (умная подстройка)", "Auto profile (smart adapt)")
                                        },
                                        color = if (autoProfileConfig.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    profileMenuOpen = false
                                    onToggleAutoProfile(!autoProfileConfig.enabled)
                                }
                            )
                            if (autoProfileConfig.enabled) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (autoPaused) {
                                                UiText.get(context, "▶ Снять паузу Авто (ост. $pauseRemainMin мин)", "▶ Resume Auto ($pauseRemainMin min left)")
                                            } else {
                                                UiText.get(context, "⏸ Пауза Авто-профиля на 1 час", "⏸ Pause Auto profile for 1h")
                                            },
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        profileMenuOpen = false
                                        if (autoPaused) onResumeAutoProfile() else onPauseAutoProfile1h()
                                    }
                                )
                            }
                            val maxShieldOn = autoProfileConfig.enabled &&
                                autoProfileConfig.autoAdaptTriggers &&
                                autoProfileConfig.defenseLevel == AutoTriggerDefenseLevel.MAX_SHIELD
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (maxShieldOn) {
                                            UiText.get(context, "✓ Авто · Максимальный щит (триггеры)", "✓ Auto · Max Shield (triggers)")
                                        } else {
                                            UiText.get(context, "Авто · Максимальный щит (все триггеры)", "Auto · Max Shield (all triggers)")
                                        },
                                        color = if (maxShieldOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    profileMenuOpen = false
                                    onSelectAutoDefenseLevel(AutoTriggerDefenseLevel.MAX_SHIELD)
                                }
                            )
                            for (p in allProfiles) {
                                val selected = !autoProfileConfig.enabled && p.id == activeProfileId
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (selected) "✓ ${p.displayName(isRussian)}" else p.displayName(isRussian),
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        profileMenuOpen = false
                                        if (autoProfileConfig.enabled) onToggleAutoProfile(false)
                                        onApplyProfile(p)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        UiText.get(context, "Настроить профили и калибровку →", "Configure profiles & calibration →"),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    profileMenuOpen = false
                                    onOpenProfileSettings()
                                }
                            )
                        }
                    }
                }

                when (overviewHeaderStyle) {
                    OverviewHeaderStyle.COMPACT_ROW -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProfileDropdownBox(Modifier.weight(1f))
                            OutlinedButton(
                                onClick = onToggleDetailed,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(0.95f).heightIn(min = 46.dp)
                            ) {
                                Text(
                                    if (detailedView) UiText.get(context, "Подробно", "Detailed")
                                    else UiText.get(context, "Кратко", "Brief"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = onCalibrateAutoProfileNow,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(0.95f).heightIn(min = 46.dp)
                            ) {
                                Text(
                                    UiText.get(context, "Калибр.", "Adapt"),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    OverviewHeaderStyle.MINIMAL -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProfileDropdownBox(Modifier.weight(1f))
                            Button(
                                onClick = onCalibrateAutoProfileNow,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 46.dp)
                            ) {
                                Text(
                                    UiText.get(context, "Калибр.", "Adapt"),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    OverviewHeaderStyle.TACTICAL_BAR -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProfileDropdownBox(Modifier.weight(1f))
                            Button(
                                onClick = onCalibrateAutoProfileNow,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 46.dp)
                            ) {
                                Text(
                                    UiText.get(context, "Калибр.", "Adapt"),
                                    maxLines = 1
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val shieldActive = autoProfileConfig.enabled && autoProfileConfig.autoAdaptTriggers
                            val shieldText = if (shieldActive) {
                                UiText.get(
                                    context,
                                    "Щит: ${autoProfileConfig.defenseLevel.shortLabel(true)}",
                                    "Shield: ${autoProfileConfig.defenseLevel.shortLabel(false)}"
                                )
                            } else {
                                UiText.get(context, "Щит: Ручной", "Shield: Manual")
                            }
                            OutlinedButton(
                                onClick = onCycleAutoDefenseLevel,
                                border = BorderStroke(
                                    1.dp,
                                    if (shieldActive && autoProfileConfig.defenseLevel == AutoTriggerDefenseLevel.MAX_SHIELD)
                                        MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                            ) {
                                Text(
                                    text = shieldText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (quickMaskingActive) {
                                Button(
                                    onClick = onToggleQuickMasking,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                                ) {
                                    Text(
                                        UiText.get(context, "Стоп шум", "Stop noise"),
                                        maxLines = 1
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onToggleQuickMasking,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                                ) {
                                    Text(
                                        UiText.get(context, "Шум-защита", "Noise mask"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                if (!profileStatusHint.isNullOrBlank()) {
                    Text(
                        text = profileStatusHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        TabSearchBar(
            query = searchQuery,
            onQueryChange = onSearchQueryChange,
            placeholder = UiText.get(
                context,
                "Поиск по Обзору и разделам (УЗ, БС, карта, шум…)",
                "Search Overview & tabs (US, cell, map, noise…)"
            )
        )

        val filteredTiles = remember(tiles, searchQuery) {
            if (searchQuery.isBlank()) {
                tiles
            } else {
                tiles.filter { tile ->
                    TabSearchEngine.matchesText(searchQuery, tile.title, tile.metric, tile.subtitle, tile.id)
                }
            }
        }
        val tilesSearchHaystack = remember(tiles) {
            tiles.joinToString(" ") { "${it.title} ${it.metric} ${it.subtitle}" }
        }
        val allOverviewVisible = cardOrder.filter { id ->
            when (id) {
                "traffic_light" -> trafficLight != null
                "spectrum" -> moduleConfig.acousticEnabled && acousticState != null
                "map" -> moduleConfig.mapLayerEnabled && mapState != null
                "tiles" -> tiles.isNotEmpty()
                else -> extraCardVisible(id)
            }
        }
        val visibleCardIds = if (searchQuery.isBlank()) {
            allOverviewVisible
        } else {
            allOverviewVisible.filter { id ->
                val extra = when (id) {
                    "tiles" -> tilesSearchHaystack
                    "traffic_light" -> trafficLight?.let { "${it.title} ${it.summary} ${it.reasons.joinToString(" ")}" }.orEmpty()
                    else -> ""
                }
                TabSearchEngine.matchesCard(ReorderableTab.OVERVIEW, id, searchQuery, extra) ||
                    (id == "tiles" && filteredTiles.isNotEmpty())
            }
        }
        TabSearchFeedbackSection(
            query = searchQuery,
            currentTabHasMatches = visibleCardIds.isNotEmpty(),
            otherTabHits = otherTabSearchHits,
            onClearQuery = { onSearchQueryChange("") },
            onSelectOtherHit = onSelectOtherTabHit
        )
        visibleCardIds.forEachIndexed { idx, cardId ->
            ReorderableCardSlot(
                showControls = showInlineReorderButtons,
                title = CardOrderConfig.cardTitle(ReorderableTab.OVERVIEW, cardId, isRussian),
                canMoveUp = idx > 0,
                canMoveDown = idx < visibleCardIds.lastIndex,
                onMoveUp = { onMoveCardUp(cardId) },
                onMoveDown = { onMoveCardDown(cardId) },
                movableTargets = movableTargetsForCard(cardId),
                onMoveToTab = { dest -> onMoveCardToTab(cardId, dest) },
                isCollapsed = isCardCollapsed(cardId),
                onToggleCollapse = { onToggleCardCollapsed(cardId) }
            ) {
                when (cardId) {
                    "traffic_light" -> if (trafficLight != null) {
                        PrivacyTrafficLightCard(
                            status = trafficLight,
                            stackLayout = stackLayout,
                            onOpenPrivacyDashboard = onOpenPrivacyDashboard,
                            onOpenAppAudit = onOpenAppAudit
                        )
                    }
                    "spectrum" -> if (moduleConfig.acousticEnabled && acousticState != null) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            UiText.get(context, "Спектр и микрофон", "Spectrum & microphone"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f)
                        )
                        val statusText = when {
                            acousticState.micSilencedByOtherApp -> UiText.get(context, "Заглушён др. прил.", "Silenced by app")
                            monitorRunning -> UiText.get(context, "Фон · эфир", "Live · bg")
                            acousticState.isCapturing -> UiText.get(context, "В эфире", "Live")
                            acousticState.isMicHoldActive -> UiText.get(context, "Удержание", "Mic Hold")
                            acousticState.permissionGranted -> UiText.get(context, "Готов", "Ready")
                            else -> UiText.get(context, "Нет доступа", "No access")
                        }
                        StatusPill(
                            text = statusText,
                            tone = when {
                                acousticState.micSilencedByOtherApp -> StatusTone.ALERT
                                monitorRunning || acousticState.isCapturing -> StatusTone.OK
                                acousticState.isMicHoldActive -> StatusTone.WARN
                                else -> StatusTone.NEUTRAL
                            }
                        )
                        HelpIconButton(topicId = "spectrum", compact = true)
                        LocalCardCollapseToggle.current?.let { toggle ->
                            CardCollapseButton(collapsed = false, onClick = toggle, compact = true)
                        }
                    }

                    MiniSpectrumCanvas(
                        spectrum = acousticState.spectrum,
                        isCapturing = acousticState.isCapturing
                    )

                    val dbfsText = if (acousticState.dbfs != null) {
                        String.format(Locale.US, "%.1f dBFS", acousticState.dbfs) +
                            (acousticState.sampleRate?.let { " · ${it / 1000} ${if (isRussian) "кГц" else "kHz"}" } ?: "")
                    } else {
                        UiText.get(
                            context,
                            "Звук в памяти · аудиофайлы не пишутся",
                            "In-memory DSP · zero audio files written"
                        )
                    }
                    Text(
                        dbfsText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val recentHistory = acousticState.spectrumHistory.takeLast(4).asReversed()
                    val timeFmt = androidx.compose.runtime.remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    UiText.get(
                                        context,
                                        "История спектра (${acousticState.spectrumHistory.size})",
                                        "Spectrum history (${acousticState.spectrumHistory.size})"
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    if (monitorRunning) UiText.get(context, "Фон активен", "Bg active")
                                    else UiText.get(context, "В памяти + журнал", "RAM + journal"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (recentHistory.isEmpty()) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Снимки уровня и доминирующей частоты появятся автоматически сразу после активации микрофона.",
                                        "Level and peak-frequency snapshots appear automatically as soon as the microphone is active."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                for (item in recentHistory) {
                                    val ts = timeFmt.format(Date(item.timestampMs))
                                    val tag = when {
                                        item.maskingActive -> if (isRussian) " · Маскировка" else " · Masking"
                                        item.ultrasonicDetected -> if (isRussian) " · ВЧ/УЗ!" else " · HF/US!"
                                        else -> ""
                                    }
                                    Text(
                                        "$ts · ${item.formatDbfs()} · ${item.formatFrequency(isRussian)}$tag",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (item.maskingActive) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = when {
                                            item.maskingActive -> MaterialTheme.colorScheme.primary
                                            item.ultrasonicDetected -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenSpectrumJournal,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            ) {
                                Text(
                                    UiText.get(context, "История спектра в журнале →", "Spectrum history in journal →"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    val isLiveNow = monitorRunning || acousticState.isCapturing
                    if (stackLayout) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onAcousticPrimaryAction,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(
                                    when {
                                        isLiveNow -> UiText.get(context, "Остановить", "Stop")
                                        acousticState.permissionGranted -> UiText.get(context, "Запустить спектр", "Start spectrum")
                                        else -> UiText.get(context, "Разрешить микрофон", "Allow microphone")
                                    }
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenAcousticTab,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(UiText.get(context, "Открыть акустику", "Open acoustic"))
                            }
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                        ) {
                            Button(
                                onClick = onAcousticPrimaryAction,
                                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                            ) {
                                Text(
                                    when {
                                        isLiveNow -> UiText.get(context, "Стоп", "Stop")
                                        acousticState.permissionGranted -> UiText.get(context, "Замер", "Measure")
                                        else -> UiText.get(context, "Микрофон", "Allow mic")
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenAcousticTab,
                                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                            ) {
                                Text(
                                    UiText.get(context, "Спектр →", "Spectrum →"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
                    }
                    "map" -> if (moduleConfig.mapLayerEnabled && mapState != null) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            UiText.get(context, "Карта и базовые станции", "Map & base stations"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = if (mapState.dangerousTowerCount > 0) {
                                UiText.get(context, "Опасн: ${mapState.dangerousTowerCount}", "Alert: ${mapState.dangerousTowerCount}")
                            } else {
                                UiText.get(context, "БС: ${mapState.safeTowerCount}", "BS: ${mapState.safeTowerCount}")
                            },
                            tone = if (mapState.dangerousTowerCount > 0) StatusTone.ALERT else StatusTone.OK
                        )
                        HelpIconButton(topicId = "map", compact = true)
                        LocalCardCollapseToggle.current?.let { toggle ->
                            CardCollapseButton(collapsed = false, onClick = toggle, compact = true)
                        }
                    }

                    TacticalMapViewport(
                        pins = mapState.visiblePins,
                        provider = mapState.provider,
                        safeTowerCount = mapState.safeTowerCount,
                        dangerousTowerCount = mapState.dangerousTowerCount,
                        onlineTilesEnabled = onlineTilesEnabled,
                        compact = true
                    )

                    if (stackLayout) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onMapRequestFix,
                                enabled = !mapState.isRequestingFix,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(UiText.get(context, "Запросить координату", "Request fix"))
                            }
                            OutlinedButton(
                                onClick = onOpenMapTab,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(UiText.get(context, "Открыть карту и фильтры", "Open map & filters"))
                            }
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                        ) {
                            OutlinedButton(
                                onClick = onMapLoadRoom,
                                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                            ) {
                                Text(
                                    UiText.get(context, "БС из Room", "Room BS"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = onOpenMapTab,
                                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                            ) {
                                Text(
                                    UiText.get(context, "Карта →", "Map →"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
                    }
                    "tiles" -> {
                        val displayTiles = if (searchQuery.isBlank() || filteredTiles.isNotEmpty()) filteredTiles else tiles
                        if (displayTiles.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    UiText.get(context, "Инструменты и статусы", "Tools & live status"),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    HelpIconButton(topicId = "tiles", compact = true)
                                    LocalCardCollapseToggle.current?.let { toggle ->
                                        CardCollapseButton(collapsed = false, onClick = toggle, compact = true)
                                    }
                                }
                            }
                            if (stackLayout) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    for (tile in displayTiles) {
                                        BentoTile(
                                            title = tile.title,
                                            metric = tile.metric,
                                            subtitle = tile.subtitle,
                                            tone = tile.tone,
                                            helpTopicId = tile.id,
                                            onClick = { onTileClick(tile) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    for (row in displayTiles.chunked(2)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                                        ) {
                                            BentoTile(
                                                title = row[0].title,
                                                metric = row[0].metric,
                                                subtitle = row[0].subtitle,
                                                tone = row[0].tone,
                                                helpTopicId = row[0].id,
                                                onClick = { onTileClick(row[0]) },
                                                modifier = Modifier.weight(1f).fillMaxHeight()
                                            )
                                            if (row.size > 1) {
                                                BentoTile(
                                                    title = row[1].title,
                                                    metric = row[1].metric,
                                                    subtitle = row[1].subtitle,
                                                    tone = row[1].tone,
                                                    helpTopicId = row[1].id,
                                                    onClick = { onTileClick(row[1]) },
                                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                                )
                                            } else {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }
                    else -> extraCardContent(cardId)
                }
            }
        }
    }
}

@Composable
private fun MiniSpectrumCanvas(
    spectrum: List<Double>,
    isCapturing: Boolean
) {
    val context = LocalContext.current
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val barActive = MaterialTheme.colorScheme.primary
    val barIdle = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
    val desc = UiText.get(
        context,
        if (isCapturing) "Мини-спектр акустики активен" else "Мини-спектр акустики в режиме ожидания",
        if (isCapturing) "Acoustic mini spectrum active" else "Acoustic mini spectrum idle"
    )
    Surface(
        modifier = Modifier.fillMaxWidth().height(84.dp),
        shape = MaterialTheme.shapes.medium,
        color = bg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 10.dp, vertical = 10.dp).semantics { contentDescription = desc }) {
            val w = size.width
            val h = size.height
            drawLine(grid, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1f)
            drawLine(grid, Offset(0f, h), Offset(w, h), strokeWidth = 1f)
            val hasLive = spectrum.isNotEmpty()
            val count = (if (hasLive) spectrum.size else IDLE_MINI_SPECTRUM_BARS.size).coerceAtLeast(1)
            val gap = 6f
            val barWidth = ((w - gap * (count - 1)) / count).coerceAtLeast(4f)
            val color = if (isCapturing && hasLive) barActive else barIdle
            for (i in 0 until count) {
                val frac = if (hasLive) {
                    (((spectrum[i] + 96.0) / 96.0).toFloat()).coerceIn(0.08f, 1f)
                } else {
                    IDLE_MINI_SPECTRUM_BARS[i]
                }
                val bh = (h * frac).coerceAtLeast(6f)
                val x = i * (barWidth + gap)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, h - bh),
                    size = Size(barWidth, bh),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
        }
    }
}

private val IDLE_MINI_SPECTRUM_BARS = floatArrayOf(0.18f, 0.28f, 0.36f, 0.48f, 0.32f, 0.42f, 0.26f, 0.22f, 0.16f, 0.14f)

@Composable
private fun PrivacyTrafficLightCard(
    status: PrivacyTrafficLightStatus,
    stackLayout: Boolean,
    onOpenPrivacyDashboard: () -> Unit,
    onOpenAppAudit: () -> Unit
) {
    val context = LocalContext.current
    val greenColor = Color(0xFF22C55E)
    val amberColor = Color(0xFFF59E0B)
    val redColor = Color(0xFFEF4444)
    val dimAlpha = 0.20f

    val borderColor = when (status.level) {
        PrivacyTrafficLevel.RISK -> redColor.copy(alpha = 0.65f)
        PrivacyTrafficLevel.ATTENTION -> amberColor.copy(alpha = 0.55f)
        PrivacyTrafficLevel.CALM -> greenColor.copy(alpha = 0.45f)
    }
    val titleColor = when (status.level) {
        PrivacyTrafficLevel.RISK -> MaterialTheme.colorScheme.error
        PrivacyTrafficLevel.ATTENTION -> MaterialTheme.colorScheme.tertiary
        PrivacyTrafficLevel.CALM -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.2.dp, borderColor)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        UiText.get(context, "Светофор приватности", "Privacy traffic light"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        status.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = titleColor
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (status.level == PrivacyTrafficLevel.RISK) redColor else redColor.copy(alpha = dimAlpha))
                    )
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (status.level == PrivacyTrafficLevel.ATTENTION) amberColor else amberColor.copy(alpha = dimAlpha))
                    )
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (status.level == PrivacyTrafficLevel.CALM) greenColor else greenColor.copy(alpha = dimAlpha))
                    )
                    HelpIconButton(topicId = "traffic_light", compact = true)
                    LocalCardCollapseToggle.current?.let { toggle ->
                        CardCollapseButton(collapsed = false, onClick = toggle, compact = true)
                    }
                }
            }

            Text(
                status.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            for (reason in status.reasons) {
                Text(
                    "• $reason",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status.level == PrivacyTrafficLevel.RISK) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (stackLayout) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onOpenAppAudit,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text(UiText.get(context, "Аудит прав приложений", "App permission audit"))
                    }
                    OutlinedButton(
                        onClick = onOpenPrivacyDashboard,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text(UiText.get(context, "Privacy Dashboard Android", "Android Privacy Dashboard"))
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onOpenAppAudit,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) {
                        Text(
                            UiText.get(context, "Аудит прав", "App audit"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenPrivacyDashboard,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) {
                        Text(
                            UiText.get(context, "Privacy OS", "Privacy OS"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
