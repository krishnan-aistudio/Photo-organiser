/*
  FILE OVERVIEW
  New categories made by the scan: which photos make a category, and when none is made.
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
        matches: List<Pair<String, Pair<String, Float>>>, existing: Set<String> = emptySet(),
        deleted: Set<String> = emptySet(), names: List<String> = emptyList(),
    ) = NewCategories.plan(matches, existing, deleted, names).mapKeys { it.key.categoryKey }

    // Test: One sure photo makes a category; unsure ones don't, however many, but they do go in.
    @Test fun oneSurePhotoMakesACategory() {
        assertEquals(setOf("found_dogs"), plan(photos("dogs", 1, share = 0.7f) + photos("cats", 20, share = 0.69f)).keys)
        assertEquals(6, plan(photos("dogs", 1) + photos("dogs", 5, share = 0.65f)).getValue("found_dogs").size)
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
