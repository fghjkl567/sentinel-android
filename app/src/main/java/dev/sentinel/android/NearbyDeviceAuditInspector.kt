package dev.sentinel.android

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Strictly passive observer collecting cached nearby Wi-Fi APs/hotspots, paired Bluetooth
 * devices (when permitted), and connected external audio peripherals for NearbyDeviceExposureAnalyzer.
 * Performs zero active probing, zero packet injection, and zero network requests.
 */
internal object NearbyDeviceAuditInspector {
    @SuppressLint("MissingPermission")
    fun inspectPassive(
        context: Context,
        liveUltrasonicDetected: Boolean = false,
        room2gAnomalyActive: Boolean = false
    ): NearbyEnvironmentReport {
        val app = context.applicationContext
        val observations = mutableListOf<NearbySignalObservation>()

        // 1. Passive cached Wi-Fi scan results (no active startScan)
        val hasFine = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasFine) {
            val wifiManager = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val scanResults = runCatching { wifiManager?.scanResults.orEmpty() }.getOrDefault(emptyList())
            for (ap in scanResults.take(40)) {
                @Suppress("DEPRECATION")
                val ssid = ap.SSID?.trim().orEmpty()
                observations += NearbySignalObservation(
                    id = "wifi_${ap.BSSID ?: ssid}",
                    transport = NearbySignalTransport.WIFI_AP_OR_HOTSPOT,
                    displayName = ssid.ifEmpty { "<Hidden SSID>" },
                    rssiDbm = ap.level,
                    wifiCapabilities = ap.capabilities.orEmpty(),
                    isHiddenSsid = ssid.isEmpty()
                )
            }
        }

        // 2. Paired Bluetooth devices (when BLUETOOTH_CONNECT granted on API 31+ or < 31)
        val btAllowed = Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (btAllowed) {
            val btManager = app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val bonded = runCatching { btManager?.adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
            for (dev in bonded.take(25)) {
                val name = runCatching { dev.name }.getOrNull().orEmpty().ifEmpty { "Bluetooth device" }
                observations += NearbySignalObservation(
                    id = "bt_${dev.address ?: name}",
                    transport = NearbySignalTransport.BLUETOOTH_AUDIO_OR_BONDED,
                    displayName = name
                )
            }
        }

        // 3. Connected external audio devices (headsets, USB mics, BT SCO)
        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val inputs = runCatching { audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS).orEmpty() }.getOrDefault(emptyArray())
        for (dev in inputs) {
            if (dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            ) {
                observations += NearbySignalObservation(
                    id = "audio_${dev.id}",
                    transport = NearbySignalTransport.USB_PERIPHERAL,
                    displayName = dev.productName?.toString()?.ifBlank { "External audio input" } ?: "External audio input"
                )
            }
        }

        return NearbyDeviceExposureAnalyzer.analyze(
            observations = observations,
            liveUltrasonicDetected = liveUltrasonicDetected,
            room2gAnomalyActive = room2gAnomalyActive
        )
    }
}
