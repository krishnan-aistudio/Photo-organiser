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

class CategoriserTest {
    private fun info(vararg labels: Pair<String, Float>, text: String = "") = IndexInfo(labels.toList(), text, 1L, 0L, 500.0)
    private fun cats(p: Photo) = p.categories.map { it.category }.toSet()

    @Test fun labelsMapToCategoriesWithConfidence() {
        val hits = Categoriser.categorise(Fx.media(1), info("Car" to 0.92f, "Wheel" to 0.8f))
        val car = hits.first { it.category == Category.VEHICLES }
        assertTrue(car.confidence > 0.92f) // two labels together count for more than one
        assertTrue(car.confidence <= 0.99f)
        assertEquals("Likely", car.wording)
    }

    @Test fun onePhotoCanBeInSeveralCategories() {
        val p = Photo(Fx.media(1), info("Beach" to 0.9f, "Selfie" to 0.85f, "Sea" to 0.8f))
        assertEquals(setOf(Category.TRAVEL, Category.PEOPLE, Category.NATURE), cats(p))
    }

    @Test fun weakLabelsAreNotShownAsFact() {
        // "Hand" alone is weak evidence for people: kept internally, not shown in albums.
        val hits = Categoriser.categorise(Fx.media(1), info("Hand" to 0.7f))
        val people = hits.firstOrNull { it.category == Category.PEOPLE }
        assertTrue(people == null || people.confidence < Categoriser.SHOW_AT)
        val p = Photo(Fx.media(1), info("Hand" to 0.7f))
        assertEquals(setOf(Category.OTHER), cats(p))
    }

    @Test fun possibleCategoriesAreWordedAsPossible() {
        val hit = CategoryHit(Category.MEMES, 0.62f)
        assertEquals("Possibly", hit.wording)
    }

    @Test fun screenshotsFromMetadata() {
        val p = Photo(Fx.media(1, path = "Pictures/Screenshots/", name = "Screenshot_20240101.png"), info())
        assertTrue(p.inCategory(Category.SCREENSHOTS))
        assertFalse(p.inCategory(Category.OTHER))
    }

    @Test fun socialMediaFromFolder() {
        val p = Photo(Fx.media(1, path = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"), info())
        assertTrue(p.inCategory(Category.SOCIAL))
    }

    @Test fun receiptsFromText() {
        val text = "STAR BAZAAR\nTax Invoice\nGSTIN 27ABCDE\nItem Qty Price\nMilk 2 60.00\nGrand Total 145.00\nThank you"
        val p = Photo(Fx.media(1), info(text = text))
        assertTrue(p.inCategory(Category.RECEIPTS))
        assertTrue(p.inCategory(Category.DOCUMENTS))
    }

    @Test fun memesAreOnlyAGuess() {
        val p = Photo(Fx.media(1, path = "WhatsApp/Media/WhatsApp Images/"), info("Comics" to 0.8f, text = "when the code works on the first try"))
        val meme = p.categories.first { it.category == Category.MEMES }
        assertTrue(meme.confidence < Categoriser.LIKELY)
    }

    @Test fun videosAreNotPutInOther() {
        val hits = Categoriser.categorise(Fx.media(1, mime = "video/mp4"), info())
        assertTrue(hits.none { it.category == Category.OTHER })
    }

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

    @Test fun otherIsDroppedWhenSomethingElseApplies() {
        val eff = Categoriser.effective(listOf(CategoryHit(Category.OTHER, 1f), CategoryHit(Category.PEOPLE, 1f, CategorySource.MANUAL)))
        assertEquals(listOf(Category.PEOPLE), eff.map { it.category })
    }

    @Test fun storedCategoriesAreUsedWhenPresent() {
        val p = Photo(Fx.media(1), info("Dog" to 0.95f), stored = listOf(CategoryHit(Category.FOOD, 0.9f)))
        assertEquals(setOf(Category.FOOD), cats(p))
    }
}
