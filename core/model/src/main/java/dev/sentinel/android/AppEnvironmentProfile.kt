package dev.sentinel.android

import dev.sentinel.android.cell.CellAutoVerifyConfig
import dev.sentinel.android.cell.CellBlacklistRulesConfig

/**
 * Whole-app environment profile (Outdoor, Indoor/Home, Office/Meeting, Travel, Stealth, or Custom)
 * that snapshots and applies coordinated settings across monitoring, triggers, cellular checks,
 * blacklist strictness, GPS/triangulation fallback, and discreet mode in one tap.
 */
data class AppEnvironmentProfile(
    val id: String,
    val nameRu: String,
    val nameEn: String,
    val descriptionRu: String,
    val descriptionEn: String,
    val builtIn: Boolean = false,
    val backgroundMonitoringEnabled: Boolean = true,
    val ultrasonicTriggerEnabled: Boolean = true,
    val peakTriggerThresholdDbfs: Double = -25.0,
    val barkTriggerEnabled: Boolean = false,
    val alertPopupMode: AlertPopupMode = AlertPopupMode.BACKGROUND_ONLY,
    val autoVerifyEachCell: Boolean = true,
    val verifyNeighborCells: Boolean = true,
    val autoBlacklistEnabled: Boolean = true,
    val blacklistMinMisses: Int = 2,
    val preferGps: Boolean = true,
    val allowOfflineCellTriangulation: Boolean = true,
    val discreetModeEnabled: Boolean = false,
    val discreetPreset: DiscreetNotificationPreset = DiscreetNotificationPreset.AUDIO_UTILITY
) {
    fun displayName(isRussian: Boolean): String = if (isRussian) nameRu else nameEn
    fun displayDescription(isRussian: Boolean): String = if (isRussian) descriptionRu else descriptionEn

    fun applyToMonitor(
        current: BackgroundMonitorConfig,
        preserveNotificationPrefs: Boolean = false
    ): BackgroundMonitorConfig = current.copy(
        backgroundMonitoringEnabled = backgroundMonitoringEnabled,
        alertPopupMode = if (preserveNotificationPrefs) current.alertPopupMode else alertPopupMode,
        monitorBarkTrigger = barkTriggerEnabled,
        ultrasonicTrigger = current.ultrasonicTrigger.copy(enabled = ultrasonicTriggerEnabled),
        spectrumPeakTrigger = current.spectrumPeakTrigger.copy(thresholdDbfs = peakTriggerThresholdDbfs)
    )

    fun applyToAutoVerify(current: CellAutoVerifyConfig): CellAutoVerifyConfig = current.copy(
        autoVerifyEachCell = autoVerifyEachCell,
        verifyNeighborCells = verifyNeighborCells
    )

    fun applyToBlacklist(current: CellBlacklistRulesConfig): CellBlacklistRulesConfig = current.copy(
        autoBlacklistEnabled = autoBlacklistEnabled,
        minMissesBeforeBlacklist = blacklistMinMisses.coerceIn(1, 5)
    )

    fun applyToOfflineStorage(current: OfflineStorageConfig): OfflineStorageConfig = current.copy(
        positioningFallback = current.positioningFallback.copy(
            preferGps = preferGps,
            allowOfflineCellTriangulation = allowOfflineCellTriangulation
        )
    )

    fun applyToDiscreet(current: DiscreetModeConfig): DiscreetModeConfig = current.copy(
        enabled = discreetModeEnabled,
        notificationPreset = discreetPreset
    )
}

object AppEnvironmentProfileCatalog {
    val OUTDOOR = AppEnvironmentProfile(
        id = "outdoor",
        nameRu = "На улице",
        nameEn = "Outdoors",
        descriptionRu = "Триггер лая ВКЛ, повышенный порог шума (-16 dBFS), GPS + триангуляция БС, полная проверка БС.",
        descriptionEn = "Bark trigger ON, higher ambient threshold (-16 dBFS), GPS + cell triangulation, full BS checks.",
        builtIn = true,
        backgroundMonitoringEnabled = true,
        ultrasonicTriggerEnabled = true,
        peakTriggerThresholdDbfs = -16.0,
        barkTriggerEnabled = true,
        alertPopupMode = AlertPopupMode.BACKGROUND_ONLY,
        autoVerifyEachCell = true,
        verifyNeighborCells = true,
        autoBlacklistEnabled = true,
        blacklistMinMisses = 2,
        preferGps = true,
        allowOfflineCellTriangulation = true,
        discreetModeEnabled = false
    )

