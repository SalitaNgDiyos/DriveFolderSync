package com.drivefoldersync.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sync_pairs")
data class SyncPairEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val localTreeUri: String,
    val localFolderLabel: String,
    val remoteFolderId: String,
    val remoteFolderName: String,
    val direction: SyncDirection = SyncDirection.BIDIRECTIONAL,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.KEEP_BOTH,
    val propagateDeletions: Boolean = false,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val interval: SyncInterval = SyncInterval.HOURLY,
    val enabled: Boolean = true,
    val lastSyncTimeMs: Long? = null,
    val lastSyncSummary: String = "Never synced"
)

@Entity(
    tableName = "sync_entries",
    foreignKeys = [
        ForeignKey(
            entity = SyncPairEntity::class,
            parentColumns = ["id"],
            childColumns = ["pairId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["pairId", "relativePath"], unique = true),
        Index(value = ["pairId"])
    ]
)
data class SyncEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pairId: Long,
    val relativePath: String,
    val remoteFileId: String?,
    val localLastModifiedMs: Long,
    val remoteModifiedTimeMs: Long,
    val sizeBytes: Long,
    val md5Checksum: String?,
    val syncedAtMs: Long
)

@Entity(
    tableName = "sync_logs",
    indices = [Index(value = ["timestampMs"])]
)
data class SyncLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pairId: Long,
    val pairName: String,
    val timestampMs: Long,
    val success: Boolean,
    val uploadedCount: Int,
    val downloadedCount: Int,
    val deletedCount: Int,
    val conflictCount: Int,
    val message: String
)
