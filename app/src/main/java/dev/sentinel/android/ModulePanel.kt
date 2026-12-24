package dev.sentinel.android

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun ModuleNavBar(
    config: ModuleConfig,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val items = buildList {
        if (config.mapLayerEnabled) add("map" to UiText.get(context, "Карта", "Map"))
        if (config.acousticEnabled) add("acoustic" to UiText.get(context, "Спектр", "Spectrum"))
        if (config.cellularEnabled) add("cellular" to UiText.get(context, "Сотовая", "Cellular"))
        if (config.wirelessAuditEnabled) add("wireless" to UiText.get(context, "Wi-Fi/BLE", "Wi-Fi/BLE"))
        if (config.networkMetadataEnabled) add("network" to UiText.get(context, "Сеть/DNS", "Net/DNS"))
        if (config.audioMaskingEnabled) add("masking" to UiText.get(context, "Маскировка", "Masking"))
        if (config.radioPerimeterEnabled) add("radio" to UiText.get(context, "Эфир", "Radio"))
        if (config.hygieneEnabled) add("hygiene" to UiText.get(context, "Гигиена", "Hygiene"))
        if (config.appAuditEnabled) add("app_audit" to UiText.get(context, "Аудит прав", "App audit"))
        if (config.profileEnabled) add("profile" to UiText.get(context, "Профиль", "Profile"))
        add("privacy" to UiText.get(context, "Приватность", "Privacy"))
    }
    if (items.size < 2) return
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for ((key, label) in items) {
            OutlinedButton(
                onClick = { onNavigate(key) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(label)
            }
        }
    }
}

