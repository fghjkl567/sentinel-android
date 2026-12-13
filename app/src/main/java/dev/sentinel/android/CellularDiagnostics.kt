package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.CellIdentity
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

/**
 * Read-only snapshot of cell metadata exposed by Android for this device.
 * No network scan is started and no data is transmitted or persisted.
 */
object CellularDiagnostics {
    data class CellObservation(
        val technology: String,
        val registered: Boolean,
        val identity: String,
        val signalDbm: Int,
        val timestampNanos: Long
    )

    data class Result(val status: String, val cells: List<CellObservation>)

    suspend fun read(context: Context): Result = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext Result(
                "Для чтения параметров соты Android требует разрешение на точное местоположение. Данные остаются на устройстве.",
                emptyList()
            )
        }
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return@withContext Result("Телефонный модем не обнаружен на этом устройстве.", emptyList())
        }
        val telephony = context.getSystemService(TelephonyManager::class.java)
            ?: return@withContext Result("Служба телефонии недоступна.", emptyList())

        try {
            val observations = telephony.allCellInfo.orEmpty().mapNotNull(::toObservation)
            val status = if (observations.isEmpty()) {
                "Android не предоставил сведения о сотах. Это может быть ограничение устройства, модема, оператора или системных настроек."
            } else {
                "Получено наблюдений: ${observations.size}. Это снимок кэшированных данных Android, не гарантированно актуальный."
            }
            Result(status, observations)
        } catch (_: SecurityException) {
            Result("Android отказал в доступе к сведениям о сотах.", emptyList())
        } catch (_: UnsupportedOperationException) {
            Result("Эта прошивка не поддерживает чтение сведений о радиосети.", emptyList())
        } catch (error: RuntimeException) {
            Result("Не удалось прочитать сведения о сотах: ${error.javaClass.simpleName}.", emptyList())
        }
    }

    private fun toObservation(info: CellInfo): CellObservation? {
        if (Build.VERSION.SDK_INT >= 29 && info is CellInfoNr) return toNrObservation(info)
        if (Build.VERSION.SDK_INT >= 29 && info is CellInfoTdscdma) return toTdscdmaObservation(info)

        val technology: String
        val identity: String
        when (info) {
            is CellInfoLte -> {
                technology = "LTE"
                val cell = info.cellIdentity
                identity = "${operatorCodes(cell)}, CI=${cell.ci}, TAC=${cell.tac}, PCI=${cell.pci}, EARFCN=${cell.earfcn}"
            }
            is CellInfoWcdma -> {
                technology = "WCDMA"
                val cell = info.cellIdentity
                identity = "${operatorCodes(cell)}, CID=${cell.cid}, LAC=${cell.lac}, PSC=${cell.psc}"
            }
            is CellInfoGsm -> {
                technology = "GSM"
                val cell = info.cellIdentity
                identity = "${operatorCodes(cell)}, CID=${cell.cid}, LAC=${cell.lac}, ARFCN=${cell.arfcn}"
            }
            is CellInfoCdma -> {
                technology = "CDMA"
                val cell = info.cellIdentity
                identity = "SID=${cell.systemId}, NID=${cell.networkId}, BID=${cell.basestationId}"
            }
            else -> return null
        }
        return CellObservation(
            technology = technology,
            registered = info.isRegistered,
            identity = identity,
            signalDbm = info.cellSignalStrength.dbm,
            timestampNanos = info.timeStamp
        )
    }

    private fun operatorCodes(cell: CellIdentity): String =
        if (Build.VERSION.SDK_INT >= 28) operatorCodesApi28(cell)
        else "MCC=${cell.mcc}, MNC=${cell.mnc}"

    @RequiresApi(28)
    private fun operatorCodesApi28(cell: CellIdentity): String =
        "MCC=${cell.mccString ?: "?"}, MNC=${cell.mncString ?: "?"}"

    @RequiresApi(29)
    private fun toNrObservation(info: CellInfoNr): CellObservation {
        val cell = info.cellIdentity
        return CellObservation(
            technology = "NR (5G)",
            registered = info.isRegistered,
            identity = "${operatorCodes(cell)}, NCI=${cell.nci}, TAC=${cell.tac}, PCI=${cell.pci}, NRARFCN=${cell.nrarfcn}",
            signalDbm = info.cellSignalStrength.dbm,
            timestampNanos = info.timeStamp
        )
    }

    @RequiresApi(29)
    private fun toTdscdmaObservation(info: CellInfoTdscdma): CellObservation {
        val cell = info.cellIdentity
        return CellObservation(
            technology = "TD-SCDMA",
            registered = info.isRegistered,
            identity = "${operatorCodes(cell)}, CID=${cell.cid}, LAC=${cell.lac}, CPID=${cell.cpid}, UARFCN=${cell.uarfcn}",
            signalDbm = info.cellSignalStrength.dbm,
            timestampNanos = info.timeStamp
        )
    }
}
