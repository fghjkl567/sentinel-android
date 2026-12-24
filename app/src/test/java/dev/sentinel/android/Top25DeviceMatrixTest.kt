package dev.sentinel.android

import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import dev.sentinel.android.cell.data.HybridCellRepository
import dev.sentinel.android.cell.data.local.CellTowerDao
import dev.sentinel.android.cell.data.local.CellTowerEntity
import dev.sentinel.android.cell.data.remote.BeaconDbApi
import dev.sentinel.android.cell.data.remote.BeaconDbLocation
import dev.sentinel.android.cell.data.remote.BeaconDbResponse
import dev.sentinel.android.cell.data.remote.UnwiredLabsApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import retrofit2.Response

@RunWith(Parameterized::class)
class Top25DeviceMatrixTest(
    private val device: DeviceProfileSpec
) {
    data class DeviceProfileSpec(
        val rank: Int,
        val name: String,
        val apiLevel: Int,
        val widthPx: Int,
        val heightPx: Int,
        val densityDpi: Int,
        val mcc: String,
        val mnc: Int,
        val sampleRateHz: Int,
        val hasNfc: Boolean,
        val hasWiredJack: Boolean,
        val supports5g: Boolean,
        val isRussianLocale: Boolean
    ) {
        val widthDp: Int get() = (widthPx * 160) / densityDpi
        override fun toString(): String = "#$rank $name (API $apiLevel, ${widthDp}dp, MCC $mcc, ${sampleRateHz}Hz)"
    }

    @Test
    fun audioDspMaskingAndUltrasonicPipelineMatchesDeviceSampleRate() {
        val frameSize = if (device.sampleRateHz >= 44_100) 4096 else 2048
        val tone = ShortArray(frameSize) { i ->
            (8_000.0 * sin(2.0 * PI * 18_500.0 * i / device.sampleRateHz)).roundToInt().toShort()
        }
        val frame = SpectrumAnalyzer.analyzeFrame(tone, device.sampleRateHz)
        assertTrue(frame.legacyBandsDbfs.isNotEmpty())
        assertTrue(SpectrumAnalyzer.maxFrequency(device.sampleRateHz) <= device.sampleRateHz / 2)

        val detector = UltrasonicBeaconDetector()
        var scan: BeaconScanResult = BeaconScanResult.Quiet
        repeat(4) {
            scan = detector.analyze(frame.normalized, emptyList())
        }
        if (device.sampleRateHz < 44_100) {
            assertTrue(
                "Expected UnsupportedSampleRate for ${device.name}",
                scan is BeaconScanResult.UnsupportedSampleRate
            )
        } else {
            assertTrue("Expected HF detection for ${device.name}, got $scan", scan is BeaconScanResult.Detected)
            val det = (scan as BeaconScanResult.Detected).detection
            val audible = PitchDownPreviewGenerator.mappedAudibleFrequencyHz(det.frequencyHz)
            assertTrue(audible in PitchDownPreviewGenerator.MIN_AUDIBLE_HZ..PitchDownPreviewGenerator.MAX_AUDIBLE_HZ)
        }

        val noiseBuf = ShortArray(2048)
        NoiseGenerator(device.sampleRateHz, seed = device.rank.toLong()).fillPcm16(
            noiseBuf,
            noiseBuf.size,
            MaskingNoiseProfile.SPEECH_SHAPED,
            0.45f
        )
        assertTrue(noiseBuf.any { it != 0.toShort() })

        val hold = SpectrumPeakHold()
        assertEquals(frame.legacyBandsDbfs.size, hold.update(frame.legacyBandsDbfs).size)
    }

    @Test
    fun regionalRadioCatalogAndHybridCellVerificationWorkAcrossAll25Devices() = runTest {
        val region = RegionRadioCatalog.byMcc(device.mcc)
        assertNotNull("Expected offline MCC profile for ${device.mcc} (${device.name})", region)

        val servingTech = if (device.supports5g) "NR (5G)" else "LTE"
        val channel = if (device.supports5g) 632_000 else 1300
        val decoded = RadioChannelDecoder.decode(servingTech, channel, region!!.ituRegion)
        assertNotNull("Expected decoded channel for ${device.name}", decoded)

        val dao = mockk<CellTowerDao>(relaxed = true)
        val beaconApi = mockk<BeaconDbApi>()
        val unwiredApi = mockk<UnwiredLabsApi>()
        val repo = HybridCellRepository(dao, beaconApi, unwiredApi, clockMs = { 1_700_000_000_000L })

        val tower = CellTower(
            mcc = device.mcc.toInt(),
            mnc = device.mnc,
            lac = 1000 + device.rank,
            cid = 100_000L + device.rank,
            radioType = if (device.supports5g) CellRadioType.NR else CellRadioType.LTE,
            dbm = -80
        )
        coEvery { dao.findTower(tower.mcc, tower.mnc, tower.lac, tower.cid) } returns null
        coEvery { beaconApi.geolocate(any(), any()) } returns Response.success(
            BeaconDbResponse(BeaconDbLocation(40.0 + device.rank * 0.1, 10.0 + device.rank * 0.1), 250.0)
        )

        val verified = repo.verifyTower(tower)
        assertTrue(verified is CellVerificationResult.Verified)
        assertEquals(CellVerificationSource.BEACON_DB, (verified as CellVerificationResult.Verified).source)
        coVerify(exactly = 1) { dao.upsert(any<CellTowerEntity>()) }

        val gsmTower = tower.copy(radioType = CellRadioType.GSM)
        coEvery { dao.findTower(gsmTower.mcc, gsmTower.mnc, gsmTower.lac, gsmTower.cid) } returns null
        val alert = repo.verifyTower(gsmTower, previousRadioType = tower.radioType, allowNetwork = false)
        assertTrue(alert is CellVerificationResult.Downgrade2GAlert)
    }

    @Test
    fun hygieneRadioPerimeterWirelessAndRoomCheckHonorDeviceCapabilities() {
        val inputs = if (device.hasWiredJack) {
            listOf(ExternalAudioInput(ExternalAudioInputKind.WIRED_HEADSET, "3.5mm Mic-Lock"))
        } else {
            emptyList()
        }
        val hygiene = DeviceHygieneEvaluator.evaluate(
            DeviceHygieneSnapshot(
                deviceSecure = true,
                adbEnabled = false,
                developerOptionsEnabled = false,
                securityPatch = "2026-10-05",
                activeRecordingCount = if (device.apiLevel >= 24) 0 else null,
                externalAudioInputs = inputs,
                referenceYear = 2026,
                referenceMonth = 12
            ),
            isRussian = device.isRussianLocale
        )
        assertEquals(0, hygiene.warningCount)
        if (device.hasWiredJack) {
            assertTrue(hygiene.items.any { it.code == "EXTERNAL_AUDIO_INPUT" && it.detail.contains("Mic-Lock") })
        }

        val radio = RadioPerimeterEvaluator.evaluate(
            RadioPerimeterSnapshot(
                airplaneModeOn = true,
                wifiEnabled = false,
                bluetoothEnabled = false,
                nfcEnabled = if (device.hasNfc) false else null,
                locationEnabled = false,
                nfcHardwarePresent = device.hasNfc
            ),
            isRussian = device.isRussianLocale
        )
        assertTrue("Expected ready radio perimeter for ${device.name}", radio.readyForPrivateMeeting)

        val wifiEval = WifiSecurityEvaluator.evaluate(
            listOf(WifiApObservation("Office", "aa:bb:cc:00:00:01", "[WPA3-SAE][ESS]", 5180, -55)),
            isRussian = device.isRussianLocale
        )
        assertEquals(0, wifiEval.openCount)

        val bleEval = BleTrackerEvaluator.evaluate(emptyList(), isRussian = device.isRussianLocale)
        assertEquals(0, bleEval.persistentCount)

        val room = RoomCheckEvaluator.evaluate(
            RoomCheckInput(
                noiseBaselineDbfs = -55.0,
                beaconScan = BeaconScanResult.Quiet,
                hygieneWarningCount = hygiene.warningCount,
                activeRecordingCount = if (device.apiLevel >= 24) 0 else null,
                activeRadioCount = radio.activeRadioCount,
                radioReady = radio.readyForPrivateMeeting
            ),
            isRussian = device.isRussianLocale
        )
        assertEquals(4, room.completedSteps)
        assertEquals(0, room.warningSteps)
    }

    @Test
    fun viewportWidthAndRedactedReportMeetAccessibilityAndPrivacyBounds() {
        assertTrue("Device ${device.name} widthDp=${device.widthDp} must be >= 320 dp", device.widthDp >= 320)
        val report = DiagnosticReportFormatter.formatMarkdown(
            RedactedDiagnosticReport(
                generatedAtIso = "2026-12-24T00:00:00Z",
                isRussian = device.isRussianLocale,
                offlineBuild = false,
                profileSummary = RedactedDiagnosticReport.ProfileSummary(
                    androidRelease = "${device.apiLevel}",
                    sdkInt = device.apiLevel,
                    model = device.name,
                    keystoreAvailable = true,
                    hasTelephony = true,
                    hasMicrophone = true,
                    candidateRatesHz = listOf(device.sampleRateHz)
                )
            )
        )
        assertTrue(report.contains(device.name))
        assertFalse(report.contains("secret"))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun top25Devices(): List<DeviceProfileSpec> = listOf(
            DeviceProfileSpec(1, "Samsung Galaxy S24 Ultra", 35, 1440, 3120, 600, "310", 410, 48_000, true, false, true, false),
            DeviceProfileSpec(2, "Samsung Galaxy S23", 34, 1080, 2340, 425, "262", 1, 48_000, true, false, true, false),
            DeviceProfileSpec(3, "Samsung Galaxy A55 5G", 34, 1080, 2340, 390, "286", 1, 48_000, true, false, true, false),
            DeviceProfileSpec(4, "Samsung Galaxy A54 5G", 34, 1080, 2340, 403, "250", 1, 48_000, true, false, false, true),
            DeviceProfileSpec(5, "Samsung Galaxy A15", 34, 1080, 2340, 396, "404", 45, 44_100, false, true, false, false),
            DeviceProfileSpec(6, "Samsung Galaxy Z Fold 6", 35, 1856, 2160, 374, "450", 5, 48_000, true, false, true, false),
            DeviceProfileSpec(7, "Google Pixel 9 Pro", 35, 1280, 2856, 495, "310", 260, 48_000, true, false, true, false),
            DeviceProfileSpec(8, "Google Pixel 8a", 34, 1080, 2400, 430, "234", 15, 48_000, true, false, true, false),
            DeviceProfileSpec(9, "Google Pixel 7", 34, 1080, 2400, 416, "208", 1, 48_000, true, false, true, false),
            DeviceProfileSpec(10, "Google Pixel 6a", 33, 1080, 2400, 429, "440", 10, 48_000, true, false, true, false),
            DeviceProfileSpec(11, "Xiaomi 14", 34, 1200, 2670, 460, "262", 2, 48_000, true, false, true, false),
            DeviceProfileSpec(12, "Xiaomi Redmi Note 13 Pro", 34, 1220, 2712, 446, "250", 2, 48_000, true, true, true, true),
            DeviceProfileSpec(13, "Xiaomi Redmi 13C", 33, 720, 1600, 260, "724", 5, 44_100, false, true, false, false),
            DeviceProfileSpec(14, "POCO X6 Pro", 34, 1220, 2712, 446, "286", 2, 48_000, true, false, true, false),
            DeviceProfileSpec(15, "OnePlus 12", 35, 1440, 3168, 510, "310", 410, 48_000, true, false, true, false),
            DeviceProfileSpec(16, "OnePlus Nord CE 4", 34, 1080, 2412, 394, "404", 10, 48_000, false, false, true, false),
            DeviceProfileSpec(17, "Nothing Phone (2a)", 34, 1080, 2412, 394, "234", 10, 48_000, true, false, true, false),
            DeviceProfileSpec(18, "Motorola Edge 50 Pro", 34, 1220, 2712, 446, "724", 10, 48_000, true, false, true, false),
            DeviceProfileSpec(19, "Motorola Moto G84", 33, 1080, 2400, 402, "260", 1, 44_100, true, true, false, false),
            DeviceProfileSpec(20, "Sony Xperia 1 VI", 35, 1080, 2340, 396, "440", 20, 48_000, true, true, true, false),
            DeviceProfileSpec(21, "ASUS Zenfone 11 Ultra", 34, 1080, 2400, 388, "466", 92, 48_000, true, true, true, false),
            DeviceProfileSpec(22, "Honor Magic 6 Pro", 34, 1280, 2800, 453, "424", 2, 48_000, true, false, true, false),
            DeviceProfileSpec(23, "Oppo Reno 12", 34, 1080, 2412, 394, "520", 1, 48_000, true, false, true, false),
            DeviceProfileSpec(24, "Vivo X100", 34, 1260, 2800, 452, "505", 1, 48_000, true, false, true, false),
            DeviceProfileSpec(25, "Legacy Compact Reference (API 23)", 23, 720, 1280, 360, "250", 99, 16_000, false, true, false, true)
        )
    }
}
