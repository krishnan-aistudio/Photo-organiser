/*
  FILE OVERVIEW
  The original 13 photo categories (People, Nature, Food, ... Other) used by Smart Albums, the
  categoriser that works them out from labels/text/folders, and the rules for manual corrections.
  (The newer Smart Categories feature lives in the smartcat package and does not change this file.)
*/

package com.promptphotos.app.domain

/** The categories a photo can belong to. A photo can be in several. */
enum class Category(val key: String, val title: String, val description: String) {
    PEOPLE("people", "People & family", "Photos labelled selfie, smile, crowd and similar. There is no face recognition."),
    NATURE("nature", "Nature & landscapes", "Plants, flowers, sky, mountains and water."),
    FOOD("food", "Food & restaurants", "Meals, drinks and desserts."),
    VEHICLES("vehicles", "Cars & vehicles", "Cars, bikes, buses and other vehicles."),
    PETS("pets", "Pets & animals", "Dogs, cats, birds and other animals."),
    TRAVEL("travel", "Travel", "Beaches, landmarks, cities, journeys and travel bookings."),
    SCREENSHOTS("screenshots", "Screenshots", "Found from the folder and file name, or a screen-shaped picture full of text."),
    DOCUMENTS("documents", "Documents", "Photos with a lot of readable text: pages, notes, forms."),
    RECEIPTS("receipts", "Receipts & bills", "Bills, invoices and receipts, found from words in the picture."),
    MEMES("memes", "Possible memes", "A guess: pictures from chat or social apps with a short caption. Often wrong."),
    PRODUCTS("products", "Products", "Shoes, bags, gadgets, furniture and shopping screenshots."),
    SOCIAL("social", "Social media", "Pictures saved by WhatsApp, Instagram, Telegram and similar apps."),
    OTHER("other", "Other photos", "Analysed photos that fit none of the categories above.");

    /** Finds a category from its database key. */
    companion object {
        /** Returns null for unknown keys (e.g. a category removed in a later version). */
        fun of(key: String?): Category? = entries.firstOrNull { it.key == key }

        /** Every category A to Z by title, with "Other photos" last: the order screens list them in. */
        val alphabetical: List<Category> by lazy {
            entries.sortedWith(compareBy<Category> { it == OTHER }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        }
    }
}

/** Where a category assignment came from. Manual choices always win over automatic ones. */
enum class CategorySource(val code: Int) {
    AUTO(0), MANUAL(1),
    /** The user removed an automatic category; the scan must not add it back. */
    REJECTED(2);

    /** Finds a source from its database code; unknown codes count as automatic. */
    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: AUTO
    }
}

/** One category of one photo, with its confidence and where it came from. */
data class CategoryHit(val category: Category, val confidence: Float, val source: CategorySource = CategorySource.AUTO) {
    /** "Likely" or "Possibly": wording the screens use so guesses are not shown as facts. */
    val wording: String
        get() = when {
            source == CategorySource.MANUAL -> "Set by you"
            confidence >= Categoriser.LIKELY -> "Likely"
            else -> "Possibly"
        }
}

/**
 * Turns on-device labels (ML Kit's general image model), text and file details into
 * categories with a confidence. Pure Kotlin: no Android, no network.
 *
 * The method is simple and explainable on purpose: each label adds evidence for a
 * category with a weight, and evidence is combined as 1 − Π(1 − label confidence × weight),
 * so two medium labels count for more than one.
 */
object Categoriser {
    /** Bumped whenever the rules change, so the scan re-sorts photos (cheap: no image is read). */
    const val VERSION = 1
    /** Shown in albums at or above this confidence. */
    const val SHOW_AT = 0.6f
    /** Called "likely" at or above this; between [SHOW_AT] and this it is "possibly". */
    const val LIKELY = 0.75f
    /** Labels below this ML Kit confidence are ignored. */
    const val MIN_LABEL = 0.5f

    /** Shorthand for building a label -> weight map. */
    private fun w(vararg pairs: Pair<String, Float>) = pairs.toMap()

