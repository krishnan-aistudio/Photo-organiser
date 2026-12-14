/*
  FILE OVERVIEW
  Unit tests of the Google Drive backup rules: target ids, what still needs uploading, and folder names.
*/

package com.promptphotos.app

import com.promptphotos.app.backup.BackupPlanner
import com.promptphotos.app.backup.TargetKind
import com.promptphotos.app.backup.UploadedFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriveBackupTest {
    @Test fun targetIdsRoundTrip() {
        assertEquals(TargetKind.CATEGORY to "people", BackupPlanner.parse(BackupPlanner.categoryId("people")))
        assertEquals(TargetKind.ALBUM to "42", BackupPlanner.parse(BackupPlanner.albumId(42)))
        assertNull(BackupPlanner.parse("album:x"))
        assertNull(BackupPlanner.parse("cat:"))
        assertNull(BackupPlanner.parse("other"))
    }

    @Test fun plansNewAndChangedOnlyNewestFirst() {
        val a = Fx.media(1); val b = Fx.media(2); val c = Fx.media(3)
        val t = BackupPlanner.categoryId("food")
        val uploaded = mapOf(
            BackupPlanner.recordKey(t, a.uri) to UploadedFile(a.contentStamp, "fa"), // unchanged
            BackupPlanner.recordKey(t, b.uri) to UploadedFile("old", "fb"),          // edited since
        )
        val plan = BackupPlanner.plan(mapOf(t to listOf(a, b, c)), uploaded)
        assertEquals(listOf(c.uri, b.uri), plan.map { it.item.uri })
        assertNull(plan[0].existingFileId)
        assertEquals("fb", plan[1].existingFileId)
        assertEquals(1, BackupPlanner.backedUpCount(mapOf(t to listOf(a, b, c)), uploaded))
    }

    @Test fun samePhotoInTwoTargetsGoesToBoth() {
        val a = Fx.media(1)
        val plan = BackupPlanner.plan(mapOf("cat:x" to listOf(a), "album:1" to listOf(a)), emptyMap())
        assertEquals(setOf("cat:x", "album:1"), plan.map { it.targetId }.toSet())
    }

    @Test fun folderNamesAreSafe() {
        assertEquals("Trips 2024 Goa", BackupPlanner.folderName(" Trips/2024\\Goa "))
        assertEquals("Untitled", BackupPlanner.folderName("  \n "))
        assertEquals(100, BackupPlanner.folderName("x".repeat(300)).length)
    }
}
