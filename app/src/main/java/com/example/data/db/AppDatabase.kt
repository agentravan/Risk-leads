package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        DistrictEntity::class,
        LeadEntity::class,
        OutreachLogEntity::class,
        ReplyEventEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(RoomConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun districtDao(): DistrictDao
    abstract fun leadDao(): LeadDao
    abstract fun outreachLogDao(): OutreachLogDao
    abstract fun replyEventDao(): ReplyEventDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "riskpulse_db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        val DEFAULT_DISTRICTS: List<DistrictEntity> = listOf(
            DistrictEntity(name = "Gurugram", stateOrRegion = "Haryana NCR", sortOrder = 0),
            DistrictEntity(name = "Manesar", stateOrRegion = "Haryana NCR", sortOrder = 1),
            DistrictEntity(name = "Faridabad", stateOrRegion = "Haryana NCR", sortOrder = 2),
            DistrictEntity(name = "Noida", stateOrRegion = "UP NCR", sortOrder = 3),
            DistrictEntity(name = "Ghaziabad", stateOrRegion = "UP NCR", sortOrder = 4),
            DistrictEntity(name = "Bhiwadi", stateOrRegion = "Rajasthan NCR", sortOrder = 5),
            DistrictEntity(name = "Ludhiana", stateOrRegion = "Punjab", sortOrder = 6),
            DistrictEntity(name = "Pune", stateOrRegion = "Maharashtra", sortOrder = 7),
            DistrictEntity(name = "Ahmedabad", stateOrRegion = "Gujarat", sortOrder = 8),
            DistrictEntity(name = "Chennai", stateOrRegion = "Tamil Nadu", sortOrder = 9)
        )
    }
}
