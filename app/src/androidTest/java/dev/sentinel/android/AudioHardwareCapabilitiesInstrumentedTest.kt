package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioHardwareCapabilitiesInstrumentedTest {
    @Test
    fun readsProfileWithoutRequestingMicrophonePermission() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val before = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
        val profile = DeviceCapabilityProfile.inspect(context)
        val audio = profile.audioHardware
        assertEquals(Build.VERSION.SDK_INT, profile.apiLevel)
        assertEquals(before, ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO))
        assertTrue(audio.preferredOutputSampleRate?.let { it > 0 } ?: true)
        assertTrue(audio.preferredFramesPerBuffer?.let { it > 0 } ?: true)
        if (Build.VERSION.SDK_INT < 24) {
            assertEquals(HardwareSupport.UNKNOWN, audio.unprocessedCapture)
        }
    }
}
