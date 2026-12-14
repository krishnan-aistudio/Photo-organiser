/*
  FILE OVERVIEW
  JVM unit tests for the unified Gallery's filtering and sorting (GalleryRules) and for the video
  resume-position rules (PlaybackRules).
*/
package com.promptphotos.app

import com.promptphotos.app.domain.DateFilter
import com.promptphotos.app.domain.MediaFilter
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.video.GalleryRules
import com.promptphotos.app.video.GallerySort
import com.promptphotos.app.video.PlaybackRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun item(id: Long, name: String, video: Boolean, size: Long, ageDays: Long, durationMs: Long = 0) = Photo(
        MediaItem(
            id, "content://media/external/${if (video) "video" else "images"}/media/$id", name, "DCIM/Camera/", "Camera",
            now - ageDays * day, if (video) "video/mp4" else "image/jpeg", 1920, 1080, size, 0, durationMs, now - ageDays * day,
        ), null,
    )

    private val items = listOf(
        item(1, "beach.jpg", false, 3_000_000, 2),
        item(2, "party.mp4", true, 80_000_000, 10, 120_000),
        item(3, "old.jpg", false, 1_000_000, 800),
        item(4, "lecture.mp4", true, 300_000_000, 400, 3_600_000),
        item(5, "clip.mp4", true, 5_000_000, 1, 8_000),
    )

    private fun run(media: MediaFilter = MediaFilter.ALL, date: DateFilter = DateFilter.ANY, cat: Set<String>? = null, q: String = "", sort: GallerySort = GallerySort.NEWEST) =
        GalleryRules.apply(items, media, date, cat, q, sort, 10L * 1024 * 1024, now).map { it.media.id }

    @Test fun allNewestFirst() = assertEquals(listOf(5L, 1, 2, 4, 3), run())
    @Test fun photosOnly() = assertEquals(listOf(1L, 3), run(MediaFilter.PHOTOS))
    @Test fun videosOnly() = assertEquals(listOf(5L, 2, 4), run(MediaFilter.VIDEOS))
    @Test fun dateFilter() = assertEquals(listOf(5L, 1), run(date = DateFilter.WEEK))
    @Test fun categoryFilter() = assertEquals(listOf(2L, 4), run(cat = setOf(items[1].media.uri, items[3].media.uri)))
    @Test fun search() = assertEquals(listOf(4L), run(q = "lecture"))
    @Test fun sortBySize() {
        assertEquals(listOf(4L, 2, 5, 1, 3), run(sort = GallerySort.LARGEST))
        assertEquals(listOf(3L, 1, 5, 2, 4), run(sort = GallerySort.SMALLEST))
    }
    @Test fun sortByDurationPutsPhotosLast() {
        assertEquals(listOf(4L, 2, 5, 1, 3), run(sort = GallerySort.LONGEST))
        assertEquals(listOf(5L, 2, 4, 1, 3), run(sort = GallerySort.SHORTEST))
    }
    @Test fun durationFromMetadataWins() {
        val r = GalleryRules.sort(items.filter { it.media.isVideo }, GallerySort.LONGEST) { if (it.media.id == 5L) 9_000_000 else it.media.durationMs }
        assertEquals(5L, r.first().media.id)
    }
    @Test fun sortByName() = assertEquals(listOf(1L, 5, 4, 3, 2), run(sort = GallerySort.NAME))
    @Test fun emptyInput() = assertTrue(GalleryRules.apply(emptyList(), MediaFilter.ALL, DateFilter.ANY, null, "x", GallerySort.NEWEST, 1, now).isEmpty())

    @Test fun playbackRules() {
        assertFalse(PlaybackRules.shouldRemember(2_000, 60_000))
        assertTrue(PlaybackRules.shouldRemember(30_000, 60_000))
        assertFalse(PlaybackRules.shouldRemember(57_000, 60_000))
        assertTrue(PlaybackRules.shouldRemember(30_000, 0))
        assertEquals(28_000L, PlaybackRules.resumeFrom(30_000, 60_000))
        assertEquals(0L, PlaybackRules.resumeFrom(58_000, 60_000))
        assertEquals(0L, PlaybackRules.resumeFrom(1_000, 60_000))
    }
}
