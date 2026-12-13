package com.drivefoldersync.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class SyncTypeConverters {
    @TypeConverter
    fun fromDirection(value: SyncDirection): String = value.name

    @TypeConverter
    fun toDirection(value: String): SyncDirection = SyncDirection.valueOf(value)

    @TypeConverter
    fun fromConflictPolicy(value: ConflictPolicy): String = value.name

    @TypeConverter
    fun toConflictPolicy(value: String): ConflictPolicy = ConflictPolicy.valueOf(value)

    @TypeConverter
    fun fromInterval(value: SyncInterval): String = value.name

    @TypeConverter
    fun toInterval(value: String): SyncInterval = SyncInterval.valueOf(value)
}

@Database(
    entities = [SyncPairEntity::class, SyncEntryEntity::class, SyncLogEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(SyncTypeConverters::class)
abstract class SyncDatabase : RoomDatabase() {
    abstract fun syncPairDao(): SyncPairDao
    abstract fun syncEntryDao(): SyncEntryDao
    abstract fun syncLogDao(): SyncLogDao

    companion object {
        @Volatile
        private var INSTANCE: SyncDatabase? = null

        fun getInstance(context: Context): SyncDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SyncDatabase::class.java,
                    "drive_folder_sync.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
