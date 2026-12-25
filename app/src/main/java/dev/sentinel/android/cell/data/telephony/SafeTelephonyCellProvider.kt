package dev.sentinel.android.cell.data.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellTower
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class TelephonyCellSnapshot(
    val serving: CellTower?,
    val neighbors: List<CellTower>,
    val error: String? = null
)

interface CellTowerProvider {
    suspend fun readCells(): TelephonyCellSnapshot
}

class SafeTelephonyCellProvider(
    private val context: Context
) : CellTowerProvider {
    override suspend fun readCells(): TelephonyCellSnapshot = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext TelephonyCellSnapshot(null, emptyList(), "missing_fine_location")
        }
        if (!app.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return@withContext TelephonyCellSnapshot(null, emptyList(), "no_telephony_feature")
        }
        val telephony = app.getSystemService(TelephonyManager::class.java)
            ?: return@withContext TelephonyCellSnapshot(null, emptyList(), "telephony_unavailable")

        try {
            val raw = dev.sentinel.android.CellularDiagnostics.queryAllCellInfoMultiSim(app, telephony)
            val mapped = raw.mapNotNull { info ->
                toCellTower(info)?.let { tower -> info.isRegistered to tower }
            }.distinctBy { (reg, t) -> "${reg}:${t.radioType}:${t.mcc}/${t.mnc}/${t.lac}/${t.cid}" }
            val serving = mapped.firstOrNull { it.first }?.second
            val neighbors = mapped.filterNot { it.first && it.second == serving }.map { it.second }.distinct()
            TelephonyCellSnapshot(serving = serving, neighbors = neighbors)
        } catch (_: SecurityException) {
            TelephonyCellSnapshot(null, emptyList(), "security_exception")
        } catch (_: UnsupportedOperationException) {
            TelephonyCellSnapshot(null, emptyList(), "unsupported_operation")
        } catch (error: RuntimeException) {
            TelephonyCellSnapshot(null, emptyList(), error.javaClass.simpleName)
        }
    }

    internal fun toCellTower(info: CellInfo): CellTower? {
        if (Build.VERSION.SDK_INT >= 29 && info is CellInfoNr) {
            return toNrTower(info)
        }
        if (Build.VERSION.SDK_INT >= 29 && info is CellInfoTdscdma) {
            return toTdscdmaTower(info)
        }
        return when (info) {
            is CellInfoLte -> {
                val id = info.cellIdentity
                val (mcc, mnc) = extractMccMnc(
                    if (Build.VERSION.SDK_INT >= 28) id.mccString else null,
                    if (Build.VERSION.SDK_INT >= 28) id.mncString else null,
                    @Suppress("DEPRECATION") id.mcc,
                    @Suppress("DEPRECATION") id.mnc
                ) ?: return null
                val tac = validNonNegativeInt(id.tac) ?: return null
                val ci = validNonNegativeInt(id.ci)?.toLong() ?: return null
                CellTower(mcc, mnc, tac, ci, CellRadioType.LTE, info.cellSignalStrength.dbm)
            }
            is CellInfoWcdma -> {
                val id = info.cellIdentity
                val (mcc, mnc) = extractMccMnc(
                    if (Build.VERSION.SDK_INT >= 28) id.mccString else null,
                    if (Build.VERSION.SDK_INT >= 28) id.mncString else null,
                    @Suppress("DEPRECATION") id.mcc,
                    @Suppress("DEPRECATION") id.mnc
                ) ?: return null
                val lac = validNonNegativeInt(id.lac) ?: return null
                val cid = validNonNegativeInt(id.cid)?.toLong() ?: return null
                CellTower(mcc, mnc, lac, cid, CellRadioType.WCDMA, info.cellSignalStrength.dbm)
            }
            is CellInfoGsm -> {
                val id = info.cellIdentity
                val (mcc, mnc) = extractMccMnc(
                    if (Build.VERSION.SDK_INT >= 28) id.mccString else null,
                    if (Build.VERSION.SDK_INT >= 28) id.mncString else null,
                    @Suppress("DEPRECATION") id.mcc,
                    @Suppress("DEPRECATION") id.mnc
                ) ?: return null
                val lac = validNonNegativeInt(id.lac) ?: return null
                val cid = validNonNegativeInt(id.cid)?.toLong() ?: return null
                CellTower(mcc, mnc, lac, cid, CellRadioType.GSM, info.cellSignalStrength.dbm)
            }
            is CellInfoCdma -> {
                val id = info.cellIdentity
                val sid = validNonNegativeInt(id.systemId) ?: return null
                val nid = validNonNegativeInt(id.networkId) ?: return null
                val bid = validNonNegativeInt(id.basestationId)?.toLong() ?: return null
                CellTower(0, sid, nid, bid, CellRadioType.CDMA, info.cellSignalStrength.dbm)
            }
            else -> null
        }
    }

    @RequiresApi(29)
    private fun toNrTower(info: CellInfoNr): CellTower? {
        val id = info.cellIdentity as? CellIdentityNr ?: return null
        val mcc = id.mccString?.toIntOrNull()?.takeIf { it in 1..999 } ?: return null
        val mnc = id.mncString?.toIntOrNull()?.takeIf { it in 0..999 } ?: return null
        val tac = validNonNegativeInt(id.tac) ?: return null
        val nci = id.nci.takeUnless { it == CellInfo.UNAVAILABLE_LONG || it == Long.MAX_VALUE || it < 0L } ?: return null
        return CellTower(mcc, mnc, tac, nci, CellRadioType.NR, sanitizeDbm(info.cellSignalStrength.dbm))
    }

    @RequiresApi(29)
    private fun toTdscdmaTower(info: CellInfoTdscdma): CellTower? {
        val id = info.cellIdentity as? CellIdentityTdscdma ?: return null
        val mcc = id.mccString?.toIntOrNull()?.takeIf { it in 1..999 } ?: return null
        val mnc = id.mncString?.toIntOrNull()?.takeIf { it in 0..999 } ?: return null
        val lac = validNonNegativeInt(id.lac) ?: return null
        val cid = validNonNegativeInt(id.cid)?.toLong() ?: return null
        return CellTower(mcc, mnc, lac, cid, CellRadioType.WCDMA, sanitizeDbm(info.cellSignalStrength.dbm))
    }

    private fun extractMccMnc(
        mccStr: String?,
        mncStr: String?,
        legacyMcc: Int,
        legacyMnc: Int
    ): Pair<Int, Int>? {
        val mcc = mccStr?.toIntOrNull()?.takeIf { it in 1..999 }
            ?: legacyMcc.takeIf { it in 1..999 }
            ?: return null
        val mnc = mncStr?.toIntOrNull()?.takeIf { it in 0..999 }
            ?: legacyMnc.takeIf { it in 0..999 }
            ?: return null
        return mcc to mnc
    }

    private fun validNonNegativeInt(value: Int): Int? =
        value.takeUnless { it == Int.MAX_VALUE || it == CellInfo.UNAVAILABLE || it < 0 }

    private fun sanitizeDbm(value: Int): Int =
        if (value in -150..-10) value else Int.MAX_VALUE
}
