/*
  FILE OVERVIEW
  New categories made by the scan: how many photos of a subject make a category, and when none is made.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.NewCategories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests of the rule that turns subjects into categories. */
class NewCategoriesTest {
    /** [n] photos of one subject with the same share. */
    private fun photos(subject: String, n: Int, share: Float = 0.9f) = (1..n).map { "$subject$it" to (subject to share) }

    private fun plan(
        matches: List<Pair<String, Pair<String, Float>>>, photos: Int = 500, existing: Set<String> = emptySet(),
        deleted: Set<String> = emptySet(), names: List<String> = emptyList(),
    ) = NewCategories.plan(matches, photos, existing, deleted, names).mapKeys { it.key.categoryKey }

    // Test: Eight sure photos make a category; seven don't, and unsure ones don't count towards it but do go in.
    @Test fun enoughSurePhotosMakeACategory() {
        assertEquals(setOf("found_dogs"), plan(photos("dogs", 8) + photos("cats", 7)).keys)
        assertTrue(plan(photos("dogs", 7) + photos("dogs", 20, share = 0.65f)).isEmpty())
        val mixed = photos("dogs", 8) + listOf("maybe" to ("dogs" to 0.65f))
        assertEquals(9, plan(mixed).getValue("found_dogs").size)
    }

    // Test: A large library needs more photos (1 in 1,000), so a few odd matches don't make a category.
    @Test fun largeLibraryNeedsMore() {
        assertEquals(8, NewCategories.needed(0))
        assertEquals(8, NewCategories.needed(8_000))
        assertEquals(15, NewCategories.needed(15_000))
        assertTrue(plan(photos("cars", 14), photos = 15_000).isEmpty())
        assertEquals(setOf("found_cars"), plan(photos("cars", 15), photos = 15_000).keys)
    }

    // Test: Not made twice, not made again after the user deleted it, not next to the user's own category of that name.
    @Test fun skipsExistingDeletedAndNamed() {
        val dogs = photos("dogs", 30)
        assertTrue(plan(dogs, existing = setOf("found_dogs")).isEmpty())
        assertTrue(plan(dogs, deleted = setOf("found_dogs")).isEmpty())
        assertTrue(plan(dogs, names = listOf("Festivals", " dogs ")).isEmpty())
        assertTrue(plan(photos("unicorns", 30)).isEmpty())
    }

    // Test: A category key leads back to its subject; other keys don't.
    @Test fun keys() {
        assertEquals("Dogs", NewCategories.of("found_dogs")?.name)
        assertNull(NewCategories.of("custom_1"))
        assertTrue(NewCategories.isFound("found_dogs"))
    }
}
