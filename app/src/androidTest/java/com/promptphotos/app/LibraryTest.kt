package com.promptphotos.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.promptphotos.app.data.Library
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Resume after interruption: analysed items are remembered and skipped; changed files are redone. */
@RunWith(AndroidJUnit4::class)
class LibraryTest {
    private val lib = Library.get(InstrumentationRegistry.getInstrumentation().targetContext).also { it.ensureLoaded() }
    private fun item(id: Long, modified: Long = 100, size: Long = 500) = MediaItem(
        id, "content://media/external/images/media/9${id}", "x.jpg", "DCIM/", "DCIM", 1, "image/jpeg", 10, 10, size, modified,
    )

    /** Only removes this test's own rows, never other scan data. */
    @After fun tearDown() = lib.forget((1L..3L).map { item(it).uri })

    @Test fun analysedItemsAreSkippedOnResume() {
        val m = item(1)
        assertTrue(lib.needsIndex(m))
        lib.putIndex(m, IndexInfo(listOf("Dog" to 0.9f), "", 5L, dhash = 7L, sharpness = 200.0))
        lib.save()
        assertFalse(lib.needsIndex(m))
        assertEquals(7L, lib[m.uri]?.dhash)
    }

    @Test fun changedFilesAreAnalysedAgain() {
        val m = item(2)
        lib.putIndex(m, IndexInfo(emptyList(), "", 5L, dhash = 1L, sharpness = 1.0))
        lib.putSha(m, "abc")
        lib.save()
        val edited = item(2, modified = 200, size = 600)
        assertTrue(lib.needsIndex(edited))
        assertTrue(lib.needsFullIndex(edited))
        assertNull(lib.shaFor(edited)) // content hash no longer trusted
        assertEquals("abc", lib.shaFor(m))
    }

    @Test fun pruneSkippedWhenAccessIsLimited() {
        val m = item(3)
        lib.putIndex(m, IndexInfo(emptyList(), "", 5L, 1L, 1.0)); lib.save()
        // With only selected photos visible, the rest of the index must survive.
        lib.prune(setOf("content://other"), limitedAccess = true)
        assertFalse(lib.needsIndex(m))
        lib.forget(listOf(m.uri))
        assertTrue(lib.needsIndex(m))
    }
}
