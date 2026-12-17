package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Build
import androidx.core.content.ContextCompat
import java.security.KeyStore

data class DeviceCapabilityProfile(
    val androidVersion: String,
    val apiLevel: Int,
    val deviceName: String,
    val hasTelephony: Boolean,
    val hasMicrophone: Boolean,
    val microphonePermission: Boolean,
    val fineLocationPermission: Boolean,
    val supportedSampleRates: List<Int>,
    val androidKeystoreAvailable: Boolean,
    val audioHardware: AudioHardwareCapabilities = AudioHardwareCapabilities()
) {
    companion object {
        private val sampleRateCandidates = listOf(48_000, 44_100, 32_000, 16_000)

        fun inspect(context: Context): DeviceCapabilityProfile {
            val pm = context.packageManager
            val rates = sampleRateCandidates.filter { rate ->
                AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) > 0
            }
            val keystoreAvailable = runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }.isSuccess
            return DeviceCapabilityProfile(
                androidVersion = Build.VERSION.RELEASE ?: "—",
                apiLevel = Build.VERSION.SDK_INT,
                deviceName = listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "—" },
                hasTelephony = pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
                hasMicrophone = pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE),
                microphonePermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                fineLocationPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED,
                supportedSampleRates = rates,
                androidKeystoreAvailable = keystoreAvailable,
                audioHardware = AudioHardwareCapabilities.inspect(context)
            )
        }
    }
}
