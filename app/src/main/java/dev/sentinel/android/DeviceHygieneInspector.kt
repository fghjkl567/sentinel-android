package dev.sentinel.android

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import java.util.Calendar
import java.util.concurrent.TimeUnit

internal object DeviceHygieneInspector {
    fun inspect(context: Context): DeviceHygieneSnapshot {
        val app = context.applicationContext
        val keyguard = app.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val deviceSecure = runCatching { keyguard?.isDeviceSecure }.getOrNull()
        val adbEnabled = readGlobalFlag(app, Settings.Global.ADB_ENABLED)
        val developerOptionsEnabled = readGlobalFlag(app, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
        val securityPatch = Build.VERSION.SECURITY_PATCH?.trim()?.takeIf { it.isNotEmpty() }

        val usbDataConnected = runCatching {
            val batteryIntent = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1
            if (plugged < 0) null else (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0
        }.getOrNull()

        val enabledAccessibilityCount = runCatching {
            val enabledFlag = Settings.Secure.getInt(app.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
            if (enabledFlag == 0) {
                0
            } else {
                val raw = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                raw?.split(':')?.count { it.isNotBlank() } ?: 0
            }
        }.getOrNull()

        val buildTestKeys = runCatching {
            Build.TAGS?.contains("test-keys", ignoreCase = true) ?: false
        }.getOrNull()

        val uptimeDays = runCatching {
            TimeUnit.MILLISECONDS.toDays(SystemClock.elapsedRealtime()).toInt().coerceAtLeast(0)
        }.getOrNull()

        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val activeRecordingCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && audioManager != null) {
            runCatching { audioManager.activeRecordingConfigurations.size }.getOrNull()
        } else {
            null
        }
        val externalInputs = if (audioManager != null) {
            runCatching {
                audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
                    .mapNotNull { classifyExternalInput(it) }
                    .distinct()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val now = Calendar.getInstance()
        return DeviceHygieneSnapshot(
            deviceSecure = deviceSecure,
            adbEnabled = adbEnabled,
            developerOptionsEnabled = developerOptionsEnabled,
            securityPatch = securityPatch,
            activeRecordingCount = activeRecordingCount,
            externalAudioInputs = externalInputs,
            referenceYear = now.get(Calendar.YEAR),
            referenceMonth = now.get(Calendar.MONTH) + 1,
            usbDataConnected = usbDataConnected,
            enabledAccessibilityServiceCount = enabledAccessibilityCount,
            buildTestKeys = buildTestKeys,
            uptimeDays = uptimeDays
        )
    }

    private fun readGlobalFlag(context: Context, key: String): Boolean? = runCatching {
        when (Settings.Global.getInt(context.contentResolver, key, -1)) {
            0 -> false
            1 -> true
            else -> null
        }
    }.getOrNull()

    private fun classifyExternalInput(device: AudioDeviceInfo): ExternalAudioInput? {
        val type = device.type
        val kind = when {
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> ExternalAudioInputKind.WIRED_HEADSET
            type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                type == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && type == AudioDeviceInfo.TYPE_USB_HEADSET) ->
                ExternalAudioInputKind.USB_AUDIO
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_HEADSET) ->
                ExternalAudioInputKind.BLUETOOTH
            type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                type == AudioDeviceInfo.TYPE_LINE_DIGITAL ->
                ExternalAudioInputKind.LINE_IN
            else -> null
        } ?: return null
        val label = device.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        return ExternalAudioInput(kind = kind, label = label)
    }
}
