package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModuleConfigStoreTest {

    @Test
    fun defaultsToAllModulesEnabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = ModuleConfigStore(context).load()

        assertTrue(config.profileEnabled)
        assertTrue(config.acousticEnabled)
        assertTrue(config.cellularEnabled)
        assertTrue(config.openCellIdEnabled)
        assertTrue(config.hygieneEnabled)
        assertTrue(config.radioPerimeterEnabled)
        assertTrue(config.audioMaskingEnabled)
        assertTrue(config.acousticTriggerEnabled)
        assertTrue(config.wirelessAuditEnabled)
        assertTrue(config.mapLayerEnabled)
        assertTrue(config.networkMetadataEnabled)
        assertTrue(config.appAuditEnabled)
        assertEquals(12, config.activeCount)
        assertEquals(12, config.totalCount)
        assertTrue(config.allEnabled)
    }

    @Test
    fun persistsIndividualModuleTogglesAndEnableAll() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ModuleConfigStore(context)

        val updated = store.setEnabled(SentinelModule.ACOUSTIC, false)
        assertFalse(updated.acousticEnabled)
        assertEquals(11, updated.activeCount)
        assertFalse(updated.allEnabled)

        val reloaded = ModuleConfigStore(context).load()
        assertEquals(updated, reloaded)

        val restored = ModuleConfigStore(context).enableAll()
        assertEquals(ModuleConfig.AllEnabled, restored)
        assertEquals(ModuleConfig.AllEnabled, ModuleConfigStore(context).load())
    }

    @Test
    fun disableAllTurnsOffAllOptionalModulesPreservingRegion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ModuleConfigStore(context)
        store.cycleRegionPreference() // RU

        val disabled = store.disableAll()
        assertEquals(0, disabled.activeCount)
        assertFalse(disabled.anyEnabled)
        assertFalse(disabled.allEnabled)
        assertEquals("RU", disabled.regionPreference)

        val reloaded = ModuleConfigStore(context).load()
        assertEquals(0, reloaded.activeCount)
        assertEquals("RU", reloaded.regionPreference)

        val restored = store.enableAll()
        assertEquals(12, restored.activeCount)
        assertTrue(restored.anyEnabled)
        assertEquals("RU", restored.regionPreference)
    }

    @Test
    fun disablingCellularDisablesOpenCellIdEffectivelyAndRestoresPreference() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ModuleConfigStore(context)

        val withoutCellular = store.setEnabled(SentinelModule.CELLULAR, false)
        assertFalse(withoutCellular.cellularEnabled)
        assertTrue(withoutCellular.openCellIdEnabled)
        assertFalse(withoutCellular.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID))
        assertEquals(10, withoutCellular.activeCount)

        val restoredCellular = store.setEnabled(SentinelModule.CELLULAR, true)
        assertTrue(restoredCellular.cellularEnabled)
        assertTrue(restoredCellular.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID))
        assertEquals(12, restoredCellular.activeCount)

        val localOnly = store.setEnabled(SentinelModule.OPEN_CELL_ID, false)
        assertTrue(localOnly.cellularEnabled)
        assertFalse(localOnly.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID))
        assertEquals(11, localOnly.activeCount)
    }

    @Test
    fun lazyModelHandleDoesNotInstantiateUntilRequested() {
        val creations = AtomicInteger(0)
        val callbacks = AtomicInteger(0)
        val handle = LazyModelHandle {
            creations.incrementAndGet()
            "model"
        }

        handle.ifInitialized { callbacks.incrementAndGet() }
        assertEquals(0, creations.get())
        assertEquals(0, callbacks.get())

        assertEquals("model", handle.get())
        assertEquals(1, creations.get())

        handle.ifInitialized { callbacks.incrementAndGet() }
        assertEquals(1, callbacks.get())
    }

    @Test
    fun cyclesAndResolvesRegionalRadioPreferences() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ModuleConfigStore(context)

        val initial = store.load()
        assertEquals(ModuleConfig.REGION_AUTO, initial.regionPreference)
        assertEquals("AE", initial.resolveRegion("424")?.iso2)

        val next = store.cycleRegionPreference()
        assertEquals("RU", next.regionPreference)
        assertEquals("RU", next.resolveRegion("424")?.iso2)
        assertEquals("RU", ModuleConfigStore(context).load().regionPreference)

        val off = initial.copy(regionPreference = ModuleConfig.REGION_OFF)
        assertEquals(null, off.resolveRegion("250"))
    }

    @Test
    fun offlineOnlyBuildDisablesOpenCellIdAndHidesNetworkModuleFromTotals() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ModuleConfigStore(context, offlineOnly = true)

        val config = store.load()
        assertTrue(config.offlineOnly)
        assertEquals(11, config.totalCount)
        assertEquals(11, config.activeCount)
        assertTrue(config.allEnabled)
        assertFalse(config.isEnabled(SentinelModule.OPEN_CELL_ID))
        assertFalse(config.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID))

        val attempted = store.setEnabled(SentinelModule.OPEN_CELL_ID, true)
        assertFalse(attempted.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID))
        assertEquals(11, attempted.activeCount)
    }
}
