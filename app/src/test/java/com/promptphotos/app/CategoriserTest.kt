/*
  FILE OVERVIEW
  JVM unit tests for the original categoriser (domain/Categories.kt): label-to-category mapping,
  confidence wording, multi-category photos, "Other", manual choices and removed categories.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.Categoriser
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.CategoryHit
import com.promptphotos.app.domain.CategorySource
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for Categoriser and Photo.categories. */
class CategoriserTest {
    private fun info(vararg labels: Pair<String, Float>, text: String = "") = IndexInfo(labels.toList(), text, 1L, 0L, 500.0)
    private fun cats(p: Photo) = p.categories.map { it.category }.toSet()

    // Test: Labels map to categories with confidence.
    @Test fun labelsMapToCategoriesWithConfidence() {
        val hits = Categoriser.categorise(Fx.media(1), info("Car" to 0.92f, "Wheel" to 0.8f))
        val car = hits.first { it.category == Category.VEHICLES }
        assertTrue(car.confidence > 0.92f) // two labels together count for more than one
        assertTrue(car.confidence <= 0.99f)
        assertEquals("Likely", car.wording)
    }

    // Test: One photo can be in several categories.
    @Test fun onePhotoCanBeInSeveralCategories() {
        val p = Photo(Fx.media(1), info("Beach" to 0.9f, "Selfie" to 0.85f, "Sea" to 0.8f))
        assertEquals(setOf(Category.TRAVEL, Category.PEOPLE, Category.NATURE), cats(p))
    }

    // Test: Weak labels are not shown as fact.
    @Test fun weakLabelsAreNotShownAsFact() {
        // "Hand" alone is weak evidence for people: kept internally, not shown in albums.
        val hits = Categoriser.categorise(Fx.media(1), info("Hand" to 0.7f))
        val people = hits.firstOrNull { it.category == Category.PEOPLE }
        assertTrue(people == null || people.confidence < Categoriser.SHOW_AT)
        val p = Photo(Fx.media(1), info("Hand" to 0.7f))
        assertEquals(setOf(Category.OTHER), cats(p))
    }

    // Test: Possible categories are worded as possible.
    @Test fun possibleCategoriesAreWordedAsPossible() {
        val hit = CategoryHit(Category.MEMES, 0.62f)
        assertEquals("Possibly", hit.wording)
    }

    // Test: Screenshots from metadata.
    @Test fun screenshotsFromMetadata() {
        val p = Photo(Fx.media(1, path = "Pictures/Screenshots/", name = "Screenshot_20240101.png"), info())
        assertTrue(p.inCategory(Category.SCREENSHOTS))
        assertFalse(p.inCategory(Category.OTHER))
    }

    // Test: Social media from folder.
    @Test fun socialMediaFromFolder() {
        val p = Photo(Fx.media(1, path = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"), info())
        assertTrue(p.inCategory(Category.SOCIAL))
    }

    // Test: Receipts from text.
    @Test fun receiptsFromText() {
        val text = "STAR BAZAAR\nTax Invoice\nGSTIN 27ABCDE\nItem Qty Price\nMilk 2 60.00\nGrand Total 145.00\nThank you"
        val p = Photo(Fx.media(1), info(text = text))
        assertTrue(p.inCategory(Category.RECEIPTS))
        assertTrue(p.inCategory(Category.DOCUMENTS))
    }

    // Test: Memes are only aguess.
    @Test fun memesAreOnlyAGuess() {
        val p = Photo(Fx.media(1, path = "WhatsApp/Media/WhatsApp Images/"), info("Comics" to 0.8f, text = "when the code works on the first try"))
        val meme = p.categories.first { it.category == Category.MEMES }
        assertTrue(meme.confidence < Categoriser.LIKELY)
    }

    // Test: Videos are not put in other.
    @Test fun videosAreNotPutInOther() {
        val hits = Categoriser.categorise(Fx.media(1, mime = "video/mp4"), info())
        assertTrue(hits.none { it.category == Category.OTHER })
    }

    // Test: Manual choices win and removed ones stay removed.
    @Test fun manualChoicesWinAndRemovedOnesStayRemoved() {
        val stored = listOf(
            CategoryHit(Category.FOOD, 0.9f, CategorySource.AUTO),
            CategoryHit(Category.FOOD, 0f, CategorySource.REJECTED),
            CategoryHit(Category.TRAVEL, 0.65f, CategorySource.AUTO),
            CategoryHit(Category.PETS, 1f, CategorySource.MANUAL),
        )
        val eff = Categoriser.effective(stored)
        assertEquals(listOf(Category.PETS, Category.TRAVEL), eff.map { it.category })
        assertEquals("Set by you", eff.first().wording)
    }

    // Test: Other is dropped when something else applies.
    @Test fun otherIsDroppedWhenSomethingElseApplies() {
        val eff = Categoriser.effective(listOf(CategoryHit(Category.OTHER, 1f), CategoryHit(Category.PEOPLE, 1f, CategorySource.MANUAL)))
        assertEquals(listOf(Category.PEOPLE), eff.map { it.category })
    }

    // Test: Stored categories are used when present.
    @Test fun storedCategoriesAreUsedWhenPresent() {
        val p = Photo(Fx.media(1), info("Dog" to 0.95f), stored = listOf(CategoryHit(Category.FOOD, 0.9f)))
        assertEquals(setOf(Category.FOOD), cats(p))
    }
}
