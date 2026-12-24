package dev.sentinel.android

enum class AppPermissionRiskLevel(val weight: Int) {
    LOW(1),
    MEDIUM(2),
    HIGH(3),
    CRITICAL(4)
}

enum class AppAuditSortMode {
    BY_RISK,
    BY_NAME,
    BY_PERMISSION_COUNT;

    fun label(isRussian: Boolean): String = when (this) {
        BY_RISK -> if (isRussian) "По уровню риска" else "By risk level"
        BY_NAME -> if (isRussian) "По имени (А–Я)" else "By name (A–Z)"
        BY_PERMISSION_COUNT -> if (isRussian) "По числу прав" else "By permission count"
    }
}

enum class AppAuditFilterMode {
    ALL,
    HIGH_AND_CRITICAL,
    EXFILTRATION_ONLY;

    fun label(isRussian: Boolean): String = when (this) {
        ALL -> if (isRussian) "Все найденные" else "All findings"
        HIGH_AND_CRITICAL -> if (isRussian) "Высокий / Критический" else "High / Critical"
        EXFILTRATION_ONLY -> if (isRussian) "С каналом передачи" else "With exfiltration channel"
    }
}

data class InstalledAppPermissionInfo(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val grantedPermissions: Set<String>
)

data class AppPermissionAuditFinding(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val riskLevel: AppPermissionRiskLevel,
    val riskScore: Int,
    val reasons: List<String>,
    val grantedSensitive: List<String>,
    val collectors: List<String> = emptyList(),
    val exfiltrationChannels: List<String> = emptyList()
) {
    val hasExfiltrationChannel: Boolean get() = exfiltrationChannels.isNotEmpty()
}

data class AppPermissionAuditReport(
    val totalScanned: Int = 0,
    val criticalRiskCount: Int = 0,
    val highRiskCount: Int = 0,
    val mediumRiskCount: Int = 0,
    val findings: List<AppPermissionAuditFinding> = emptyList()
) {
    val elevatedRiskCount: Int get() = criticalRiskCount + highRiskCount

    fun filtered(filter: AppAuditFilterMode, sort: AppAuditSortMode): List<AppPermissionAuditFinding> {
        val base = when (filter) {
            AppAuditFilterMode.ALL -> findings
            AppAuditFilterMode.HIGH_AND_CRITICAL -> findings.filter {
                it.riskLevel == AppPermissionRiskLevel.CRITICAL || it.riskLevel == AppPermissionRiskLevel.HIGH
            }
            AppAuditFilterMode.EXFILTRATION_ONLY -> findings.filter { it.hasExfiltrationChannel }
        }
        return when (sort) {
            AppAuditSortMode.BY_RISK -> base.sortedWith(
                compareByDescending<AppPermissionAuditFinding> { it.riskLevel.weight }
                    .thenByDescending { it.riskScore }
                    .thenBy { it.label.lowercase() }
            )
            AppAuditSortMode.BY_NAME -> base.sortedBy { it.label.lowercase() }
            AppAuditSortMode.BY_PERMISSION_COUNT -> base.sortedWith(
                compareByDescending<AppPermissionAuditFinding> { it.grantedSensitive.size }
                    .thenByDescending { it.riskScore }
            )
        }
    }
}

/**
 * Pure-Kotlin offline analyzer inspired by contextual permission-matrix auditing:
 * evaluates GRANTED Data-Collection permissions x External Exfiltration channels
 * (Internet, Send SMS, Bluetooth). Zero cloud uploads, zero root required.
 */