    /** For each category: which ML Kit labels count as evidence and how strongly (weight 0-1). */
    private val LABEL_WEIGHTS: Map<Category, Map<String, Float>> = mapOf(
        Category.PEOPLE to w(
            "selfie" to 1f, "smile" to .95f, "crowd" to .9f, "team" to .85f, "baby" to .9f, "bride" to .9f, "child" to .85f,
            "beard" to .85f, "moustache" to .85f, "eyelash" to .75f, "graduation" to .8f, "dance" to .7f, "party" to .6f,
            "hair" to .55f, "ear" to .5f, "event" to .45f, "fun" to .4f, "skin" to .4f, "hand" to .3f,
        ),
        Category.NATURE to w(
            "plant" to .8f, "flower" to .9f, "tree" to .85f, "sky" to .75f, "mountain" to .95f, "lake" to .9f, "river" to .9f,
            "forest" to .95f, "garden" to .85f, "waterfall" to .95f, "sunset" to .9f, "cloud" to .75f, "grass" to .7f,
            "leaf" to .75f, "petal" to .85f, "rock" to .6f, "field" to .7f, "jungle" to .95f, "flora" to .85f, "sea" to .8f,
            "beach" to .7f, "desert" to .8f, "snow" to .6f, "canyon" to .9f, "glacier" to .9f, "volcano" to .9f, "rainbow" to .9f,
        ),
        Category.FOOD to w(
            "food" to 1f, "cuisine" to 1f, "dessert" to .95f, "cake" to .9f, "pizza" to 1f, "bread" to .85f, "fruit" to .8f,
            "vegetable" to .8f, "coffee" to .8f, "drink" to .7f, "juice" to .8f, "meal" to 1f, "sushi" to 1f, "noodle" to .95f,
            "cookie" to .9f, "dish" to .9f, "tableware" to .6f, "cutlery" to .6f, "pasta" to 1f, "sandwich" to 1f, "salad" to .95f,
            "soup" to .95f, "icing" to .85f, "chocolate" to .8f, "wine" to .6f, "beer" to .6f, "cup" to .4f, "bento" to 1f,
            "cheeseburger" to 1f, "hot dog" to .9f, "baked goods" to .9f, "fast food" to 1f, "restaurant" to .8f, "dinner" to .9f, "lunch" to .9f,
        ),
        Category.VEHICLES to w(
            "car" to 1f, "vehicle" to .95f, "motorcycle" to 1f, "bus" to .9f, "truck" to 1f, "bicycle" to .85f, "wheel" to .6f,
            "tire" to .6f, "van" to .9f, "jeep" to 1f, "tractor" to .9f, "scooter" to .95f, "taxi" to .9f, "train" to .5f, "racing" to .6f,
        ),
        Category.PETS to w(
            "dog" to 1f, "cat" to 1f, "bird" to .9f, "pet" to 1f, "pets" to 1f, "horse" to .9f, "fish" to .8f, "rabbit" to .9f,
            "butterfly" to .8f, "insect" to .7f, "cattle" to .85f, "duck" to .85f, "bear" to .85f, "turtle" to .85f, "monkey" to .9f,
            "zoo" to .85f, "aquarium" to .8f, "animal" to .9f, "goat" to .9f, "elephant" to .9f, "squirrel" to .9f, "parrot" to .9f,
        ),
        Category.TRAVEL to w(
            "beach" to .85f, "sea" to .6f, "bridge" to .7f, "monument" to .95f, "skyscraper" to .8f, "tower" to .75f, "temple" to .9f,
            "castle" to .95f, "airplane" to .9f, "airport" to .95f, "boat" to .7f, "train" to .7f, "city" to .7f, "church" to .8f,
            "palace" to .95f, "statue" to .8f, "ruins" to .95f, "lighthouse" to .9f, "harbor" to .85f, "pier" to .8f, "desert" to .7f,
            "mountain" to .55f, "waterfall" to .6f, "landmark" to 1f, "road" to .45f, "building" to .4f, "pool" to .6f, "resort" to .9f,
            "luggage" to .9f, "suitcase" to .9f,
        ),
        Category.PRODUCTS to w(
            "shoe" to .75f, "handbag" to .85f, "bag" to .65f, "watch" to .75f, "jewelry" to .85f, "necklace" to .8f, "ring" to .5f,
            "sunglasses" to .7f, "glasses" to .55f, "cosmetics" to .85f, "perfume" to .9f, "mobile phone" to .75f, "computer" to .65f,
            "laptop" to .75f, "television" to .7f, "furniture" to .7f, "chair" to .55f, "couch" to .65f, "toy" to .7f,
            "headphones" to .85f, "camera" to .6f, "bottle" to .45f, "box" to .45f, "product" to 1f, "gadget" to .9f,
        ),
    )

    /** Folder names of chat and social apps; photos saved there go to "Social media". */
    private val SOCIAL_FOLDERS = listOf(
        "whatsapp", "instagram", "telegram", "facebook", "messenger", "snapchat", "twitter", "sharechat", "signal", "pinterest",
        "threads", "moj", "josh", "reddit",
    )
    /** Labels that make a short caption look like a meme. */
    private val MEME_LABELS = setOf("comics", "cartoon", "font", "poster", "illustration", "meme")

