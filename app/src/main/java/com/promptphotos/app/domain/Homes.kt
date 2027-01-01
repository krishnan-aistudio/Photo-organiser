/*
  FILE OVERVIEW
  A home for every photo that fits no category, so Unclassified stays empty (user request, 26 December
  2026): a broad category if the picture model is sure enough (People, Animals...), else where the photo
  came from (Camera photos, WhatsApp photos...). Pure rules; SmartCategoryWorker makes the categories and
  SmartCategoryStore.effective puts the photos in. See docs/NEW_CATEGORIES.md.
*/

package com.promptphotos.app.domain

/** The homes, and which of them a photo can go to. */
object Homes {
    /** Broad homes, by the key the picture model stores (tools/visual/subjects.py, H). */
    val BROAD: Map<String, Subject> = listOf(
        Subject("home_people", "People", "Groups"),
        Subject("home_animals", "Animals", "Pets"),
        Subject("home_vehicles", "Vehicles", "DirectionsCar"),
        Subject("home_rooms", "Home & rooms", "Chair"),
        Subject("home_outdoors", "Outdoors & buildings", "Landscape"),
        // Only from a subject (shoes, books...): "a photo of an object" alone was too often wrong.
        Subject("home_things", "Things", "Category"),
    ).associateBy { it.key.removePrefix("home_") }

    /** Subject -> broad home, for subjects without a category (deleted, or no photo sure enough). The rest are things. */
    private val OF_SUBJECT: Map<String, String> =
        listOf("dogs", "cats", "birds", "cattle", "horses", "elephants", "monkeys", "wild_animals", "rabbits", "fish", "insects", "reptiles").associateWith { "animals" } +
            listOf("cars", "motorbikes", "bicycles", "trucks", "trains", "planes", "boats").associateWith { "vehicles" } +
            listOf("rooms", "kitchens", "bathrooms").associateWith { "rooms" } +
            listOf("bridges", "snow").associateWith { "outdoors" }

    /** True if the picture model sees people, animals, vehicles, rooms or outdoors in a photo. */
    fun everyday(visual: List<Pair<String, Float>>): Boolean =
        VisualSort.home(visual) != null || VisualSort.subject(visual)?.first in OF_SUBJECT

    /** Homes by source, by album key ([DeviceAlbums.keyOf]). */
    private val SOURCES = mapOf(
        "camera" to Subject("from_camera", "Camera photos", "PhotoCamera"),
        "whatsapp" to Subject("from_whatsapp", "WhatsApp photos", "Chat"),
        "downloads" to Subject("from_downloads", "Downloaded photos", "Download"),
    )

    /** Photos from a folder without a name, or whose folder home the user deleted. */
    val OTHER = Subject("from_other", "Photos from other folders", "Folder")

    private const val FOLDER = "from_folder_"

    /** The home of a folder, by its name, so two folders called "Edited" share one; null without a name. */
    private fun folder(bucket: String): Subject? {
        val name = bucket.trim().take(33).trim()
        // A dot in a key would mean a subcategory.
        return if (name.isEmpty()) null else Subject(FOLDER + name.lowercase().replace('.', '_'), "$name photos", "Folder")
    }

    /**
     * Homes [p] can go to, best first. Empty for a video, and for a photo in the phone's Screenshots
     * folder, which has its own album.
     */
    fun candidates(p: Photo): List<Subject> {
        if (p.media.isVideo) return emptyList()
        val source = DeviceAlbums.keyOf(p.media)
        if (source == "screenshots") return emptyList()
        val visual = p.info?.visual.orEmpty()
        val broad = if (visual.isEmpty() || p.categories.any { it.category == Category.SCREENSHOTS && it.confidence >= 0.5f }) null
        else VisualSort.subject(visual)?.let { OF_SUBJECT[it.first] ?: "things" } ?: VisualSort.home(visual)
        return listOfNotNull(BROAD[broad], SOURCES[source] ?: folder(p.media.bucket), OTHER)
    }

    /**
     * Homes to make now, for the photos that fit no category ([leftovers]: each one's [candidates]).
     * Each photo gets its best home that isn't [deleted] by the user and whose name isn't taken
     * ([names]). [existing]: category keys there are.
     */
    fun plan(leftovers: List<List<Subject>>, existing: Set<String>, deleted: Set<String>, names: Collection<String>): Set<Subject> {
        val taken = names.mapTo(HashSet()) { it.trim().lowercase() }
        fun usable(s: Subject) = s.categoryKey in existing || (s.categoryKey !in deleted && s.name.lowercase() !in taken)
        return leftovers.mapNotNull { it.firstOrNull(::usable) }.filter { it.categoryKey !in existing }.toSet()
    }

    /** True if [name] is the name the app gave the home [categoryKey] (the user didn't rename it). */
    fun isOwnName(categoryKey: String, name: String): Boolean {
        val key = categoryKey.removePrefix(NewCategories.PREFIX)
        if (key.startsWith(FOLDER)) return name.endsWith(" photos") && folder(name.removeSuffix(" photos"))?.key == key
        return (BROAD.values + SOURCES.values + OTHER).any { it.key == key && it.name == name }
    }
}
