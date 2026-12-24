package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.runner.RunWith

import org.junit.Assert.*
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyInspectorTest {

    @Test
    fun inspectorIncludesEveryPermissionDeclaredByTheApp() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val snapshot = PrivacyInspector.snapshot(context)
        val declared = snapshot.filter { it.requested }.map { it.permission }
        for (permission in listOf("INTERNET", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "RECORD_AUDIO")) {
            assertTrue(permission, "android.permission.$permission" in declared)
        }
        assertEquals(declared.distinct(), declared)
        assertFalse("android.permission.CAMERA" in declared)
    }
}