    /** Ways a photo can be in a category, worked out from what the scan found. */
    fun categorise(m: MediaItem, info: IndexInfo?, doc: DocInfo? = null): List<CategoryHit> {
        /** Running confidence per category. */
        val scores = HashMap<Category, Float>()
        /** Combines new evidence with what is there: 1 - (1 - old) * (1 - new), capped at 0.99. */
        fun add(c: Category, conf: Float) {
            val prev = scores[c] ?: 0f
            scores[c] = (1f - (1f - prev) * (1f - conf.coerceIn(0f, 1f))).coerceAtMost(0.99f)
        }

        /** Ignore weak labels. */
        val labels = info?.labels.orEmpty().filter { it.second >= MIN_LABEL }.map { it.first.lowercase() to it.second }
        // Each label adds evidence for every category that lists it.
        for ((cat, weights) in LABEL_WEIGHTS) for ((label, conf) in labels) weights[label]?.let { add(cat, conf * it) }

        /** Text read from the picture (OCR). */
        val text = info?.text.orEmpty()
        val shot = ScreenshotIntel.confidence(m, text)
        if (shot > 0f) add(Category.SCREENSHOTS, shot)

        /** Folder path and album name, used for app-folder rules. */
        val path = (m.relPath + "/" + m.bucket).lowercase()
        val social = SOCIAL_FOLDERS.any { path.contains(it) }
        if (social && !m.isVideo) add(Category.SOCIAL, 0.9f)

        // Text-based rules only make sense for analysed photos, not videos.
        if (!m.isVideo && info != null) {
            val docType = doc?.type ?: DocumentIntel.classify(text)
            when {
                docType?.isReceiptLike == true -> { add(Category.RECEIPTS, 0.85f); add(Category.DOCUMENTS, 0.7f) }
                docType == DocType.TICKET -> { add(Category.DOCUMENTS, 0.8f); add(Category.TRAVEL, 0.7f) }
                docType != null && shot < 0.5f -> add(Category.DOCUMENTS, if (docType == DocType.GENERAL) 0.75f else 0.85f)
            }
            if (text.length > 120 && shot < 0.5f) add(Category.DOCUMENTS, 0.75f)
            if (labels.any { it.first in setOf("receipt", "paper", "menu", "document") }) add(Category.DOCUMENTS, 0.65f)

            if (shot >= 0.5f) {
                when (doc?.screenshotType ?: ScreenshotIntel.classify(m, text)) {
                    ScreenshotType.SHOPPING -> add(Category.PRODUCTS, 0.65f)
                    ScreenshotType.TRAVEL -> add(Category.TRAVEL, 0.65f)
                    ScreenshotType.SOCIAL -> add(Category.SOCIAL, 0.75f)
                    ScreenshotType.PAYMENT -> add(Category.RECEIPTS, 0.6f)
                    else -> {}
                }
            }

            // Memes are a weak guess: a short caption on a picture from a chat/social app or Downloads.
            val captionLike = text.length in 8..160 && docType == null
            val fromSharing = social || path.contains("download")
            if (captionLike && (fromSharing || labels.any { it.first in MEME_LABELS })) {
                add(Category.MEMES, if (labels.any { it.first in MEME_LABELS }) 0.65f else 0.6f)
            }
        }

        /** Keep hits that are at least weak evidence; the screens hide those below SHOW_AT. */
        val hits = scores.filter { it.value >= MIN_LABEL * 0.8f }.map { CategoryHit(it.key, it.value) }
        /** If nothing is confident enough, the photo goes to "Other". */
        val shown = hits.any { it.confidence >= SHOW_AT }
        return if (!shown && info != null && !m.isVideo) hits + CategoryHit(Category.OTHER, 1f) else hits
    }

    /**
     * The categories to show for a photo: manual choices, plus automatic ones at or above
     * [SHOW_AT] that the user hasn't removed. Sorted by confidence.
     */
    fun effective(stored: List<CategoryHit>): List<CategoryHit> {
        /** Categories the user removed by hand. */
        val rejected = stored.filter { it.source == CategorySource.REJECTED }.map { it.category }.toSet()
        /** Categories the user added by hand. */
        val manual = stored.filter { it.source == CategorySource.MANUAL }
        /** Automatic categories that are confident, not removed and not already set manually. */
        val auto = stored.filter { it.source == CategorySource.AUTO && it.confidence >= SHOW_AT && it.category !in rejected && manual.none { m -> m.category == it.category } }
        val all = manual + auto
        // "Other" only makes sense when nothing else applies.
        val withoutOther = if (all.any { it.category != Category.OTHER }) all.filter { it.category != Category.OTHER || it.source == CategorySource.MANUAL } else all
        return withoutOther.sortedByDescending { if (it.source == CategorySource.MANUAL) 2f else it.confidence }
    }
}
