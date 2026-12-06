package app.cutwise.android.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProjectEntity::class,
        MaterialGroupEntity::class,
        PartItemEntity::class,
        StockItemEntity::class,
        SolutionEntity::class,
        OffcutInventoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CutWiseDatabase : RoomDatabase() {
    abstract fun cutWiseDao(): CutWiseDao

    companion object {
        @Volatile
        private var INSTANCE: CutWiseDatabase? = null

        fun getInstance(context: Context): CutWiseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CutWiseDatabase::class.java,
                    "cutwise_workshop.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
