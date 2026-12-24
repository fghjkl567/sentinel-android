package dev.sentinel.android

internal data class AcousticUiState(
    val permissionGranted: Boolean = false,
    val status: String? = null,
    val isCapturing: Boolean = false,
    val isStopping: Boolean = false,
    val isMeasuringActive: Boolean = false,
    val isMicHoldActive: Boolean = false,
    val micHoldStatus: String? = null,
    val fftWindow: FftWindowFunction = FftWindowFunction.HANN,
    val ultrasonicBand: UltrasonicBandPreset = UltrasonicBandPreset.STANDARD_17_5_20_0,
    val selectedTone: CalibrationTonePreset = CalibrationTonePreset.TONE_1000_HZ,
    val snapshotStatus: String? = null,
    val dbfs: Double? = null,
    val sampleRate: Int? = null,
    val selectedSource: DiagnosticAudioSource? = null,
    val spectrum: List<Double> = emptyList(),
    val waterfallHistory: List<List<Double>> = emptyList(),
    val spectrumHistory: List<SpectrumHistoryEntry> = emptyList(),
    val thresholdDbfs: Float = -30f,
    val summary: AudioLevelSummary = AudioLevelSummary(),
    val noiseFloor: NoiseFloorState = NoiseFloorState(),
    val beaconScan: BeaconScanResult? = null,
    val beaconRules: List<BeaconRule> = emptyList(),
    val peakHoldEnabled: Boolean = false,
    val peakHoldBands: List<Double> = emptyList(),
    val hardwareNearUltrasoundSupported: Boolean? = null
)
