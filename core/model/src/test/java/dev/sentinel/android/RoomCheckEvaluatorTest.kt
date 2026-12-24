package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomCheckEvaluatorTest {

    @Test
    fun allClearProducesZeroWarningsAndFourCompletedSteps() {
        val report = RoomCheckEvaluator.evaluate(
            RoomCheckInput(
                noiseBaselineDbfs = -58.2,
                beaconScan = BeaconScanResult.Quiet,
                hygieneWarningCount = 0,
                activeRecordingCount = 0,
                activeRadioCount = 0,
                radioReady = true
            ),
            isRussian = false
        )
        assertEquals(4, report.completedSteps)
        assertEquals(0, report.warningSteps)
        assertTrue(report.steps.all { it.status == RoomStepStatus.PASS })
    }

    @Test
    fun flagsDetectedBeaconHygieneAndActiveRadios() {
        val detection = BeaconDetection(18_400.0, -35.0, 18.0, BeaconSignalKind.MODULATED_BEACON, 3, BeaconAction.ASK)
        val report = RoomCheckEvaluator.evaluate(
            RoomCheckInput(
                noiseBaselineDbfs = null,
                beaconScan = BeaconScanResult.Detected(detection),
                hygieneWarningCount = 2,
                activeRecordingCount = 1,
                activeRadioCount = 3,
                radioReady = false
            ),
            isRussian = true
        )
        assertEquals(3, report.completedSteps)
        assertEquals(3, report.warningSteps)
        assertEquals(RoomStepStatus.PENDING, report.steps[0].status)
        assertEquals(RoomStepStatus.WARN, report.steps[1].status)
    }
}
