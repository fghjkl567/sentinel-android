package dev.sentinel.android.legacy

import dev.sentinel.android.PcmFrameBuffer
import dev.sentinel.android.SpectrumAnalyzer
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyCapabilitiesTest {

    @Test
    fun boundaryDescriptionHonorsApi14And19SecurityCaveats() {
        val api14Ru = LegacySecurityBoundaries.describe(14, isRussian = true)
        assertTrue(api14Ru.contains("API 14"))
        assertTrue(api14Ru.contains("без INTERNET"))
        assertTrue(api14Ru.contains("noBackupFilesDir"))

        val api19En = LegacySecurityBoundaries.describe(19, isRussian = false)
        assertTrue(api19En.contains("API 19"))
        assertTrue(api19En.contains("no INTERNET"))
        assertTrue(api19En.contains("AndroidKeyStore AES-256-GCM"))
    }

    @Test
    fun sharedCoreModelDspWorksInLegacyModule() {
        val buffer = PcmFrameBuffer(2048)
        for (i in buffer.samples.indices) {
            buffer.samples[i] = (kotlin.math.sin(2.0 * Math.PI * 1000.0 * i / 48_000.0) * 10_000).toInt().toShort()
        }
        assertTrue(buffer.advance(2048))
        val frame = SpectrumAnalyzer.analyzeFrame(buffer.samples, 48_000)
        assertTrue(frame.legacyBandsDbfs.isNotEmpty())
        assertTrue(frame.normalized.binCount > 10)
    }
}
