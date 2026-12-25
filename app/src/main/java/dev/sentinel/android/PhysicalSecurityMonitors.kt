package dev.sentinel.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import kotlin.math.sqrt

internal class PhysicalSecurityConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun loadUsb(): UsbSecurityConfig = UsbSecurityConfig(
        monitorEnabled = prefs.getBoolean(KEY_USB_MONITOR, true),
        alertOnDataChannel = prefs.getBoolean(KEY_USB_ALERT_DATA, true),
        autoLockOnDataChannel = prefs.getBoolean(KEY_USB_AUTOLOCK, false)
    )

    fun saveUsb(config: UsbSecurityConfig) {
        prefs.edit()
            .putBoolean(KEY_USB_MONITOR, config.monitorEnabled)
            .putBoolean(KEY_USB_ALERT_DATA, config.alertOnDataChannel)
            .putBoolean(KEY_USB_AUTOLOCK, config.autoLockOnDataChannel)
            .apply()
    }

    fun loadAntiTamper(): AntiTamperConfig = AntiTamperConfig(
        armDelaySec = prefs.getInt(KEY_TAMPER_DELAY, AntiTamperConfig.DEFAULT_ARM_DELAY_SEC)
            .coerceIn(AntiTamperConfig.MIN_ARM_DELAY_SEC, AntiTamperConfig.MAX_ARM_DELAY_SEC),
        motionThresholdG = prefs.getFloat(KEY_TAMPER_MOTION, AntiTamperConfig.DEFAULT_MOTION_THRESHOLD_G.toFloat()).toDouble(),
        rotationThresholdRadSec = prefs.getFloat(KEY_TAMPER_ROT, AntiTamperConfig.DEFAULT_ROTATION_THRESHOLD_RAD.toFloat()).toDouble(),
        alertOnPowerUnplug = prefs.getBoolean(KEY_TAMPER_UNPLUG, true),
        autoLockOnTamper = prefs.getBoolean(KEY_TAMPER_AUTOLOCK, false)
    )

    fun saveAntiTamper(config: AntiTamperConfig) {
        prefs.edit()
            .putInt(KEY_TAMPER_DELAY, config.safeArmDelaySec)
            .putFloat(KEY_TAMPER_MOTION, config.safeMotionThresholdG.toFloat())
            .putFloat(KEY_TAMPER_ROT, config.safeRotationThresholdRadSec.toFloat())
            .putBoolean(KEY_TAMPER_UNPLUG, config.alertOnPowerUnplug)
            .putBoolean(KEY_TAMPER_AUTOLOCK, config.autoLockOnTamper)
            .apply()
    }

    companion object {
        private const val FILE = "sentinel_physical_security"
        private const val KEY_USB_MONITOR = "usb_monitor_enabled"
        private const val KEY_USB_ALERT_DATA = "usb_alert_data"
        private const val KEY_USB_AUTOLOCK = "usb_autolock_data"
        private const val KEY_TAMPER_DELAY = "tamper_arm_delay_sec"
        private const val KEY_TAMPER_MOTION = "tamper_motion_g"
        private const val KEY_TAMPER_ROT = "tamper_rot_rad"
        private const val KEY_TAMPER_UNPLUG = "tamper_unplug"
        private const val KEY_TAMPER_AUTOLOCK = "tamper_autolock"
    }
}

/**
 * Passive, root-free USB connection and Juice-Jacking inspector using sticky Android broadcasts
 * and UsbManager.deviceList.
 */
internal object UsbSecurityInspector {
    private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
    private val KNOWN_FUNCTIONS = listOf("mtp", "ptp", "adb", "accessory", "rndis", "ncm", "midi", "hid", "mass_storage")

