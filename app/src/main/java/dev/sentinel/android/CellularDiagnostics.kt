package dev.sentinel.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityTdscdma
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoTdscdma
import android.telephony.CellInfoWcdma
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume


object CellularDiagnostics {
    data class CellObservation(
        val technology: String,
        val registered: Boolean,
        val identity: String,
        val signalDbm: Int,
        val timestampNanos: Long,
        val mcc: String? = null,
        val mnc: String? = null,
        val areaCode: Long? = null,
        val cellId: Long? = null,
        val databaseRadio: String? = null,
        val ageSeconds: Long? = null,
        val channelNumber: Int? = null,
        val physicalCellId: Int? = null
    )

    data class Result(val status: String, val cells: List<CellObservation>)

    private val DIRECT_EXECUTOR = Executor { runnable -> runnable.run() }

    suspend fun read(context: Context): Result = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext Result(
                UiText.get(
                    context,
                    "Для чтения параметров соты Android требует разрешение на точное местоположение. Данные остаются на устройстве.",
                    "Android requires precise-location permission to read cell information. Data stays on this device."
                ),
                emptyList()
            )
        }
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return@withContext Result(
                UiText.get(context, "Телефонный модем не обнаружен на этом устройстве.", "No cellular modem was detected on this device."),
                emptyList()
            )
        }
        val telephony = context.getSystemService(TelephonyManager::class.java)
            ?: return@withContext Result(
                UiText.get(context, "Служба телефонии недоступна.", "The telephony service is unavailable."),
                emptyList()
            )

        try {
            val rawCells = queryAllCellInfoMultiSim(context, telephony)
            val nowElapsedNanos = SystemClock.elapsedRealtimeNanos()
            val mapped = rawCells.mapNotNull { toObservation(it, nowElapsedNanos) }
            val observations = deduplicateObservations(mapped)
            val status = if (observations.isEmpty()) {
                emptyCellDiagnosticStatus(context)
            } else {
                UiText.get(
                    context,
                    "Получено наблюдений: ${observations.size} (учтены все активные SIM и свежий опрос модема).",
                    "Observations received: ${observations.size} (queried active SIM slots and fresh modem poll)."
                )
            }
            Result(status, observations)
        } catch (_: SecurityException) {
            Result(UiText.get(context, "Android отказал в доступе к сведениям о сотах.", "Android denied access to cell information."), emptyList())
        } catch (_: UnsupportedOperationException) {
            Result(UiText.get(context, "Эта прошивка не поддерживает чтение сведений о радиосети.", "This firmware does not support reading radio-network information."), emptyList())
        } catch (error: RuntimeException) {
            Result(UiText.get(context, "Не удалось прочитать сведения о сотах: ${error.javaClass.simpleName}.", "Could not read cell information: ${error.javaClass.simpleName}."), emptyList())
        }
    }

    /**
     * Queries all active SIM slots (including Slot 2 / eSIM when Slot 1 is empty or mobile data is off on Wi-Fi)
     * without requiring READ_PHONE_STATE, and polls the modem via requestCellInfoUpdate on API 29+.
     */
    internal suspend fun queryAllCellInfoMultiSim(
        context: Context,
        defaultTelephony: TelephonyManager
    ): List<CellInfo> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }

        val collected = ArrayList<CellInfo>()
        val candidates = ArrayList<TelephonyManager>()
        candidates += defaultTelephony

        if (Build.VERSION.SDK_INT >= 24) {
            val primarySubIds = collectCandidateSubIdsApi24()
            for (subId in primarySubIds) {
                runCatching { createForSubApi24(defaultTelephony, subId) }.getOrNull()?.let { candidates += it }
            }
        }

        for (tm in candidates) {
            val cached = readCachedCells(tm)
            if (cached.isNotEmpty()) {
                collected += cached
            }
        }

        // On API 29+ (especially when on Wi-Fi or after SIM switch), cached allCellInfo can be empty or stale.
        if (collected.isEmpty() && Build.VERSION.SDK_INT >= 29) {
            for (tm in candidates) {
                val fresh = requestFreshCellsApi29(tm)
                if (fresh.isNotEmpty()) {
                    collected += fresh
                }
            }
        }

        // Dual-SIM / eSIM fallback: when Slot 0 is empty and active SIM lives in Slot 1+ (subId 1..12)
        // while mobile data is off or routed over Wi-Fi, default subIds may point to the inactive slot.
        if (collected.isEmpty() && Build.VERSION.SDK_INT >= 24) {
            val alreadyTried = collectCandidateSubIdsApi24()
            for (probeSubId in 1..12) {
                if (probeSubId in alreadyTried) continue
                val subTm = runCatching { createForSubApi24(defaultTelephony, probeSubId) }.getOrNull() ?: continue
                val cached = readCachedCells(subTm)
                if (cached.isNotEmpty()) {
                    collected += cached
                }
            }
            if (collected.isEmpty() && Build.VERSION.SDK_INT >= 29) {
                for (probeSubId in 1..6) {
                    if (probeSubId in alreadyTried) continue
                    val subTm = runCatching { createForSubApi24(defaultTelephony, probeSubId) }.getOrNull() ?: continue
                    val fresh = requestFreshCellsApi29(subTm)
                    if (fresh.isNotEmpty()) {
                        collected += fresh
                        break
                    }
                }
            }
        }

        return collected
    }

    internal fun deduplicateObservations(items: List<CellObservation>): List<CellObservation> {
        if (items.size <= 1) return items
        val bestByKey = LinkedHashMap<String, CellObservation>()
        for (obs in items) {
            val key = if (obs.cellId != null && obs.areaCode != null && obs.mcc != null && obs.mnc != null) {
                "${obs.technology}:${obs.mcc}/${obs.mnc}/${obs.areaCode}/${obs.cellId}"
            } else {
                "${obs.technology}:${obs.identity}"
            }
            val existing = bestByKey[key]
            if (existing == null) {
                bestByKey[key] = obs
            } else {
                val preferNew = (!existing.registered && obs.registered) ||
                    (existing.registered == obs.registered && obs.signalDbm != Int.MAX_VALUE &&
                        (existing.signalDbm == Int.MAX_VALUE || obs.signalDbm > existing.signalDbm))
                if (preferNew) {
                    bestByKey[key] = obs
                }
            }
        }
        return bestByKey.values.sortedWith(
            compareByDescending<CellObservation> { it.registered }
                .thenByDescending { if (it.signalDbm == Int.MAX_VALUE) Int.MIN_VALUE else it.signalDbm }
        )
    }

    @SuppressLint("MissingPermission")
    private fun readCachedCells(tm: TelephonyManager): List<CellInfo> =
        try {
            tm.allCellInfo.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }

    @SuppressLint("MissingPermission")
    @RequiresApi(29)
    private suspend fun requestFreshCellsApi29(tm: TelephonyManager): List<CellInfo> =
        withTimeoutOrNull(1_200L) {
            suspendCancellableCoroutine { cont ->
                try {
                    tm.requestCellInfoUpdate(
                        DIRECT_EXECUTOR,
                        object : TelephonyManager.CellInfoCallback() {
                            override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                                if (cont.isActive) cont.resume(cellInfo.toList())
                            }

                            override fun onError(errorCode: Int, detail: Throwable?) {
                                if (cont.isActive) cont.resume(emptyList())
                            }
                        }
                    )
                } catch (_: SecurityException) {
                    if (cont.isActive) cont.resume(emptyList())
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
        }.orEmpty()

    @RequiresApi(24)
    private fun collectCandidateSubIdsApi24(): Set<Int> {
        val ids = LinkedHashSet<Int>()
        fun addValid(id: Int) {
            if (id != SubscriptionManager.INVALID_SUBSCRIPTION_ID && id > 0) ids += id
        }
        runCatching { addValid(SubscriptionManager.getDefaultDataSubscriptionId()) }
        runCatching { addValid(SubscriptionManager.getDefaultVoiceSubscriptionId()) }
        runCatching { addValid(SubscriptionManager.getDefaultSmsSubscriptionId()) }
        runCatching { addValid(SubscriptionManager.getDefaultSubscriptionId()) }
        return ids
    }

    @RequiresApi(24)
    private fun createForSubApi24(tm: TelephonyManager, subId: Int): TelephonyManager =
        tm.createForSubscriptionId(subId)

    private fun emptyCellDiagnosticStatus(context: Context): String {
        val airplaneOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        }.getOrDefault(false)
        if (airplaneOn) {
            return UiText.get(
                context,
                "Включён авиарежим — сотовый модем отключён, сведений о БС нет.",
                "Airplane mode is on — cellular modem is disabled and no base stations are visible."
            )
        }
        val locationEnabled = isSystemLocationEnabled(context)
        if (!locationEnabled) {
            return UiText.get(
                context,
                "Системная геолокация Android выключена — ОС скрывает список базовых станций, даже если SIM-карта активна. Включите «Местоположение» в шторке.",
                "Android system Location is turned off — OS hides base-station info even when SIM is active. Enable Location in quick settings."
            )
        }
        return UiText.get(
            context,
            "Android не предоставил сведения о сотах ни по одному слоту SIM. Это может быть ограничение модема, оператора или режима энергосбережения.",
            "Android returned no cell info across active SIM slots. This may be a modem, carrier, or power-saving restriction."
        )
    }

    internal fun isSystemLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
        return if (Build.VERSION.SDK_INT >= 28) {
            isLocationEnabledApi28(lm)
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                Settings.Secure.getInt(context.contentResolver, Settings.Secure.LOCATION_MODE, 0) !=
                    Settings.Secure.LOCATION_MODE_OFF
            }.getOrDefault(true)
        }
    }

    @RequiresApi(28)
    private fun isLocationEnabledApi28(lm: LocationManager): Boolean =
        runCatching { lm.isLocationEnabled }.getOrDefault(true)

    internal fun observationAgeSeconds(timestampNanos: Long, nowElapsedNanos: Long): Long? {
        if (timestampNanos <= 0L || nowElapsedNanos <= 0L || timestampNanos > nowElapsedNanos) return null
        return (nowElapsedNanos - timestampNanos) / 1_000_000_000L
    }

    private fun toObservation(info: CellInfo, nowElapsedNanos: Long): CellObservation? {
        if (Build.VERSION.SDK_INT >= 29 && info is CellInfoNr) return toNrObservation(info, nowElapsedNanos)
        if (Build.VERSION.SDK_INT >= 29 && info is CellInfoTdscdma) return toTdscdmaObservation(info, nowElapsedNanos)

        return when (info) {
            is CellInfoLte -> {
                val cell = info.cellIdentity
                @Suppress("DEPRECATION")
                val codes = if (Build.VERSION.SDK_INT >= 28) cell.mccString to cell.mncString
                    else legacyOperatorCodes(cell.mcc, cell.mnc)
                observation(
                    info, nowElapsedNanos, "LTE",
                    "${codes.first ?: "?"}/${codes.second ?: "?"}, CI=${DiagnosticsDisplay.field(cell.ci)}, TAC=${DiagnosticsDisplay.field(cell.tac)}, PCI=${DiagnosticsDisplay.field(cell.pci)}, EARFCN=${lteEarfcnCompat(cell)}",
                    codes.first, codes.second, safeInt(cell.tac), safeInt(cell.ci), "LTE", lteEarfcnNumber(cell),
                    safeChannel(cell.pci)
                )
            }
            is CellInfoWcdma -> {
                val cell = info.cellIdentity
                @Suppress("DEPRECATION")
                val codes = if (Build.VERSION.SDK_INT >= 28) cell.mccString to cell.mncString
                    else legacyOperatorCodes(cell.mcc, cell.mnc)
                observation(
                    info, nowElapsedNanos, "WCDMA",
                    "${codes.first ?: "?"}/${codes.second ?: "?"}, CID=${DiagnosticsDisplay.field(cell.cid)}, LAC=${DiagnosticsDisplay.field(cell.lac)}, PSC=${DiagnosticsDisplay.field(cell.psc)}",
                    codes.first, codes.second, safeInt(cell.lac), safeInt(cell.cid), "UMTS", wcdmaUarfcnNumber(cell),
                    safeChannel(cell.psc)
                )
            }
            is CellInfoGsm -> {
                val cell = info.cellIdentity
                @Suppress("DEPRECATION")
                val codes = if (Build.VERSION.SDK_INT >= 28) cell.mccString to cell.mncString
                    else legacyOperatorCodes(cell.mcc, cell.mnc)
                observation(
                    info, nowElapsedNanos, "GSM",
                    "${codes.first ?: "?"}/${codes.second ?: "?"}, CID=${DiagnosticsDisplay.field(cell.cid)}, LAC=${DiagnosticsDisplay.field(cell.lac)}, ARFCN=${gsmArfcnCompat(cell)}",
                    codes.first, codes.second, safeInt(cell.lac), safeInt(cell.cid), "GSM", gsmArfcnNumber(cell)
                )
            }
            is CellInfoCdma -> {
                val cell = info.cellIdentity
                observation(
                    info, nowElapsedNanos, "CDMA",
                    "SID=${DiagnosticsDisplay.field(cell.systemId)}, NID=${DiagnosticsDisplay.field(cell.networkId)}, BID=${DiagnosticsDisplay.field(cell.basestationId)}",
                    null, null, safeInt(cell.networkId), safeInt(cell.basestationId), "CDMA", null
                )
            }
            else -> null
        }
    }

    private fun observation(
        info: CellInfo,
        nowElapsedNanos: Long,
        technology: String,
        identity: String,
        mcc: String?,
        mnc: String?,
        areaCode: Long?,
        cellId: Long?,
        databaseRadio: String?,
        channelNumber: Int?,
        physicalCellId: Int? = null
    ): CellObservation {
        val observedAt = timestampNanos(info)
        return CellObservation(
            technology = technology,
            registered = info.isRegistered,
            identity = identity,
            signalDbm = signalDbm(info),
            timestampNanos = observedAt,
            mcc = mcc,
            mnc = mnc,
            areaCode = areaCode,
            cellId = cellId,
            databaseRadio = databaseRadio,
            ageSeconds = observationAgeSeconds(observedAt, nowElapsedNanos),
            channelNumber = channelNumber,
            physicalCellId = physicalCellId
        )
    }

    private fun signalDbm(info: CellInfo): Int {
        if (Build.VERSION.SDK_INT >= 29) return signalDbmApi29(info)
        return when (info) {
            is CellInfoLte -> info.cellSignalStrength.dbm
            is CellInfoWcdma -> info.cellSignalStrength.dbm
            is CellInfoGsm -> info.cellSignalStrength.dbm
            is CellInfoCdma -> info.cellSignalStrength.dbm
            else -> Int.MAX_VALUE
        }
    }

    @RequiresApi(29)
    private fun signalDbmApi29(info: CellInfo): Int = when (info) {
        is CellInfoNr -> info.cellSignalStrength.dbm
        is CellInfoTdscdma -> info.cellSignalStrength.dbm
        is CellInfoLte -> info.cellSignalStrength.dbm
        is CellInfoWcdma -> info.cellSignalStrength.dbm
        is CellInfoGsm -> info.cellSignalStrength.dbm
        is CellInfoCdma -> info.cellSignalStrength.dbm
        else -> Int.MAX_VALUE
    }

    @RequiresApi(24)
    private fun gsmArfcn(cell: android.telephony.CellIdentityGsm): String = DiagnosticsDisplay.field(cell.arfcn)

    private fun gsmArfcnCompat(cell: android.telephony.CellIdentityGsm): String =
        if (Build.VERSION.SDK_INT >= 24) gsmArfcn(cell) else "N/A (API 23)"

    private fun gsmArfcnNumber(cell: android.telephony.CellIdentityGsm): Int? =
        if (Build.VERSION.SDK_INT >= 24) safeChannel(cell.arfcn) else null

    @RequiresApi(24)
    private fun lteEarfcn(cell: android.telephony.CellIdentityLte): String = DiagnosticsDisplay.field(cell.earfcn)

    private fun lteEarfcnCompat(cell: android.telephony.CellIdentityLte): String =
        if (Build.VERSION.SDK_INT >= 24) lteEarfcn(cell) else "N/A (API 23)"

    private fun lteEarfcnNumber(cell: android.telephony.CellIdentityLte): Int? =
        if (Build.VERSION.SDK_INT >= 24) safeChannel(cell.earfcn) else null

    private fun wcdmaUarfcnNumber(cell: android.telephony.CellIdentityWcdma): Int? =
        if (Build.VERSION.SDK_INT >= 24) safeChannel(cell.uarfcn) else null

    private fun safeChannel(value: Int): Int? =
        value.takeUnless { it == Int.MAX_VALUE || it < 0 }

    @Suppress("DEPRECATION")
    private fun legacyOperatorCodes(mcc: Int, mnc: Int): Pair<String?, String?> =
        mcc.takeIf { it in 0..999 }?.toString()?.padStart(3, '0') to
            mnc.takeIf { it in 0..999 }?.toString()

    @Suppress("DEPRECATION")
    private fun timestampNanos(info: CellInfo): Long =
        if (Build.VERSION.SDK_INT >= 30) timestampNanosApi30(info) else info.timeStamp

    @RequiresApi(30)
    private fun timestampNanosApi30(info: CellInfo): Long = info.timestampMillis * 1_000_000L

    private fun safeInt(value: Int): Long? =
        value.takeUnless { it == Int.MAX_VALUE || it < 0 }?.toLong()

    @RequiresApi(29)
    private fun safeLong(value: Long): Long? =
        value.takeUnless { it == CellInfo.UNAVAILABLE_LONG || it < 0 }

    @RequiresApi(29)
    private fun toNrObservation(info: CellInfoNr, nowElapsedNanos: Long): CellObservation {
        val cell = info.cellIdentity as CellIdentityNr
        val codes = cell.mccString to cell.mncString
        return observation(
            info, nowElapsedNanos, "NR (5G)",
            "${codes.first ?: "?"}/${codes.second ?: "?"}, NCI=${DiagnosticsDisplay.field(cell.nci)}, TAC=${DiagnosticsDisplay.field(cell.tac)}, PCI=${DiagnosticsDisplay.field(cell.pci)}, NRARFCN=${DiagnosticsDisplay.field(cell.nrarfcn)}",
            codes.first, codes.second, safeInt(cell.tac), safeLong(cell.nci), "NR", safeChannel(cell.nrarfcn),
            safeChannel(cell.pci)
        )
    }

    @RequiresApi(29)
    private fun toTdscdmaObservation(info: CellInfoTdscdma, nowElapsedNanos: Long): CellObservation {
        val cell: CellIdentityTdscdma = info.cellIdentity
        val codes = cell.mccString to cell.mncString
        return observation(
            info, nowElapsedNanos, "TD-SCDMA",
            "${codes.first ?: "?"}/${codes.second ?: "?"}, CID=${DiagnosticsDisplay.field(cell.cid)}, LAC=${DiagnosticsDisplay.field(cell.lac)}, CPID=${DiagnosticsDisplay.field(cell.cpid)}, UARFCN=${DiagnosticsDisplay.field(cell.uarfcn)}",
            codes.first, codes.second, safeInt(cell.lac), safeInt(cell.cid), "UMTS", safeChannel(cell.uarfcn),
            safeChannel(cell.cpid)
        )
    }
}
