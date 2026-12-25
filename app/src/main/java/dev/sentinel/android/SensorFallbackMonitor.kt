package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlin.math.sqrt
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Inspects OS audio-session telemetry, mute flags, external audio inputs, and magnetometer EMF
 * readings so Sentinel keeps providing actionable diagnostics when Android privacy toggles
 * mute the microphone or camera. Never bypasses Android sensor privacy switches.
 */
internal object SensorFallbackMonitor {
    fun readSnapshot(
        context: Context,
        consecutiveZeroAudioFrames: Int = 0,
        cameraBusyByOtherApp: Boolean = false,
        cameraOsDisabled: Boolean = false,
        magneticFieldMicroTesla: Float? = null,
        magneticBaselineMicroTesla: Float? = null,
        emfThresholdMicroTesla: Float = SensorAvailabilitySnapshot.DEFAULT_EMF_THRESHOLD_UT
    ): SensorAvailabilitySnapshot {
        val app = context.applicationContext
        val micGranted = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val micMuted = runCatching { audioManager?.isMicrophoneMute == true }.getOrDefault(false)
        val audioMode = runCatching { audioManager?.mode ?: AudioManager.MODE_NORMAL }.getOrDefault(AudioManager.MODE_NORMAL)
        val callOrVoip = audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_IN_COMMUNICATION

        val otherRecordings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && audioManager != null) {
            runCatching {
                audioManager.activeRecordingConfigurations.size
            }.getOrDefault(0)
        } else 0

        val externalInput = if (audioManager != null) {
            runCatching {
                audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).any { dev ->
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                        dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                }
            }.getOrDefault(false)
        } else false

        val sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val hasMag = runCatching { sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null }.getOrDefault(false)

        return SensorAvailabilitySnapshot(
            micPermissionGranted = micGranted,
            micOsMuted = micMuted,
            consecutiveZeroAudioFrames = consecutiveZeroAudioFrames,
            otherActiveRecordingsCount = otherRecordings,
            callOrVoipModeActive = callOrVoip,
            externalAudioInputConnected = externalInput,
            cameraOsDisabled = cameraOsDisabled,
            cameraBusyByOtherApp = cameraBusyByOtherApp,
            magnetometerAvailable = hasMag,
            magneticFieldMicroTesla = magneticFieldMicroTesla,
            magneticBaselineMicroTesla = magneticBaselineMicroTesla,
            emfAnomalyThresholdMicroTesla = emfThresholdMicroTesla
        )
    }

    suspend fun sampleMagnetometerMicroTesla(context: Context, timeoutMs: Long = 1_500L): Float? {
        val sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return null
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) ?: return null
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        if (event.values.size < 3) return
                        val x = event.values[0]
                        val y = event.values[1]
                        val z = event.values[2]
                        val mag = sqrt(x * x + y * y + z * z)
                        sensorManager.unregisterListener(this)
                        if (cont.isActive) cont.resume(mag)
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                val registered = runCatching {
                    sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                }.getOrDefault(false)
                if (!registered && cont.isActive) {
                    cont.resume(null)
                }
                cont.invokeOnCancellation {
                    runCatching { sensorManager.unregisterListener(listener) }
                }
            }
        }
    }
}
