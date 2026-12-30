package dev.sentinel.android

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class MapNearbyTowerItem(
    val isServing: Boolean,
    val technology: String,
    val mccMnc: String,
    val areaCode: Long?,
    val cellId: Long?,
    val physicalCellId: Int? = null,
    val signalDbm: Int?,
    val statusBadge: String,
    val isDangerous: Boolean,
    val isBlacklisted: Boolean,
    val coordsText: String? = null
)

@Composable
internal fun MapLayerScreen(
    state: MapLayerUiState,
    detailedView: Boolean,
    offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY,
    onlineTilesEnabled: Boolean = true,
    initialFocusMode: MapInitialFocusMode = MapInitialFocusMode.LAST_CELL_TOWER,
    onOpenMapFocusSettings: () -> Unit = {},
    autoScanEnabled: Boolean = true,
    autoScanIntervalSeconds: Int = 30,
    isScanningCells: Boolean = false,
    cellScanStatusNotice: String? = null,
    systemLocationDisabled: Boolean = false,
    onOpenLocationSettings: (() -> Unit)? = null,
    isLoadingNearbyAreaTowers: Boolean = false,
    nearbyAreaStatus: String? = null,
    onLoadNearbyAreaTowers: (() -> Unit)? = null,
    cachedRoomTowerCount: Int = 0,
    nearbyTowers: List<MapNearbyTowerItem> = emptyList(),
    onScanNearbyTowersNow: (() -> Unit)? = null,
    onOpenCellPolicySettings: (() -> Unit)? = null,
    onCycleProvider: () -> Unit,
    onSelectProvider: (MapProvider) -> Unit = { _ -> onCycleProvider() },
    onUserApiKeyChanged: (String) -> Unit,
    onCycleMaxAnnotations: () -> Unit,
    onToggleSafeTowers: (Boolean) -> Unit = {},
    onToggleDangerousTowers: (Boolean) -> Unit = {},
    onToggleUserAnnotations: (Boolean) -> Unit = {},
    onLoadRoomTowers: () -> Unit = {},
    onRequestSingleFix: () -> Unit,
    onAddAnnotation: () -> Unit,
    onImportGeoJson: () -> Unit,
    onExportGeoJson: () -> Unit,
    onOpenExternalMap: (String) -> Unit,
    onClearPins: () -> Unit,
    onResetMap: () -> Unit = onClearPins,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val stackButtons = LocalDensity.current.fontScale > 1.3f
    val allPins = state.allPins
    val visiblePins = state.visiblePins
    var zoom by remember(visiblePins.isNotEmpty()) {
        mutableIntStateOf(if (visiblePins.isNotEmpty()) MapTileMath.DEFAULT_ZOOM else 4)
    }
    var preferredTileSourceIdx by remember(state.provider) { mutableIntStateOf(0) }
    var panLatOffset by remember { mutableDoubleStateOf(0.0) }
    var panLonOffset by remember { mutableDoubleStateOf(0.0) }
    var selectedPinId by remember { mutableStateOf<String?>(null) }
    val selectedPin = remember(visiblePins, selectedPinId) {
        selectedPinId?.let { id -> visiblePins.firstOrNull { it.id == id } }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(if (isLandscape) 10.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 10.dp)
        ) {
            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = UiText.get(context, "Карта и базовые станции", "Map & base stations"),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(
                        text = state.provider.label(isRussian),
                        tone = if (state.dangerousTowerCount > 0) StatusTone.ALERT else StatusTone.OK
                    )
                }
            } else {
                CardHeadingRow(
                    title = UiText.get(context, "Карта и базовые станции", "Map & base stations"),
                    helpTopicId = "map",
                    trailing = {
                        StatusPill(
                            text = state.provider.label(isRussian),
                            tone = if (state.dangerousTowerCount > 0) StatusTone.ALERT else StatusTone.OK
                        )
                    }
                )
            }

            if (systemLocationDisabled) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = UiText.get(
                                context,
                                "Android скрывает список БС: выключено системное «Местоположение». GPS не нужен, но без этого тумблера ОС блокирует чтение модема.",
                                "Android hides base stations while system Location is off. GPS isn't needed, but Android blocks modem cell info until enabled."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (onOpenLocationSettings != null) {
                            OutlinedButton(
                                onClick = onOpenLocationSettings,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
                            ) {
                                Text(
                                    UiText.get(context, "Открыть «Местоположение» Android", "Open Android Location settings"),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }

            TacticalMapViewport(
                pins = visiblePins,
                provider = state.provider,
                safeTowerCount = state.safeTowerCount,
                dangerousTowerCount = state.dangerousTowerCount,
                onlineTilesEnabled = onlineTilesEnabled && !offlineOnly,
                initialFocusMode = initialFocusMode,
                zoom = zoom,
                preferredTileSourceIdx = preferredTileSourceIdx,
                compact = isLandscape,
                panLatOffset = panLatOffset,
                panLonOffset = panLonOffset,
                selectedPinId = selectedPin?.id,
                onPanDelta = { dLat, dLon ->
                    panLatOffset = (panLatOffset + dLat).coerceIn(-80.0, 80.0)
                    panLonOffset = (panLonOffset + dLon).coerceIn(-170.0, 170.0)
                },
                onResetPan = {
                    panLatOffset = 0.0
                    panLonOffset = 0.0
                },
                onZoomDelta = { delta ->
                    zoom = (zoom + delta).coerceIn(MapTileMath.MIN_ZOOM, MapTileMath.MAX_ZOOM)
                },
                onSelectPin = { pin ->
                    selectedPinId = pin?.id
                }
            )
            if (selectedPin != null) {
                val focusPinForDist = initialFocusMode.resolveFocusPin(visiblePins)
                val distMeters = if (focusPinForDist != null && focusPinForDist.id != selectedPin.id) {
                    CellTriangulationEngine.haversineMeters(
                        focusPinForDist.latitude,
                        focusPinForDist.longitude,
                        selectedPin.latitude,
                        selectedPin.longitude
                    ).takeIf { it.isFinite() }?.roundToInt()
                } else null
                val pinTone = when {
                    selectedPin.isEstimatedNeighbor -> StatusTone.NEUTRAL
                    selectedPin.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS -> StatusTone.ALERT
                    selectedPin.kind == MapPinKind.CELL_OBSERVATION -> StatusTone.OK
                    else -> StatusTone.NEUTRAL
                }
                val pinBadge = when {
                    selectedPin.isEstimatedNeighbor -> UiText.get(context, "PCI-радар", "PCI radar")
                    selectedPin.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS -> UiText.get(context, "Опасн./ЧС", "Alert/BL")
                    selectedPin.kind == MapPinKind.CELL_OBSERVATION -> UiText.get(context, "БС норм", "Safe BS")
                    selectedPin.kind == MapPinKind.CURRENT_LOCATION -> UiText.get(context, "Позиция", "Fix")
                    else -> UiText.get(context, "Заметка", "Note")
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(text = pinBadge, tone = pinTone)
                            OutlinedButton(
                                onClick = { selectedPinId = null },
                                modifier = Modifier.heightIn(min = 34.dp)
                            ) {
                                Text("✕", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Text(
                            text = selectedPin.label,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val metaLine = buildString {
                            append(String.format(Locale.US, "%.5f, %.5f", selectedPin.latitude, selectedPin.longitude))
                            selectedPin.accuracyMeters?.let { append(" · ±$it ${if (isRussian) "м" else "m"}") }
                            distMeters?.let {
                                val distStr = if (it >= 1000) {
                                    String.format(Locale.US, "%.1f %s", it / 1000.0, if (isRussian) "км" else "km")
                                } else {
                                    "$it ${if (isRussian) "м" else "m"}"
                                }
                                append(" · ~$distStr")
                            }
                        }
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!offlineOnly) {
                            OutlinedButton(
                                onClick = {
                                    onOpenExternalMap(state.provider.externalUrl(selectedPin.latitude, selectedPin.longitude))
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp)
                            ) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Открыть точку в ${state.provider.label(true)}",
                                        "Open pin in ${state.provider.label(false)}"
                                    ),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val focusedPin = initialFocusMode.resolveFocusPin(visiblePins)
                Text(
                    text = UiText.get(
                        context,
                        "Фокус: ${initialFocusMode.shortLabel(true)}" + (focusedPin?.let { " · ${it.label}" } ?: ""),
                        "Focus: ${initialFocusMode.shortLabel(false)}" + (focusedPin?.let { " · ${it.label}" } ?: "")
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onOpenMapFocusSettings,
                    modifier = Modifier.heightIn(min = 38.dp)
                ) {
                    Text(UiText.get(context, "Настроить", "Configure"), style = MaterialTheme.typography.labelMedium)
                }
            }

            // Map render engine controls: zoom & switch tile mirror / fallback
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { zoom = (zoom - 1).coerceAtLeast(MapTileMath.MIN_ZOOM) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("−")
                }
                OutlinedButton(
                    onClick = { zoom = (zoom + 1).coerceAtMost(MapTileMath.MAX_ZOOM) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("+")
                }
                if (!offlineOnly && onlineTilesEnabled) {
                    OutlinedButton(
                        onClick = { preferredTileSourceIdx = (preferredTileSourceIdx + 1) % 3 },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(context, "Резервный сервер тайлов", "Switch tile mirror"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            MapLegendRow()

            // Live Eagle-Security-style auto-scan & nearby base stations telemetry strip
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isScanningCells) {
                                UiText.get(context, "Автоскан БС: проверка…", "BS auto-scan: scanning…")
                            } else if (autoScanEnabled) {
                                UiText.get(context, "Автоскан БС: ВКЛ (${autoScanIntervalSeconds} с)", "BS auto-scan: ON (${autoScanIntervalSeconds}s)")
                            } else {
                                UiText.get(context, "Автоскан БС: ВЫКЛ", "BS auto-scan: OFF")
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (autoScanEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (onOpenCellPolicySettings != null) {
                            OutlinedButton(
                                onClick = onOpenCellPolicySettings,
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) {
                                Text(UiText.get(context, "Настройки БС", "BS settings"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Text(
                        text = UiText.get(
                            context,
                            "Видно рядом: ${nearbyTowers.size} · На карте норм: ${state.safeTowerCount} · Опасн./ЧС: ${state.dangerousTowerCount}" +
                                (if (state.estimatedNeighborCount > 0) " · PCI-соседи: ${state.estimatedNeighborCount}" else "") +
                                " · Room: $cachedRoomTowerCount",
                            "Nearby visible: ${nearbyTowers.size} · Safe on map: ${state.safeTowerCount} · Danger/BL: ${state.dangerousTowerCount}" +
                                (if (state.estimatedNeighborCount > 0) " · PCI radar: ${state.estimatedNeighborCount}" else "") +
                                " · Room: $cachedRoomTowerCount"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!systemLocationDisabled && !cellScanStatusNotice.isNullOrBlank() && nearbyTowers.isEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = cellScanStatusNotice,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (onScanNearbyTowersNow != null) {
                        OutlinedButton(
                            onClick = onScanNearbyTowersNow,
                            enabled = !isScanningCells,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                        ) {
                            Text(
                                if (isScanningCells) {
                                    UiText.get(context, "Обновление и проверка БС…", "Refreshing & verifying towers…")
                                } else {
                                    UiText.get(context, "↻ Обновить вышки рядом сейчас", "↻ Refresh nearby towers now")
                                }
                            )
                        }
                    }
                    if (!offlineOnly && onLoadNearbyAreaTowers != null) {
                        OutlinedButton(
                            onClick = onLoadNearbyAreaTowers,
                            enabled = !isLoadingNearbyAreaTowers,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                        ) {
                            Text(
                                if (isLoadingNearbyAreaTowers) {
                                    UiText.get(context, "Загрузка БС в радиусе (~1.7 км)…", "Loading nearby towers (~1.7 km)…")
                                } else {
                                    UiText.get(context, "↓ Загрузить БС вокруг (~1.7 км, без GPS)", "↓ Load nearby BS (~1.7 km, no GPS)")
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (!nearbyAreaStatus.isNullOrBlank()) {
                        Text(
                            text = nearbyAreaStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (nearbyTowers.isNotEmpty()) {
                        var nearbyExpanded by remember { mutableStateOf(false) }
                        OutlinedButton(
                            onClick = { nearbyExpanded = !nearbyExpanded },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
                        ) {
                            Text(
                                if (nearbyExpanded) {
                                    UiText.get(context, "Скрыть вышки рядом и статусы (${nearbyTowers.size}) ▲", "Hide nearby towers & statuses (${nearbyTowers.size}) ▲")
                                } else {
                                    UiText.get(context, "Вышки рядом и статусы (${nearbyTowers.size}) ▼", "Nearby towers & statuses (${nearbyTowers.size}) ▼")
                                }
                            )
                        }
                        if (nearbyExpanded) {
                            for (item in nearbyTowers.take(16)) {
                                val roleTag = if (item.isServing) {
                                    UiText.get(context, "● Активная", "● Serving")
                                } else {
                                    UiText.get(context, "○ Сосед", "○ Neighbor")
                                }
                                val idLine = buildString {
                                    append("$roleTag · ${item.technology} ${item.mccMnc}")
                                    item.areaCode?.let { append(" LAC=$it") }
                                    item.cellId?.let { append(" CID=$it") }
                                    if (item.cellId == null && item.physicalCellId != null) {
                                        append(" PCI=${item.physicalCellId}")
                                    }
                                    item.signalDbm?.takeIf { it in -150..-10 }?.let { append(" · $it dBm") }
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = idLine,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (item.isServing) FontWeight.SemiBold else FontWeight.Normal),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = buildString {
                                            append(item.statusBadge)
                                            if (item.isBlacklisted) append(" · [ЧС]")
                                            item.coordsText?.let { append(" · $it") }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.isDangerous || item.isBlacklisted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            state.status?.let { statusText ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        statusText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (stackButtons) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onRequestSingleFix,
                        enabled = !state.isRequestingFix,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Позиция (БС / офлайн)", "Position (cell / offline)"))
                    }
                    OutlinedButton(
                        onClick = onLoadRoomTowers,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "БС из базы Room", "Plot Room towers"))
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                ) {
                    Button(
                        onClick = onRequestSingleFix,
                        enabled = !state.isRequestingFix,
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(context, "Позиция (БС)", "Cell fix"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onLoadRoomTowers,
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(context, "БС из Room", "Room towers"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    RowSwitch(
                        label = UiText.get(
                            context,
                            "Неопасные / подтверждённые БС (${state.safeTowerCount})",
                            "Safe / verified towers (${state.safeTowerCount})"
                        ),
                        checked = state.filters.showSafeTowers,
                        onCheckedChange = onToggleSafeTowers
                    )
                    RowSwitch(
                        label = UiText.get(
                            context,
                            "Опасные / подозрительные БС (${state.dangerousTowerCount})",
                            "Dangerous / suspicious towers (${state.dangerousTowerCount})"
                        ),
                        checked = state.filters.showDangerousTowers,
                        onCheckedChange = onToggleDangerousTowers
                    )
                    RowSwitch(
                        label = UiText.get(context, "Пользовательские заметки", "User annotations"),
                        checked = state.filters.showUserAnnotations,
                        onCheckedChange = onToggleUserAnnotations
                    )
                }
            }

            val dangerousPins = remember(allPins) {
                allPins.filter {
                    it.kind == MapPinKind.CELL_OBSERVATION &&
                        !it.isEstimatedNeighbor &&
                        it.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS
                }
            }
            if (dangerousPins.isNotEmpty()) {
                var dangerListExpanded by remember { mutableStateOf(false) }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { dangerListExpanded = !dangerListExpanded },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                        ) {
                            Text(
                                if (dangerListExpanded) {
                                    UiText.get(
                                        context,
                                        "Скрыть отмеченные фейк / опасные БС (${dangerousPins.size}) ▲",
                                        "Hide plotted suspicious / fake BS (${dangerousPins.size}) ▲"
                                    )
                                } else {
                                    UiText.get(
                                        context,
                                        "Отмеченные фейк / опасные БС на карте (${dangerousPins.size}) ▼",
                                        "Plotted suspicious / fake BS on map (${dangerousPins.size}) ▼"
                                    )
                                }
                            )
                        }
                        if (dangerListExpanded) {
                            for (pin in dangerousPins.take(12)) {
                                Text(
                                    text = "• ${pin.label} (${"%.4f".format(Locale.US, pin.latitude)}, ${"%.4f".format(Locale.US, pin.longitude)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (dangerousPins.size > 12) {
                                Text(
                                    text = UiText.get(
                                        context,
                                        "… и ещё ${dangerousPins.size - 12} БС на слое карты",
                                        "… and ${dangerousPins.size - 12} more BS on map layer"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            SentinelDropdownButton(
                label = UiText.get(context, "Карта", "Map"),
                options = MapProvider.entries.map { it to it.label(isRussian) },
                selected = state.provider,
                onSelect = onSelectProvider
            )

            if (detailedView && state.provider.requiresUserApiKey && !offlineOnly) {
                OutlinedTextField(
                    value = state.userProviderApiKey,
                    onValueChange = onUserApiKeyChanged,
                    label = {
                        Text(
                            UiText.get(
                                context,
                                "Пользовательский ключ ${state.provider.label(true)} (только в ОЗУ)",
                                "User ${state.provider.label(false)} key (RAM only)"
                            )
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (state.currentLocationPin != null) {
                OutlinedButton(
                    onClick = onAddAnnotation,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Поставить заметку в текущей точке", "Add annotation at current fix"))
                }
            }

            if (!offlineOnly && visiblePins.isNotEmpty()) {
                val target = initialFocusMode.resolveFocusPin(visiblePins) ?: state.currentLocationPin ?: visiblePins.last()
                OutlinedButton(
                    onClick = { onOpenExternalMap(state.provider.externalUrl(target.latitude, target.longitude)) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(
                        UiText.get(
                            context,
                            "Открыть точку в ${state.provider.label(true)}",
                            "Open point in ${state.provider.label(false)}"
                        )
                    )
                }
            }

            if (stackButtons) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onImportGeoJson,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Импорт GeoJSON (SAF)", "Import GeoJSON (SAF)"))
                    }
                    if (allPins.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onExportGeoJson,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(UiText.get(context, "Экспорт GeoJSON (SAF)", "Export GeoJSON (SAF)"))
                        }
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                ) {
                    OutlinedButton(
                        onClick = onImportGeoJson,
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Импорт GeoJSON", "Import GeoJSON"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (allPins.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onExportGeoJson,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                        ) {
                            Text(UiText.get(context, "Экспорт", "Export"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            if (allPins.isNotEmpty()) {
                OutlinedButton(
                    onClick = onClearPins,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Очистить метки карты", "Clear map pins"))
                }
            }
            OutlinedButton(
                onClick = {
                    zoom = 4
                    preferredTileSourceIdx = 0
                    panLatOffset = 0.0
                    panLonOffset = 0.0
                    selectedPinId = null
                    onResetMap()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить настройки карты", "Reset map settings"))
            }

            if (detailedView) {
                val capLabel = state.maxAnnotations?.toString() ?: UiText.get(context, "Без лимита", "Unlimited")
                OutlinedButton(
                    onClick = onCycleMaxAnnotations,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Лимит меток карты: $capLabel · изменить", "Map pin limit: $capLabel · change"))
                }
                for (pin in visiblePins.takeLast(5).asReversed()) {
                    val lat = "%.4f".format(Locale.US, pin.latitude)
                    val lon = "%.4f".format(Locale.US, pin.longitude)
                    val acc = pin.accuracyMeters?.let { " ±${it}m" } ?: ""
                    val tag = when (pin.towerRisk) {
                        MapTowerRisk.SUSPICIOUS_DANGEROUS -> UiText.get(context, "[ОПАСНАЯ БС]", "[ALERT TOWER]")
                        MapTowerRisk.SAFE_VERIFIED -> UiText.get(context, "[БС ОК]", "[SAFE TOWER]")
                        MapTowerRisk.NONE -> pin.kind.name
                    }
                    Text("$tag: ${pin.label} ($lat, $lon$acc)", style = MaterialTheme.typography.bodySmall)
                }
            }

            Text(
                "${state.provider.attribution} · © CARTO · " + UiText.get(
                    context,
                    "тайлы проверяются на рендер с автопереключением Carto → OSM → Офлайн-холст.",
                    "tiles are health-checked with automatic Carto → OSM → Offline fallback."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun TacticalMapViewport(
    pins: List<MapPin>,
    provider: MapProvider,
    safeTowerCount: Int,
    dangerousTowerCount: Int,
    onlineTilesEnabled: Boolean = !BuildConfig.OFFLINE_ONLY,
    initialFocusMode: MapInitialFocusMode = MapInitialFocusMode.LAST_CELL_TOWER,
    zoom: Int = if (pins.isNotEmpty()) MapTileMath.DEFAULT_ZOOM else 4,
    preferredTileSourceIdx: Int = 0,
    compact: Boolean = false,
    panLatOffset: Double = 0.0,
    panLonOffset: Double = 0.0,
    selectedPinId: String? = null,
    onPanDelta: ((dLat: Double, dLon: Double) -> Unit)? = null,
    onResetPan: (() -> Unit)? = null,
    onZoomDelta: ((Int) -> Unit)? = null,
    onSelectPin: ((MapPin?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val isDarkSurface = bgColor.luminance() < 0.35f
    val gridMinor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
    val gridMajor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val ringColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val locColor = MaterialTheme.colorScheme.primary
    val safeTowerColor = MaterialTheme.colorScheme.tertiary
    val dangerousTowerColor = MaterialTheme.colorScheme.error
    val noteColor = MaterialTheme.colorScheme.secondary
    val bounds = MapProjection.computeBounds(pins)
    val resolvedCenter = initialFocusMode.resolveCenter(pins)

    val baseLat = resolvedCenter?.first ?: 48.0
    val baseLon = resolvedCenter?.second ?: 45.0
    val centerLat = (baseLat + panLatOffset).coerceIn(-85.0, 85.0)
    val centerLon = (baseLon + panLonOffset).coerceIn(-180.0, 180.0)
    val isPanned = kotlin.math.abs(panLatOffset) > 1e-5 || kotlin.math.abs(panLonOffset) > 1e-5
    val effectiveZoom = zoom.coerceIn(MapTileMath.MIN_ZOOM, MapTileMath.MAX_ZOOM)

    val drawnPinsHolder = remember { ArrayList<Pair<MapPin, Offset>>() }
    var lastCanvasMinDimPx by remember { mutableFloatStateOf(240f) }
    val latestZoom by rememberUpdatedState(effectiveZoom)
    val latestCenterLat by rememberUpdatedState(centerLat)
    val latestOnPanDelta by rememberUpdatedState(onPanDelta)
    val latestOnZoomDelta by rememberUpdatedState(onZoomDelta)
    val latestOnSelectPin by rememberUpdatedState(onSelectPin)
    val hitRadiusPx = with(LocalDensity.current) { 36.dp.toPx() }

    var tileGrid by remember { mutableStateOf<MapTileGridResult?>(null) }
    var tileLoading by remember { mutableStateOf(false) }

    LaunchedEffect(centerLat, centerLon, effectiveZoom, isDarkSurface, onlineTilesEnabled, provider, preferredTileSourceIdx) {
        if (!onlineTilesEnabled || BuildConfig.OFFLINE_ONLY) {
            tileGrid = null
            tileLoading = false
        } else {
            tileLoading = true
            tileGrid = MapTileLoader.loadGrid(
                lat = centerLat,
                lon = centerLon,
                zoom = effectiveZoom,
                darkTheme = isDarkSurface,
                onlineAllowed = true,
                provider = provider,
                preferredSourceIndex = preferredTileSourceIdx
            )
            tileLoading = false
        }
    }

    val activeGrid = tileGrid
    val hasLiveTiles = activeGrid != null && activeGrid.tiles.isNotEmpty()
    val renderBadgeText = when {
        tileLoading -> UiText.get(context, "Проверка карты…", "Verifying tiles…")
        activeGrid?.health == MapTileHealth.HEALTHY_PRIMARY -> "${activeGrid.activeSource.label(isRussian)} · OK"
        activeGrid?.health == MapTileHealth.FALLBACK_ALTERNATIVE -> UiText.get(
            context,
            "Резерв: ${activeGrid.activeSource.label(true)} OK",
            "Fallback: ${activeGrid.activeSource.label(false)} OK"
        )
        else -> UiText.get(context, "Офлайн-холст · z$effectiveZoom", "Offline canvas · z$effectiveZoom")
    }
    val renderBadgeTone = when {
        activeGrid?.health == MapTileHealth.HEALTHY_PRIMARY -> StatusTone.OK
        activeGrid?.health == MapTileHealth.FALLBACK_ALTERNATIVE -> StatusTone.WARN
        else -> StatusTone.NEUTRAL
    }

    val desc = UiText.get(
        context,
        "Карта Sentinel ($renderBadgeText): ${pins.size} меток (БС норм $safeTowerCount, опасных $dangerousTowerCount)",
        "Sentinel map ($renderBadgeText): ${pins.size} pins (safe towers $safeTowerCount, alert towers $dangerousTowerCount)"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 196.dp else 264.dp),
        shape = MaterialTheme.shapes.medium,
        color = bgColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        val gestureModifier = if (onPanDelta != null || onZoomDelta != null || onSelectPin != null) {
            Modifier
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val callback = latestOnSelectPin ?: return@detectTapGestures
                        var bestPin: MapPin? = null
                        var bestDist = hitRadiusPx
                        for (i in drawnPinsHolder.indices) {
                            val (p, pos) = drawnPinsHolder[i]
                            val d = hypot(pos.x - tap.x, pos.y - tap.y)
                            if (d <= bestDist) {
                                bestDist = d
                                bestPin = p
                            }
                        }
                        callback(bestPin)
                    }
                }
                .pointerInput(Unit) {
                    var pinchAcc = 1f
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        if (pan != Offset.Zero) {
                            latestOnPanDelta?.let { panCb ->
                                val tilePx = (lastCanvasMinDimPx * 0.78f).coerceAtLeast(180f).toDouble()
                                val worldPx = 2.0.pow(latestZoom.toDouble()) * tilePx
                                val dLon = -(pan.x.toDouble() / worldPx) * 360.0
                                val cosLat = cos(Math.toRadians(latestCenterLat)).coerceAtLeast(0.15)
                                val dLat = (pan.y.toDouble() / worldPx) * 360.0 * cosLat
                                panCb(dLat, dLon)
                            }
                        }
                        if (zoomChange != 1f) {
                            pinchAcc *= zoomChange
                            if (pinchAcc >= 1.32f) {
                                latestOnZoomDelta?.invoke(1)
                                pinchAcc = 1f
                            } else if (pinchAcc <= 0.75f) {
                                latestOnZoomDelta?.invoke(-1)
                                pinchAcc = 1f
                            }
                        }
                    }
                }
        } else {
            Modifier
        }
        Box(modifier = Modifier.fillMaxSize().then(gestureModifier).semantics { contentDescription = desc }) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                lastCanvasMinDimPx = minOf(w, h)
                val cx = w * 0.5f
                val cy = h * 0.5f
                drawnPinsHolder.clear()

                if (hasLiveTiles) {
                    val grid = activeGrid
                    val tilePx = (minOf(w, h) * 0.78f).coerceAtLeast(180f)
                    val useEllipsoid = grid.activeSource.usesEllipsoidalMercator
                    val centerFrac = MapTileMath.latLonToFractionalTile(
                        grid.centerLat,
                        grid.centerLon,
                        grid.centerTile.zoom,
                        useEllipsoid
                    )
                    for ((delta, bmp) in grid.tiles) {
                        val (dx, dy) = delta
                        val left = cx + ((grid.centerTile.x + dx) - centerFrac.x) * tilePx
                        val top = cy + ((grid.centerTile.y + dy) - centerFrac.y) * tilePx
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1)
                        )
                    }
                    // Subtle tactical tint overlay so pins remain ultra-legible
                    drawRect(color = bgColor.copy(alpha = 0.14f), size = size)

                    // Draw pins aligned to exact tile coordinates (Web Mercator or Yandex EPSG:3395),
                    // fanning out co-located pins (e.g. multiple fake BS captured at the same spot or with GPS off)
                    // so every marker remains individually visible instead of stacking into one dot.
                    val rawPoints = ArrayList<Pair<MapPin, Offset>>(pins.size)
                    for (pin in pins) {
                        val pf = MapTileMath.latLonToFractionalTile(
                            pin.latitude,
                            pin.longitude,
                            activeGrid.centerTile.zoom,
                            useEllipsoid
                        )
                        val px = cx + ((pf.x - centerFrac.x) * tilePx).toFloat()
                        val py = cy + ((pf.y - centerFrac.y) * tilePx).toFloat()
                        if (px in -40f..(w + 40f) && py in -40f..(h + 40f)) {
                            rawPoints.add(pin to Offset(px, py))
                        }
                    }
                    val fanned = fanOutOverlappingPinPositions(rawPoints)
                    drawnPinsHolder.addAll(fanned)
                    for (i in fanned.indices) {
                        val (pin, pos) = fanned[i]
                        drawMapPinGlyph(
                            pin = pin,
                            center = pos,
                            bgColor = bgColor,
                            locColor = locColor,
                            safeTowerColor = safeTowerColor,
                            dangerousTowerColor = dangerousTowerColor,
                            noteColor = noteColor,
                            selected = pin.id == selectedPinId
                        )
                    }
                } else {
                    // Crisp offline tactical graticule & radar canvas
                    val cols = 8
                    val rows = 6
                    for (c in 1 until cols) {
                        val x = w * c / cols
                        drawLine(
                            color = if (c == cols / 2) gridMajor else gridMinor,
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = if (c == cols / 2) 1.5f else 1f
                        )
                    }
                    for (r in 1 until rows) {
                        val y = h * r / rows
                        drawLine(
                            color = if (r == rows / 2) gridMajor else gridMinor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (r == rows / 2) 1.5f else 1f
                        )
                    }
                    val maxR = minOf(w, h) * 0.44f
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                    for (frac in floatArrayOf(0.35f, 0.68f, 1.0f)) {
                        drawCircle(
                            color = ringColor,
                            radius = maxR * frac,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.4f, pathEffect = if (frac < 1f) dash else null)
                        )
                    }
                    if (bounds == null) {
                        drawCircle(color = locColor.copy(alpha = 0.22f), radius = 14f, center = Offset(cx, cy))
                        drawCircle(color = locColor, radius = 4.5f, center = Offset(cx, cy))
                    } else {
                        val rawPoints = ArrayList<Pair<MapPin, Offset>>(pins.size)
                        for (pin in pins) {
                            val pt = MapProjection.project(pin.latitude, pin.longitude, bounds)
                            rawPoints.add(pin to Offset(pt.xFraction * w, pt.yFraction * h))
                        }
                        val fanned = fanOutOverlappingPinPositions(rawPoints)
                        drawnPinsHolder.addAll(fanned)
                        for (i in fanned.indices) {
                            val (pin, pos) = fanned[i]
                            drawMapPinGlyph(
                                pin = pin,
                                center = pos,
                                bgColor = bgColor,
                                locColor = locColor,
                                safeTowerColor = safeTowerColor,
                                dangerousTowerColor = dangerousTowerColor,
                                noteColor = noteColor,
                                selected = pin.id == selectedPinId
                            )
                        }
                    }
                }
            }

            // Top-left overlay: render health verification pill
            StatusPill(
                text = renderBadgeText,
                tone = renderBadgeTone,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
            )

            // Top-right overlay: North compass rose
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                shape = CircleShape
            ) {
                Text(
                    text = "N ↑",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Bottom overlay: coordinates or status
            Surface(
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                shape = RoundedCornerShape(8.dp)
            ) {
                val footerText = if (bounds != null) {
                    val cLat = "%.3f".format(Locale.US, centerLat)
                    val cLon = "%.3f".format(Locale.US, centerLon)
                    "$cLat, $cLon · " + UiText.get(
                        context,
                        "БС норм $safeTowerCount / опасн $dangerousTowerCount",
                        "BS safe $safeTowerCount / alert $dangerousTowerCount"
                    )
                } else {
                    UiText.get(
                        context,
                        "z$effectiveZoom · запросите координату или загрузите БС из Room",
                        "z$effectiveZoom · request fix or plot Room towers"
                    )
                }
                Text(
                    text = footerText,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isPanned && onResetPan != null) {
                OutlinedButton(
                    onClick = onResetPan,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .heightIn(min = 34.dp)
                ) {
                    Text(
                        text = UiText.get(context, "⌖ Центр", "⌖ Center"),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMapPinGlyph(
    pin: MapPin,
    center: Offset,
    bgColor: Color,
    locColor: Color,
    safeTowerColor: Color,
    dangerousTowerColor: Color,
    noteColor: Color,
    selected: Boolean = false
) {
    val isDangerous = pin.kind == MapPinKind.CELL_OBSERVATION &&
        pin.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS
    val isSafeTower = pin.kind == MapPinKind.CELL_OBSERVATION && !isDangerous
    val color = when {
        isDangerous -> dangerousTowerColor
        pin.kind == MapPinKind.CURRENT_LOCATION -> locColor
        isSafeTower -> safeTowerColor
        else -> noteColor
    }
    if (selected) {
        drawCircle(color = locColor.copy(alpha = 0.25f), radius = 36f, center = center)
        drawCircle(color = locColor, radius = 36f, center = center, style = Stroke(width = 3.2f))
    }
    val acc = pin.accuracyMeters
    if (pin.isEstimatedNeighbor) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
        drawCircle(
            color = color.copy(alpha = 0.14f),
            radius = 18f,
            center = center
        )
        drawCircle(
            color = color.copy(alpha = 0.72f),
            radius = 18f,
            center = center,
            style = Stroke(width = 1.6f, pathEffect = dash)
        )
        val diamond = Path().apply {
            moveTo(center.x, center.y - 7f)
            lineTo(center.x + 6.5f, center.y)
            lineTo(center.x, center.y + 7f)
            lineTo(center.x - 6.5f, center.y)
            close()
        }
        drawPath(diamond, color = color.copy(alpha = 0.80f), style = Stroke(width = 2.0f))
    } else if (isDangerous) {
        drawCircle(color = color.copy(alpha = 0.24f), radius = 30f, center = center)
        drawCircle(color = color.copy(alpha = 0.90f), radius = 30f, center = center, style = Stroke(width = 2.5f))
        val tri = Path().apply {
            moveTo(center.x, center.y - 10f)
            lineTo(center.x + 9f, center.y + 7f)
            lineTo(center.x - 9f, center.y + 7f)
            close()
        }
        drawPath(tri, color = color)
    } else if (isSafeTower) {
        if (acc != null && acc > 0) {
            drawCircle(color = color.copy(alpha = 0.18f), radius = 22f, center = center)
            drawCircle(color = color.copy(alpha = 0.65f), radius = 22f, center = center, style = Stroke(width = 1.5f))
        }
        val diamond = Path().apply {
            moveTo(center.x, center.y - 9f)
            lineTo(center.x + 8f, center.y)
            lineTo(center.x, center.y + 9f)
            lineTo(center.x - 8f, center.y)
            close()
        }
        drawPath(diamond, color = color)
    } else {
        if (acc != null && acc > 0) {
            drawCircle(color = color.copy(alpha = 0.20f), radius = 20f, center = center)
            drawCircle(color = color.copy(alpha = 0.70f), radius = 20f, center = center, style = Stroke(width = 1.5f))
        }
        drawCircle(color = color, radius = 8f, center = center)
        drawCircle(color = bgColor, radius = 3.2f, center = center)
    }
}

@Composable
private fun MapLegendRow() {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendDot(MaterialTheme.colorScheme.primary, UiText.get(context, "Точка", "Fix"))
        LegendDot(MaterialTheme.colorScheme.tertiary, UiText.get(context, "БС норм", "Safe BS"))
        LegendDot(MaterialTheme.colorScheme.error, UiText.get(context, "БС опасн", "Alert BS"))
        LegendDot(MaterialTheme.colorScheme.secondary, UiText.get(context, "Заметка", "Note"))
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * Deterministically fans out pins whose projected screen positions fall within [clusterRadiusPx]
 * of an earlier pin (for example, multiple fake/blacklisted BS captured at the same GPS spot or
 * with GPS disabled using the same offline triangulation/neighbor anchor) so every marker stays visible.
 */
internal fun fanOutOverlappingPinPositions(
    points: List<Pair<MapPin, Offset>>,
    clusterRadiusPx: Float = 14f
): List<Pair<MapPin, Offset>> {
    if (points.size <= 1) return points
    val thresholdSq = clusterRadiusPx * clusterRadiusPx
    val placed = ArrayList<Pair<MapPin, Offset>>(points.size)
    val clusterCounts = IntArray(points.size)
    val clusterRoots = ArrayList<Offset>(points.size)

    for (i in points.indices) {
        val (pin, raw) = points[i]
        var matchedCluster = -1
        for (c in clusterRoots.indices) {
            val dx = raw.x - clusterRoots[c].x
            val dy = raw.y - clusterRoots[c].y
            if (dx * dx + dy * dy <= thresholdSq) {
                matchedCluster = c
                break
            }
        }
        if (matchedCluster < 0) {
            clusterRoots.add(raw)
            clusterCounts[clusterRoots.lastIndex] = 1
            placed.add(pin to raw)
        } else {
            val idxInCluster = clusterCounts[matchedCluster]
            clusterCounts[matchedCluster] = idxInCluster + 1
            val ring = (idxInCluster - 1) / 6
            val slot = (idxInCluster - 1) % 6
            val angleRad = (slot * 60.0 + ring * 30.0) * (Math.PI / 180.0)
            val radius = (18f + ring * 14f)
            val root = clusterRoots[matchedCluster]
            val offset = Offset(
                x = root.x + (cos(angleRad) * radius).toFloat(),
                y = root.y + (sin(angleRad) * radius).toFloat()
            )
            placed.add(pin to offset)
        }
    }
    return placed
}

@Preview(showBackground = true)
@Composable
private fun MapLayerScreenPreview() {
    MaterialTheme(colorScheme = sentinelAmoledCobaltDark, shapes = sentinelShapes) {
        MapLayerScreen(
            state = MapLayerUiState(
                pins = listOf(
                    MapPin("1", 52.52, 13.405, 120, MapPinKind.CELL_OBSERVATION, "LTE B3", 1L, towerRisk = MapTowerRisk.SAFE_VERIFIED),
                    MapPin("2", 52.524, 13.412, 240, MapPinKind.CELL_OBSERVATION, "GSM 2G", 2L, towerRisk = MapTowerRisk.SUSPICIOUS_DANGEROUS)
                )
            ),
            detailedView = true,
            onlineTilesEnabled = false,
            onCycleProvider = {},
            onUserApiKeyChanged = {},
            onCycleMaxAnnotations = {},
            onRequestSingleFix = {},
            onAddAnnotation = {},
            onImportGeoJson = {},
            onExportGeoJson = {},
            onOpenExternalMap = {},
            onClearPins = {}
        )
    }
}
