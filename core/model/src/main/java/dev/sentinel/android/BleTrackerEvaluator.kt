package dev.sentinel.android

enum class BleTrackerFamily {
    APPLE_FIND_MY,
    SAMSUNG_SMARTTAG,
    TILE,
    GOOGLE_FMDN,
    CHIPOLO,
    UNKNOWN
}

data class BleAdvObservation(
    val addressHash: String,
    val rssiDbm: Int,
    val manufacturerId: Int? = null,
    val manufacturerPayloadHex: String? = null,
    val serviceUuids16: List<String> = emptyList(),
    val seenCount: Int = 1,
    val durationMinutes: Int = 0
)

data class BleTrackerFinding(
    val family: BleTrackerFamily,
    val addressHash: String,
    val rssiDbm: Int,
    val persistentNear: Boolean,
    val title: String,
    val detail: String
)

data class BleAuditAssessment(
    val totalObservations: Int,
    val trackerFindings: List<BleTrackerFinding>,
    val persistentCount: Int,
    val summary: String
)

object BleTrackerEvaluator {
    private const val APPLE_COMPANY_ID = 0x004C

    fun classifyFamily(observation: BleAdvObservation): BleTrackerFamily {
        val uuids = observation.serviceUuids16.map { it.trim().uppercase() }.toSet()
        if ("FD5A" in uuids || "FD59" in uuids) return BleTrackerFamily.SAMSUNG_SMARTTAG
        if ("FEED" in uuids) return BleTrackerFamily.TILE
        if ("FD44" in uuids || "FEAA" in uuids || "FEF3" in uuids) return BleTrackerFamily.GOOGLE_FMDN
        if ("FE33" in uuids) return BleTrackerFamily.CHIPOLO
        if (observation.manufacturerId == APPLE_COMPANY_ID) {
            val hex = observation.manufacturerPayloadHex?.replace(" ", "")?.uppercase().orEmpty()
            if (hex.startsWith("1219") || hex.startsWith("0719") || hex.startsWith("1202")) {
                return BleTrackerFamily.APPLE_FIND_MY
            }
        }
        return BleTrackerFamily.UNKNOWN
    }

    fun evaluate(observations: List<BleAdvObservation>, isRussian: Boolean): BleAuditAssessment {
        fun t(ru: String, en: String) = if (isRussian) ru else en
        val findings = observations.mapNotNull { obs ->
            val family = classifyFamily(obs)
            if (family == BleTrackerFamily.UNKNOWN) return@mapNotNull null
            val persistent = (obs.seenCount >= 3 || obs.durationMinutes >= 5) && obs.rssiDbm >= -75
            val name = when (family) {
                BleTrackerFamily.APPLE_FIND_MY -> "Apple Find My / AirTag"
                BleTrackerFamily.SAMSUNG_SMARTTAG -> "Samsung SmartTag"
                BleTrackerFamily.TILE -> "Tile"
                BleTrackerFamily.GOOGLE_FMDN -> "Google Find My Device"
                BleTrackerFamily.CHIPOLO -> "Chipolo"
                BleTrackerFamily.UNKNOWN -> "BLE"
            }
            val title = if (persistent) {
                t("Устойчивый BLE-трекер рядом: $name (${obs.rssiDbm} dBm)", "Persistent nearby BLE tracker: $name (${obs.rssiDbm} dBm)")
            } else {
                t("Замечен BLE-маяк: $name (${obs.rssiDbm} dBm)", "BLE tracker beacon seen: $name (${obs.rssiDbm} dBm)")
            }
            val detail = if (persistent) {
                t(
                    "Наблюдается повторно (${obs.seenCount}×, ${obs.durationMinutes} мин, #${obs.addressHash}). Может принадлежать спутнику или находиться в вещах рядом.",
                    "Seen repeatedly (${obs.seenCount}×, ${obs.durationMinutes} min, #${obs.addressHash}). Could belong to a companion or be in nearby belongings."
                )
            } else {
                t(
                    "Однократное пассивное наблюдение (#${obs.addressHash}). Обычные трекеры прохожих часто попадают в эфир.",
                    "Single passive sighting (#${obs.addressHash}). Nearby passersby commonly carry consumer trackers."
                )
            }
            BleTrackerFinding(
                family = family,
                addressHash = obs.addressHash,
                rssiDbm = obs.rssiDbm,
                persistentNear = persistent,
                title = title,
                detail = detail
            )
        }.sortedWith(compareByDescending<BleTrackerFinding> { it.persistentNear }.thenByDescending { it.rssiDbm })

        val persistentCount = findings.count { it.persistentNear }
        val summary = when {
            persistentCount > 0 -> t(
                "Устойчивых BLE-трекеров рядом: $persistentCount (всего меток: ${findings.size})",
                "Persistent nearby BLE trackers: $persistentCount (total tracker beacons: ${findings.size})"
            )
            findings.isNotEmpty() -> t(
                "Найдено BLE-меток: ${findings.size}, признаков сопровождения нет",
                "BLE tracker beacons seen: ${findings.size}, no persistent following pattern"
            )
            else -> t(
                "Среди ${observations.size} BLE-кадров сигнатур трекеров не обнаружено",
                "No tracker signatures detected across ${observations.size} BLE frames"
            )
        }
        return BleAuditAssessment(
            totalObservations = observations.size,
            trackerFindings = findings,
            persistentCount = persistentCount,
            summary = summary
        )
    }
}
