package dev.sentinel.android.cell.data.remote

import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

/**
 * Pluggable external cell-tower lookup provider adapter (0.25).
 * Implementations must only use explicit user-triggered requests and never upload personal identifiers.
 */
interface CellLookupProviderAdapter {
    val providerId: String
    val requiresApiKey: Boolean

    suspend fun lookup(tower: CellTower, apiKey: String? = null): CellVerificationResult.Verified?
}

class BeaconDbProviderAdapter(
    private val api: BeaconDbApi
) : CellLookupProviderAdapter {
    override val providerId: String = "beacondb"
    override val requiresApiKey: Boolean = false

    override suspend fun lookup(tower: CellTower, apiKey: String?): CellVerificationResult.Verified? {
        return try {
            val radio = tower.radioType.toBeaconDbRadio()
            val response = api.geolocate(
                BeaconDbRequest(
                    radioType = radio,
                    considerIp = false,
                    cellTowers = listOf(
                        BeaconDbCellTower(
                            radioType = radio,
                            mobileCountryCode = tower.mcc,
                            mobileNetworkCode = tower.mnc,
                            locationAreaCode = tower.lac,
                            cellId = tower.cid,
                            signalStrength = tower.dbm
                        )
                    )
                )
            )
            if (!response.isSuccessful) return null
            val body = response.body() ?: return null
            val lat = body.location?.lat ?: return null
            val lon = body.location.lng ?: return null
            if (!validLatLon(lat, lon)) return null
            CellVerificationResult.Verified(
                tower = tower,
                latitude = lat,
                longitude = lon,
                accuracyMeters = body.accuracy?.takeIf { it.isFinite() && it >= 0.0 }?.roundToInt(),
                source = CellVerificationSource.BEACON_DB
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}

class UnwiredLabsProviderAdapter(
    private val api: UnwiredLabsApi
) : CellLookupProviderAdapter {
    override val providerId: String = "unwiredlabs"
    override val requiresApiKey: Boolean = true

    override suspend fun lookup(tower: CellTower, apiKey: String?): CellVerificationResult.Verified? {
        val token = apiKey?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            val response = api.process(
                UnwiredLabsRequest(
                    token = token,
                    radio = tower.radioType.toUnwiredLabsRadio(),
                    mcc = tower.mcc,
                    mnc = tower.mnc,
                    cells = listOf(UnwiredLabsCell(lac = tower.lac, cid = tower.cid, signal = tower.dbm)),
                    address = 0
                )
            )
            if (!response.isSuccessful) return null
            val body = response.body() ?: return null
            if (!body.status.equals("ok", ignoreCase = true)) return null
            val lat = body.lat ?: return null
            val lon = body.lon ?: return null
            if (!validLatLon(lat, lon)) return null
            CellVerificationResult.Verified(
                tower = tower,
                latitude = lat,
                longitude = lon,
                accuracyMeters = body.accuracy?.takeIf { it >= 0 },
                source = CellVerificationSource.UNWIRED_LABS
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Fallback chain across multiple international cell-tower provider adapters with an optional
 * encrypted persistent cache callback.
 */
class CellProviderAdapterChain(
    private val adapters: List<CellLookupProviderAdapter>,
    private val readEncryptedCache: (CellTower) -> CellVerificationResult.Verified? = { null },
    private val writeEncryptedCache: (CellVerificationResult.Verified, String) -> Unit = { _, _ -> }
) {
    suspend fun resolve(
        tower: CellTower,
        apiKeysByProviderId: Map<String, String?> = emptyMap(),
        allowNetwork: Boolean = true
    ): CellVerificationResult {
        readEncryptedCache(tower)?.let { return it }
        if (!allowNetwork) {
            return CellVerificationResult.UnknownSuspicious(
                tower = tower,
                reason = "Not found in encrypted cache and network lookup is disabled"
            )
        }
        for (adapter in adapters) {
            val key = apiKeysByProviderId[adapter.providerId]
            if (adapter.requiresApiKey && key.isNullOrBlank()) continue
            val result = adapter.lookup(tower, key)
            if (result != null) {
                writeEncryptedCache(result, adapter.providerId)
                return result
            }
        }
        return CellVerificationResult.UnknownSuspicious(
            tower = tower,
            reason = "Tower not found in encrypted cache or configured international providers"
        )
    }
}

private fun validLatLon(lat: Double, lon: Double): Boolean =
    lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)
