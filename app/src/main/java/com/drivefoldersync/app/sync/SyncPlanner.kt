package com.drivefoldersync.app.sync

import com.drivefoldersync.app.data.ConflictPolicy
import com.drivefoldersync.app.data.SyncDirection

data class FileSnapshot(
    val relativePath: String,
    val modifiedTimeMs: Long,
    val sizeBytes: Long,
    val md5Checksum: String?
)

data class BaselineSnapshot(
    val relativePath: String,
    val remoteFileId: String?,
    val localLastModifiedMs: Long,
    val remoteModifiedTimeMs: Long,
    val sizeBytes: Long,
    val md5Checksum: String?
)

sealed class SyncAction {
    data class Upload(val relativePath: String, val existingRemoteId: String?) : SyncAction()
    data class Download(val relativePath: String, val remoteFileId: String) : SyncAction()
    data class ConflictKeepBoth(val relativePath: String, val remoteFileId: String) : SyncAction()
    data class TrashRemote(val relativePath: String, val remoteFileId: String) : SyncAction()
    data class DeleteLocal(val relativePath: String) : SyncAction()
    data class UpdateBaselineOnly(val relativePath: String, val remoteFileId: String) : SyncAction()
    data class RemoveBaselineOnly(val relativePath: String) : SyncAction()
}

/**
 * Pure, deterministic 3-way sync planner comparing local files, remote Drive files,
 * and the persisted last-synced baseline.
 */
object SyncPlanner {

    private const val TIMESTAMP_TOLERANCE_MS = 2_000L

    fun plan(
        direction: SyncDirection,
        conflictPolicy: ConflictPolicy,
        propagateDeletions: Boolean,
        localFiles: Map<String, FileSnapshot>,
        remoteFiles: Map<String, Pair<String, FileSnapshot>>, // path -> (remoteFileId, snapshot)
        baselines: Map<String, BaselineSnapshot>
    ): List<SyncAction> {
        val allPaths = (localFiles.keys + remoteFiles.keys + baselines.keys).sorted()
        val actions = mutableListOf<SyncAction>()

        for (path in allPaths) {
            val local = localFiles[path]
            val remotePair = remoteFiles[path]
            val remoteId = remotePair?.first
            val remote = remotePair?.second
            val base = baselines[path]

            val action = when (direction) {
                SyncDirection.UPLOAD_ONLY -> planUploadOnly(path, local, remoteId, remote, base, propagateDeletions)
                SyncDirection.DOWNLOAD_ONLY -> planDownloadOnly(path, local, remoteId, remote, base, propagateDeletions)
                SyncDirection.BIDIRECTIONAL -> planBidirectional(
                    path, local, remoteId, remote, base, conflictPolicy, propagateDeletions
                )
            }
            if (action != null) {
                actions += action
            }
        }
        return actions
    }

    private fun planUploadOnly(
        path: String,
        local: FileSnapshot?,
        remoteId: String?,
        remote: FileSnapshot?,
        base: BaselineSnapshot?,
        propagateDeletions: Boolean
    ): SyncAction? {
        if (local != null && remote == null) {
            return SyncAction.Upload(path, existingRemoteId = null)
        }
        if (local != null && remote != null && remoteId != null) {
            return if (sameContent(local, remote)) {
                SyncAction.UpdateBaselineOnly(path, remoteId)
            } else {
                val localChanged = base == null || hasLocalChanged(local, base)
                if (localChanged) SyncAction.Upload(path, existingRemoteId = remoteId) else null
            }
        }
        if (local == null && remote != null && remoteId != null) {
            return if (propagateDeletions && base != null) {
                SyncAction.TrashRemote(path, remoteId)
            } else {
                null
            }
        }
        return if (base != null) SyncAction.RemoveBaselineOnly(path) else null
    }

    private fun planDownloadOnly(
        path: String,
        local: FileSnapshot?,
        remoteId: String?,
        remote: FileSnapshot?,
        base: BaselineSnapshot?,
        propagateDeletions: Boolean
    ): SyncAction? {
        if (remote != null && remoteId != null && local == null) {
            return SyncAction.Download(path, remoteId)
        }
        if (remote != null && remoteId != null && local != null) {
            return if (sameContent(local, remote)) {
                SyncAction.UpdateBaselineOnly(path, remoteId)
            } else {
                val remoteChanged = base == null || hasRemoteChanged(remote, base)
                if (remoteChanged) SyncAction.Download(path, remoteId) else null
            }
        }
        if (remote == null && local != null) {
            return if (propagateDeletions && base != null) {
                SyncAction.DeleteLocal(path)
            } else {
                null
            }
        }
        return if (base != null) SyncAction.RemoveBaselineOnly(path) else null
    }

