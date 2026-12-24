package dev.sentinel.android.cell.data.local

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "cell_towers",
    primaryKeys = ["mcc", "mnc", "lac", "cid"],
    indices = [Index(value = ["mcc", "mnc", "lac", "cid"], unique = true)]
)
data class CellTowerEntity(
    val mcc: Int,
    val mnc: Int,
    val lac: Int,
    val cid: Long,
    val radioType: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int?,
    val source: String,
    val updatedAtMs: Long
)
