package dev.sentinel.android

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Guardrail test verifying Sentinel's strict privacy & non-interception boundaries (0.25 / 0.4):
 * - No silent interception, IMSI/call/SMS capture, background location or privileged modem permissions.
 * - Android Auto Backup / device-to-device transfer exclusions are enabled in the manifest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyBoundaryAuditTest {

    @Test
    fun manifestExcludesInterceptionBackgroundLocationAndBackupFlags() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()

        val forbiddenPermissions = setOf(
            "android.permission.READ_PRIVILEGED_PHONE_STATE",
            "android.permission.READ_PHONE_STATE",
            "android.permission.READ_PHONE_NUMBERS",
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.CAPTURE_AUDIO_OUTPUT",
            "android.permission.PROCESS_OUTGOING_CALLS",
            "android.permission.READ_CALL_LOG",
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.SEND_SMS",
            "android.permission.READ_CONTACTS"
        )
        val violations = requested.intersect(forbiddenPermissions)
        assertTrue("Forbidden permissions present in manifest: $violations", violations.isEmpty())

        val appInfo = pkgInfo.applicationInfo!!
        assertEquals(
            "android:allowBackup must stay false to protect local vault and keys",
            0,
            appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP
        )
    }

    @Test
    fun manifestKeepsMainActivityAndServicesPrivate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_PROVIDERS
        )

        val mainActivity = pkgInfo.activities?.firstOrNull { it.name == MainActivity::class.java.name }
        assertTrue("MainActivity must be declared in manifest", mainActivity != null)
        assertFalse(
            "MainActivity must stay exported=false so Discreet Mode launcher aliases control entry",
            mainActivity!!.exported
        )
        @Suppress("DEPRECATION")
        val expectedResizeMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        assertEquals(
            "MainActivity must declare adjustResize for edge-to-edge IME handling",
            expectedResizeMode,
            mainActivity.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        )

        val privateServices = setOf(
            LocalDnsVpnService::class.java.name,
            SentinelMonitorService::class.java.name,
            AudioMaskingService::class.java.name
        )
        val servicesByName = pkgInfo.services?.associateBy { it.name }.orEmpty()
        for (svcName in privateServices) {
            val svc = servicesByName[svcName]
            assertTrue("Service $svcName must be declared", svc != null)
            assertFalse("Service $svcName must stay exported=false", svc!!.exported)
        }

        val exportedProviders = pkgInfo.providers?.filter { it.exported }.orEmpty()
        assertTrue("No ContentProvider may be exported: $exportedProviders", exportedProviders.isEmpty())
    }

    @Test
    fun cellularRiskAnalyzerDetects3gDowngradeAndStrong2gWithoutClaimingImsiProof() {
        val prev = listOf(
            CellularRiskAnalyzer.CellSample("LTE", true, "250/01, CI=10", -95, "250", "01", 100L, 10L)
        )
        val cur3g = listOf(
            CellularRiskAnalyzer.CellSample("WCDMA", true, "250/01, CID=20", -88, "250", "01", 100L, 20L)
        )
        val usProfile = RegionRadioCatalog.byMcc("310")
        val findings3g = CellularRiskAnalyzer.evaluate(cur3g, prev, isRussian = false, regionProfile = usProfile)
        assertTrue(findings3g.any { it.code == "RAT_DOWNGRADE_TO_3G" && it.severity == CellularRiskAnalyzer.Severity.MODERATE })

        val strong2g = listOf(
            CellularRiskAnalyzer.CellSample("GSM", true, "250/01, CID=30", -46, "250", "01", 100L, 30L)
        )
        val findings2g = CellularRiskAnalyzer.evaluate(strong2g, emptyList(), isRussian = true)
        assertTrue(findings2g.any { it.code == "UNUSUALLY_STRONG_2G_SIGNAL" })
        assertFalse(findings2g.any { it.explanation.contains("доказывает IMSI-catcher", ignoreCase = true) && !it.explanation.contains("не доказывает", ignoreCase = true) })
    }
}
