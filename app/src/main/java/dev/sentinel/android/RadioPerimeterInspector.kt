package dev.sentinel.android

import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings

internal object RadioPerimeterInspector {
    fun inspect(context: Context): RadioPerimeterSnapshot {
        val app = context.applicationContext
        val airplaneModeOn = readGlobalPositive(app, Settings.Global.AIRPLANE_MODE_ON)
        val wifiEnabled = readGlobalPositive(app, Settings.Global.WIFI_ON)
        val bluetoothEnabled = readGlobalPositive(app, Settings.Global.BLUETOOTH_ON)
        val hasNfc = app.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)
        val nfcEnabled = if (hasNfc) {
            runCatching { NfcAdapter.getDefaultAdapter(app)?.isEnabled }.getOrNull()
        } else {
            null
        }
        val locationEnabled = readLocationEnabled(app)
        return RadioPerimeterSnapshot(
            airplaneModeOn = airplaneModeOn,
            wifiEnabled = wifiEnabled,
            bluetoothEnabled = bluetoothEnabled,
            nfcEnabled = nfcEnabled,
            locationEnabled = locationEnabled,
            nfcHardwarePresent = hasNfc
        )
    }

    private fun readGlobalPositive(context: Context, key: String): Boolean? = runCatching {
        val value = Settings.Global.getInt(context.contentResolver, key, -1)
        when {
            value < 0 -> null
            value == 0 -> false
            else -> true
        }
    }.getOrNull()

    private fun readLocationEnabled(context: Context): Boolean? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            manager?.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            val mode = Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.LOCATION_MODE,
                -1
            )
            @Suppress("DEPRECATION")
            when {
                mode < 0 -> null
                mode == Settings.Secure.LOCATION_MODE_OFF -> false
                else -> true
            }
        }
    }.getOrNull()
}
