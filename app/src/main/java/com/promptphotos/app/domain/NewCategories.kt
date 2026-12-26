/*
  FILE OVERVIEW
  New categories the scan makes by itself, besides the built-in Smart Categories: the subjects it can
  recognise (dogs, cars, jewellery...), and the pure rule that decides which of them the photos on this
  phone deserve. The picture model of Smart sorting does the recognising (VisualSort.subject);
  SmartCategoryWorker applies the rule after each scan. How they were chosen: docs/NEW_CATEGORIES.md.
*/

package com.promptphotos.app.domain

/** One subject the scan can make a category for, or a home for photos that fit no category ([Homes]). */
data class Subject(
    /** Name in the prompt table (tools/visual/subjects.py) and in the stored scores. Never changes once released. */
    val key: String,
    /** Name of the category it becomes; the user can rename it afterwards. */
    val name: String,
    /** Material icon name (smartIcon). */
    val icon: String,
) {
    /** Key of the category made for it. */
    val categoryKey: String get() = NewCategories.PREFIX + key
}

/** The subjects, and when one becomes a category. */
object NewCategories {
    /** Keys of categories made by the scan start with this. */
    const val PREFIX = "found_"

    /** A category is made from this many sure photos, so a few odd matches don't make one... */
    const val MIN_PHOTOS = 8

    /** ...or from one in this many photos in a large library, where odd matches add up. */
    const val ONE_IN = 1000

    /** Share at which a photo counts towards making a category (99% right on the test photos). */
    const val SURE = 0.7f

    /** Every subject. Same keys as tools/visual/subjects.py. */
    val SUBJECTS: List<Subject> = listOf(
        Subject("dogs", "Dogs", "Pets"),
        Subject("cats", "Cats", "Pets"),
        Subject("birds", "Birds", "Pets"),
        Subject("cattle", "Cows & goats", "Pets"),
        Subject("horses", "Horses", "Pets"),
        Subject("elephants", "Elephants", "Pets"),
        Subject("monkeys", "Monkeys", "Pets"),
        Subject("wild_animals", "Wild animals", "Pets"),
        Subject("rabbits", "Rabbits", "Pets"),
        Subject("fish", "Fish & sea life", "Pets"),
        Subject("insects", "Butterflies & insects", "Pets"),
        Subject("reptiles", "Snakes, lizards & frogs", "Pets"),
        Subject("cars", "Cars", "DirectionsCar"),
        Subject("motorbikes", "Bikes & scooters", "TwoWheeler"),
        Subject("bicycles", "Bicycles", "DirectionsBike"),
        Subject("trucks", "Buses & trucks", "LocalShipping"),
        Subject("trains", "Trains", "Train"),
        Subject("planes", "Aeroplanes", "Flight"),
        Subject("boats", "Boats & ships", "DirectionsBoat"),
        Subject("rooms", "Rooms & furniture", "Chair"),
        Subject("kitchens", "Kitchens", "Kitchen"),
        Subject("bathrooms", "Bathrooms", "Bathtub"),
        Subject("clothes", "Clothes", "Checkroom"),
        Subject("shoes", "Shoes", "Checkroom"),
        Subject("bags", "Bags", "Checkroom"),
        Subject("jewellery", "Jewellery", "Diamond"),
        Subject("watches", "Watches & clocks", "Watch"),
        Subject("toys", "Soft toys", "Toys"),
        Subject("books", "Books", "MenuBook"),
        Subject("instruments", "Musical instruments", "MusicNote"),
        Subject("tools", "Tools & hardware", "Build"),
        Subject("bridges", "Bridges", "Landscape"),
        Subject("snow", "Snow & skiing", "AcUnit"),
    )

    private val byCategory = SUBJECTS.associateBy { it.categoryKey }
    private val bySubject = SUBJECTS.associateBy { it.key }

    /** The subject a category was made for; null for built-in categories and the user's own. */
    fun of(categoryKey: String): Subject? = byCategory[categoryKey]

    /** True for a category the scan made. */
    fun isFound(categoryKey: String): Boolean = categoryKey.startsWith(PREFIX)

    /** Sure photos needed to make a category when [photos] photos are in the scan. */
    fun needed(photos: Int): Int = maxOf(MIN_PHOTOS, (photos + ONE_IN - 1) / ONE_IN)

    /**
     * The categories to make now, with every photo that belongs in each.
     * [matches]: photo URI and its subject with share, screenshots left out. [photos]: photos in the scan.
     * Skipped: subjects that already have a category, ones the user deleted ([deleted], category keys),
     * and ones whose name the user already gave to a category ([names]).
     */
    fun plan(matches: List<Pair<String, Pair<String, Float>>>, photos: Int, existing: Set<String>, deleted: Set<String>, names: Collection<String>): Map<Subject, List<String>> {
        val taken = names.mapTo(HashSet()) { it.trim().lowercase() }
        val need = needed(photos)
        return matches.groupBy { it.second.first }.mapNotNull { (key, list) ->
            val s = bySubject[key] ?: return@mapNotNull null
            if (s.categoryKey in existing || s.categoryKey in deleted || s.name.lowercase() in taken) return@mapNotNull null
            if (list.count { it.second.second >= SURE } < need) null else s to list.map { it.first }
        }.toMap()
    }
}
