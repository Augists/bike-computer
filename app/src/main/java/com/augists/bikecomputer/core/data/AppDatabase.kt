package com.augists.bikecomputer.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        RideEntity::class,
        TrackPointEntity::class,
        LapEntity::class,
        RouteEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun rideDao(): RideDao

    companion object {
        private const val DB_NAME = "bikecomputer.db"

        /** v1 → v2：新增路线表。已有骑行记录必须保留，不能用破坏式迁移。 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `routes` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `totalDistanceM` REAL NOT NULL,
                        `totalAscentM` REAL NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `pointsBlob` BLOB NOT NULL,
                        `active` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME,
                ).addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