    private fun planBidirectional(
        path: String,
        local: FileSnapshot?,
        remoteId: String?,
        remote: FileSnapshot?,
        base: BaselineSnapshot?,
        conflictPolicy: ConflictPolicy,
        propagateDeletions: Boolean
    ): SyncAction? {
        // Case 1: Missing on both sides
        if (local == null && remote == null) {
            return if (base != null) SyncAction.RemoveBaselineOnly(path) else null
        }

        // Case 2: Exists locally only
        if (local != null && remote == null) {
            if (base == null) {
                return SyncAction.Upload(path, existingRemoteId = null)
            }
            val localModified = hasLocalChanged(local, base)
            return if (!localModified && propagateDeletions) {
                SyncAction.DeleteLocal(path)
            } else {
                // Either deletions are not propagated or local was edited after remote delete -> preserve local
                SyncAction.Upload(path, existingRemoteId = null)
            }
        }

        // Case 3: Exists remotely only
        if (local == null && remote != null && remoteId != null) {
            if (base == null) {
                return SyncAction.Download(path, remoteId)
            }
            val remoteModified = hasRemoteChanged(remote, base)
            return if (!remoteModified && propagateDeletions) {
                SyncAction.TrashRemote(path, remoteId)
            } else {
                // Either deletions are not propagated or remote was edited after local delete -> preserve remote
                SyncAction.Download(path, remoteId)
            }
        }

        // Case 4: Exists on both sides
        if (local != null && remote != null && remoteId != null) {
            if (sameContent(local, remote)) {
                return SyncAction.UpdateBaselineOnly(path, remoteId)
            }

            if (base == null) {
                // First sync and both sides already have different files with the same path -> conflict
                return resolveConflict(path, local, remoteId, remote, conflictPolicy)
            }

            val localChanged = hasLocalChanged(local, base)
            val remoteChanged = hasRemoteChanged(remote, base)

            return when {
                localChanged && !remoteChanged -> SyncAction.Upload(path, existingRemoteId = remoteId)
                !localChanged && remoteChanged -> SyncAction.Download(path, remoteId)
                !localChanged && !remoteChanged -> SyncAction.UpdateBaselineOnly(path, remoteId)
                else -> resolveConflict(path, local, remoteId, remote, conflictPolicy)
            }
        }

        return null
    }

    private fun resolveConflict(
        path: String,
        local: FileSnapshot,
        remoteId: String,
        remote: FileSnapshot,
        policy: ConflictPolicy
    ): SyncAction = when (policy) {
        ConflictPolicy.KEEP_BOTH -> SyncAction.ConflictKeepBoth(path, remoteId)
        ConflictPolicy.LOCAL_WINS -> SyncAction.Upload(path, existingRemoteId = remoteId)
        ConflictPolicy.REMOTE_WINS -> SyncAction.Download(path, remoteId)
        ConflictPolicy.NEWEST_WINS -> {
            if (local.modifiedTimeMs >= remote.modifiedTimeMs) {
                SyncAction.Upload(path, existingRemoteId = remoteId)
            } else {
                SyncAction.Download(path, remoteId)
            }
        }
    }

    private fun sameContent(local: FileSnapshot, remote: FileSnapshot): Boolean {
        if (!local.md5Checksum.isNullOrBlank() && !remote.md5Checksum.isNullOrBlank()) {
            return local.md5Checksum.equals(remote.md5Checksum, ignoreCase = true)
        }
        return local.sizeBytes == remote.sizeBytes &&
            kotlin.math.abs(local.modifiedTimeMs - remote.modifiedTimeMs) <= TIMESTAMP_TOLERANCE_MS
    }

    private fun hasLocalChanged(local: FileSnapshot, base: BaselineSnapshot): Boolean {
        if (!local.md5Checksum.isNullOrBlank() && !base.md5Checksum.isNullOrBlank()) {
            return !local.md5Checksum.equals(base.md5Checksum, ignoreCase = true)
        }
        return local.sizeBytes != base.sizeBytes ||
            kotlin.math.abs(local.modifiedTimeMs - base.localLastModifiedMs) > TIMESTAMP_TOLERANCE_MS
    }

    private fun hasRemoteChanged(remote: FileSnapshot, base: BaselineSnapshot): Boolean {
        if (!remote.md5Checksum.isNullOrBlank() && !base.md5Checksum.isNullOrBlank()) {
            return !remote.md5Checksum.equals(base.md5Checksum, ignoreCase = true)
        }
        return remote.sizeBytes != base.sizeBytes ||
            kotlin.math.abs(remote.modifiedTimeMs - base.remoteModifiedTimeMs) > TIMESTAMP_TOLERANCE_MS
    }
}
