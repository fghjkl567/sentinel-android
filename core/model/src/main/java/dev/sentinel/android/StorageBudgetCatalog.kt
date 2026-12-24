package dev.sentinel.android

import dev.sentinel.android.cell.CellBaselineTracker
import dev.sentinel.android.cell.CellDumpParser

enum class StorageMedium {
    RAM_ONLY,
    LOCAL_DATABASE,
    ENCRYPTED_VAULT,
    PRIVATE_PREFS,
    SAF_REFERENCE
}

data class StorageLimitsConfig(
    val baselineMaxEntries: Int? = StorageBudgetCatalog.BASELINE_MAX_ENTRIES,
    val baselineRetentionDays: Int? = StorageBudgetCatalog.BASELINE_RETENTION_DAYS,
    val roomImportMaxRows: Int? = StorageBudgetCatalog.ROOM_IMPORT_MAX_ROWS,
    val waterfallMaxFrames: Int = StorageBudgetCatalog.SPECTRUM_WATERFALL_MAX_FRAMES,
    val openCellIdCacheTtlMinutes: Int? = StorageBudgetCatalog.OPEN_CELL_ID_TTL_MINUTES,
    val neighborCellSpoilerThreshold: Int? = StorageBudgetCatalog.DEFAULT_NEIGHBOR_SPOILER_THRESHOLD
) {
    val baselineRetentionMs: Long?
        get() = baselineRetentionDays?.let { it.toLong() * 24L * 60L * 60L * 1000L }

    val openCellIdCacheTtlMs: Long?
        get() = openCellIdCacheTtlMinutes?.let { it.toLong() * 60L * 1000L }

    val isDefault: Boolean
        get() = this == Defaults

    fun shouldCollapseNeighbors(neighborCount: Int): Boolean {
        if (neighborCount <= 0) return false
        val threshold = neighborCellSpoilerThreshold ?: return false
        return threshold == 0 || neighborCount > threshold
    }

    fun cycleBaselineMaxEntries(): StorageLimitsConfig =
        copy(baselineMaxEntries = nextOption(BASELINE_MAX_OPTIONS, baselineMaxEntries))

    fun cycleBaselineRetentionDays(): StorageLimitsConfig =
        copy(baselineRetentionDays = nextOption(BASELINE_RETENTION_DAY_OPTIONS, baselineRetentionDays))

    fun cycleRoomImportMaxRows(): StorageLimitsConfig =
        copy(roomImportMaxRows = nextOption(ROOM_IMPORT_ROW_OPTIONS, roomImportMaxRows))

    fun cycleWaterfallMaxFrames(): StorageLimitsConfig =
        copy(waterfallMaxFrames = nextIntOption(WATERFALL_FRAME_OPTIONS, waterfallMaxFrames))

    fun cycleOpenCellIdCacheTtlMinutes(): StorageLimitsConfig =
        copy(openCellIdCacheTtlMinutes = nextOption(OPEN_CELL_ID_TTL_MINUTE_OPTIONS, openCellIdCacheTtlMinutes))

    fun cycleNeighborCellSpoilerThreshold(): StorageLimitsConfig =
        copy(neighborCellSpoilerThreshold = nextOption(NEIGHBOR_SPOILER_THRESHOLD_OPTIONS, neighborCellSpoilerThreshold))

    companion object {
        val Defaults = StorageLimitsConfig()
        val BASELINE_MAX_OPTIONS: List<Int?> = listOf(64, 256, 1_000, 5_000, null)
        val BASELINE_RETENTION_DAY_OPTIONS: List<Int?> = listOf(7, 30, 90, 365, null)
        val ROOM_IMPORT_ROW_OPTIONS: List<Int?> = listOf(10_000, 50_000, 200_000, null)
        val WATERFALL_FRAME_OPTIONS: List<Int> = listOf(24, 48, 96, 192)
        val OPEN_CELL_ID_TTL_MINUTE_OPTIONS: List<Int?> = listOf(5, 15, 60, null)
        val NEIGHBOR_SPOILER_THRESHOLD_OPTIONS: List<Int?> = listOf(0, 2, 4, 8, null)

        private fun nextOption(options: List<Int?>, current: Int?): Int? {
            val idx = options.indexOf(current)
            return if (idx < 0) options.first() else options[(idx + 1) % options.size]
        }

        private fun nextIntOption(options: List<Int>, current: Int): Int {
            val idx = options.indexOf(current)
            return if (idx < 0) options.first() else options[(idx + 1) % options.size]
        }
    }
}

data class StorageBudgetEntry(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val boundRu: String,
    val boundEn: String,
    val cleanupRu: String,
    val cleanupEn: String,
    val medium: StorageMedium
) {
    fun formatLine(isRussian: Boolean): String = if (isRussian) {
        "$titleRu: $boundRu · $cleanupRu"
    } else {
        "$titleEn: $boundEn · $cleanupEn"
    }
}

object StorageBudgetCatalog {
    const val SPECTRUM_WATERFALL_MAX_FRAMES = 48
    const val OPEN_CELL_ID_MAX_ENTRIES = 128
    const val OPEN_CELL_ID_TTL_MINUTES = 15
    const val JOURNAL_MAX_ENTRIES = 1_000
    const val JOURNAL_MAX_MIB = 2
    const val ROOM_IMPORT_MAX_ROWS = CellDumpParser.MAX_IMPORT_ROWS
    const val BASELINE_MAX_ENTRIES = CellBaselineTracker.MAX_ENTRIES
    const val BASELINE_RETENTION_DAYS = 30
    const val DEFAULT_NEIGHBOR_SPOILER_THRESHOLD = 4

