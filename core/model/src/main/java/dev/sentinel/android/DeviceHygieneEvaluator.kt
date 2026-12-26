package dev.sentinel.android

enum class HygieneSeverity {
    OK,
    WARNING,
    INFO
}

enum class ExternalAudioInputKind {
    WIRED_HEADSET,
    USB_AUDIO,
    BLUETOOTH,
    LINE_IN,
    OTHER
}

data class ExternalAudioInput(
    val kind: ExternalAudioInputKind,
    val label: String? = null
)

data class DeviceHygieneSnapshot(
    val deviceSecure: Boolean?,
    val adbEnabled: Boolean?,
    val developerOptionsEnabled: Boolean?,
    val securityPatch: String?,
    val activeRecordingCount: Int?,
    val externalAudioInputs: List<ExternalAudioInput> = emptyList(),
    val referenceYear: Int? = null,
    val referenceMonth: Int? = null,
    val usbDataConnected: Boolean? = null,
    val enabledAccessibilityServiceCount: Int? = null,
    val buildTestKeys: Boolean? = null,
    val uptimeDays: Int? = null,
    val activeRecordingSessions: List<ActiveRecordingSessionInfo> = emptyList(),
    val micPermissionApps: List<MicCandidateApp> = emptyList()
)

data class HygieneItem(
    val code: String,
    val severity: HygieneSeverity,
    val title: String,
    val detail: String
)

data class DeviceHygieneAssessment(
    val items: List<HygieneItem>,
    val warningCount: Int,
    val summary: String
)

object DeviceHygieneEvaluator {
    private const val STALE_PATCH_MONTHS = 12

