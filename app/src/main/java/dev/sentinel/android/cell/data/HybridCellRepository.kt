package dev.sentinel.android.cell.data

import dev.sentinel.android.cell.CachedCellTowerRecord
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellRepository
import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import dev.sentinel.android.cell.data.local.CellTowerDao
import dev.sentinel.android.cell.data.local.CellTowerEntity
import dev.sentinel.android.cell.data.remote.BeaconDbApi
import dev.sentinel.android.cell.data.remote.BeaconDbCellTower
import dev.sentinel.android.cell.data.remote.BeaconDbRequest
import dev.sentinel.android.cell.data.remote.UnwiredLabsApi
import dev.sentinel.android.cell.data.remote.UnwiredLabsCell
import dev.sentinel.android.cell.data.remote.UnwiredLabsRequest
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

class HybridCellRepository(
    private val cellTowerDao: CellTowerDao,
    private val beaconDbApi: BeaconDbApi,
    private val unwiredLabsApi: UnwiredLabsApi,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val readEncryptedCache: (CellTower) -> CellVerificationResult.Verified? = { null },
    private val writeEncryptedCache: (CellVerificationResult.Verified) -> Unit = {}
) : CellRepository {

    override suspend fun verifyTower(
        tower: CellTower,
        previousRadioType: CellRadioType?,
        unwiredLabsToken: String?,
        allowNetwork: Boolean
    ): CellVerificationResult = verifyTowerWithProviders(
        tower = tower,
        previousRadioType = previousRadioType,
        unwiredLabsToken = unwiredLabsToken,
        allowNetwork = allowNetwork,
        useLocalCache = true,
        useBeaconDb = true,
        useUnwiredLabs = true
    )

    override suspend fun verifyTowerWithProviders(
        tower: CellTower,
        previousRadioType: CellRadioType?,
        unwiredLabsToken: String?,
        allowNetwork: Boolean,
        useLocalCache: Boolean,
        useBeaconDb: Boolean,
        useUnwiredLabs: Boolean
    ): CellVerificationResult {
        val resolved = resolveTower(
            tower = tower,
            unwiredLabsToken = unwiredLabsToken,
            allowNetwork = allowNetwork,
            useLocalCache = useLocalCache,
            useBeaconDb = useBeaconDb,
            useUnwiredLabs = useUnwiredLabs
        )
        if (tower.radioType == CellRadioType.GSM &&
            previousRadioType != null &&
            previousRadioType.isHigherThan2G()
        ) {
            return CellVerificationResult.Downgrade2GAlert(
                tower = tower,
                previousRadioType = previousRadioType,
                underlyingResult = resolved
            )
        }
        return resolved
    }

    override suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>) {
        if (towers.isEmpty()) return
        val entities = towers.map {
            CellTowerEntity(
                mcc = it.mcc,
                mnc = it.mnc,
                lac = it.lac,
                cid = it.cid,
                radioType = it.radioType.name,
                latitude = it.latitude,
                longitude = it.longitude,
                accuracyMeters = it.accuracyMeters,
                source = it.source,
                updatedAtMs = it.updatedAtMs
            )
        }
        cellTowerDao.upsertAll(entities)
    }

    private suspend fun resolveTower(
        tower: CellTower,
        unwiredLabsToken: String?,
        allowNetwork: Boolean,
        useLocalCache: Boolean,
        useBeaconDb: Boolean,
        useUnwiredLabs: Boolean
    ): CellVerificationResult {
        if (useLocalCache) {
            readEncryptedCache(tower)?.let { cached ->
                if (isValidCoordinates(cached.latitude, cached.longitude)) return cached
            }
            val roomCached = try {
                cellTowerDao.findTower(tower.mcc, tower.mnc, tower.lac, tower.cid)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            roomCached?.let { cached ->
                if (isValidCoordinates(cached.latitude, cached.longitude)) {
                    return CellVerificationResult.Verified(
                        tower = tower,
                        latitude = cached.latitude,
                        longitude = cached.longitude,
                        accuracyMeters = cached.accuracyMeters,
                        source = CellVerificationSource.LOCAL_ROOM_CACHE
                    )
                }
            }
        }

        if (!allowNetwork || (!useBeaconDb && !useUnwiredLabs)) {
            return CellVerificationResult.UnknownSuspicious(
                tower = tower,
                reason = "Not found in local OpenCelliD/MLS cache and network lookup is disabled"
            )
        }

        if (useBeaconDb) {
            queryBeaconDb(tower)?.let { verified ->
                cacheVerifiedTower(verified)
                return verified
            }
        }

        val token = if (useUnwiredLabs) unwiredLabsToken?.trim()?.takeIf { it.isNotEmpty() } else null
        if (token != null) {
            queryUnwiredLabs(tower, token)?.let { verified ->
                cacheVerifiedTower(verified)
                return verified
            }
        }

        return CellVerificationResult.UnknownSuspicious(
            tower = tower,
            reason = when {
                !useBeaconDb && token == null -> "Enabled online providers have no configured key/token"
                token == null -> "Not found in local cache or BeaconDB (Unwired Labs token not configured)"
                else -> "Not found in local cache, BeaconDB, or Unwired Labs"
            }
        )
    }

    private suspend fun queryBeaconDb(tower: CellTower): CellVerificationResult.Verified? {
        return try {
            val radio = tower.radioType.toBeaconDbRadio()
            val response = beaconDbApi.geolocate(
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
            if (!isValidCoordinates(lat, lon)) return null
            val accuracy = body.accuracy?.takeIf { it.isFinite() && it >= 0.0 }?.roundToInt()
            CellVerificationResult.Verified(
                tower = tower,
                latitude = lat,
                longitude = lon,
                accuracyMeters = accuracy,
                source = CellVerificationSource.BEACON_DB
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun queryUnwiredLabs(
        tower: CellTower,
        token: String
    ): CellVerificationResult.Verified? {
        return try {
            val response = unwiredLabsApi.process(
                UnwiredLabsRequest(
                    token = token,
                    radio = tower.radioType.toUnwiredLabsRadio(),
                    mcc = tower.mcc,
                    mnc = tower.mnc,
                    cells = listOf(
                        UnwiredLabsCell(
                            lac = tower.lac,
                            cid = tower.cid,
                            signal = tower.dbm
                        )
                    ),
                    address = 0
                )
            )
            if (!response.isSuccessful) return null
            val body = response.body() ?: return null
            if (!body.status.equals("ok", ignoreCase = true)) return null
            val lat = body.lat ?: return null
            val lon = body.lon ?: return null
            if (!isValidCoordinates(lat, lon)) return null
            val accuracy = body.accuracy?.takeIf { it >= 0 }
            CellVerificationResult.Verified(
                tower = tower,
                latitude = lat,
                longitude = lon,
                accuracyMeters = accuracy,
                source = CellVerificationSource.UNWIRED_LABS
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun cacheVerifiedTower(verified: CellVerificationResult.Verified) {
        writeEncryptedCache(verified)
        try {
            cellTowerDao.upsert(
                CellTowerEntity(
                    mcc = verified.tower.mcc,
                    mnc = verified.tower.mnc,
                    lac = verified.tower.lac,
                    cid = verified.tower.cid,
                    radioType = verified.tower.radioType.name,
                    latitude = verified.latitude,
                    longitude = verified.longitude,
                    accuracyMeters = verified.accuracyMeters,
                    source = verified.source.name,
                    updatedAtMs = clockMs()
                )
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Do not fail a verified network lookup if local Room cache write fails
        }
    }

    private fun isValidCoordinates(latitude: Double, longitude: Double): Boolean =
        latitude.isFinite() && longitude.isFinite() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)
}
