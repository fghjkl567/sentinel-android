package dev.sentinel.android

enum class WifiSecurityLevel {
    OPEN,
    WEP,
    WPA_LEGACY,
    WPA2,
    WPA3,
    OWE
}

enum class WifiBand(val label: String) {
    BAND_2_4_GHZ("2.4 GHz"),
    BAND_5_GHZ("5 GHz"),
    BAND_6_GHZ("6 GHz"),
    UNKNOWN("?")
}

data class WifiApObservation(
    val ssid: String,
    val bssid: String,
    val capabilities: String,
    val frequencyMhz: Int,
    val levelDbm: Int
)

data class WifiSecurityFinding(
    val code: String,
    val isWarning: Boolean,
    val title: String,
    val detail: String
)

data class WifiAuditAssessment(
    val totalNetworks: Int,
    val openCount: Int,
    val weakCount: Int,
    val findings: List<WifiSecurityFinding>,
    val summary: String
)

object WifiSecurityEvaluator {
    fun classifySecurity(capabilities: String): WifiSecurityLevel {
        val caps = capabilities.uppercase()
        return when {
            "SAE" in caps || "WPA3" in caps -> WifiSecurityLevel.WPA3
            "OWE" in caps -> WifiSecurityLevel.OWE
            "WPA2" in caps || "RSN" in caps -> WifiSecurityLevel.WPA2
            "WEP" in caps -> WifiSecurityLevel.WEP
            "WPA" in caps -> WifiSecurityLevel.WPA_LEGACY
            else -> WifiSecurityLevel.OPEN
        }
    }

    fun classifyBand(frequencyMhz: Int): WifiBand = when (frequencyMhz) {
        in 2_400..2_500 -> WifiBand.BAND_2_4_GHZ
        in 5_150..5_900 -> WifiBand.BAND_5_GHZ
        in 5_925..7_125 -> WifiBand.BAND_6_GHZ
        else -> WifiBand.UNKNOWN
    }

    fun evaluate(networks: List<WifiApObservation>, isRussian: Boolean): WifiAuditAssessment {
        fun t(ru: String, en: String) = if (isRussian) ru else en
        val classified = networks.map { it to classifySecurity(it.capabilities) }
        val openCount = classified.count { it.second == WifiSecurityLevel.OPEN }
        val weakCount = classified.count { it.second == WifiSecurityLevel.WEP || it.second == WifiSecurityLevel.WPA_LEGACY }
        val findings = mutableListOf<WifiSecurityFinding>()

        val bySsid = classified.filter { it.first.ssid.isNotBlank() }.groupBy { it.first.ssid }
        for ((ssid, entries) in bySsid) {
            val distinctBssids = entries.map { it.first.bssid.lowercase() }.toSet()
            if (distinctBssids.size < 2) continue
            val hasStrong = entries.any { it.second == WifiSecurityLevel.WPA2 || it.second == WifiSecurityLevel.WPA3 }
            val hasWeakOrOpen = entries.any { it.second == WifiSecurityLevel.OPEN || it.second == WifiSecurityLevel.WEP }
            if (hasStrong && hasWeakOrOpen) {
                findings += WifiSecurityFinding(
                    code = "DUPLICATE_SSID_SECURITY_MISMATCH",
                    isWarning = true,
                    title = t("Разная защита для одного SSID: «$ssid»", "Security mismatch on duplicate SSID: \"$ssid\""),
                    detail = t(
                        "Имя «$ssid» обнаружено одновременно с WPA2/WPA3 и как открытая/WEP сеть (${distinctBssids.size} BSSID). Возможен Evil-Twin или гостевая точка с тем же именем.",
                        "\"$ssid\" appears with both WPA2/WPA3 and open/WEP security (${distinctBssids.size} BSSIDs). Could indicate an evil-twin AP or misconfigured guest network."
                    )
                )
            }
        }

        if (weakCount > 0) {
            findings += WifiSecurityFinding(
                code = "LEGACY_WIFI_CIPHER",
                isWarning = true,
                title = t("Устаревшее шифрование WEP/WPA1: $weakCount", "Legacy WEP/WPA1 networks: $weakCount"),
                detail = t(
                    "Сети WEP и WPA1 устарели и не обеспечивают современной защиты трафика.",
                    "WEP and legacy WPA1 networks are obsolete and do not provide modern link protection."
                )
            )
        }
        if (openCount > 0) {
            findings += WifiSecurityFinding(
                code = "OPEN_WIFI_PRESENT",
                isWarning = false,
                title = t("Открытых Wi-Fi сетей рядом: $openCount", "Open Wi-Fi networks nearby: $openCount"),
                detail = t(
                    "В открытых сетях радиоканал не шифруется; избегайте автоподключения и используйте сквозное шифрование.",
                    "Open Wi-Fi links are unencrypted; disable auto-join and rely on end-to-end encryption."
                )
            )
        }

        val summary = when {
            findings.any { it.isWarning } -> t(
                "Wi-Fi сетей: ${networks.size} · предупреждений: ${findings.count { it.isWarning }}",
                "Wi-Fi networks: ${networks.size} · warnings: ${findings.count { it.isWarning }}"
            )
            networks.isEmpty() -> t("Пассивный снимок Wi-Fi пуст или недоступен", "Passive Wi-Fi snapshot is empty or unavailable")
            else -> t(
                "Wi-Fi сетей: ${networks.size} (открытых: $openCount, критичных аномалий нет)",
                "Wi-Fi networks: ${networks.size} (open: $openCount, no critical anomalies)"
            )
        }
        return WifiAuditAssessment(
            totalNetworks = networks.size,
            openCount = openCount,
            weakCount = weakCount,
            findings = findings,
            summary = summary
        )
    }
}
