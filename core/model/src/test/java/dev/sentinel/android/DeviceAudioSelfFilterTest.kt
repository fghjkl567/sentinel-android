package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceAudioSelfFilterTest {

    @Test
    fun suppressesTransientSystemNotificationThroughGraceWindow() {
        val gate = DeviceSelfAudioSuppressionGate()
        val cfg = SelfAudioFilterConfig(postSoundGraceMs = 2_500)

        // Short 150ms notification chime reported by callback before next FFT frame
        gate.markEvent(nowMs = 10_000L, categoryMask = DevicePlaybackCategory.NOTIFICATION.mask)

        val duringTail = gate.evaluate(nowMs = 10_400L, activeMask = 0, config = cfg)
        assertTrue(duringTail.suppress)
        assertFalse(duringTail.activeNow)
        assertTrue(duringTail.enteredSuppression)
        assertEquals(DevicePlaybackCategory.NOTIFICATION, duringTail.reason)
        assertEquals(2_100L, duringTail.remainingGraceMs)
        assertEquals(1, duringTail.suppressedEpisodes)

        // Still suppressed inside grace window; episode counter does NOT inflate per frame
        val stillTail = gate.evaluate(nowMs = 12_000L, activeMask = 0, config = cfg)
        assertTrue(stillTail.suppress)
        assertFalse(stillTail.enteredSuppression)
        assertEquals(1, stillTail.suppressedEpisodes)

        // Released cleanly once acoustic tail window expires
        val released = gate.evaluate(nowMs = 12_600L, activeMask = 0, config = cfg)
        assertFalse(released.suppress)
        assertNull(released.reason)
        assertEquals(1, released.suppressedEpisodes)
    }

    @Test
    fun respectsPerCategoryUserTogglesAndMasterSwitch() {
        val gate = DeviceSelfAudioSuppressionGate()

        // Disable media filtering while keeping system notifications filtered
        val notifOnlyCfg = SelfAudioFilterConfig(
            enabled = true,
            ignoreSystemAndAppNotifications = true,
            ignoreRingtonesAlarmsAndCalls = false,
            ignoreMediaPlayback = false,
            ignoreSentinelOwnAudio = true
        )
        val mediaRes = gate.evaluate(nowMs = 1_000L, activeMask = DevicePlaybackCategory.MEDIA_PLAYBACK.mask, config = notifOnlyCfg)
        assertFalse(mediaRes.suppress)

        val uiRes = gate.evaluate(nowMs = 1_200L, activeMask = DevicePlaybackCategory.SYSTEM_UI_SOUND.mask, config = notifOnlyCfg)
        assertTrue(uiRes.suppress)
        assertEquals(DevicePlaybackCategory.SYSTEM_UI_SOUND, uiRes.reason)

        // Master switch OFF allows all audio checks immediately
        val disabledCfg = SelfAudioFilterConfig(enabled = false)
        val offRes = gate.evaluate(nowMs = 1_300L, activeMask = DevicePlaybackCategory.NOTIFICATION.mask, config = disabledCfg)
        assertFalse(offRes.suppress)
    }

    @Test
    fun suppressesSentinelOwnAlertAndCountsDistinctEpisodes() {
        val gate = DeviceSelfAudioSuppressionGate()
        val cfg = SelfAudioFilterConfig(postSoundGraceMs = 1_000)

        // Episode 1: Sentinel posts its own alert notification
        gate.markEvent(nowMs = 5_000L, categoryMask = DevicePlaybackCategory.SENTINEL_OWN_AUDIO.mask)
        val e1 = gate.evaluate(nowMs = 5_200L, activeMask = 0, config = cfg)
        assertTrue(e1.suppress)
        assertEquals(DevicePlaybackCategory.SENTINEL_OWN_AUDIO, e1.reason)
        assertEquals(1, e1.suppressedEpisodes)

        // Clear after grace
        assertFalse(gate.evaluate(nowMs = 6_500L, activeMask = 0, config = cfg).suppress)

        // Episode 2: Incoming ringtone
        val e2 = gate.evaluate(nowMs = 8_000L, activeMask = DevicePlaybackCategory.RINGTONE_ALARM.mask, config = cfg)
        assertTrue(e2.suppress)
        assertTrue(e2.activeNow)
        assertEquals(DevicePlaybackCategory.RINGTONE_ALARM, e2.reason)
        assertEquals(2, e2.suppressedEpisodes)
    }

    @Test
    fun spectrumHistoryTrackerCapturesMaskingInterventionTransitions() {
        val tracker = SpectrumHistoryTracker(maxEntries = 16)
        val threat = tracker.observe(
            timestampMs = 1_000L,
            dbfs = -32.0,
            peakFreqHz = 19_200.0,
            ultrasonicDetected = true,
            background = true,
            maskingActive = false
        )
        assertTrue(threat.journalEntryToLog?.ultrasonicDetected == true)

        // Masking kicks in right after threat -> immediate UI + journal transition entry
        val masked = tracker.observe(
            timestampMs = 1_500L,
            dbfs = -18.0,
            peakFreqHz = 1_200.0,
            ultrasonicDetected = false,
            background = true,
            maskingActive = true
        )
        assertTrue(masked.uiEntryAdded?.maskingActive == true)
        assertTrue(masked.journalEntryToLog?.maskingActive == true)
        assertTrue(masked.journalEntryToLog?.toJournalMessage(isRussian = true)?.contains("Маскировка активна") == true)

        // Masking stops -> immediate transition entry capturing post-masking calm state
        val afterMask = tracker.observe(
            timestampMs = 2_000L,
            dbfs = -56.0,
            peakFreqHz = 400.0,
            ultrasonicDetected = false,
            background = true,
            maskingActive = false
        )
        val afterUi = afterMask.uiEntryAdded
        assertTrue(afterUi != null && !afterUi.maskingActive)
        assertTrue(afterMask.journalEntryToLog != null)
    }
}