    val entries: List<StorageBudgetEntry>
        get() = entriesFor(StorageLimitsConfig.Defaults)

    fun entriesFor(config: StorageLimitsConfig): List<StorageBudgetEntry> {
        val ttlRu = config.openCellIdCacheTtlMinutes?.let { "TTL $it мин" } ?: "до блокировки (без TTL)"
        val ttlEn = config.openCellIdCacheTtlMinutes?.let { "$it min TTL" } ?: "until lock (no TTL)"
        val roomRu = config.roomImportMaxRows?.let { "импорт до $it строк CSV" } ?: "импорт CSV без лимита строк"
        val roomEn = config.roomImportMaxRows?.let { "CSV import capped at $it rows" } ?: "unlimited CSV import rows"
        val baseCountRu = config.baselineMaxEntries?.let { "до $it БС" } ?: "без лимита БС"
        val baseCountEn = config.baselineMaxEntries?.let { "up to $it cells" } ?: "unlimited cells"
        val baseDaysRu = config.baselineRetentionDays?.let { "срок $it дн." } ?: "без срока жизни"
        val baseDaysEn = config.baselineRetentionDays?.let { "$it-day retention" } ?: "no expiration"

        return listOf(
            StorageBudgetEntry(
                id = "acoustic_ram",
                titleRu = "Акустика и водопад",
                titleEn = "Acoustic & waterfall",
                boundRu = "до ${config.waterfallMaxFrames} кадров в ОЗУ, 0 файлов на диске",
                boundEn = "up to ${config.waterfallMaxFrames} frames in RAM, 0 files on disk",
                cleanupRu = "сброс при блокировке/отключении модуля",
                cleanupEn = "cleared on lock or module disable",
                medium = StorageMedium.RAM_ONLY
            ),
            StorageBudgetEntry(
                id = "opencellid_cache",
                titleRu = "Кэш OpenCellID",
                titleEn = "OpenCellID cache",
                boundRu = "до $OPEN_CELL_ID_MAX_ENTRIES записей, $ttlRu",
                boundEn = "up to $OPEN_CELL_ID_MAX_ENTRIES entries, $ttlEn",
                cleanupRu = "очистка при блокировке, ключ не сохраняется",
                cleanupEn = "cleared on lock, API key never persisted",
                medium = StorageMedium.RAM_ONLY
            ),
            StorageBudgetEntry(
                id = "room_towers",
                titleRu = "База вышек Room",
                titleEn = "Room tower cache",
                boundRu = roomRu,
                boundEn = roomEn,
                cleanupRu = "ручная очистка, без резервных копий Android",
                cleanupEn = "manual clear, excluded from Android backups",
                medium = StorageMedium.LOCAL_DATABASE
            ),
            StorageBudgetEntry(
                id = "familiar_baseline",
                titleRu = "Знакомые БС",
                titleEn = "Familiar-cell baseline",
                boundRu = "$baseCountRu, $baseDaysRu",
                boundEn = "$baseCountEn, $baseDaysEn",
                cleanupRu = "вытеснение при лимите и ручная очистка",
                cleanupEn = "eviction when capped and manual clear",
                medium = StorageMedium.PRIVATE_PREFS
            ),
            StorageBudgetEntry(
                id = "encrypted_journal",
                titleRu = "Журнал событий",
                titleEn = "Encrypted journal",
                boundRu = "до $JOURNAL_MAX_ENTRIES записей / $JOURNAL_MAX_MIB МиБ (AES-256-GCM)",
                boundEn = "up to $JOURNAL_MAX_ENTRIES entries / $JOURNAL_MAX_MIB MiB (AES-256-GCM)",
                cleanupRu = "исключён из backup/transfer; отзыв ключа в Android Keystore",
                cleanupEn = "excluded from backup/transfer; key revocation via Android Keystore",
                medium = StorageMedium.ENCRYPTED_VAULT
            ),
            StorageBudgetEntry(
                id = "saf_imports",
                titleRu = "Импорт и экспорт",
                titleEn = "Imports & exports",
                boundRu = "только через Storage Access Framework без дублирования файлов",
                boundEn = "Storage Access Framework only, no hidden file duplication",
                cleanupRu = "буфер обмена помечается EXTRA_IS_SENSITIVE (Android 13+)",
                cleanupEn = "clipboard tagged EXTRA_IS_SENSITIVE (Android 13+)",
                medium = StorageMedium.SAF_REFERENCE
            )
        )
    }

    fun nonWipeDisclosure(isRussian: Boolean): String = if (isRussian) {
        "Ограничение платформы: обычное приложение Android не может стереть всё устройство или данные других приложений и не гарантирует физическую перезапись NAND. Экстренное уничтожение данных Sentinel опирается на отзыв ключей шифрования."
    } else {
        "Platform boundary: an ordinary Android app cannot wipe the entire device or other apps' data and cannot guarantee physical NAND overwrite. Emergency erasure of Sentinel data relies on cryptographic key revocation."
    }
}
