package dev.sentinel.android.legacy

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.telephony.cdma.CdmaCellLocation
import android.telephony.gsm.GsmCellLocation
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.sentinel.android.BeaconScanResult
import dev.sentinel.android.CellularCipherAssessment
import dev.sentinel.android.CellularRiskAnalyzer
import dev.sentinel.android.PcmFrameBuffer
import dev.sentinel.android.SpectrumAnalyzer
import dev.sentinel.android.UltrasonicBeaconDetector
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Isolated minimum-SDK legacy Sentinel client using pure Android Framework Views
 * (zero Compose / zero AndroidX / zero INTERNET) and reusing Pure Kotlin :core:model DSP & analyzers.
 */
class LegacyMainActivity : Activity(), SensorEventListener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioRunning = AtomicBoolean(false)
    private val maskingRunning = AtomicBoolean(false)
    private var audioThread: Thread? = null
    private var maskingThread: Thread? = null

    private lateinit var audioStatusText: TextView
    private lateinit var spectrumView: LegacySpectrumView
    private lateinit var cellStatusText: TextView
    private lateinit var magStatusText: TextView
    private lateinit var audioToggleBtn: Button
    private lateinit var maskToggleBtn: Button

    private var sensorManager: SensorManager? = null
    private var magSensor: Sensor? = null
    private var magBaselineUt: Float = 48f
    private var lastMagUt: Float? = null

    private val isRussian: Boolean
        get() = Locale.getDefault().language.equals("ru", ignoreCase = true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        val root = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B0F17")) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(16)
            setPadding(pad, pad, pad, pad)
        }
        root.addView(container)

        container.addView(heading(if (isRussian) "SENTINEL LEGACY (minSdk 14)" else "SENTINEL LEGACY (minSdk 14)"))
        container.addView(
            bodyText(LegacySecurityBoundaries.describe(Build.VERSION.SDK_INT, isRussian), "#9DB4D4")
        )

        // 1. Acoustic spectrum & HF/US monitor
        container.addView(sectionTitle(if (isRussian) "1. Спектр и ВЧ/УЗ (blocking AudioRecord)" else "1. Spectrum & HF/US (blocking AudioRecord)"))
        audioStatusText = bodyText(if (isRussian) "Микрофон остановлен · 0 файлов на диске" else "Microphone stopped · 0 files on disk")
        container.addView(audioStatusText)
        spectrumView = LegacySpectrumView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(120)
            ).apply { topMargin = dp(6); bottomMargin = dp(8) }
        }
        container.addView(spectrumView)
        audioToggleBtn = actionButton(if (isRussian) "Запустить анализ микрофона" else "Start microphone analysis") {
            if (audioRunning.get()) stopAudio() else startAudio()
        }
        container.addView(audioToggleBtn)

        // 2. Offline pink-noise masking (speaker only)
        container.addView(sectionTitle(if (isRussian) "2. Локальная маскировка (динамик)" else "2. Local acoustic masking (speaker)"))
        maskToggleBtn = actionButton(if (isRussian) "Включить розовый шум" else "Start pink noise masking") {
            if (maskingRunning.get()) stopMasking() else startMasking()
        }
        container.addView(maskToggleBtn)

        // 3. Legacy cellular snapshot
        container.addView(sectionTitle(if (isRussian) "3. Сотовая сеть (офлайн-эвристики)" else "3. Cellular snapshot (offline heuristics)"))
        cellStatusText = bodyText(if (isRussian) "Нажмите кнопку для снимка БС." else "Tap below to read current cell.")
        container.addView(cellStatusText)
        container.addView(
            actionButton(if (isRussian) "Считать базовую станцию" else "Read serving cell") {
                readLegacyCell()
            }
        )

        // 4. Magnetometer EMF sweep (0 dangerous permissions)
        container.addView(sectionTitle(if (isRussian) "4. Магнитометр (поиск электроники, мкТл)" else "4. Magnetometer EMF sweep (µT)"))
        magStatusText = bodyText(if (isRussian) "Ожидание датчика…" else "Waiting for sensor…")
        container.addView(magStatusText)
        container.addView(
            actionButton(if (isRussian) "Калибровать фон магнитометра" else "Calibrate magnetometer baseline") {
                lastMagUt?.let { magBaselineUt = it }
            }
        )

        setContentView(root)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        magSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (magSensor == null) {
            magStatusText.text = if (isRussian) "Магнитометр недоступен на этом устройстве." else "Magnetometer unavailable on this device."
        }
    }

    override fun onResume() {
        super.onResume()
        val sm = sensorManager
        val s = magSensor
        if (sm != null && s != null) {
            sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        sensorManager?.unregisterListener(this)
        stopAudio()
        stopMasking()
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_MAGNETIC_FIELD || event.values.size < 3) return
        val mag = sqrt(
            event.values[0] * event.values[0] +
                event.values[1] * event.values[1] +
                event.values[2] * event.values[2]
        )
        lastMagUt = mag
        val delta = kotlin.math.abs(mag - magBaselineUt)
        val alert = delta >= 25f
        magStatusText.setTextColor(if (alert) Color.parseColor("#FF6B6B") else Color.parseColor("#E6EDF7"))
        magStatusText.text = if (isRussian) {
            "Поле: ${mag.roundToInt()} мкТл · фон ${magBaselineUt.roundToInt()} мкТл · Δ${delta.roundToInt()} мкТл" +
                if (alert) " ⚠ ВСПЛЕСК!" else ""
        } else {
            "Field: ${mag.roundToInt()} µT · base ${magBaselineUt.roundToInt()} µT · Δ${delta.roundToInt()} µT" +
                if (alert) " ⚠ SPIKE!" else ""
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @SuppressLint("MissingPermission")
    private fun startAudio() {
        if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        stopMasking()
        if (!audioRunning.compareAndSet(false, true)) return
        audioToggleBtn.text = if (isRussian) "Остановить микрофон" else "Stop microphone"

        audioThread = Thread {
            var recorder: AudioRecord? = null
            var chosenRate = 0
            for (rate in LegacySecurityBoundaries.PREFERRED_SAMPLE_RATES) {
                val minBuf = AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) continue
                val candidate = try {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
                } catch (_: Throwable) {
                    null
                }
                if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                    recorder = candidate
                    chosenRate = rate
                    break
                } else {
                    runCatching { candidate?.release() }
                }
            }

            if (recorder == null) {
                audioRunning.set(false)
                mainHandler.post {
                    audioStatusText.text = if (isRussian) "Не удалось открыть AudioRecord." else "Could not initialize AudioRecord."
                    audioToggleBtn.text = if (isRussian) "Запустить анализ микрофона" else "Start microphone analysis"
                }
                return@Thread
            }

            val frameBuffer = PcmFrameBuffer(2048)
            val detector = UltrasonicBeaconDetector()
            val bandLabels = SpectrumAnalyzer.bandLabels(chosenRate)
            try {
                recorder.startRecording()
                while (audioRunning.get()) {
                    // Blocking read works identically from Android 4.0 (API 14) to Android 15 (API 35)
                    val read = recorder.read(frameBuffer.samples, frameBuffer.filled, frameBuffer.remaining)
                    if (read <= 0) continue
                    if (frameBuffer.advance(read)) {
                        var sumSq = 0.0
                        val buf = frameBuffer.samples
                        for (i in buf.indices) {
                            val norm = buf[i] / 32768.0
                            sumSq += norm * norm
                        }
                        val rms = sqrt(sumSq / buf.size).coerceAtLeast(1e-6)
                        val dbfs = (20.0 * log10(rms)).coerceAtLeast(-120.0)
                        val analyzed = SpectrumAnalyzer.analyzeFrame(buf, chosenRate)
                        val labeledBands = bandLabels.zip(analyzed.legacyBandsDbfs)
                        val usScan = detector.analyze(analyzed.normalized)
                        val usText = when (usScan) {
                            is BeaconScanResult.Detected ->
                                if (isRussian) {
                                    " · ВЧ/УЗ ${usScan.detection.frequencyHz.roundToInt()} Гц!"
                                } else {
                                    " · HF/US ${usScan.detection.frequencyHz.roundToInt()} Hz!"
                                }
                            else -> ""
                        }
                        frameBuffer.reset()
                        mainHandler.post {
                            audioStatusText.text = "${chosenRate / 1000} kHz · ${"%.1f".format(Locale.US, dbfs)} dBFS$usText"
                            spectrumView.updateBands(labeledBands)
                        }
                    }
                }
            } catch (_: Throwable) {
                // Handled on exit
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                audioRunning.set(false)
                mainHandler.post {
                    audioToggleBtn.text = if (isRussian) "Запустить анализ микрофона" else "Start microphone analysis"
                }
            }
        }.apply {
            name = "sentinel-legacy-audio"
            start()
        }
    }

    private fun stopAudio() {
        audioRunning.set(false)
        audioThread?.interrupt()
        audioThread = null
    }

    @Suppress("DEPRECATION")
    private fun startMasking() {
        stopAudio()
        if (!maskingRunning.compareAndSet(false, true)) return
        maskToggleBtn.text = if (isRussian) "Остановить розовый шум" else "Stop pink noise masking"

        maskingThread = Thread {
            val rate = 44_100
            val minBuf = AudioTrack.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val track = try {
                AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    rate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2,
                    AudioTrack.MODE_STREAM
                )
            } catch (_: Throwable) {
                null
            }
            if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                maskingRunning.set(false)
                mainHandler.post {
                    maskToggleBtn.text = if (isRussian) "Включить розовый шум" else "Start pink noise masking"
                }
                return@Thread
            }
            val buf = ShortArray(2048)
            var b0 = 0.0; var b1 = 0.0; var b2 = 0.0
            var rng = 0x5EED1234L
            try {
                track.play()
                while (maskingRunning.get()) {
                    for (i in buf.indices) {
                        rng = rng * 6364136223846793005L + 1442695040888963407L
                        val white = ((rng ushr 33).toInt().toDouble() / Int.MAX_VALUE) * 2.0 - 1.0
                        b0 = 0.99765 * b0 + white * 0.0990460
                        b1 = 0.96300 * b1 + white * 0.2965164
                        b2 = 0.57000 * b2 + white * 1.0526913
                        val pink = ((b0 + b1 + b2 + white * 0.1848) * 0.15).coerceIn(-0.8, 0.8)
                        buf[i] = (pink * Short.MAX_VALUE).toInt().toShort()
                    }
                    track.write(buf, 0, buf.size)
                }
            } catch (_: Throwable) {
                // Stopped
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
                maskingRunning.set(false)
                mainHandler.post {
                    maskToggleBtn.text = if (isRussian) "Включить розовый шум" else "Start pink noise masking"
                }
            }
        }.apply {
            name = "sentinel-legacy-masking"
            start()
        }
    }

    private fun stopMasking() {
        maskingRunning.set(false)
        maskingThread?.interrupt()
        maskingThread = null
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readLegacyCell() {
        if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 102)
            return
        }
        val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        if (tm == null) {
            cellStatusText.text = if (isRussian) "Служба телефонии недоступна." else "Telephony service unavailable."
            return
        }
        val operator = tm.networkOperator.orEmpty()
        val mcc = if (operator.length >= 3) operator.substring(0, 3) else null
        val mnc = if (operator.length > 3) operator.substring(3) else null
        val tech = when (tm.networkType) {
            TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_GSM -> "GSM"
            TelephonyManager.NETWORK_TYPE_UMTS,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSPAP -> "WCDMA"
            TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
            TelephonyManager.NETWORK_TYPE_CDMA,
            TelephonyManager.NETWORK_TYPE_1xRTT,
            TelephonyManager.NETWORK_TYPE_EVDO_0,
            TelephonyManager.NETWORK_TYPE_EVDO_A,
            TelephonyManager.NETWORK_TYPE_EVDO_B -> "CDMA"
            else -> "UNKNOWN"
        }
        val loc = runCatching { tm.cellLocation }.getOrNull()
        val (lac, cid) = when (loc) {
            is GsmCellLocation -> loc.lac.toLong().takeIf { it >= 0 } to loc.cid.toLong().takeIf { it >= 0 }
            is CdmaCellLocation -> loc.networkId.toLong().takeIf { it >= 0 } to loc.baseStationId.toLong().takeIf { it >= 0 }
            else -> null to null
        }
        val sample = CellularRiskAnalyzer.CellSample(
            technology = tech,
            registered = cid != null,
            identity = "${mcc ?: "?"}/${mnc ?: "?"} LAC=${lac ?: "?"} CID=${cid ?: "?"}",
            signalDbm = Int.MAX_VALUE,
            mcc = mcc,
            mnc = mnc,
            areaCode = lac,
            cellId = cid
        )
        val findings = CellularRiskAnalyzer.evaluate(listOf(sample), isRussian = isRussian)
        val cipher = CellularCipherAssessment.unknown(observedTechnology = tech)
        cellStatusText.text = buildString {
            append("$tech · ${sample.identity}\n")
            append("${cipher.statusLabel(isRussian)}\n")
            findings.forEach { append("• ${it.title}\n") }
        }.trim()
    }

    private fun heading(text: String) = TextView(this).apply {
        this.text = text
        textSize = 18f
        setTextColor(Color.parseColor("#5EA8FF"))
        setPadding(0, 0, 0, dp(8))
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTextColor(Color.parseColor("#FFFFFF"))
        setPadding(0, dp(14), 0, dp(4))
    }

    private fun bodyText(text: String, hexColor: String = "#E6EDF7") = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Color.parseColor(hexColor))
        setPadding(0, dp(2), 0, dp(6))
    }

    private fun actionButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4); bottomMargin = dp(4) }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}

private class LegacySpectrumView(context: Context) : View(context) {
    private val bgPaint = Paint().apply { color = Color.parseColor("#131B2A") }
    private val barPaint = Paint().apply { color = Color.parseColor("#3B82F6") }
    private val hfPaint = Paint().apply { color = Color.parseColor("#EF4444") }
    private var bands: List<Pair<String, Double>> = emptyList()

    fun updateBands(next: List<Pair<String, Double>>) {
        bands = next
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        if (bands.isEmpty()) return
        val barWidth = width.toFloat() / bands.size
        val h = height.toFloat()
        for (i in bands.indices) {
            val (label, db) = bands[i]
            val norm = ((db + 100.0) / 100.0).coerceIn(0.03, 1.0).toFloat()
            val left = i * barWidth + 2f
            val right = (i + 1) * barWidth - 2f
            val top = h * (1f - norm)
            val paint = if (label.contains("18") || label.contains("20")) hfPaint else barPaint
            canvas.drawRect(left, top, right.coerceAtLeast(left + 1f), h, paint)
        }
    }
}
