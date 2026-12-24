package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BleTrackerEvaluatorTest {

    @Test
    fun classifiesMajorTrackerFamiliesAndFlagsPersistentProximity() {
        val observations = listOf(
            BleAdvObservation(
                addressHash = "a1b2",
                rssiDbm = -58,
                manufacturerId = 0x004C,
                manufacturerPayloadHex = "1219AABBCC",
                seenCount = 4,
                durationMinutes = 8
            ),
            BleAdvObservation(
                addressHash = "c3d4",
                rssiDbm = -82,
                serviceUuids16 = listOf("FD5A"),
                seenCount = 1,
                durationMinutes = 0
            ),
            BleAdvObservation(
                addressHash = "e5f6",
                rssiDbm = -65,
                serviceUuids16 = listOf("FEED"),
                seenCount = 1,
                durationMinutes = 0
            ),
            BleAdvObservation(
                addressHash = "0000",
                rssiDbm = -50,
                serviceUuids16 = listOf("180D")
            )
        )

        val result = BleTrackerEvaluator.evaluate(observations, isRussian = false)

        assertEquals(4, result.totalObservations)
        assertEquals(3, result.trackerFindings.size)
        assertEquals(1, result.persistentCount)
        assertEquals(BleTrackerFamily.APPLE_FIND_MY, result.trackerFindings[0].family)
        assertTrue(result.trackerFindings[0].persistentNear)
        assertFalse(result.trackerFindings[1].persistentNear)
    }

    @Test
    fun ignoresOrdinaryBlePeripherals() {
        val result = BleTrackerEvaluator.evaluate(
            listOf(BleAdvObservation("1111", -60, manufacturerId = 0x0006)),
            isRussian = true
        )
        assertEquals(0, result.trackerFindings.size)
        assertEquals(0, result.persistentCount)
    }
}