    val INDOOR = AppEnvironmentProfile(
        id = "indoor",
        nameRu = "В помещении / Дома",
        nameEn = "Indoors / Home",
        descriptionRu = "Чувствительный спектр (-28 dBFS), офлайн-триангуляция БС без ожидания GPS, сбалансированный ЧС БС.",
        descriptionEn = "Sensitive spectrum (-28 dBFS), offline cell triangulation without waiting for GPS, balanced BS blacklist.",
        builtIn = true,
        backgroundMonitoringEnabled = true,
        ultrasonicTriggerEnabled = true,
        peakTriggerThresholdDbfs = -28.0,
        barkTriggerEnabled = false,
        alertPopupMode = AlertPopupMode.BACKGROUND_ONLY,
        autoVerifyEachCell = true,
        verifyNeighborCells = true,
        autoBlacklistEnabled = true,
        blacklistMinMisses = 2,
        preferGps = false,
        allowOfflineCellTriangulation = true,
        discreetModeEnabled = false
    )

    val OFFICE = AppEnvironmentProfile(
        id = "office",
        nameRu = "В офисе / На встрече",
        nameEn = "Office / Meeting",
        descriptionRu = "Незаметный режим уведомлений («Эквалайзер»), тихие алерты в шторке, строгий ЧС БС (1 пропуск), триангуляция без GPS.",
        descriptionEn = "Discreet notifications (Equalizer), silent shade alerts, strict BS blacklist (1 miss), GPS-free triangulation.",
        builtIn = true,
        backgroundMonitoringEnabled = true,
        ultrasonicTriggerEnabled = true,
        peakTriggerThresholdDbfs = -24.0,
        barkTriggerEnabled = false,
        alertPopupMode = AlertPopupMode.SILENT_SHADE_ONLY,
        autoVerifyEachCell = true,
        verifyNeighborCells = true,
        autoBlacklistEnabled = true,
        blacklistMinMisses = 1,
        preferGps = false,
        allowOfflineCellTriangulation = true,
        discreetModeEnabled = true,
        discreetPreset = DiscreetNotificationPreset.AUDIO_UTILITY
    )

    val TRAVEL = AppEnvironmentProfile(
        id = "travel",
        nameRu = "В дороге / Поездка",
        nameEn = "Travel / Commute",
        descriptionRu = "Усиленная проверка всех соседних БС, строгий ЧС (1 пропуск), GPS + резервная триангуляция, порог -18 dBFS.",
        descriptionEn = "Full neighbor BS verification, strict blacklist (1 miss), GPS + cell triangulation fallback, -18 dBFS threshold.",
        builtIn = true,
        backgroundMonitoringEnabled = true,
        ultrasonicTriggerEnabled = true,
        peakTriggerThresholdDbfs = -18.0,
        barkTriggerEnabled = false,
        alertPopupMode = AlertPopupMode.BACKGROUND_ONLY,
        autoVerifyEachCell = true,
        verifyNeighborCells = true,
        autoBlacklistEnabled = true,
        blacklistMinMisses = 1,
        preferGps = true,
        allowOfflineCellTriangulation = true,
        discreetModeEnabled = false
    )

    val STEALTH = AppEnvironmentProfile(
        id = "stealth",
        nameRu = "Скрытный / Тишина",
        nameEn = "Stealth / Quiet",
        descriptionRu = "Нейтральные системные уведомления, без всплывающих баннеров, тихая проверка БС и строгий ЧС.",
        descriptionEn = "Neutral system-sync notifications, zero heads-up banners, silent BS checks & strict blacklist.",
        builtIn = true,
        backgroundMonitoringEnabled = true,
        ultrasonicTriggerEnabled = true,
        peakTriggerThresholdDbfs = -25.0,
        barkTriggerEnabled = false,
        alertPopupMode = AlertPopupMode.SILENT_SHADE_ONLY,
        autoVerifyEachCell = true,
        verifyNeighborCells = true,
        autoBlacklistEnabled = true,
        blacklistMinMisses = 1,
        preferGps = false,
        allowOfflineCellTriangulation = true,
        discreetModeEnabled = true,
        discreetPreset = DiscreetNotificationPreset.SYSTEM_SYNC
    )

    val builtIns: List<AppEnvironmentProfile> = listOf(OUTDOOR, INDOOR, OFFICE, TRAVEL, STEALTH)

