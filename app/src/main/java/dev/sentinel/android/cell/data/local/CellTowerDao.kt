package dev.sentinel.android.cell.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface CellTowerDao {
    @Query("SELECT * FROM cell_towers WHERE mcc = :mcc AND mnc = :mnc AND lac = :lac AND cid = :cid LIMIT 1")
    suspend fun findTower(mcc: Int, mnc: Int, lac: Int, cid: Long): CellTowerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CellTowerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CellTowerEntity>)

    @Query("SELECT * FROM cell_towers ORDER BY updatedAtMs DESC LIMIT :limit")
    suspend fun listRecent(limit: Int): List<CellTowerEntity>

    @Query("SELECT * FROM cell_towers ORDER BY updatedAtMs DESC")
    suspend fun listAll(): List<CellTowerEntity>

    @Query("SELECT COUNT(*) FROM cell_towers")
    suspend fun count(): Int

    @Query("DELETE FROM cell_towers")
    suspend fun deleteAll()
}