    fun inspect(context: Context): UsbConnectionSnapshot {
        val app = context.applicationContext
        val batteryIntent = runCatching {
            app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plugged != 0

        val usbIntent = runCatching {
            app.registerReceiver(null, IntentFilter(ACTION_USB_STATE))
        }.getOrNull()
        val usbConnected = usbIntent?.getBooleanExtra("connected", false) == true ||
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0

        val activeFunctions = LinkedHashSet<String>()
        if (usbIntent != null && usbConnected) {
            for (fn in KNOWN_FUNCTIONS) {
                if (usbIntent.getBooleanExtra(fn, false)) {
                    activeFunctions += fn
                }
            }
        }
        val adbEnabledSetting = runCatching {
            Settings.Global.getInt(app.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val adbActive = usbConnected && (activeFunctions.contains("adb") || adbEnabledSetting)

        val hostDevices = runCatching {
            val mgr = app.getSystemService(Context.USB_SERVICE) as? UsbManager
            mgr?.deviceList?.size ?: 0
        }.getOrDefault(0)

        return UsbConnectionSnapshot(
            connected = usbConnected,
            charging = charging,
            dataFunctions = activeFunctions,
            adbActive = adbActive,
            usbHostDevicesCount = hostDevices
        )
    }

    fun isCurrentlyCharging(context: Context): Boolean {
        val batteryIntent = runCatching {
            context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        return (batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }
}

/**
 * Continuous low-overhead listener for Sensor.TYPE_MAGNETIC_FIELD used by the interactive
 * Room Check µT radar. Zero array allocations inside onSensorChanged.
 */
internal class MagneticRadarSensorController(
    context: Context,
    private val onMicroTesla: (Double) -> Unit
) : SensorEventListener {
    private val sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private var lastEmitMs = 0L

    val isAvailable: Boolean get() = sensor != null

    fun start(): Boolean {
        val s = sensor ?: return false
        return sensorManager?.registerListener(this, s, SensorManager.SENSOR_DELAY_UI) == true
    }

    fun stop() {
        runCatching { sensorManager?.unregisterListener(this) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = System.currentTimeMillis()
        if (now - lastEmitMs < 110L) return
        lastEmitMs = now
        val v = event.values
        if (v.size < 3) return
        val mag = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
        onMicroTesla(mag)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/**
 * Continuous Anti-Tamper ("Left phone on table") monitor using accelerometer, gyroscope, and
 * charging state. Zero extra allocations inside sensor callbacks.
 */
internal class AntiTamperSensorController(
    context: Context,
    private val configProvider: () -> AntiTamperConfig,
    private val onSample: (AntiTamperSampleResult) -> Unit
) : SensorEventListener {
    private val app = context.applicationContext
    private val sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private var armed = false
    private var hasBaseline = false
    private var baseAx = 0.0
    private var baseAy = 0.0
    private var baseAz = 9.81
    private var lastAx = 0.0
    private var lastAy = 0.0
    private var lastAz = 9.81
    private var lastGx = 0.0
    private var lastGy = 0.0
    private var lastGz = 0.0
    private var wasChargingWhenArmed = false
    private var isChargingNow = false
    private var lastEmitMs = 0L
    private var powerReceiver: BroadcastReceiver? = null

    val isAvailable: Boolean get() = accel != null

    fun startArmed(): Boolean {
        val a = accel ?: return false
        hasBaseline = false
        armed = true
        wasChargingWhenArmed = UsbSecurityInspector.isCurrentlyCharging(app)
        isChargingNow = wasChargingWhenArmed
        sensorManager?.registerListener(this, a, SensorManager.SENSOR_DELAY_GAME)
        if (gyro != null) {
            sensorManager?.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
        }
        val recv = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                isChargingNow = plugged != 0
                if (armed && hasBaseline) {
                    emitEvaluation()
                }
            }
        }
        powerReceiver = recv
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(recv, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED)
            } else {
                app.registerReceiver(recv, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }
        }
        return true
    }

    fun stop() {
        armed = false
        runCatching { sensorManager?.unregisterListener(this) }
        powerReceiver?.let { r ->
            runCatching { app.unregisterReceiver(r) }
        }
        powerReceiver = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!armed || event.values.size < 3) return
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                lastAx = event.values[0].toDouble()
                lastAy = event.values[1].toDouble()
                lastAz = event.values[2].toDouble()
                if (!hasBaseline) {
                    baseAx = lastAx
                    baseAy = lastAy
                    baseAz = lastAz
                    hasBaseline = true
                    return
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                lastGx = event.values[0].toDouble()
                lastGy = event.values[1].toDouble()
                lastGz = event.values[2].toDouble()
            }
        }
        val now = System.currentTimeMillis()
        if (now - lastEmitMs < 120L) return
        lastEmitMs = now
        if (hasBaseline) {
            emitEvaluation()
        }
    }

    private fun emitEvaluation() {
        val res = AntiTamperEvaluator.evaluateSample(
            baselineAx = baseAx,
            baselineAy = baseAy,
            baselineAz = baseAz,
            ax = lastAx,
            ay = lastAy,
            az = lastAz,
            gx = lastGx,
            gy = lastGy,
            gz = lastGz,
            wasChargingWhenArmed = wasChargingWhenArmed,
            isChargingNow = isChargingNow,
            config = configProvider()
        )
        onSample(res)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
