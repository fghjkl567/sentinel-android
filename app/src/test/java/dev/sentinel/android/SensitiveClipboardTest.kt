package dev.sentinel.android

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SensitiveClipboardTest {

    @Test
    fun copySensitiveMarksPrimaryClipWithExtraIsSensitiveOnAndroid13Plus() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val copied = SensitiveClipboard.copySensitive(
            context = context,
            label = "Sentinel Report",
            text = "# Sentinel Redacted Report\n- Status: OK"
        )
        assertTrue(copied)

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        assertNotNull(clip)
        assertEquals("# Sentinel Redacted Report\n- Status: OK", clip!!.getItemAt(0).text.toString())
        val extras = clip.description.extras
        assertNotNull(extras)
        assertTrue(extras!!.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false))
    }

    @Test
    fun storageLimitsStorePersistsOptionalUnlimitedSettingsAndResetsToDefaults() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = StorageLimitsStore(context)
        assertEquals(StorageLimitsConfig.Defaults, store.load())

        val custom = StorageLimitsConfig(
            baselineMaxEntries = null,
            baselineRetentionDays = null,
            roomImportMaxRows = null,
            waterfallMaxFrames = 96,
            openCellIdCacheTtlMinutes = null,
            neighborCellSpoilerThreshold = 0
        )
        store.save(custom)

        val reloaded = StorageLimitsStore(context).load()
        assertNull(reloaded.baselineMaxEntries)
        assertNull(reloaded.baselineRetentionDays)
        assertNull(reloaded.roomImportMaxRows)
        assertEquals(96, reloaded.waterfallMaxFrames)
        assertNull(reloaded.openCellIdCacheTtlMinutes)
        assertEquals(0, reloaded.neighborCellSpoilerThreshold)
        assertTrue(reloaded.shouldCollapseNeighbors(1))

        val neverCollapse = reloaded.copy(neighborCellSpoilerThreshold = null)
        store.save(neverCollapse)
        val reloadedNever = StorageLimitsStore(context).load()
        assertNull(reloadedNever.neighborCellSpoilerThreshold)
        assertTrue(!reloadedNever.shouldCollapseNeighbors(25))

        val reset = store.resetDefaults()
        assertEquals(StorageLimitsConfig.Defaults, reset)
        assertEquals(StorageLimitsConfig.Defaults, store.load())
        assertEquals(4, store.load().neighborCellSpoilerThreshold)
        assertTrue(!store.load().shouldCollapseNeighbors(4))
        assertTrue(store.load().shouldCollapseNeighbors(5))
    }
}