    fun evaluate(snapshot: DeviceHygieneSnapshot, isRussian: Boolean): DeviceHygieneAssessment {
        fun t(ru: String, en: String) = if (isRussian) ru else en
        val items = mutableListOf<HygieneItem>()

        items += when (snapshot.deviceSecure) {
            true -> HygieneItem(
                code = "SCREEN_LOCK",
                severity = HygieneSeverity.OK,
                title = t("Блокировка экрана: включена", "Screen lock: enabled"),
                detail = t(
                    "На устройстве задан системный PIN, пароль или графический ключ.",
                    "A system PIN, password, or pattern lock is configured."
                )
            )
            false -> HygieneItem(
                code = "SCREEN_LOCK",
                severity = HygieneSeverity.WARNING,
                title = t("Блокировка экрана: не настроена", "Screen lock: not configured"),
                detail = t(
                    "Без системной блокировки любой человек с доступом к телефону может открыть данные и настройки.",
                    "Without a system lock screen, anyone holding the device can access data and settings."
                )
            )
            null -> HygieneItem(
                code = "SCREEN_LOCK",
                severity = HygieneSeverity.INFO,
                title = t("Блокировка экрана: недоступно", "Screen lock: unavailable"),
                detail = t(
                    "Android не вернул состояние системной блокировки экрана.",
                    "Android did not report the system lock screen state."
                )
            )
        }

        items += when (snapshot.adbEnabled) {
            true -> HygieneItem(
                code = "USB_DEBUGGING",
                severity = HygieneSeverity.WARNING,
                title = t("Отладка по USB (ADB): включена", "USB debugging (ADB): enabled"),
                detail = t(
                    "При подключении по USB или Wi-Fi к доверенному ПК ADB расширяет поверхность доступа. Отключите, если не разрабатываете.",
                    "USB or wireless ADB expands local attack surface when connected to hosts. Disable it unless actively developing."
                )
            )
            false -> HygieneItem(
                code = "USB_DEBUGGING",
                severity = HygieneSeverity.OK,
                title = t("Отладка по USB (ADB): выключена", "USB debugging (ADB): off"),
                detail = t(
                    "Режим отладки ADB отключён.",
                    "ADB debugging is turned off."
                )
            )
            null -> HygieneItem(
                code = "USB_DEBUGGING",
                severity = HygieneSeverity.INFO,
                title = t("Отладка по USB (ADB): недоступно", "USB debugging (ADB): unavailable"),
                detail = t(
                    "Система не раскрыла флаг ADB_ENABLED.",
                    "The system did not expose the ADB_ENABLED flag."
                )
            )
        }

        items += when (snapshot.developerOptionsEnabled) {
            true -> HygieneItem(
                code = "DEVELOPER_OPTIONS",
                severity = HygieneSeverity.INFO,
                title = t("Параметры разработчика: включены", "Developer options: enabled"),
                detail = t(
                    "Меню разработчика активно; проверьте отладку по USB/Wi-Fi и фиктивные местоположения.",
                    "Developer options are enabled; review USB/wireless debugging and mock-location settings."
                )
            )
            false -> HygieneItem(
                code = "DEVELOPER_OPTIONS",
                severity = HygieneSeverity.OK,
                title = t("Параметры разработчика: выключены", "Developer options: off"),
                detail = t(
                    "Меню параметров разработчика отключено.",
                    "Developer options menu is turned off."
                )
            )
            null -> HygieneItem(
                code = "DEVELOPER_OPTIONS",
                severity = HygieneSeverity.INFO,
                title = t("Параметры разработчика: недоступно", "Developer options: unavailable"),
                detail = t(
                    "Система не раскрыла состояние параметров разработчика.",
                    "The system did not expose developer options state."
                )
            )
        }

        val patch = snapshot.securityPatch?.trim()?.takeIf { it.isNotEmpty() }
        val patchAge = patchAgeMonths(patch, snapshot.referenceYear, snapshot.referenceMonth)
        items += when {
            patch == null -> HygieneItem(
                code = "SECURITY_PATCH",
                severity = HygieneSeverity.INFO,
                title = t("Патч безопасности Android: недоступно", "Android security patch: unavailable"),
                detail = t(
                    "Прошивка не указала дату обновления безопасности.",
                    "The firmware did not report a security patch date."
                )
            )
            patchAge != null && patchAge > STALE_PATCH_MONTHS -> HygieneItem(
                code = "SECURITY_PATCH",
                severity = HygieneSeverity.WARNING,
                title = t("Патч безопасности: $patch (устарел)", "Security patch: $patch (outdated)"),
                detail = t(
                    "Обновление безопасности старше $STALE_PATCH_MONTHS мес. ($patchAge мес.). Проверьте наличие обновлений системы.",
                    "Security patch is older than $STALE_PATCH_MONTHS months ($patchAge mo). Check for system updates."
                )
            )
            else -> HygieneItem(
                code = "SECURITY_PATCH",
                severity = HygieneSeverity.OK,
                title = t("Патч безопасности: $patch", "Security patch: $patch"),
                detail = t(
                    "Дата патча безопасности, заявленная прошивкой Android.",
                    "Security patch date declared by Android firmware."
                )
            )
        }

        items += when (val count = snapshot.activeRecordingCount) {
            null -> HygieneItem(
                code = "ACTIVE_RECORDINGS",
                severity = HygieneSeverity.INFO,
                title = t("Активные аудиозаписи: недоступно", "Active audio recordings: unavailable"),
                detail = t(
                    "Список активных аудиосессий доступен через публичный API начиная с Android 7.0 (API 24).",
                    "Active recording session counts require the public Android 7.0+ (API 24) AudioManager API."
                )
            )
            0 -> HygieneItem(
                code = "ACTIVE_RECORDINGS",
                severity = HygieneSeverity.OK,
                title = t("Активные аудиозаписи: 0", "Active audio recordings: 0"),
                detail = t(
                    "Android сейчас не сообщает об активных потоках записи. Отсутствие записей здесь не исключает аппаратный перехват.",
                    "Android currently reports no active recording streams. A zero count does not rule out hardware-level capture."
                )
            )
            else -> HygieneItem(
                code = "ACTIVE_RECORDINGS",
                severity = HygieneSeverity.WARNING,
                title = t("Активные аудиозаписи: $count", "Active audio recordings: $count"),
                detail = t(
                    "Android сообщает об активных сессиях записи ($count). Без root система не раскрывает имена сторонних приложений — проверьте системную панель приватности.",
                    "Android reports $count active recording session(s). Non-root apps cannot inspect which third-party app owns them — check Android's Privacy Dashboard."
                )
            )
        }

        items += if (snapshot.externalAudioInputs.isEmpty()) {
            HygieneItem(
                code = "EXTERNAL_AUDIO_INPUT",
                severity = HygieneSeverity.INFO,
                title = t("Аудиовход: встроенный микрофон", "Audio input: built-in microphone"),
                detail = t(
                    "Внешние гарнитуры, USB-C аудиоадаптеры, Bluetooth-микрофоны или заглушки Mic-Lock не подключены.",
                    "No wired headset, USB-C audio adapter, Bluetooth microphone, or passive Mic-Lock plug detected."
                )
            )
        } else {
            val described = snapshot.externalAudioInputs.joinToString(", ") { input ->
                val kindName = when (input.kind) {
                    ExternalAudioInputKind.WIRED_HEADSET -> t("проводная гарнитура / Mic-Lock", "wired headset / Mic-Lock")
                    ExternalAudioInputKind.USB_AUDIO -> t("USB-аудио / Mic-Lock", "USB audio / Mic-Lock")
                    ExternalAudioInputKind.BLUETOOTH -> t("Bluetooth-вход", "Bluetooth input")
                    ExternalAudioInputKind.LINE_IN -> t("линейный вход", "line-in")
                    ExternalAudioInputKind.OTHER -> t("внешний вход", "external input")
                }
                if (input.label.isNullOrBlank()) kindName else "$kindName (${input.label})"
            }
            val hasPassiveCandidate = snapshot.externalAudioInputs.any {
                it.kind == ExternalAudioInputKind.WIRED_HEADSET || it.kind == ExternalAudioInputKind.USB_AUDIO
            }
            HygieneItem(
                code = "EXTERNAL_AUDIO_INPUT",
                severity = HygieneSeverity.INFO,
                title = t(
                    "Внешний аудиовход: ${snapshot.externalAudioInputs.size}",
                    "External audio input: ${snapshot.externalAudioInputs.size}"
                ),
                detail = if (hasPassiveCandidate) {
                    t(
                        "Обнаружено: $described. Пассивная заглушка типа Mic-Lock перенаправляет стандартный микрофонный вход, но отдельные приложения или режимы OEM всё равно могут выбирать встроенный микрофон.",
                        "Detected: $described. A passive Mic-Lock plug redirects default microphone routing, though specific apps or OEM modes may still select an internal microphone."
                    )
                } else {
                    t(
                        "Обнаружено: $described. Учитывайте активный Bluetooth/внешний микрофон при оценке приватности.",
                        "Detected: $described. Account for active Bluetooth or external microphone routing during private conversations."
                    )
                }
            )
        }

        if (snapshot.usbDataConnected != null) {
            items += if (snapshot.usbDataConnected) {
                HygieneItem(
                    code = "USB_DATA_CONNECTED",
                    severity = HygieneSeverity.WARNING,
                    title = t("Подключён USB-кабель (данные/зарядка от ПК)", "USB host connection active"),
                    detail = t(
                        "Физическое USB-подключение расширяет поверхность извлечения данных (класс UFED/ADB). Вне доверенного ПК используйте только зарядку или USB data-blocker и выключите отладку по USB.",
                        "Active USB host links expand physical extraction surface (UFED/ADB class). Outside trusted hosts, use charge-only mode or a USB data blocker and disable USB debugging."
                    )
                )
            } else {
                HygieneItem(
                    code = "USB_DATA_CONNECTED",
                    severity = HygieneSeverity.OK,
                    title = t("USB-подключение к хосту: нет", "USB host connection: none"),
                    detail = t(
                        "Телефон не подключён по USB к компьютеру или внешнему хосту.",
                        "Device is not connected over USB to a computer or external host."
                    )
                )
            }
        }

        if (snapshot.enabledAccessibilityServiceCount != null) {
            val accCount = snapshot.enabledAccessibilityServiceCount
            items += if (accCount > 0) {
                HygieneItem(
                    code = "ACCESSIBILITY_SERVICES",
                    severity = HygieneSeverity.WARNING,
                    title = t("Службы спецвозможностей активны: $accCount", "Accessibility services enabled: $accCount"),
                    detail = t(
                        "Службы Accessibility могут читать содержимое экрана, включая переписку в защищённых мессенджерах (класс шпионского ПО / NoviSpy / сталкервара). Проверьте список в системных настройках и оставьте только доверенные.",
                        "Accessibility services can read on-screen text, including encrypted messenger chats (stalkerware / spyware class). Audit enabled services in Android Accessibility settings."
                    )
                )
            } else {
                HygieneItem(
                    code = "ACCESSIBILITY_SERVICES",
                    severity = HygieneSeverity.OK,
                    title = t("Службы спецвозможностей: 0", "Accessibility services: 0"),
                    detail = t(
                        "Сторонние службы чтения экрана через Accessibility не включены.",
                        "No third-party Accessibility screen-reading services are enabled."
                    )
                )
            }
        }

        if (snapshot.buildTestKeys != null) {
            items += if (snapshot.buildTestKeys) {
                HygieneItem(
                    code = "BUILD_INTEGRITY_TAGS",
                    severity = HygieneSeverity.WARNING,
                    title = t("Прошивка с test-keys (не release-keys)", "Firmware signed with test-keys"),
                    detail = t(
                        "Сборка Android помечена как test-keys. Неподписанные или кастомные сборки могут ослаблять Verified Boot и устойчивость к персистентным имплантам.",
                        "Android build reports test-keys instead of release-keys, which can weaken Verified Boot guarantees."
                    )
                )
            } else {
                HygieneItem(
                    code = "BUILD_INTEGRITY_TAGS",
                    severity = HygieneSeverity.OK,
                    title = t("Подпись прошивки: release-keys", "Firmware signature: release-keys"),
                    detail = t(
                        "Прошивка сообщает стандартные теги релизной сборки.",
                        "Firmware reports standard release-signed build tags."
                    )
                )
            }
        }

        if (snapshot.uptimeDays != null) {
            val days = snapshot.uptimeDays.coerceAtLeast(0)
            items += if (days >= 7) {
                HygieneItem(
                    code = "REBOOT_HYGIENE",
                    severity = HygieneSeverity.INFO,
                    title = t("Без перезагрузки: $days дн. (рекомендуется перезагрузка)", "Uptime: $days days (reboot recommended)"),
                    detail = t(
                        "Периодическая полная перезагрузка смартфона (раз в несколько дней) сбрасывает непостоянные резидентные эксплойты в ОЗУ (класс Pegasus/Predator/Graphite). Это базовая гигиена, не детектор.",
                        "Periodic full device reboots evict non-persistent in-memory zero-click implants (Pegasus/Predator/Graphite class). This is defensive hygiene, not malware detection."
                    )
                )
            } else {
                HygieneItem(
                    code = "REBOOT_HYGIENE",
                    severity = HygieneSeverity.OK,
                    title = t("Время работы после перезагрузки: $days дн.", "Uptime since reboot: $days day(s)"),
                    detail = t(
                        "Устройство перезагружалось менее недели назад.",
                        "Device was rebooted within the last 7 days."
                    )
                )
            }
        }

        val warnings = items.count { it.severity == HygieneSeverity.WARNING }
        val summary = if (warnings == 0) {
            t("Критических замечаний гигиены не выявлено", "No hygiene warnings flagged")
        } else {
            t("Требуют внимания: $warnings", "Items needing attention: $warnings")
        }
        return DeviceHygieneAssessment(items = items, warningCount = warnings, summary = summary)
    }

    internal fun patchAgeMonths(patch: String?, referenceYear: Int?, referenceMonth: Int?): Int? {
        if (patch == null || referenceYear == null || referenceMonth == null) return null
        val parts = patch.split("-")
        if (parts.size < 2) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        if (month !in 1..12 || referenceMonth !in 1..12) return null
        return ((referenceYear - year) * 12 + (referenceMonth - month)).coerceAtLeast(0)
    }
}
