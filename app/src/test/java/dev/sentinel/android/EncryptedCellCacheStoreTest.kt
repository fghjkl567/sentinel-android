package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import dev.sentinel.android.cell.data.remote.CellLookupProviderAdapter
import dev.sentinel.android.cell.data.remote.CellProviderAdapterChain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EncryptedCellCacheStoreTest {
    private lateinit var context: Context
    private lateinit var keys: SoftwareKeys

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        keys = SoftwareKeys()
    }

    @Test
    fun persistsEncryptedTowersAcrossRestartsRespectsTtlCapAndDestruction() {
        var now = 1_700_000_000_000L
        val store = EncryptedCellCacheStore(context, keys) { now }
        val t1 = CellTower(250, 1, 100, 2001L, CellRadioType.LTE, -85)
        val t2 = CellTower(250, 1, 100, 2002L, CellRadioType.GSM, -92)

        assertTrue(store.put(t1, 55.7512, 37.6184, 500, "beacondb", maxEntries = 1, ttlMs = 60_000L))
        assertTrue(store.hasStoredCiphertext())

        // Simulate process restart with same KeyStoreBridge
        val reopened = EncryptedCellCacheStore(context, keys) { now }
        val loaded = reopened.get(t1, ttlMs = 60_000L)
        assertNotNull(loaded)
        assertEquals(55.7512, loaded!!.latitude, 0.0001)
        assertEquals("beacondb", loaded.provider)

        // Cap enforcement keeps newest entry
        now += 1_000L
        assertTrue(reopened.put(t2, 55.7600, 37.6200, 800, "unwiredlabs", maxEntries = 1, ttlMs = 60_000L))
        assertEquals(1, reopened.size(ttlMs = 60_000L))
        assertNull(reopened.get(t1, ttlMs = 60_000L))
        assertNotNull(reopened.get(t2, ttlMs = 60_000L))

        // TTL expiry hides stale entry
        now += 120_000L
        assertNull(reopened.get(t2, ttlMs = 60_000L))

        // Destruction marker blocks reads and writes fail-closed
        VaultDestructionMarker(context).writeIfAbsent()
        assertFalse(reopened.put(t1, 55.75, 37.61, 500, "beacondb"))
        assertNull(reopened.get(t2, ttlMs = null))
        assertTrue(reopened.destroy())
        assertFalse(keys.contains(KeySlot.CELL_CACHE))
    }

    @Test
    fun providerAdapterChainFallsBackAndCachesIntoEncryptedStore() = runTest {
        val now = 1_700_000_000_000L
        val store = EncryptedCellCacheStore(context, keys) { now }
        val tower = CellTower(262, 1, 300, 9991L, CellRadioType.LTE, -80)
        var firstCalls = 0
        var secondCalls = 0

        val first = object : CellLookupProviderAdapter {
            override val providerId = "primary"
            override val requiresApiKey = false
            override suspend fun lookup(tower: CellTower, apiKey: String?): CellVerificationResult.Verified? {
                firstCalls++
                return null
            }
        }
        val second = object : CellLookupProviderAdapter {
            override val providerId = "secondary"
            override val requiresApiKey = true
            override suspend fun lookup(tower: CellTower, apiKey: String?): CellVerificationResult.Verified? {
                secondCalls++
                return if (apiKey == "tok-123") {
                    CellVerificationResult.Verified(tower, 52.52, 13.405, 400, CellVerificationSource.UNWIRED_LABS)
                } else null
            }
        }

        val chain = CellProviderAdapterChain(
            adapters = listOf(first, second),
            readEncryptedCache = { store.getVerified(it, ttlMs = null) },
            writeEncryptedCache = { verified, providerId ->
                store.put(verified.tower, verified.latitude, verified.longitude, verified.accuracyMeters, providerId)
            }
        )

        val firstRes = chain.resolve(tower, apiKeysByProviderId = mapOf("secondary" to "tok-123"), allowNetwork = true)
        assertTrue(firstRes is CellVerificationResult.Verified)
        assertEquals(1, firstCalls)
        assertEquals(1, secondCalls)

        // Second lookup hits encrypted cache with zero network calls
        val cachedRes = chain.resolve(tower, allowNetwork = false)
        assertTrue(cachedRes is CellVerificationResult.Verified)
        assertEquals(CellVerificationSource.LOCAL_ROOM_CACHE, (cachedRes as CellVerificationResult.Verified).source)
        assertEquals(1, firstCalls)
        assertEquals(1, secondCalls)
    }

    @Test
    fun encryptedCellBlacklistStoreRoundTripsAndFailsClosedOnDestructionMarker() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keys = SoftwareKeys()
        val blStore = EncryptedCellBlacklistStore(context, keys)
        val policyStore = CellVerificationPolicyStore(context, offlineOnly = false)

        // Default policy has autoVerifyEachCell = true and all providers enabled
        val defaultPolicy = policyStore.loadAutoVerify()
        assertTrue(defaultPolicy.autoVerifyEachCell)
        assertTrue(defaultPolicy.useBeaconDb)
        assertTrue(defaultPolicy.useOpenCellId)
        assertTrue(defaultPolicy.useUnwiredLabs)

        val customPolicy = defaultPolicy.copy(maxCellsPerRefresh = null, useBeaconDb = false)
        policyStore.saveAutoVerify(customPolicy)
        val reloadedPolicy = policyStore.loadAutoVerify()
        assertNull(reloadedPolicy.maxCellsPerRefresh)
        assertFalse(reloadedPolicy.useBeaconDb)
        assertTrue(reloadedPolicy.useOpenCellId)

        val key = dev.sentinel.android.cell.CellTowerKey("GSM", "262", "01", 100L, 4242L)
        val reg = dev.sentinel.android.cell.CellBlacklistRegistry()
        reg.addOrUpdate(
            key = key,
            reasonCodes = setOf(dev.sentinel.android.cell.CellBlacklistEvaluator.RULE_DOWNGRADE_2G),
            reasonSummary = "2G downgrade",
            nowMs = 1_000L,
            manual = false
        )
        assertTrue(blStore.save(reg))

        val loaded = blStore.load()
        assertTrue(loaded.isBlacklisted(key))
        assertEquals("2G downgrade", loaded.getEntry(key)?.reasonSummary)

        // Fail-closed under destruction marker
        VaultDestructionMarker(context).writeIfAbsent()
        assertFalse(blStore.save(reg))
        assertEquals(0, blStore.load().size)
    }
}
