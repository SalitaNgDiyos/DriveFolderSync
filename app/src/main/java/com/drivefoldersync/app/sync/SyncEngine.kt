package com.drivefoldersync.app.sync

import android.net.Uri
import com.drivefoldersync.app.data.SyncDatabase
import com.drivefoldersync.app.data.SyncEntryEntity
import com.drivefoldersync.app.data.SyncLogEntity
import com.drivefoldersync.app.data.SyncPairEntity
import com.drivefoldersync.app.drive.DriveApiClient
import com.drivefoldersync.app.local.LocalSafStorage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SyncRunSummary(
    val pairId: Long,
    val success: Boolean,
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val deleted: Int = 0,
    val conflicts: Int = 0,
    val message: String
)

class SyncEngine(
    private val database: SyncDatabase,
    private val localStorage: LocalSafStorage,
    private val driveClient: DriveApiClient
) {
    suspend fun syncPair(pair: SyncPairEntity): SyncRunSummary {
        val now = System.currentTimeMillis()
        var uploaded = 0
        var downloaded = 0
        var deleted = 0
        var conflicts = 0

        return try {
            val treeUri = Uri.parse(pair.localTreeUri)
            val localMap = localStorage.listFilesRecursively(treeUri)
            val remoteMap = driveClient.listFilesRecursively(pair.remoteFolderId)
            val baselineList = database.syncEntryDao().getByPair(pair.id)
            val baselineMap = baselineList.associateBy { it.relativePath }

            val localSnapshots = localMap.mapValues { (_, rec) ->
                FileSnapshot(
                    relativePath = rec.relativePath,
                    modifiedTimeMs = rec.lastModifiedMs,
                    sizeBytes = rec.sizeBytes,
                    md5Checksum = rec.md5Checksum
                )
            }
            val remoteSnapshots = remoteMap.mapValues { (_, rec) ->
                rec.id to FileSnapshot(
                    relativePath = rec.relativePath,
                    modifiedTimeMs = rec.modifiedTimeMs,
                    sizeBytes = rec.sizeBytes,
                    md5Checksum = rec.md5Checksum
                )
            }
            val baselineSnapshots = baselineMap.mapValues { (_, ent) ->
                BaselineSnapshot(
                    relativePath = ent.relativePath,
                    remoteFileId = ent.remoteFileId,
                    localLastModifiedMs = ent.localLastModifiedMs,
                    remoteModifiedTimeMs = ent.remoteModifiedTimeMs,
                    sizeBytes = ent.sizeBytes,
                    md5Checksum = ent.md5Checksum
                )
            }

            val actions = SyncPlanner.plan(
                direction = pair.direction,
                conflictPolicy = pair.conflictPolicy,
                propagateDeletions = pair.propagateDeletions,
                localFiles = localSnapshots,
                remoteFiles = remoteSnapshots,
                baselines = baselineSnapshots
            )

            val folderCache = mutableMapOf<String, String>()

            for (action in actions) {
                when (action) {
                    is SyncAction.Upload -> {
                        val localRec = localMap[action.relativePath] ?: continue
                        val bytes = localStorage.readBytes(localRec.uri)
                        val uploadedDto = if (action.existingRemoteId != null) {
                            driveClient.updateFile(
                                fileId = action.existingRemoteId,
                                mimeType = localRec.mimeType,
                                modifiedTimeMs = localRec.lastModifiedMs,
                                contentBytes = bytes
                            )
                        } else {
                            val parentId = driveClient.ensureRemoteParentFolder(
                                rootFolderId = pair.remoteFolderId,
                                relativePath = action.relativePath,
                                folderIdCache = folderCache
                            )
                            driveClient.uploadNewFile(
                                parentFolderId = parentId,
                                fileName = localRec.name,
                                mimeType = localRec.mimeType,
                                modifiedTimeMs = localRec.lastModifiedMs,
                                contentBytes = bytes
                            )
                        }
                        database.syncEntryDao().upsert(
                            SyncEntryEntity(
                                pairId = pair.id,
                                relativePath = action.relativePath,
                                remoteFileId = uploadedDto.id,
                                localLastModifiedMs = localRec.lastModifiedMs,
                                remoteModifiedTimeMs = uploadedDto.modifiedTimeMs,
                                sizeBytes = localRec.sizeBytes,
                                md5Checksum = uploadedDto.md5Checksum ?: localRec.md5Checksum,
                                syncedAtMs = System.currentTimeMillis()
                            )
                        )
                        uploaded++
                    }

                    is SyncAction.Download -> {
                        val remoteRec = remoteMap[action.relativePath] ?: continue
                        val writtenLocal = localStorage.writeFile(
                            treeUri = treeUri,
                            relativePath = action.relativePath,
                            mimeType = remoteRec.mimeType
                        ) { outputStream ->
                            driveClient.downloadFile(remoteRec.id, outputStream)
                        }
                        database.syncEntryDao().upsert(
                            SyncEntryEntity(
                                pairId = pair.id,
                                relativePath = action.relativePath,
                                remoteFileId = remoteRec.id,
                                localLastModifiedMs = writtenLocal.lastModifiedMs,
                                remoteModifiedTimeMs = remoteRec.modifiedTimeMs,
                                sizeBytes = writtenLocal.sizeBytes,
                                md5Checksum = remoteRec.md5Checksum ?: writtenLocal.md5Checksum,
                                syncedAtMs = System.currentTimeMillis()
                            )
                        )
                        downloaded++
                    }

                    is SyncAction.ConflictKeepBoth -> {
                        val localRec = localMap[action.relativePath] ?: continue
                        val remoteRec = remoteMap[action.relativePath] ?: continue
                        val conflictPath = buildConflictPath(action.relativePath, System.currentTimeMillis())

                        // 1. Download remote version locally under a conflict-tagged filename
                        val writtenConflict = localStorage.writeFile(
                            treeUri = treeUri,
                            relativePath = conflictPath,
                            mimeType = remoteRec.mimeType
                        ) { outputStream ->
                            driveClient.downloadFile(remoteRec.id, outputStream)
                        }
                        // 2. Upload the local version as a new conflict copy on Drive so neither side loses data
                        val localBytes = localStorage.readBytes(localRec.uri)
                        val localConflictPath = buildConflictPath(action.relativePath, System.currentTimeMillis(), tag = "phone-conflict")
                        val parentId = driveClient.ensureRemoteParentFolder(
                            rootFolderId = pair.remoteFolderId,
                            relativePath = localConflictPath,
                            folderIdCache = folderCache
                        )
                        val uploadedCopy = driveClient.uploadNewFile(
                            parentFolderId = parentId,
                            fileName = localConflictPath.substringAfterLast('/'),
                            mimeType = localRec.mimeType,
                            modifiedTimeMs = localRec.lastModifiedMs,
                            contentBytes = localBytes
                        )
                        // Record baselines for conflict copies
                        database.syncEntryDao().upsert(
                            SyncEntryEntity(
                                pairId = pair.id,
                                relativePath = conflictPath,
                                remoteFileId = remoteRec.id,
                                localLastModifiedMs = writtenConflict.lastModifiedMs,
                                remoteModifiedTimeMs = remoteRec.modifiedTimeMs,
                                sizeBytes = writtenConflict.sizeBytes,
                                md5Checksum = writtenConflict.md5Checksum,
                                syncedAtMs = System.currentTimeMillis()
                            )
                        )
                        database.syncEntryDao().upsert(
                            SyncEntryEntity(
                                pairId = pair.id,
                                relativePath = localConflictPath,
                                remoteFileId = uploadedCopy.id,
                                localLastModifiedMs = localRec.lastModifiedMs,
                                remoteModifiedTimeMs = uploadedCopy.modifiedTimeMs,
                                sizeBytes = localRec.sizeBytes,
                                md5Checksum = uploadedCopy.md5Checksum ?: localRec.md5Checksum,
                                syncedAtMs = System.currentTimeMillis()
                            )
                        )
                        conflicts++
                    }

                    is SyncAction.TrashRemote -> {
                        driveClient.trashFile(action.remoteFileId)
                        database.syncEntryDao().deleteByPath(pair.id, action.relativePath)
                        deleted++
                    }

                    is SyncAction.DeleteLocal -> {
                        if (localStorage.deleteFile(treeUri, action.relativePath)) {
                            database.syncEntryDao().deleteByPath(pair.id, action.relativePath)
                            deleted++
                        }
                    }

                    is SyncAction.UpdateBaselineOnly -> {
                        val localRec = localMap[action.relativePath] ?: continue
                        val remoteRec = remoteMap[action.relativePath] ?: continue
                        database.syncEntryDao().upsert(
                            SyncEntryEntity(
                                pairId = pair.id,
                                relativePath = action.relativePath,
                                remoteFileId = action.remoteFileId,
                                localLastModifiedMs = localRec.lastModifiedMs,
                                remoteModifiedTimeMs = remoteRec.modifiedTimeMs,
                                sizeBytes = localRec.sizeBytes,
                                md5Checksum = remoteRec.md5Checksum ?: localRec.md5Checksum,
                                syncedAtMs = System.currentTimeMillis()
                            )
                        )
                    }

                    is SyncAction.RemoveBaselineOnly -> {
                        database.syncEntryDao().deleteByPath(pair.id, action.relativePath)
                    }
                }
            }

            val summaryText = buildString {
                if (uploaded == 0 && downloaded == 0 && deleted == 0 && conflicts == 0) {
                    append("Up to date")
                } else {
                    val parts = mutableListOf<String>()
                    if (uploaded > 0) parts += "$uploaded uploaded"
                    if (downloaded > 0) parts += "$downloaded downloaded"
                    if (deleted > 0) parts += "$deleted removed"
                    if (conflicts > 0) parts += "$conflicts conflicts kept"
                    append(parts.joinToString(", "))
                }
            }

            database.syncPairDao().updateLastSync(pair.id, now, summaryText)
            database.syncLogDao().insert(
                SyncLogEntity(
                    pairId = pair.id,
                    pairName = pair.name,
                    timestampMs = now,
                    success = true,
                    uploadedCount = uploaded,
                    downloadedCount = downloaded,
                    deletedCount = deleted,
                    conflictCount = conflicts,
                    message = summaryText
                )
            )

            SyncRunSummary(
                pairId = pair.id,
                success = true,
                uploaded = uploaded,
                downloaded = downloaded,
                deleted = deleted,
                conflicts = conflicts,
                message = summaryText
            )
        } catch (e: Exception) {
            val errorMsg = e.localizedMessage ?: e.javaClass.simpleName
            database.syncPairDao().updateLastSync(pair.id, now, "Error: $errorMsg")
            database.syncLogDao().insert(
                SyncLogEntity(
                    pairId = pair.id,
                    pairName = pair.name,
                    timestampMs = now,
                    success = false,
                    uploadedCount = uploaded,
                    downloadedCount = downloaded,
                    deletedCount = deleted,
                    conflictCount = conflicts,
                    message = errorMsg
                )
            )
            SyncRunSummary(
                pairId = pair.id,
                success = false,
                uploaded = uploaded,
                downloaded = downloaded,
                deleted = deleted,
                conflicts = conflicts,
                message = errorMsg
            )
        }
    }

    private fun buildConflictPath(relativePath: String, timestampMs: Long, tag: String = "drive-conflict"): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(timestampMs))
        val dir = relativePath.substringBeforeLast('/', "")
        val fileName = relativePath.substringAfterLast('/')
        val dotIndex = fileName.lastIndexOf('.')
        val newName = if (dotIndex > 0) {
            "${fileName.substring(0, dotIndex)} ($tag-$stamp)${fileName.substring(dotIndex)}"
        } else {
            "$fileName ($tag-$stamp)"
        }
        return if (dir.isEmpty()) newName else "$dir/$newName"
    }
}
