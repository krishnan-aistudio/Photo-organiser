/*
  FILE OVERVIEW
  Checks that categories are listed A to Z on every screen: Smart Categories (Unclassified last)
  and the older photo categories ("Other photos" last).
*/

package com.promptphotos.app

import com.promptphotos.app.domain.Category
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryOrderTest {
    /** A category with only the fields the order uses. */
    private fun cat(key: String, name: String) = SmartCategory(0, key, name, "", "", null, true, true, emptyList(), 0)

    @Test
    fun smartCategoriesAreAtoZWithUnclassifiedLast() {
        val sorted = listOf(
            cat(SmartCatalog.UNCLASSIFIED, "Unclassified"), cat("travel", "Travel"), cat("ads", "Ads & Marketing"),
            cat("custom_1", "birthdays"), cat("memes", "Memes & Entertainment"),
        ).sortedWith(SmartCategory.ALPHABETICAL).map { it.name }
        assertEquals(listOf("Ads & Marketing", "birthdays", "Memes & Entertainment", "Travel", "Unclassified"), sorted)
    }

    @Test
    fun builtInCatalogSortsAtoZ() {
        val names = SmartCatalog.ALL.filter { it.parentKey == null }
            .map { cat(it.key, it.name) }.sortedWith(SmartCategory.ALPHABETICAL).map { it.name }
        assertEquals("Unclassified", names.last())
        assertEquals(names.dropLast(1).sortedWith(String.CASE_INSENSITIVE_ORDER), names.dropLast(1))
    }

    @Test
    fun photoCategoriesAreAtoZWithOtherLast() {
        val titles = Category.alphabetical.map { it.title }
        assertEquals("Other photos", titles.last())
        assertEquals(titles.dropLast(1).sortedWith(String.CASE_INSENSITIVE_ORDER), titles.dropLast(1))
        assertEquals(Category.entries.size, titles.size)
    }
}