@Composable
internal fun ModulePanel(
    config: ModuleConfig,
    onModuleToggle: (SentinelModule, Boolean) -> Unit,
    onCycleRegion: () -> Unit,
    onSelectRegion: (String) -> Unit = { _ -> onCycleRegion() },
    onEnableAll: () -> Unit,
    onDisableAll: () -> Unit = {},
    onResetModules: () -> Unit = onEnableAll,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val stackBulk = LocalDensity.current.fontScale > 1.3f
    val regionLabel = when (config.regionPreference) {
        ModuleConfig.REGION_AUTO -> UiText.get(context, "Авто (по MCC)", "Auto (by MCC)")
        ModuleConfig.REGION_OFF -> UiText.get(context, "Выкл", "Off")
        else -> RegionRadioCatalog.byIso2(config.regionPreference)?.let {
            "${it.displayName(isRussian)} (ITU-${it.ituRegion.number} · ${it.mainsHz} ${if (isRussian) "Гц" else "Hz"})"
        } ?: config.regionPreference
    }
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Модули диагностики", "Diagnostic modules"),
                helpTopicId = "modules",
                trailing = {
                    StatusPill(
                        text = "${config.activeCount}/${config.totalCount}",
                        tone = if (config.anyEnabled) StatusTone.OK else StatusTone.NEUTRAL
                    )
                }
            )
            Text(
                UiText.get(
                    context,
                    "Отключение модуля сразу останавливает его работу и очищает память. Приватность, PIN и журнал всегда активны.",
                    "Disabling a module immediately stops its work and clears memory. Privacy, PIN and journal always stay active."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (stackBulk) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onEnableAll,
                        enabled = !config.allEnabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Включить все", "Enable all"))
                    }
                    OutlinedButton(
                        onClick = onDisableAll,
                        enabled = config.anyEnabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Отключить все", "Disable all"))
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                ) {
                    Button(
                        onClick = onEnableAll,
                        enabled = !config.allEnabled,
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Включить все", "Enable all"))
                    }
                    OutlinedButton(
                        onClick = onDisableAll,
                        enabled = config.anyEnabled,
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Отключить все", "Disable all"))
                    }
                }
            }
            RowSwitch(
                label = UiText.get(context, "Акустика и спектр · локально", "Acoustic & spectrum · local"),
                checked = config.acousticEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.ACOUSTIC, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Карта и геослой (OSM/Google/Яндекс)", "Map & geo layer (OSM/Google/Yandex)"),
                checked = config.mapLayerEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.MAP_LAYER, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Сотовая сеть и БС · локально", "Cellular & towers · local"),
                checked = config.cellularEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.CELLULAR, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Акустическое маскирование · локально", "Acoustic masking · local"),
                checked = config.audioMaskingEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.AUDIO_MASKING, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Акустический триггер (лай / всплески) · opt-in", "Acoustic trigger (bark / bursts) · opt-in"),
                checked = config.acousticTriggerEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.ACOUSTIC_TRIGGER, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Локальная диагностика сети и DNS (VPN)", "Local network & DNS (VPN)"),
                checked = config.networkMetadataEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.NETWORK_METADATA, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Пассивный аудит Wi-Fi и BLE · локально", "Passive Wi-Fi & BLE audit · local"),
                checked = config.wirelessAuditEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.WIRELESS_AUDIT, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Радио-периметр · локально", "Radio perimeter · local"),
                checked = config.radioPerimeterEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.RADIO_PERIMETER, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Гигиена устройства и аудио · локально", "Device hygiene & audio · local"),
                checked = config.hygieneEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.HYGIENE, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Аудит прав приложений (Paranoid) · локально", "App permission audit (Paranoid) · local"),
                checked = config.appAuditEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.APP_AUDIT, it) }
            )
            RowSwitch(
                label = UiText.get(context, "Профиль устройства · локально", "Device profile · local"),
                checked = config.profileEnabled,
                onCheckedChange = { onModuleToggle(SentinelModule.PROFILE, it) }
            )
            if (config.offlineOnly) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        UiText.get(
                            context,
                            "Сборка offline: разрешение INTERNET удалено из манифеста, внешняя сверка OpenCellID недоступна.",
                            "Offline build: INTERNET permission removed, OpenCellID unavailable."
                        ),
                        modifier = Modifier.padding(10.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                RowSwitch(
                    label = UiText.get(context, "Внешняя сверка OpenCellID · сеть", "OpenCellID lookup · network"),
                    checked = config.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID),
                    onCheckedChange = { onModuleToggle(SentinelModule.OPEN_CELL_ID, it) },
                    enabled = config.cellularEnabled
                )
                if (!config.cellularEnabled) {
                    Text(
                        UiText.get(
                            context,
                            "OpenCellID требует включённого модуля сотовой сети.",
                            "OpenCellID requires the cellular network module to be enabled."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val regionOptions = ModuleConfig.regionCycleOptions.map { code ->
                val text = when (code) {
                    ModuleConfig.REGION_AUTO -> UiText.get(context, "Авто (по MCC)", "Auto (by MCC)")
                    ModuleConfig.REGION_OFF -> UiText.get(context, "Выкл", "Off")
                    else -> RegionRadioCatalog.byIso2(code)?.let {
                        "${it.displayName(isRussian)} (ITU-${it.ituRegion.number} · ${it.mainsHz} ${if (isRussian) "Гц" else "Hz"})"
                    } ?: code
                }
                code to text
            }
            SentinelDropdownButton(
                label = UiText.get(context, "Регион частот", "Radio region"),
                options = regionOptions,
                selected = config.regionPreference,
                onSelect = onSelectRegion
            )
            OutlinedButton(
                onClick = onResetModules,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить модули и регион", "Reset modules & region"))
            }
            Text(
                UiText.get(
                    context,
                    "Офлайн-справочник ${RegionRadioCatalog.all.size} кодов MCC (${RegionRadioCatalog.CATALOG_VERSION}): декодирует полосы/МГц и 50/60 Гц без интернета.",
                    "Offline catalog of ${RegionRadioCatalog.all.size} MCC entries (${RegionRadioCatalog.CATALOG_VERSION}): decodes bands/MHz and 50/60 Hz offline."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ModulePanelAllEnabledLightPreview() {
    MaterialTheme(colorScheme = sentinelLight, shapes = sentinelShapes) {
        ModulePanel(
            config = ModuleConfig.AllEnabled,
            onModuleToggle = { _, _ -> },
            onCycleRegion = {},
            onEnableAll = {},
            onDisableAll = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ModulePanelPartialDarkPreview() {
    MaterialTheme(colorScheme = sentinelDark, shapes = sentinelShapes) {
        ModulePanel(
            config = ModuleConfig(
                profileEnabled = true,
                acousticEnabled = false,
                cellularEnabled = true,
                openCellIdEnabled = false,
                regionPreference = "AE"
            ),
            onModuleToggle = { _, _ -> },
            onCycleRegion = {},
            onEnableAll = {},
            onDisableAll = {}
        )
    }
}
