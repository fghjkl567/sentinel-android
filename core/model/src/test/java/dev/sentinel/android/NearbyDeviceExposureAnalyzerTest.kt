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

    @Test
    fun classifiesWifiRoutersAsAccessPointsNotSmartphones() {
        val observations = listOf(
            NearbySignalObservation(
                id = "wifi_xiaomi_router_wps",
                transport = NearbySignalTransport.WIFI_AP_OR_HOTSPOT,
                displayName = "Xiaomi_1A2B",
                rssiDbm = -60,
                wifiCapabilities = "[WPA-PSK-TKIP+CCMP-128][WPA2-PSK-TKIP+CCMP-128][ESS][WPS]"
            ),
            NearbySignalObservation(
                id = "wifi_xiaomi_router_5g",
                transport = NearbySignalTransport.WIFI_AP_OR_HOTSPOT,
                displayName = "Xiaomi_A4F2_5G",
                rssiDbm = -65,
                wifiCapabilities = "[WPA2-PSK-CCMP][ESS]"
            ),
            NearbySignalObservation(
                id = "wifi_huawei_router",
                transport = NearbySignalTransport.WIFI_AP_OR_HOTSPOT,
                displayName = "HUAWEI-B315-9A2F",
                rssiDbm = -68,
                wifiCapabilities = "[WPA2-PSK-CCMP][ESS]"
            ),
            NearbySignalObservation(
                id = "wifi_redmi_ax_router",
                transport = NearbySignalTransport.WIFI_AP_OR_HOTSPOT,
                displayName = "Redmi_AX6000",
                rssiDbm = -61,
                wifiCapabilities = "[WPA2-PSK-CCMP][ESS]"
            ),
            NearbySignalObservation(
                id = "wifi_real_phone_hotspot",
                transport = NearbySignalTransport.WIFI_AP_OR_HOTSPOT,
                displayName = "Xiaomi 14",
                rssiDbm = -54,
                wifiCapabilities = "[WPA2-PSK-CCMP][ESS]"
            )
        )

        val report = NearbyDeviceExposureAnalyzer.analyze(
            observations = observations,
            liveUltrasonicDetected = true,
            room2gAnomalyActive = true
        )

        assertEquals(1, report.phoneCount)
        assertEquals(1, report.micBearingCount)
        val routers = report.assessments.filter { it.category == NearbyDeviceCategory.IOT_ACCESS_POINT }
        assertEquals(4, routers.size)
        assertTrue(routers.all { !it.hasLikelyMicrophone && !it.ultrasonicSurface })
        assertTrue(routers.any { it.observation.displayName == "Xiaomi_1A2B" && it.weakWirelessSecurity })
    }
}
