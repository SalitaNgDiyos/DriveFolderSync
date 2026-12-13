package com.drivefoldersync.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncPairDao {
    @Query("SELECT * FROM sync_pairs ORDER BY id DESC")
    fun observeAll(): Flow<List<SyncPairEntity>>

    @Query("SELECT * FROM sync_pairs WHERE enabled = 1 ORDER BY id ASC")
    suspend fun getEnabledPairs(): List<SyncPairEntity>

    @Query("SELECT * FROM sync_pairs WHERE id = :id")
    suspend fun getById(id: Long): SyncPairEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(pair: SyncPairEntity): Long

    @Update
    suspend fun update(pair: SyncPairEntity)

    @Delete
    suspend fun delete(pair: SyncPairEntity)

    @Query("UPDATE sync_pairs SET lastSyncTimeMs = :timeMs, lastSyncSummary = :summary WHERE id = :id")
    suspend fun updateLastSync(id: Long, timeMs: Long, summary: String)
}

@Dao
interface SyncEntryDao {
    @Query("SELECT * FROM sync_entries WHERE pairId = :pairId")
    suspend fun getByPair(pairId: Long): List<SyncEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SyncEntryEntity)

    @Query("DELETE FROM sync_entries WHERE pairId = :pairId AND relativePath = :relativePath")
    suspend fun deleteByPath(pairId: Long, relativePath: String)

    @Query("DELETE FROM sync_entries WHERE pairId = :pairId")
    suspend fun clearPair(pairId: Long)
}

@Dao
interface SyncLogDao {
    @Query("SELECT * FROM sync_logs ORDER BY timestampMs DESC LIMIT 100")
    fun observeRecent(): Flow<List<SyncLogEntity>>

    @Insert
    suspend fun insert(log: SyncLogEntity)

    @Query("DELETE FROM sync_logs")
    suspend fun clearAll()
}
