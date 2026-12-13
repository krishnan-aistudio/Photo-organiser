/*
  FILE OVERVIEW
  JVM unit tests for the Gallery Organiser (v2.4): the deletion result and its wording
  (DeletionResult, DeletionText: photo/video mix, owned vs. needs-consent split, success, partial
  failure, cancel, already gone, recycle bin, error) and the phone-folder albums (DeviceAlbums:
  Camera, Screenshots, WhatsApp, Downloads, other folders, one album per item, large libraries).
*/
package com.promptphotos.app

import com.promptphotos.app.data.DeletionResult
import com.promptphotos.app.data.DeletionText
import com.promptphotos.app.domain.DeviceAlbums
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryOrganiserTest {

    /** A photo or video in folder [path] (bucket = last folder name, as Android reports it). */
    private fun item(id: Long, video: Boolean = false, size: Long = 1_000_000, path: String = "DCIM/Camera/", date: Long = 1_700_000_000_000L + id) =
        MediaItem(
            id, "content://media/external/${if (video) "video" else "images"}/media/$id", "F$id.${if (video) "mp4" else "jpg"}",
            path, path.trimEnd('/').substringAfterLast('/'), date, if (video) "video/mp4" else "image/jpeg", 100, 100, size,
        )

    private fun photo(m: MediaItem) = Photo(m, null)

    // ------------------------------------------------------------------ deletion wording

    @Test fun mixDescribesPhotosVideosAndBoth() {
        assertEquals("1 photo", DeletionText.mix(listOf(item(1))))
        assertEquals("2 videos", DeletionText.mix(listOf(item(1, true), item(2, true))))
        assertEquals("2 photos and 1 video", DeletionText.mix(listOf(item(1), item(2), item(3, true))))
        assertEquals("photo", DeletionText.kind(listOf(item(1))))
        assertEquals("video", DeletionText.kind(listOf(item(1, true))))
        assertEquals("item", DeletionText.kind(listOf(item(1), item(2, true))))
    }

    @Test fun splitKeepsOwnedItemsApartFromOnesThatNeedConsent() {
        val a = item(1); val b = item(2, true); val c = item(3)
        val (mine, others) = DeletionText.split(listOf(a, b, c), setOf(b.uri))
        assertEquals(listOf(b), mine)
        assertEquals(listOf(a, c), others)
    }

    @Test fun completeDeletionReportsWhatAndHowMuch() {
        val r = DeletionResult(3, listOf(item(1, size = 2_000_000), item(2), item(3, true)), emptyList(), emptyList(), toBin = false)
        assertTrue(r.complete)
        assertEquals(4_000_000L, r.bytesFreed)
        assertEquals(2, r.photosDeleted)
        assertEquals(1, r.videosDeleted)
        assertTrue(DeletionText.summary(r).startsWith("Deleted 2 photos and 1 video"))
    }

    @Test fun recycleBinIsNamedInTheSummary() {
        val r = DeletionResult(1, listOf(item(1)), emptyList(), emptyList(), toBin = true)
        assertTrue(DeletionText.summary(r).startsWith("Moved to bin 1 photo"))
    }

    @Test fun partialFailureCountsOnlyWhatAndroidRemoved() {
        val r = DeletionResult(10, (1L..8L).map { item(it) }, listOf(item(9), item(10)), emptyList(), toBin = false)
        assertFalse(r.complete)
        assertEquals("Deleted 8 of 10. 2 items are still on your phone.", DeletionText.summary(r))
        assertEquals(8, r.goneUris.size)
    }

    @Test fun cancellingDeletesNothingAndSaysSo() {
        val r = DeletionResult(2, emptyList(), listOf(item(1), item(2)), emptyList(), toBin = false, cancelled = true)
        assertFalse(r.complete)
        assertEquals("Cancelled. Nothing was deleted.", DeletionText.summary(r))
        assertTrue(r.goneUris.isEmpty())
    }

    @Test fun filesAlreadyGoneAreForgottenButNotCountedAsDeleted() {
        val gone = item(5)
        val r = DeletionResult(1, emptyList(), emptyList(), listOf(gone.uri), toBin = false)
        assertEquals(setOf(gone.uri), r.goneUris)
        assertEquals(0L, r.bytesFreed)
        assertEquals("Already deleted elsewhere.", DeletionText.summary(r))
    }

    @Test fun errorNeverClaimsSuccess() {
        val r = DeletionResult(1, emptyList(), listOf(item(1)), emptyList(), toBin = false, error = true)
        assertFalse(r.complete)
        assertTrue(DeletionText.summary(r).contains("Nothing was deleted"))
    }

    // ------------------------------------------------------------------ phone-folder albums

    @Test fun folderAlbumsRecogniseCommonFolders() {
        val list = listOf(
            item(1, path = "DCIM/Camera/"), item(2, true, path = "DCIM/Camera/"),
            item(3, path = "Pictures/Screenshots/"), item(4, true, path = "Movies/Screen recordings/"),
            item(5, path = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"), item(6, true, path = "WhatsApp/Media/WhatsApp Video/"),
            item(7, path = "Download/"), item(8, path = "Pictures/Instagram/"), item(9, path = "Pictures/Instagram/"), item(10, path = "Pictures/Edits/"),
        ).map(::photo)
        val albums = DeviceAlbums.build(list)
        assertEquals(listOf("camera", "screenshots", "whatsapp", "downloads", "folder:Pictures/Instagram/", "folder:Pictures/Edits/"), albums.map { it.key })
        val camera = albums.first { it.key == "camera" }
        assertEquals(1, camera.photos); assertEquals(1, camera.videos)
        assertEquals(2, albums.first { it.key == "whatsapp" }.items.size)
        assertEquals("Instagram", albums.first { it.key == "folder:Pictures/Instagram/" }.name)
        // Every item is in exactly one folder album.
        assertEquals(list.size, albums.sumOf { it.items.size })
    }

    @Test fun folderAlbumItemsAndNameMatchTheOverview() {
        val list = listOf(item(1, path = "Pictures/Edits/", date = 1), item(2, path = "Pictures/Edits/", date = 2), item(3)).map(::photo)
        val items = DeviceAlbums.items("folder:Pictures/Edits/", list)
        assertEquals(listOf(2L, 1L), items.map { it.media.id })
        assertEquals("Edits", DeviceAlbums.name("folder:Pictures/Edits/", list))
        assertEquals("Camera", DeviceAlbums.name("camera", list))
        assertTrue(DeviceAlbums.items("folder:Gone/", list).isEmpty())
    }

    @Test fun folderAlbumsHandleLargeLibraries() {
        val list = (1L..60_000L).map { i -> photo(item(i, video = i % 7 == 0L, path = listOf("DCIM/Camera/", "Pictures/Screenshots/", "Download/", "Pictures/F${i % 40}/")[(i % 4).toInt()])) }
        val start = System.nanoTime()
        val albums = DeviceAlbums.build(list)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(60_000, albums.sumOf { it.items.size })
        assertTrue("took $ms ms", ms < 3_000)
    }
}