object AppPermissionAuditor {
    const val PERM_RECORD_AUDIO = "android.permission.RECORD_AUDIO"
    const val PERM_CAMERA = "android.permission.CAMERA"
    const val PERM_INTERNET = "android.permission.INTERNET"
    const val PERM_SEND_SMS = "android.permission.SEND_SMS"
    const val PERM_BLUETOOTH = "android.permission.BLUETOOTH_CONNECT"
    const val PERM_FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"
    const val PERM_BG_LOCATION = "android.permission.ACCESS_BACKGROUND_LOCATION"
    const val PERM_BOOT = "android.permission.RECEIVE_BOOT_COMPLETED"
    const val PERM_READ_SMS = "android.permission.READ_SMS"
    const val PERM_RECEIVE_SMS = "android.permission.RECEIVE_SMS"
    const val PERM_READ_CALL_LOG = "android.permission.READ_CALL_LOG"
    const val PERM_READ_CONTACTS = "android.permission.READ_CONTACTS"
    const val PERM_OVERLAY = "android.permission.SYSTEM_ALERT_WINDOW"

    private const val SELF_PACKAGE = "dev.sentinel.android"

    fun evaluate(
        apps: List<InstalledAppPermissionInfo>,
        trustedPackages: Set<String> = emptySet(),
        includeSystemApps: Boolean = false,
        isRussian: Boolean = true
    ): AppPermissionAuditReport {
        val findings = mutableListOf<AppPermissionAuditFinding>()
        var scanned = 0

        for (app in apps) {
            if (app.packageName == SELF_PACKAGE) continue
            if (!includeSystemApps && app.isSystemApp) continue
            if (app.packageName in trustedPackages) continue
            scanned++

            val p = app.grantedPermissions
            val hasMic = PERM_RECORD_AUDIO in p
            val hasCam = PERM_CAMERA in p
            val hasNet = PERM_INTERNET in p
            val hasSendSms = PERM_SEND_SMS in p
            val hasBt = PERM_BLUETOOTH in p
            val hasFineLoc = PERM_FINE_LOCATION in p
            val hasBgLoc = PERM_BG_LOCATION in p
            val hasBoot = PERM_BOOT in p
            val hasSms = (PERM_READ_SMS in p) || (PERM_RECEIVE_SMS in p)
            val hasCallLog = PERM_READ_CALL_LOG in p
            val hasContacts = PERM_READ_CONTACTS in p
            val hasOverlay = PERM_OVERLAY in p

            val collectors = buildList {
                if (hasMic) add(if (isRussian) "Микрофон" else "Microphone")
                if (hasCam) add(if (isRussian) "Камера" else "Camera")
                if (hasFineLoc) add(if (isRussian) "Точная геолокация" else "Precise location")
                if (hasBgLoc) add(if (isRussian) "Фоновая геолокация" else "Background location")
                if (hasSms) add(if (isRussian) "Чтение SMS" else "Read SMS")
                if (hasCallLog) add(if (isRussian) "Журнал звонков" else "Call logs")
                if (hasContacts) add(if (isRussian) "Контакты" else "Contacts")
                if (hasOverlay) add(if (isRussian) "Поверх окон" else "Draw over apps")
                if (hasBoot) add(if (isRussian) "Автозапуск" else "Run on boot")
            }
            val channels = buildList {
                if (hasNet) add(if (isRussian) "Интернет" else "Internet")
                if (hasSendSms) add(if (isRussian) "Отправка SMS" else "Send SMS")
                if (hasBt) add("Bluetooth")
            }
            val canExfiltrate = hasNet || hasSendSms

            val reasons = mutableListOf<String>()
            var score = 0

            if (hasMic && canExfiltrate && hasBoot) {
                score += 45
                reasons += if (isRussian) {
                    "Микрофон + канал передачи + автозапуск"
                } else {
                    "Microphone + exfiltration channel + auto-start on boot"
                }
            }
            if (hasCam && hasMic && hasFineLoc && canExfiltrate) {
                score += 45
                reasons += if (isRussian) {
                    "Камера + микрофон + точная геолокация + сеть"
                } else {
                    "Camera + microphone + precise location + network"
                }
            }
            if ((hasSms || hasCallLog) && canExfiltrate) {
                score += 40
                reasons += if (isRussian) {
                    "Доступ к SMS/звонкам + передача наружу"
                } else {
                    "SMS/Call log access + external transmission"
                }
            }
            if (hasFineLoc && hasSendSms) {
                score += 40
                reasons += if (isRussian) {
                    "Геолокация + отправка SMS (скрытый трекер)"
                } else {
                    "Location + Send SMS (stealth tracker pattern)"
                }
            }
            if (hasMic && hasOverlay) {
                score += 35
                reasons += if (isRussian) {
                    "Микрофон + наложение поверх окон"
                } else {
                    "Microphone + draw over other apps"
                }
            }
            if (hasBgLoc && canExfiltrate) {
                score += 25
                reasons += if (isRussian) {
                    "Фоновая геолокация + передача наружу"
                } else {
                    "Background location + external channel"
                }
            }
            if (hasContacts && canExfiltrate) {
                score += 18
                reasons += if (isRussian) {
                    "Контакты + выход в сеть"
                } else {
                    "Contacts + external transmission"
                }
            }
            if (reasons.isEmpty() && hasMic && canExfiltrate) {
                score += 25
                reasons += if (isRussian) {
                    "Выдан доступ к микрофону + передача наружу"
                } else {
                    "Granted microphone + external channel"
                }
            }
            if (reasons.isEmpty() && hasCam && canExfiltrate) {
                score += 20
                reasons += if (isRussian) {
                    "Выдан доступ к камере + передача наружу"
                } else {
                    "Granted camera + external channel"
                }
            }
            // Offline sensor-only app without exfiltration channel -> honest LOW advisory
            if (reasons.isEmpty() && (hasMic || hasCam) && !canExfiltrate) {
                score += 10
                reasons += if (isRussian) {
                    "Датчик без сетевого канала передачи (низкий риск)"
                } else {
                    "Sensor without network exfiltration channel (low risk)"
                }
            }

            if (score <= 0) continue

            val level = when {
                score >= 75 -> AppPermissionRiskLevel.CRITICAL
                score >= 40 -> AppPermissionRiskLevel.HIGH
                score >= 20 -> AppPermissionRiskLevel.MEDIUM
                else -> AppPermissionRiskLevel.LOW
            }
            val sensitiveLabels = buildList {
                if (hasMic) add(if (isRussian) "Микрофон" else "Mic")
                if (hasCam) add(if (isRussian) "Камера" else "Camera")
                if (hasFineLoc || hasBgLoc) add(if (isRussian) "Гео" else "Location")
                if (hasSms) add("SMS")
                if (hasCallLog) add(if (isRussian) "Звонки" else "Calls")
                if (hasContacts) add(if (isRussian) "Контакты" else "Contacts")
                if (hasOverlay) add(if (isRussian) "Поверх окон" else "Overlay")
                if (hasSendSms) add(if (isRussian) "Отпр. SMS" else "Send SMS")
            }

            findings += AppPermissionAuditFinding(
                packageName = app.packageName,
                label = app.label.ifBlank { app.packageName },
                isSystemApp = app.isSystemApp,
                riskLevel = level,
                riskScore = score.coerceAtMost(100),
                reasons = reasons,
                grantedSensitive = sensitiveLabels,
                collectors = collectors,
                exfiltrationChannels = channels
            )
        }

        val sorted = findings.sortedWith(
            compareByDescending<AppPermissionAuditFinding> { it.riskLevel.weight }
                .thenByDescending { it.riskScore }
                .thenBy { it.label.lowercase() }
        )
        return AppPermissionAuditReport(
            totalScanned = scanned,
            criticalRiskCount = sorted.count { it.riskLevel == AppPermissionRiskLevel.CRITICAL },
            highRiskCount = sorted.count { it.riskLevel == AppPermissionRiskLevel.HIGH },
            mediumRiskCount = sorted.count { it.riskLevel == AppPermissionRiskLevel.MEDIUM },
            findings = sorted
        )
    }
}
