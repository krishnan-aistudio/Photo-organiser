/*
  FILE OVERVIEW
  On-device tests for the Room database: upserts, deletes, album cascade and interrupted scans.
*/

package com.promptphotos.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.promptphotos.app.data.db.AlbumEntity
import com.promptphotos.app.data.db.AlbumMediaEntity
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.data.db.MediaItemEntity
import com.promptphotos.app.data.db.ScanHistoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Room DAO tests on an in-memory database. */
@RunWith(AndroidJUnit4::class)
class AppDatabaseTest {
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    private fun row(id: Long, hash: String? = null) = MediaItemEntity(
        uri = "content://media/external/images/media/$id", mediaStoreId = id, displayName = "IMG_$id.jpg",
        mimeType = "image/jpeg", mediaType = 0, sizeBytes = 100, width = 10, height = 10,
        dateTaken = id, dateModified = id, durationMs = 0, contentHash = hash,
    )

    // Test: Upsert does not duplicate.
    @Test fun upsertDoesNotDuplicate() {
        db.media().upsert(listOf(row(1), row(2)))
        db.media().upsert(listOf(row(1, hash = "abc")))
        val all = db.media().all()
        assertEquals(2, all.size)
        assertEquals("abc", all.first { it.mediaStoreId == 1L }.contentHash)
    }

    // Test: Delete removes rows.
    @Test fun deleteRemovesRows() {
        db.media().upsert((1L..10L).map { row(it) })
        db.media().deleteChunk((1L..5L).map { row(it).uri })
        assertEquals(5, db.media().all().size)
    }

    // Test: Albums add remove rename and cascade.
    @Test fun albumsAddRemoveRenameAndCascade() = runTest {
        val id = db.albums().insert(AlbumEntity(name = "Trip", createdAt = 1, updatedAt = 1))
        db.albums().addMedia(listOf(AlbumMediaEntity(id, "u1", 1), AlbumMediaEntity(id, "u2", 1), AlbumMediaEntity(id, "u1", 2)))
        assertEquals(setOf("u1", "u2"), db.albums().mediaOf(id).toSet())
        db.albums().removeMedia(id, listOf("u1"))
        assertEquals(listOf("u2"), db.albums().mediaOf(id))
        db.albums().rename(id, "Goa trip", 5)
        assertEquals("Goa trip", db.albums().observeAlbums().first().single().name)
        db.albums().delete(id)
        assertTrue(db.albums().observeLinks().first().isEmpty())
    }

    // Test: Interrupted scans are marked.
    @Test fun interruptedScansAreMarked() {
        val old = db.history().insertScan(ScanHistoryEntity(scanType = "manual", startTime = 1))
        val current = db.history().insertScan(ScanHistoryEntity(scanType = "manual", startTime = 2))
        db.history().markInterrupted(current)
        assertEquals("INTERRUPTED", db.history().scan(old)!!.status)
        assertEquals("RUNNING", db.history().scan(current)!!.status)
    }
}
