package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.util.Locale

internal data class ConnectedWifiState(
    val onWifi: Boolean = false,
    val onCellularData: Boolean = false,
    /** True ONLY if the currently connected Wi-Fi AP itself is open/unsecured. */
    val connectedWifiOpen: Boolean = false,
    /** Local SHA-256 fingerprint of the currently connected Wi-Fi (Zero-PII; never plaintext). */
    val connectedWifiHash: String? = null
)

/**
 * Inspects strictly the active Wi-Fi connection (never neighbor APs) using existing
 * ACCESS_NETWORK_STATE / ACCESS_WIFI_STATE / ACCESS_FINE_LOCATION permissions.
 * Produces only a Zero-PII SHA-256 fingerprint and open/secured boolean.
 */
internal object ConnectedWifiInspector {
    fun inspect(
        context: Context,
        knownScanResults: List<WifiApObservation> = emptyList()
    ): ConnectedWifiState {
        val app = context.applicationContext
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        var onWifi = false
        var onCell = false
        var transportWifiInfo: WifiInfo? = null

        if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
            if (caps != null) {
                onWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                onCell = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    transportWifiInfo = caps.transportInfo as? WifiInfo
                }
            }
        }

        if (!onWifi) {
            return ConnectedWifiState(
                onWifi = false,
                onCellularData = onCell,
                connectedWifiOpen = false,
                connectedWifiHash = null
            )
        }

        val hasWifiState = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_WIFI_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val hasFineLocation = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val wm = if (hasWifiState) {
            app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        } else null

        @Suppress("DEPRECATION")
        val wifiInfo: WifiInfo? = transportWifiInfo ?: runCatching { wm?.connectionInfo }.getOrNull()

        val rawSsid = if (hasFineLocation) runCatching { wifiInfo?.ssid }.getOrNull() else null
        val rawBssid = if (hasFineLocation) runCatching { wifiInfo?.bssid }.getOrNull() else null
        val hash = TrustedWifiFingerprint.compute(rawSsid, rawBssid)

        var isOpen = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
            val secType = runCatching { wifiInfo.currentSecurityType }.getOrDefault(-1)
            isOpen = secType == WifiInfo.SECURITY_TYPE_OPEN || secType == WifiInfo.SECURITY_TYPE_OWE
        } else if (hasFineLocation) {
            // Fallback on API 23..30: match strictly the connected BSSID/SSID inside scan results
            val cleanBssid = rawBssid?.trim()?.lowercase(Locale.US)
                ?.takeIf { it.isNotEmpty() && it != "02:00:00:00:00:00" }
            val cleanSsid = rawSsid?.trim()?.removeSurrounding("\"")
                ?.takeIf { it.isNotEmpty() && !it.equals("<unknown ssid>", ignoreCase = true) }

            val matchedCapabilities: String? = knownScanResults.firstOrNull { ap ->
                (cleanBssid != null && ap.bssid.equals(cleanBssid, ignoreCase = true)) ||
                    (cleanBssid == null && cleanSsid != null && ap.ssid == cleanSsid)
            }?.capabilities ?: runCatching {
                @Suppress("DEPRECATION")
                wm?.scanResults.orEmpty().firstOrNull { sr ->
                    (cleanBssid != null && sr.BSSID.equals(cleanBssid, ignoreCase = true)) ||
                        (cleanBssid == null && cleanSsid != null && sr.SSID == cleanSsid)
                }?.capabilities
            }.getOrNull()

            if (!matchedCapabilities.isNullOrBlank()) {
                val cap = matchedCapabilities.uppercase(Locale.US)
                isOpen = !cap.contains("WPA") && !cap.contains("RSN") && !cap.contains("SAE") && !cap.contains("WEP")
            }
        }

        return ConnectedWifiState(
            onWifi = true,
            onCellularData = onCell,
            connectedWifiOpen = isOpen,
            connectedWifiHash = hash
        )
    }
}
