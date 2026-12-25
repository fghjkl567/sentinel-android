package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhysicalSecurityModelsTest {

    @Test
    fun usbAnalyzerDistinguishesChargeOnlyFromDataAndAdb() {
        val unplugged = UsbSecurityAnalyzer.assess(UsbConnectionSnapshot())
        assertEquals(UsbRiskLevel.SAFE, unplugged.level)

        val chargeOnly = UsbSecurityAnalyzer.assess(UsbConnectionSnapshot(connected = true, charging = true))
        assertEquals(UsbRiskLevel.SAFE, chargeOnly.level)

        val mtp = UsbSecurityAnalyzer.assess(
            UsbConnectionSnapshot(connected = true, charging = true, dataFunctions = setOf("mtp"))
        )
        assertEquals(UsbRiskLevel.WARN, mtp.level)
        assertTrue(mtp.suspiciousFunctions.contains("MTP"))

        val adbAndHost = UsbSecurityAnalyzer.assess(
            UsbConnectionSnapshot(
                connected = true,
                charging = true,
                dataFunctions = setOf("mtp", "adb"),
                adbActive = true,
                usbHostDevicesCount = 1
            )
        )
        assertEquals(UsbRiskLevel.ALERT, adbAndHost.level)
        assertTrue(adbAndHost.suspiciousFunctions.contains("ADB"))
    }

    @Test
    fun antiTamperEvaluatorDetectsLiftRotationAndPowerUnplug() {
        val cfg = AntiTamperConfig.Defaults

        // Still on table -> no trigger
        val still = AntiTamperEvaluator.evaluateSample(
            baselineAx = 0.0, baselineAy = 0.0, baselineAz = 9.81,
            ax = 0.05, ay = -0.04, az = 9.83,
            gx = 0.01, gy = 0.0, gz = -0.01,
            wasChargingWhenArmed = true, isChargingNow = true, config = cfg
        )
        assertNull(still.triggeredReason)

        // Lifted / moved -> triggers MOVED_OR_PICKED_UP
        val lifted = AntiTamperEvaluator.evaluateSample(
            baselineAx = 0.0, baselineAy = 0.0, baselineAz = 9.81,
            ax = 2.8, ay = 0.5, az = 11.2,
            gx = 0.1, gy = 0.0, gz = 0.0,
            wasChargingWhenArmed = false, isChargingNow = false, config = cfg
        )
        assertEquals(TamperTriggerReason.MOVED_OR_PICKED_UP, lifted.triggeredReason)

        // Rotated in place -> triggers ROTATED
        val rotated = AntiTamperEvaluator.evaluateSample(
            baselineAx = 0.0, baselineAy = 0.0, baselineAz = 9.81,
            ax = 0.0, ay = 0.0, az = 9.81,
            gx = 0.0, gy = 0.0, gz = 0.85,
            wasChargingWhenArmed = false, isChargingNow = false, config = cfg
        )
        assertEquals(TamperTriggerReason.ROTATED, rotated.triggeredReason)

        // Unplugged while armed -> triggers POWER_DISCONNECTED
        val unplugged = AntiTamperEvaluator.evaluateSample(
            baselineAx = 0.0, baselineAy = 0.0, baselineAz = 9.81,
            ax = 0.0, ay = 0.0, az = 9.81,
            gx = 0.0, gy = 0.0, gz = 0.0,
            wasChargingWhenArmed = true, isChargingNow = false, config = cfg
        )
        assertEquals(TamperTriggerReason.POWER_DISCONNECTED, unplugged.triggeredReason)
    }

    @Test
    fun magneticRadarClassifiesColdWarmHotAndSourceNearZones() {
        val cold = MagneticRadarAnalyzer.evaluate(52.0, baselineMicroTesla = 48.0)
        assertEquals(MagneticRadarZone.COLD, cold.zone)
        assertNull(cold.suggestedPulseIntervalMs)

        val warm = MagneticRadarAnalyzer.evaluate(64.0, baselineMicroTesla = 48.0)
        assertEquals(MagneticRadarZone.WARM, warm.zone)
        assertNotNull(warm.suggestedPulseIntervalMs)

        val hot = MagneticRadarAnalyzer.evaluate(84.0, baselineMicroTesla = 48.0)
        assertEquals(MagneticRadarZone.HOT, hot.zone)

        val near = MagneticRadarAnalyzer.evaluate(125.0, baselineMicroTesla = 48.0)
        assertEquals(MagneticRadarZone.SOURCE_NEAR, near.zone)
        assertTrue(near.normalizedHeat > 0.8f)
        assertTrue(near.suggestedPulseIntervalMs!! < warm.suggestedPulseIntervalMs!!)
    }
}