    fun captureCustom(
        id: String,
        name: String,
        monitor: BackgroundMonitorConfig,
        autoVerify: CellAutoVerifyConfig,
        blacklist: CellBlacklistRulesConfig,
        offlineStorage: OfflineStorageConfig,
        discreet: DiscreetModeConfig
    ): AppEnvironmentProfile {
        val cleanName = name.trim().take(48).ifEmpty { "Профиль" }
        return AppEnvironmentProfile(
            id = id,
            nameRu = cleanName,
            nameEn = cleanName,
            descriptionRu = "Пользовательский профиль (сохранён из текущих настроек)",
            descriptionEn = "Custom profile (saved from current settings)",
            builtIn = false,
            backgroundMonitoringEnabled = monitor.backgroundMonitoringEnabled,
            ultrasonicTriggerEnabled = monitor.ultrasonicTrigger.enabled,
            peakTriggerThresholdDbfs = monitor.spectrumPeakTrigger.thresholdDbfs,
            barkTriggerEnabled = monitor.monitorBarkTrigger,
            alertPopupMode = monitor.alertPopupMode,
            autoVerifyEachCell = autoVerify.autoVerifyEachCell,
            verifyNeighborCells = autoVerify.verifyNeighborCells,
            autoBlacklistEnabled = blacklist.autoBlacklistEnabled,
            blacklistMinMisses = blacklist.safeMinMisses,
            preferGps = offlineStorage.positioningFallback.preferGps,
            allowOfflineCellTriangulation = offlineStorage.positioningFallback.allowOfflineCellTriangulation,
            discreetModeEnabled = discreet.enabled,
            discreetPreset = discreet.notificationPreset
        )
    }

    fun serializeCustom(profiles: List<AppEnvironmentProfile>): String =
        profiles.filterNot { it.builtIn }.joinToString("\n") { p ->
            val safeName = p.nameRu.replace("|", "/").replace("\n", " ")
            listOf(
                p.id,
                safeName,
                if (p.backgroundMonitoringEnabled) "1" else "0",
                if (p.ultrasonicTriggerEnabled) "1" else "0",
                p.peakTriggerThresholdDbfs.toString(),
                if (p.barkTriggerEnabled) "1" else "0",
                p.alertPopupMode.name,
                if (p.autoVerifyEachCell) "1" else "0",
                if (p.verifyNeighborCells) "1" else "0",
                if (p.autoBlacklistEnabled) "1" else "0",
                p.blacklistMinMisses.toString(),
                if (p.preferGps) "1" else "0",
                if (p.allowOfflineCellTriangulation) "1" else "0",
                if (p.discreetModeEnabled) "1" else "0",
                p.discreetPreset.name
            ).joinToString("|")
        }

    fun deserializeCustom(raw: String?): List<AppEnvironmentProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 15) return@mapNotNull null
            val id = parts[0].trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val name = parts[1].trim().ifEmpty { "Custom" }
            val dbfs = parts[4].toDoubleOrNull()?.coerceIn(-60.0, -5.0) ?: -25.0
            val popup = AlertPopupMode.entries.firstOrNull { it.name == parts[6] } ?: AlertPopupMode.BACKGROUND_ONLY
            val misses = parts[10].toIntOrNull()?.coerceIn(1, 5) ?: 2
            val preset = DiscreetNotificationPreset.entries.firstOrNull { it.name == parts[14] }
                ?: DiscreetNotificationPreset.AUDIO_UTILITY
            AppEnvironmentProfile(
                id = id,
                nameRu = name,
                nameEn = name,
                descriptionRu = "Пользовательский профиль",
                descriptionEn = "Custom profile",
                builtIn = false,
                backgroundMonitoringEnabled = parts[2] == "1",
                ultrasonicTriggerEnabled = parts[3] == "1",
                peakTriggerThresholdDbfs = dbfs,
                barkTriggerEnabled = parts[5] == "1",
                alertPopupMode = popup,
                autoVerifyEachCell = parts[7] == "1",
                verifyNeighborCells = parts[8] == "1",
                autoBlacklistEnabled = parts[9] == "1",
                blacklistMinMisses = misses,
                preferGps = parts[11] == "1",
                allowOfflineCellTriangulation = parts[12] == "1",
                discreetModeEnabled = parts[13] == "1",
                discreetPreset = preset
            )
        }.toList()
    }
}
