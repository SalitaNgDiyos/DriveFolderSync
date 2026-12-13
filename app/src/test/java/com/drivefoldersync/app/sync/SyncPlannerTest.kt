package com.drivefoldersync.app.sync

import com.drivefoldersync.app.data.ConflictPolicy
import com.drivefoldersync.app.data.SyncDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPlannerTest {

    @Test
    fun bidirectional_uploadsNewLocalAndDownloadsNewRemote() {
        val local = mapOf(
            "notes.txt" to FileSnapshot("notes.txt", 10_000L, 120L, "aaa")
        )
        val remote = mapOf(
            "photo.jpg" to ("rem-1" to FileSnapshot("photo.jpg", 12_000L, 5000L, "bbb"))
        )

        val actions = SyncPlanner.plan(
            direction = SyncDirection.BIDIRECTIONAL,
            conflictPolicy = ConflictPolicy.KEEP_BOTH,
            propagateDeletions = false,
            localFiles = local,
            remoteFiles = remote,
            baselines = emptyMap()
        )

        assertEquals(2, actions.size)
        assertTrue(actions.contains(SyncAction.Upload("notes.txt", null)))
        assertTrue(actions.contains(SyncAction.Download("photo.jpg", "rem-1")))
    }

    @Test
    fun bidirectional_detectsConflictAndHonorsPolicies() {
        val local = mapOf(
            "doc.md" to FileSnapshot("doc.md", 20_000L, 200L, "local-v2")
        )
        val remote = mapOf(
            "doc.md" to ("rem-2" to FileSnapshot("doc.md", 25_000L, 210L, "remote-v2"))
        )
        val base = mapOf(
            "doc.md" to BaselineSnapshot("doc.md", "rem-2", 10_000L, 10_000L, 150L, "base-v1")
        )

        val keepBoth = SyncPlanner.plan(
            SyncDirection.BIDIRECTIONAL, ConflictPolicy.KEEP_BOTH, false, local, remote, base
        )
        assertEquals(listOf(SyncAction.ConflictKeepBoth("doc.md", "rem-2")), keepBoth)

        val newestWins = SyncPlanner.plan(
            SyncDirection.BIDIRECTIONAL, ConflictPolicy.NEWEST_WINS, false, local, remote, base
        )
        assertEquals(listOf(SyncAction.Download("doc.md", "rem-2")), newestWins)

        val localWins = SyncPlanner.plan(
            SyncDirection.BIDIRECTIONAL, ConflictPolicy.LOCAL_WINS, false, local, remote, base
        )
        assertEquals(listOf(SyncAction.Upload("doc.md", "rem-2")), localWins)

        val remoteWins = SyncPlanner.plan(
            SyncDirection.BIDIRECTIONAL, ConflictPolicy.REMOTE_WINS, false, local, remote, base
        )
        assertEquals(listOf(SyncAction.Download("doc.md", "rem-2")), remoteWins)
    }

    @Test
    fun bidirectional_deletionPropagationRespectsSafetyToggle() {
        val remote = mapOf(
            "removed_locally.txt" to ("rem-3" to FileSnapshot("removed_locally.txt", 10_000L, 50L, "same-md5"))
        )
        val base = mapOf(
            "removed_locally.txt" to BaselineSnapshot("removed_locally.txt", "rem-3", 10_000L, 10_000L, 50L, "same-md5")
        )

        val safeOff = SyncPlanner.plan(
            SyncDirection.BIDIRECTIONAL, ConflictPolicy.KEEP_BOTH, propagateDeletions = false,
            localFiles = emptyMap(), remoteFiles = remote, baselines = base
        )
        assertEquals(listOf(SyncAction.Download("removed_locally.txt", "rem-3")), safeOff)

        val propagateOn = SyncPlanner.plan(
            SyncDirection.BIDIRECTIONAL, ConflictPolicy.KEEP_BOTH, propagateDeletions = true,
            localFiles = emptyMap(), remoteFiles = remote, baselines = base
        )
        assertEquals(listOf(SyncAction.TrashRemote("removed_locally.txt", "rem-3")), propagateOn)
    }

    @Test
    fun uploadOnly_neverDownloadsRemoteOnlyFiles() {
        val remote = mapOf(
            "cloud_only.pdf" to ("rem-4" to FileSnapshot("cloud_only.pdf", 10_000L, 400L, "ccc"))
        )
        val actions = SyncPlanner.plan(
            direction = SyncDirection.UPLOAD_ONLY,
            conflictPolicy = ConflictPolicy.KEEP_BOTH,
            propagateDeletions = false,
            localFiles = emptyMap(),
            remoteFiles = remote,
            baselines = emptyMap()
        )
        assertTrue(actions.isEmpty())
    }
}
