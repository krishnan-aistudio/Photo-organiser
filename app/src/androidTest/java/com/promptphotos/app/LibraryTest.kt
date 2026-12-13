/*
  FILE OVERVIEW
  On-device tests for the Library: resume after interruption, change detection, prune protection with
  limited access, saved categories with manual choices, protected document corrections.
*/

package com.promptphotos.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.domain.Categoriser
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.DocInfo
import com.promptphotos.app.domain.DocType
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
    @After fun tearDown() = lib.forget((1L..6L).map { item(it).uri })

    // Test: Analysed items are skipped on resume.
    @Test fun analysedItemsAreSkippedOnResume() {
        val m = item(1)
        assertTrue(lib.needsIndex(m))
        lib.putIndex(m, IndexInfo(listOf("Dog" to 0.9f), "", 5L, dhash = 7L, sharpness = 200.0, brightness = 120.0, clipped = 0.0))
        lib.save()
        assertFalse(lib.needsIndex(m))
        assertEquals(7L, lib[m.uri]?.dhash)
    }

    // Test: Changed files are analysed again.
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

    // Test: Prune skipped when access is limited.
    @Test fun pruneSkippedWhenAccessIsLimited() {
        val m = item(3)
        lib.putIndex(m, IndexInfo(emptyList(), "", 5L, 1L, 1.0, 120.0, 0.0)); lib.save()
        // With only selected photos visible, the rest of the index must survive.
        lib.prune(setOf("content://other"), limitedAccess = true)
        assertFalse(lib.needsIndex(m))
        lib.forget(listOf(m.uri))
        assertTrue(lib.needsIndex(m))
    }

    // Test: Categories are saved and manual choices survive rescans.
    @Test fun categoriesAreSavedAndManualChoicesSurviveRescans() {
        val m = item(4)
        lib.putIndex(m, IndexInfo(listOf("Dog" to 0.95f), "", 5L, 1L, 300.0, 120.0, 0.0))
        lib.save()
        assertTrue(lib.needsSmart(m))
        lib.putSmart(m, Categoriser.categorise(m, lib[m.uri]), null, Categoriser.VERSION)
        lib.save()
        assertFalse(lib.needsSmart(m)) // not processed twice
        assertTrue(lib.photo(m).inCategory(Category.PETS))
        val db = AppDatabase.get(InstrumentationRegistry.getInstrumentation().targetContext)
        assertTrue(db.categories().urisIn(Category.PETS.key, Categoriser.SHOW_AT).contains(m.uri))

        // The user says it isn't a pet and that it is travel.
        lib.setManualCategory(m.uri, Category.PETS, add = false)
        lib.setManualCategory(m.uri, Category.TRAVEL, add = true)
        // A later automatic pass must not undo that.
        lib.putSmart(m, Categoriser.categorise(m, lib[m.uri]), null, Categoriser.VERSION)
        lib.save()
        val p = lib.photo(m)
        assertFalse(p.inCategory(Category.PETS))
        assertTrue(p.inCategory(Category.TRAVEL))
        assertFalse(db.categories().urisIn(Category.PETS.key, Categoriser.SHOW_AT).contains(m.uri))
        assertTrue(db.categories().urisIn(Category.TRAVEL.key, Categoriser.SHOW_AT).contains(m.uri))
    }

    // Test: Corrected document details are not overwritten.
    @Test fun correctedDocumentDetailsAreNotOverwritten() {
        val m = item(5)
        lib.putIndex(m, IndexInfo(emptyList(), "Grand Total 100.00\nTax invoice GSTIN", 5L, 1L, 300.0, 120.0, 0.0))
        lib.save()
        lib.putSmart(m, emptyList(), DocInfo(type = DocType.INVOICE, amount = "100.00"), Categoriser.VERSION)
        lib.save()
        lib.updateDoc(m.uri, DocInfo(type = DocType.INVOICE, amount = "110.00", merchant = "Corner Shop"))
        lib.putSmart(m, emptyList(), DocInfo(type = DocType.INVOICE, amount = "100.00"), Categoriser.VERSION)
        lib.save()
        assertEquals("110.00", lib.doc(m.uri)?.amount)
        assertTrue(lib.doc(m.uri)?.userEdited == true)
    }

    // Test: Edited files are categorised again.
    @Test fun editedFilesAreCategorisedAgain() {
        val m = item(6)
        lib.putIndex(m, IndexInfo(emptyList(), "", 5L, 1L, 300.0, 120.0, 0.0)); lib.save()
        lib.putSmart(m, emptyList(), null, Categoriser.VERSION); lib.save()
        assertFalse(lib.needsSmart(m))
        val edited = item(6, modified = 300)
        lib.putIndex(edited, IndexInfo(emptyList(), "", 9L, 1L, 300.0, 120.0, 0.0)); lib.save()
        assertTrue(lib.needsSmart(edited))
    }
}
