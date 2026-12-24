package dev.sentinel.android.cell.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [CellTowerEntity::class],
    version = 1,
    exportSchema = false
)
abstract class CellTowerDatabase : RoomDatabase() {
    abstract fun cellTowerDao(): CellTowerDao

    companion object {
        const val DATABASE_NAME = "sentinel_cell_towers.db"

        fun create(context: Context, prepackagedAssetPath: String? = null): CellTowerDatabase {
            val builder = Room.databaseBuilder(
                context.applicationContext,
                CellTowerDatabase::class.java,
                DATABASE_NAME
            )
            if (!prepackagedAssetPath.isNullOrBlank()) {
                builder.createFromAsset(prepackagedAssetPath)
            }
            return builder.build()
        }
    }
}
