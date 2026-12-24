package dev.sentinel.android

enum class RadioPerimeterStatus {
    QUIET,
    ACTIVE,
    UNAVAILABLE
}

data class RadioPerimeterSnapshot(
    val airplaneModeOn: Boolean?,
    val wifiEnabled: Boolean?,
    val bluetoothEnabled: Boolean?,
    val nfcEnabled: Boolean?,
    val locationEnabled: Boolean?,
    val nfcHardwarePresent: Boolean = true
)

data class RadioPerimeterItem(
    val code: String,
    val status: RadioPerimeterStatus,
    val title: String,
    val detail: String
)

data class RadioPerimeterAssessment(
    val items: List<RadioPerimeterItem>,
    val activeRadioCount: Int,
    val readyForPrivateMeeting: Boolean,
    val summary: String
)

object RadioPerimeterEvaluator {
    fun evaluate(snapshot: RadioPerimeterSnapshot, isRussian: Boolean): RadioPerimeterAssessment {
        fun t(ru: String, en: String) = if (isRussian) ru else en
        val items = mutableListOf<RadioPerimeterItem>()

        items += when (snapshot.airplaneModeOn) {
            true -> RadioPerimeterItem(
                code = "AIRPLANE_MODE",
                status = RadioPerimeterStatus.QUIET,
                title = t("Режим полёта: включён", "Airplane mode: on"),
                detail = t(
                    "Сотовый радиомодуль переведён в режим полёта (убедитесь, что Wi-Fi и Bluetooth не были включены повторно).",
                    "Cellular radio is in airplane mode (verify Wi-Fi and Bluetooth were not re-enabled separately)."
                )
            )
            false -> RadioPerimeterItem(
                code = "AIRPLANE_MODE",
                status = RadioPerimeterStatus.ACTIVE,
                title = t("Режим полёта: выключен", "Airplane mode: off"),
                detail = t(
                    "Сотовый радиомодуль активен и может обмениваться сигналами с базовыми станциями.",
                    "Cellular radio is active and may communicate with nearby base stations."
                )
            )
            null -> RadioPerimeterItem(
                code = "AIRPLANE_MODE",
                status = RadioPerimeterStatus.UNAVAILABLE,
                title = t("Режим полёта: недоступно", "Airplane mode: unavailable"),
                detail = t(
                    "Android не раскрыл состояние режима полёта.",
                    "Android did not report airplane mode state."
                )
            )
        }

        items += when (snapshot.wifiEnabled) {
            false -> RadioPerimeterItem(
                code = "WIFI",
                status = RadioPerimeterStatus.QUIET,
                title = t("Wi-Fi (2,4 / 5 / 6 ГГц): выключен", "Wi-Fi (2.4 / 5 / 6 GHz): off"),
                detail = t(
                    "Основной переключатель Wi-Fi выключен. Проверьте также фоновый поиск Wi-Fi в настройках геолокации.",
                    "Main Wi-Fi radio is off. Also review background Wi-Fi scanning under Location settings."
                )
            )
            true -> RadioPerimeterItem(
                code = "WIFI",
                status = RadioPerimeterStatus.ACTIVE,
                title = t("Wi-Fi (2,4 / 5 / 6 ГГц): включён", "Wi-Fi (2.4 / 5 / 6 GHz): on"),
                detail = t(
                    "Wi-Fi активен и может передавать probe-запросы или подключаться к точкам доступа.",
                    "Wi-Fi is active and may emit probe requests or connect to access points."
                )
            )
            null -> RadioPerimeterItem(
                code = "WIFI",
                status = RadioPerimeterStatus.UNAVAILABLE,
                title = t("Wi-Fi: недоступно", "Wi-Fi: unavailable"),
                detail = t(
                    "Система не вернула состояние Wi-Fi.",
                    "The system did not report Wi-Fi state."
                )
            )
        }

        items += when (snapshot.bluetoothEnabled) {
            false -> RadioPerimeterItem(
                code = "BLUETOOTH",
                status = RadioPerimeterStatus.QUIET,
                title = t("Bluetooth / BLE: выключен", "Bluetooth / BLE: off"),
                detail = t(
                    "Основной переключатель Bluetooth выключен. Проверьте также фоновый поиск Bluetooth в настройках геолокации.",
                    "Main Bluetooth radio is off. Also review background Bluetooth scanning under Location settings."
                )
            )
            true -> RadioPerimeterItem(
                code = "BLUETOOTH",
                status = RadioPerimeterStatus.ACTIVE,
                title = t("Bluetooth / BLE: включён", "Bluetooth / BLE: on"),
                detail = t(
                    "Bluetooth активен; возможны фоновые маяки BLE и подключение аудиогарнитур.",
                    "Bluetooth is active; BLE broadcasts and wireless audio-microphone links are possible."
                )
            )
            null -> RadioPerimeterItem(
                code = "BLUETOOTH",
                status = RadioPerimeterStatus.UNAVAILABLE,
                title = t("Bluetooth: недоступно", "Bluetooth: unavailable"),
                detail = t(
                    "Система не вернула состояние Bluetooth.",
                    "The system did not report Bluetooth state."
                )
            )
        }

        items += when {
            !snapshot.nfcHardwarePresent -> RadioPerimeterItem(
                code = "NFC",
                status = RadioPerimeterStatus.QUIET,
                title = t("NFC: отсутствует аппаратно", "NFC: hardware absent"),
                detail = t(
                    "На устройстве не заявлен модуль NFC.",
                    "No NFC hardware is declared on this device."
                )
            )
            snapshot.nfcEnabled == false -> RadioPerimeterItem(
                code = "NFC",
                status = RadioPerimeterStatus.QUIET,
                title = t("NFC: выключен", "NFC: off"),
                detail = t(
                    "Бесконтактный интерфейс NFC отключён.",
                    "Contactless NFC radio is turned off."
                )
            )
            snapshot.nfcEnabled == true -> RadioPerimeterItem(
                code = "NFC",
                status = RadioPerimeterStatus.ACTIVE,
                title = t("NFC: включён", "NFC: on"),
                detail = t(
                    "NFC активен на ближней дистанции.",
                    "Short-range NFC interface is enabled."
                )
            )
            else -> RadioPerimeterItem(
                code = "NFC",
                status = RadioPerimeterStatus.UNAVAILABLE,
                title = t("NFC: недоступно", "NFC: unavailable"),
                detail = t(
                    "Система не вернула состояние NFC.",
                    "The system did not report NFC state."
                )
            )
        }

        items += when (snapshot.locationEnabled) {
            false -> RadioPerimeterItem(
                code = "LOCATION",
                status = RadioPerimeterStatus.QUIET,
                title = t("Геолокация: выключена", "Location services: off"),
                detail = t(
                    "Системные службы геолокации отключены.",
                    "System location services are turned off."
                )
            )
            true -> RadioPerimeterItem(
                code = "LOCATION",
                status = RadioPerimeterStatus.ACTIVE,
                title = t("Геолокация: включена", "Location services: on"),
                detail = t(
                    "Системная геолокация (GNSS и сетевые источники) активна для разрешённых приложений.",
                    "System location services (GNSS and network providers) are enabled for permitted apps."
                )
            )
            null -> RadioPerimeterItem(
                code = "LOCATION",
                status = RadioPerimeterStatus.UNAVAILABLE,
                title = t("Геолокация: недоступно", "Location services: unavailable"),
                detail = t(
                    "Система не вернула состояние геолокации.",
                    "The system did not report location services state."
                )
            )
        }

        val activeCount = items.count { it.status == RadioPerimeterStatus.ACTIVE }
        val unavailableCount = items.count { it.status == RadioPerimeterStatus.UNAVAILABLE }
        val ready = activeCount == 0 && unavailableCount == 0
        val summary = when {
            ready -> t("Радио-периметр: все наблюдаемые радиоинтерфейсы выключены", "Radio perimeter: all observed radios are off")
            activeCount > 0 -> t("Активных радиоинтерфейсов: $activeCount", "Active radio interfaces: $activeCount")
            else -> t("Часть радиоинтерфейсов недоступна для проверки ($unavailableCount)", "Some radio states unavailable ($unavailableCount)")
        }
        return RadioPerimeterAssessment(
            items = items,
            activeRadioCount = activeCount,
            readyForPrivateMeeting = ready,
            summary = summary
        )
    }
}
