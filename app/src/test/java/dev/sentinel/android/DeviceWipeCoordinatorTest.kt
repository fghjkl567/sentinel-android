package dev.sentinel.android

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceWipeCoordinatorTest {

    private class FakePolicyInvoker(
        var adminActive: Boolean = false,
        var throwSecurity: Boolean = false
    ) : DevicePolicyInvoker {
        val wipeCalls = mutableListOf<Int>()
        var removeCount = 0

        override fun isAdminActive(admin: ComponentName): Boolean = adminActive

        override fun wipeData(flags: Int) {
            if (throwSecurity) throw SecurityException("Blocked by OEM")
            wipeCalls += flags
        }

        override fun removeActiveAdmin(admin: ComponentName) {
            removeCount++
            adminActive = false
        }
    }

    @Test
    fun factoryResetIsDisabledByDefaultAndRequiresActiveDeviceAdmin() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val invoker = FakePolicyInvoker(adminActive = true)
        val coordinator = DeviceWipeCoordinator(context, invoker)

        assertFalse(coordinator.loadConfig().factoryResetOnDuressEnabled)
        assertEquals(WipeAttemptStatus.DISABLED, coordinator.triggerFactoryResetIfAuthorized())
        assertTrue(invoker.wipeCalls.isEmpty())

        // Enabled in config, but Device Admin NOT active -> never calls wipeData
        invoker.adminActive = false
        coordinator.saveConfig(DeviceWipeConfig(factoryResetOnDuressEnabled = true))
        assertEquals(WipeAttemptStatus.ADMIN_NOT_ACTIVE, coordinator.triggerFactoryResetIfAuthorized())
        assertTrue(invoker.wipeCalls.isEmpty())
    }

    @Test
    fun authorizedDuressExecutionRevokesSentinelKeysThenInvokesFactoryReset() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keys = SoftwareKeys()
        val invoker = FakePolicyInvoker(adminActive = true)
        val wipeCoordinator = DeviceWipeCoordinator(context, invoker)
        wipeCoordinator.saveConfig(
            DeviceWipeConfig(
                factoryResetOnDuressEnabled = true,
                wipeExternalStorage = true,
                overwriteSentinelFilesBeforeDelete = true
            )
        )

        val duress = DuressDestructionCoordinator(context, keys)
        val outcome = duress.executeDestruction(
            emergencyNotifier = null,
            isRussian = true,
            deviceWipeCoordinator = wipeCoordinator
        )
        assertTrue(outcome.markerCommitted)
        assertTrue(outcome.keysRevoked)
        assertTrue(outcome.decryptBlockedVerified)
        assertEquals(WipeAttemptStatus.INVOKED, outcome.deviceWipeStatus)
        assertEquals(listOf(DevicePolicyManager.WIPE_EXTERNAL_STORAGE), invoker.wipeCalls)
    }

    @Test
    fun oemSecurityExceptionNeverRollsBackSentinelCryptographicErasure() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keys = SoftwareKeys()
        val invoker = FakePolicyInvoker(adminActive = true, throwSecurity = true)
        val wipeCoordinator = DeviceWipeCoordinator(context, invoker)
        wipeCoordinator.saveConfig(DeviceWipeConfig(factoryResetOnDuressEnabled = true))

        val duress = DuressDestructionCoordinator(context, keys)
        val outcome = duress.executeDestruction(deviceWipeCoordinator = wipeCoordinator)
        assertTrue(outcome.fullyCleaned)
        assertEquals(WipeAttemptStatus.BLOCKED_BY_OS, outcome.deviceWipeStatus)
    }

    @Test
    fun overwriteFileBestEffortReplacesBytesBeforeDeletion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sample = File(context.noBackupFilesDir, "test-overwrite-sample.bin")
        val original = ByteArray(1024) { 0x41 }
        sample.writeBytes(original)

        assertTrue(DeviceWipeCoordinator.overwriteFileBestEffort(sample))
        val overwritten = sample.readBytes()
        assertEquals(original.size, overwritten.size)
        assertNotEquals(original.toList(), overwritten.toList())
        sample.delete()
    }
}
