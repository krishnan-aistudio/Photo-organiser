/*
  FILE OVERVIEW
  Homes for photos that fit no category: which home a photo goes to, and which homes are made.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.Homes
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.NewCategories
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.Subject
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.smartcat.SmartCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests of the homes and of the rule that makes them. */
class HomesTest {
    private fun photo(path: String = "DCIM/Camera/", bucket: String = "Camera", subject: String? = null, home: String? = null, name: String = "IMG_1.jpg"): Photo {
        val m = Fx.media(1, name = name, path = path).copy(bucket = bucket)
        return Photo(m, IndexInfo(emptyList(), "", 1L, visual = VisualSort.toStored(emptyList(), subject?.let { it to 0.9f }, home?.let { it to 0.5f })))
    }

    private fun names(p: Photo) = Homes.candidates(p).map { it.name }

    private fun plan(left: List<List<Subject>>, existing: Set<String> = emptySet(), deleted: Set<String> = emptySet(), names: List<String> = emptyList()) =
        Homes.plan(left, existing, deleted, names).map { it.name }.toSet()

    // Test: What the photo shows comes first, then where it came from; there is always a last resort.
    @Test fun bestHomeFirst() {
        assertEquals(listOf("People", "Camera photos", "Photos from other folders"), names(photo(home = "people")))
        assertEquals("Animals", names(photo(subject = "dogs", home = "outdoors")).first())
        assertEquals("Things", names(photo(subject = "shoes")).first())
        assertEquals("Camera photos", names(photo()).first())
        assertEquals("WhatsApp photos", names(photo("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/", "WhatsApp Images")).first())
        assertEquals("Downloaded photos", names(photo("Download/", "Download")).first())
        assertEquals("Instagram photos", names(photo("Pictures/Instagram/", "Instagram")).first())
        assertEquals(listOf("Photos from other folders"), names(photo("", "")))
    }

    // Test: The Screenshots folder has its own album; a screenshot saved elsewhere goes by source, never by looks.
    @Test fun screenshots() {
        assertTrue(names(photo("Pictures/Screenshots/", "Screenshots", home = "people")).isEmpty())
        val sent = photo("Download/", "Download", home = "people", name = "Screenshot_20261201-101010_Chrome.jpg")
        assertEquals("Downloaded photos", names(sent).first())
    }

    // Test: Every subject has a broad home, and no home has a dot in its key (that would mean a subcategory).
    @Test fun keys() {
        NewCategories.SUBJECTS.forEach { s ->
            val home = Homes.candidates(photo(subject = s.key)).first()
            assertTrue(s.key, home.key.startsWith("home_"))
        }
        val dotted = Homes.candidates(photo("Pictures/com.app.x/", "com.app.x")).first()
        assertNull(SmartCatalog.parentOf(dotted.categoryKey))
        assertTrue(NewCategories.isFound(dotted.categoryKey))
    }

    // Test: One photo is enough for a home; one that is there already is not made again.
    @Test fun onePhotoIsEnough() {
        val insta = Homes.candidates(photo("Pictures/Instagram/", "Instagram"))
        assertEquals(setOf("People"), plan(listOf(Homes.candidates(photo(home = "people")))))
        assertEquals(setOf("Instagram photos"), plan(listOf(insta)))
        assertEquals(setOf("Photos from other folders"), plan(listOf(insta), deleted = setOf("found_from_folder_instagram")))
        assertTrue(plan(List(9) { insta }, existing = setOf("found_from_folder_instagram")).isEmpty())
        assertTrue(plan(emptyList()).isEmpty())
    }

    // Test: A home the user deleted, or whose name is taken, is skipped for the photo's next one.
    @Test fun skipsDeletedAndNamed() {
        val people = listOf(Homes.candidates(photo(home = "people")))
        assertEquals(setOf("Camera photos"), plan(people, deleted = setOf("found_home_people")))
        assertEquals(setOf("Camera photos"), plan(people, names = listOf("people ")))
        assertTrue(plan(people, deleted = setOf("found_home_people", "found_from_camera", "found_from_other")).isEmpty())
    }

    // Test: A renamed home is recognised, so Clear scan data keeps it.
    @Test fun ownNames() {
        assertTrue(Homes.isOwnName("found_home_people", "People"))
        assertFalse(Homes.isOwnName("found_home_people", "Family"))
        for (bucket in listOf("Instagram", "com.app.x", "A folder with a name that is much too long for a tile")) {
            val h = Homes.candidates(photo("Pictures/x/", bucket)).first()
            assertTrue(h.name.length <= 40)
            assertTrue(bucket, Homes.isOwnName(h.categoryKey, h.name))
            assertFalse(Homes.isOwnName(h.categoryKey, "Mine"))
        }
        assertFalse(Homes.isOwnName("found_dogs", "Dogs"))
    }
}
