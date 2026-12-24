package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityTdscdma
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoTdscdma
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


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
        val channelNumber: Int? = null
    )

    data class Result(val status: String, val cells: List<CellObservation>)

    suspend fun read(context: Context): Result = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext Result(
                UiText.get(context, "Для чтения параметров соты Android требует разрешение на точное местоположение. Данные остаются на устройстве.", "Android requires precise-location permission to read cell information. Data stays on this device."),
                emptyList()
            )
        }
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return@withContext Result(UiText.get(context, "Телефонный модем не обнаружен на этом устройстве.", "No cellular modem was detected on this device."), emptyList())
        }
        val telephony = context.getSystemService(TelephonyManager::class.java)
            ?: return@withContext Result(UiText.get(context, "Служба телефонии недоступна.", "The telephony service is unavailable."), emptyList())

        try {
            val nowElapsedNanos = SystemClock.elapsedRealtimeNanos()
            val observations = telephony.allCellInfo.orEmpty().mapNotNull { toObservation(it, nowElapsedNanos) }
            val status = if (observations.isEmpty()) {
                UiText.get(context, "Android не предоставил сведения о сотах. Это может быть ограничение устройства, модема, оператора или системных настроек.", "Android did not provide cell information. This may be a device, modem, carrier or system-settings limitation.")
            } else {
                UiText.get(context, "Получено наблюдений: ${observations.size}. Это снимок кэшированных данных Android, не гарантированно актуальный.", "Observations received: ${observations.size}. This is a snapshot of Android-cached data and may not be current.")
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
                    codes.first, codes.second, safeInt(cell.tac), safeInt(cell.ci), "LTE", lteEarfcnNumber(cell)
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
                    codes.first, codes.second, safeInt(cell.lac), safeInt(cell.cid), "UMTS", wcdmaUarfcnNumber(cell)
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
        channelNumber: Int?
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
            channelNumber = channelNumber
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
            codes.first, codes.second, safeInt(cell.tac), safeLong(cell.nci), "NR", safeChannel(cell.nrarfcn)
        )
    }

    @RequiresApi(29)
    private fun toTdscdmaObservation(info: CellInfoTdscdma, nowElapsedNanos: Long): CellObservation {
        val cell: CellIdentityTdscdma = info.cellIdentity
        val codes = cell.mccString to cell.mncString
        return observation(
            info, nowElapsedNanos, "TD-SCDMA",
            "${codes.first ?: "?"}/${codes.second ?: "?"}, CID=${DiagnosticsDisplay.field(cell.cid)}, LAC=${DiagnosticsDisplay.field(cell.lac)}, CPID=${DiagnosticsDisplay.field(cell.cpid)}, UARFCN=${DiagnosticsDisplay.field(cell.uarfcn)}",
            codes.first, codes.second, safeInt(cell.lac), safeInt(cell.cid), "UMTS", safeChannel(cell.uarfcn)
        )
    }
}
