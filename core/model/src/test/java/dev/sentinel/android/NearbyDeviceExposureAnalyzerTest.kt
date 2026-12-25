package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyDeviceExposureAnalyzerTest {

    @Test
    fun classifiesNearbyPhonesTrackersCamerasAndWeakWifiHonestly() {
        val observations = listOf(
            NearbySignalObservation(
                id = "ble_phone_1",
                transport = NearbySignalTransport.BLE_ADVERTISEMENT,
                displayName = "iPhone",
                rssiDbm = -58,
                manufacturerCompanyId = 0x004C
            ),
            NearbySignalObservation(
                id = "wifi_hotspot_1",
                transport = NearbySignalTransport.WIFI_AP_OR_HOTSPOT,
                displayName = "Galaxy S24 Hotspot",
                rssiDbm = -64,
                wifiCapabilities = "[ESS]"
            ),
            NearbySignalObservation(
                id = "ble_tracker_1",
                transport = NearbySignalTransport.BLE_ADVERTISEMENT,
                displayName = "SmartTag",
                rssiDbm = -55,
                serviceUuids = setOf("0000fd5a-0000-1000-8000-00805f9b34fb")
            ),
            NearbySignalObservation(
                id = "wifi_cam_1",
                transport = NearbySignalTransport.WIFI_AP_OR_HOTSPOT,
                displayName = "IPC-Cam-402",
                rssiDbm = -62,
                wifiCapabilities = "[WEP][WPS]"
            )
        )

        val report = NearbyDeviceExposureAnalyzer.analyze(
            observations = observations,
            liveUltrasonicDetected = true,
            room2gAnomalyActive = true
        )

        assertEquals(2, report.phoneCount)
        assertEquals(1, report.trackerCount)
        assertEquals(2, report.weakWirelessCount)
        assertEquals(3, report.micBearingCount)
        assertTrue(report.assessments.any { it.category == NearbyDeviceCategory.SMARTPHONE_TABLET && it.exposureLevel == NearbyExposureLevel.ELEVATED })
        assertTrue(report.assessments.any { it.category == NearbyDeviceCategory.BLE_TRACKER && it.trackerIndicator })
        assertTrue(report.assessments.any { it.category == NearbyDeviceCategory.IP_CAMERA_RECORDER && it.weakWirelessSecurity })
    }
}
