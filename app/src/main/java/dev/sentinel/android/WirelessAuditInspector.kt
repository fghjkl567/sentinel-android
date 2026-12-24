package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat

internal data class PassiveWirelessSnapshot(
    val wifiNetworks: List<WifiApObservation> = emptyList(),
    val bleObservations: List<BleAdvObservation> = emptyList(),
    val wifiNote: String? = null,
    val bleNote: String? = null
)

internal object WirelessAuditInspector {
    fun inspectPassive(context: Context): PassiveWirelessSnapshot {
        val app = context.applicationContext
        val isRussian = UiText.isRussian(app)
        val hasFineLocation = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasWifiState = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_WIFI_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val wifiPair = if (!hasFineLocation || !hasWifiState) {
            emptyList<WifiApObservation>() to UiText.get(
                isRussian,
                "Для чтения кэша Wi-Fi требуется разрешение точной геолокации (то же, что и для сот).",
                "Reading passive Wi-Fi scan cache requires precise location permission (same as cellular)."
            )
        } else {
            runCatching {
                val manager = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val results = manager?.scanResults.orEmpty().map { sr ->
                    @Suppress("DEPRECATION")
                    WifiApObservation(
                        ssid = sr.SSID.orEmpty(),
                        bssid = sr.BSSID.orEmpty(),
                        capabilities = sr.capabilities.orEmpty(),
                        frequencyMhz = sr.frequency,
                        levelDbm = sr.level
                    )
                }
                results to null
            }.getOrElse {
                emptyList<WifiApObservation>() to UiText.get(
                    isRussian,
                    "Android не предоставил пассивный список Wi-Fi сетей.",
                    "Android did not return the passive Wi-Fi scan cache."
                )
            }
        }

        val bleNote = UiText.get(
            isRussian,
            "Пассивный BLE-анализатор готов (фоновое сканирование по умолчанию отключено; активный BLE-приём требует отдельного разрешения BLUETOOTH_SCAN).",
            "Passive BLE tracker classifier ready (background scanning is off by default; live BLE capture requires separate BLUETOOTH_SCAN permission)."
        )
        return PassiveWirelessSnapshot(
            wifiNetworks = wifiPair.first,
            bleObservations = emptyList(),
            wifiNote = wifiPair.second,
            bleNote = bleNote
        )
    }
}
