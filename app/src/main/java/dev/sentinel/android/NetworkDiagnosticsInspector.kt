package dev.sentinel.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build

internal data class NetworkLinkSnapshot(
    val activeTransport: String,
    val dnsServers: List<String>,
    val privateDnsMode: String,
    val isMetered: Boolean,
    val hasActiveVpn: Boolean
)

internal object NetworkDiagnosticsInspector {
    fun inspect(context: Context): NetworkLinkSnapshot {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkLinkSnapshot("Unavailable", emptyList(), "Unknown", false, false)

        return try {
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            val link = active?.let { cm.getLinkProperties(it) }
            val transport = when {
                caps == null -> "None"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Other"
            }
            val dnsList = link?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
            val privateDns = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && link != null) {
                when {
                    link.isPrivateDnsActive && !link.privateDnsServerName.isNullOrBlank() ->
                        "Strict (${link.privateDnsServerName})"
                    link.isPrivateDnsActive -> "Automatic (DoT)"
                    else -> "Off"
                }
            } else {
                "Android < 9 (N/A)"
            }
            val metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)?.not() ?: false
            val hasVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            NetworkLinkSnapshot(
                activeTransport = transport,
                dnsServers = dnsList,
                privateDnsMode = privateDns,
                isMetered = metered,
                hasActiveVpn = hasVpn
            )
        } catch (_: SecurityException) {
            NetworkLinkSnapshot("Permission unavailable", emptyList(), "Unavailable", false, false)
        }
    }
}
