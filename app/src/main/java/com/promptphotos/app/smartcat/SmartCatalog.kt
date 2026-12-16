/*
  FILE OVERVIEW
  Smart Categories: the built-in categories (27 + Unclassified) and their subcategories, with stable
  keys, names, descriptions and icons. Seeded into the image_category table; add new ones here.
*/

package com.promptphotos.app.smartcat

/**
 * One built-in Smart Category or subcategory. These are seeded into the `image_category`
 * table by key, so adding a category later means adding a line here, not changing the
 * database schema. Keys never change once released; names and descriptions may.
 */
data class CategoryDef(
    /** Stable key, e.g. "festivals.onam". */
    val key: String,
    /** Name shown to the user. */
    val name: String,
    /** Explanation shown on the category screen. */
    val description: String,
    /** Name of a Material icon, mapped to a vector in the UI. */
    val icon: String,
    /** Key of the parent for subcategories. */
    val parentKey: String? = null,
)

/** The built-in categories. A photo can be in several. */
object SmartCatalog {
    /** Key: Politics. */
    const val POLITICS = "politics"
    /** Key: AI Generated. */
    const val AI = "ai_generated"
    /** Key: News & Current Affairs. */
    const val NEWS = "news"
    /** Key: Memes & Entertainment. */
    const val MEMES = "memes"
    /** Key: Ads & Marketing. */
    const val ADS = "ads"
    /** Key: Educational. */
    const val EDUCATION = "education"
    /** Key: Religious. */
    const val RELIGIOUS = "religious"
    /** Key: Festivals & Celebrations. */
    const val FESTIVALS = "festivals"
    /** Key: Finance & Business. */
    const val FINANCE = "finance"
    /** Key: Technology. */
    const val TECH = "technology"
    /** Key: Travel & Places. */
    const val TRAVEL = "travel"
    /** Key: Food & Recipes. */
    const val FOOD = "food"
    /** Key: Sports. */
    const val SPORTS = "sports"
    /** Key: Documents. */
    const val DOCUMENTS = "documents"
    /** Key: ID & Personal Documents (ID cards, licences, PAN, passport, certificates). */
    const val PERSONAL = "personal_docs"
    /** Key: Social Media. */
    const val SOCIAL = "social"
    /** Key: Wallpapers. */
    const val WALLPAPERS = "wallpapers"
    /** Key: Bills & Invoices (electricity, phone, gas, water bills and invoices). */
    const val BILLS = "bills"
    /** Key: Medical (prescriptions, lab reports, hospital bills). Locked like ID documents. */
    const val MEDICAL = "medical"
    /** Key: Tickets & Bookings (flight, train, bus, movie and event tickets). */
    const val TICKETS = "tickets"
    /** Key: QR codes & Barcodes (UPI and Wi-Fi codes, coupons). */
    const val QR = "qr_codes"
    /** Key: Notes & Whiteboards (handwritten notes, boards, slides). */
    const val NOTES = "notes"
    /** Key: Warranty & Product info (warranty cards, serial numbers, manuals). */
    const val WARRANTY = "warranty"
    /** Key: Memes & Forwards (memes, WhatsApp forwards, good-morning wishes). */
    const val FORWARDS = "forwards"
    /** Key: Nature & Scenery (sky, mountains, beaches, greenery). */
    const val NATURE = "nature"
    /** Key: Selfies (front camera photos). */
    const val SELFIES = "selfies"
    /** Key: Events (weddings, birthdays, festivals, parties). */
    const val EVENTS = "events"
    /** Analysed images that fit none of the categories with enough confidence. Worked out, never stored. */
    const val UNCLASSIFIED = "unclassified"

    /** Shorthand for a top-level category. */
    private fun top(key: String, name: String, description: String, icon: String) = CategoryDef(key, name, description, icon)
    /** Shorthand for a subcategory: key becomes "parent.key". */
    private fun sub(parent: String, key: String, name: String, description: String = "") =
        CategoryDef("$parent.$key", name, description, "", parent)

    /** The 27 top-level categories, in display order. */
    val TOP: List<CategoryDef> = listOf(
        top(POLITICS, "Politics", "Election posters, party graphics, rallies, political quotes, government schemes and political news. Found from text and context; leaders' faces are not recognised.", "HowToVote"),
        top(AI, "AI Generated", "Only images whose file says it was made by an AI tool (C2PA, IPTC or generator settings) or that come from a known AI app. Never decided from looks alone; AI-edited photos are shown as possibly edited on the photo instead.", "AutoAwesome"),
        top(NEWS, "News & Current Affairs", "News posters, breaking-news graphics, newspaper and news-channel screenshots, current-affairs infographics.", "Newspaper"),
        top(MEMES, "Memes & Entertainment", "Memes, jokes, reaction images, viral images, comedy and movie posters.", "SentimentVerySatisfied"),
        top(ADS, "Ads & Marketing", "Product ads, discount offers, promotional banners and shopping promotions.", "Campaign"),
        top(EDUCATION, "Educational", "Infographics, diagrams, study notes, learning material and tutorials.", "School"),
        top(RELIGIOUS, "Religious", "Devotional images, religious quotations and temple, church and mosque posters.", "Spa"),
        top(FESTIVALS, "Festivals & Celebrations", "Onam, Vishu, Christmas, Eid, Diwali, New Year, birthday and anniversary wishes.", "Celebration"),
        top(FINANCE, "Finance & Business", "Stock charts, trading and banking screenshots, investment and financial-awareness posters.", "ShowChart"),
        top(TECH, "Technology", "Phones, computers, gadgets, software screenshots and technology infographics.", "Devices"),
        top(TRAVEL, "Travel & Places", "Destinations, beaches, mountains, historical places, hotels, maps and travel posters.", "Flight"),
        top(FOOD, "Food & Recipes", "Food photos, recipes, restaurant menus and food ads.", "Restaurant"),
        top(SPORTS, "Sports", "Cricket, football, sports posters and match information.", "SportsCricket"),
        top(DOCUMENTS, "Documents", "Receipts, invoices, bills, certificates, ID documents, business cards and tickets.", "Description"),
        top(PERSONAL, "ID & Personal Documents", "Aadhaar, PAN, driving licence, passport, voter ID, other ID cards and certificates. Found best after text is read. Locked with fingerprint or pattern.", "Badge"),
        top(BILLS, "Bills & Invoices", "Electricity, phone, gas and water bills, and invoices.", "Receipt"),
        top(MEDICAL, "Medical", "Prescriptions, lab reports, hospital bills and vaccination records. Locked with fingerprint or pattern.", "MedicalServices"),
        top(TICKETS, "Tickets & Bookings", "Flight, train, bus, movie and event tickets, and boarding passes.", "ConfirmationNumber"),
        top(QR, "QR codes & Barcodes", "UPI and Wi-Fi QR codes, coupons and barcodes, found from the text around them.", "QrCode2"),
        top(NOTES, "Notes & Whiteboards", "Handwritten notes, class boards and photos of slides.", "Draw"),
        top(WARRANTY, "Warranty & Product info", "Warranty cards, serial numbers and manuals.", "VerifiedUser"),
        top(SOCIAL, "Social Media", "WhatsApp forwards, Instagram and Facebook posts, social screenshots and status images.", "Forum"),
        top(WALLPAPERS, "Wallpapers", "Phone-shaped images with little or no text: nature, abstract and artistic backgrounds.", "Wallpaper"),
        top(NATURE, "Nature & Scenery", "Sky, sunsets, mountains, beaches, rivers, trees and flowers.", "Landscape"),
        top(SELFIES, "Selfies", "Photos taken with the front camera.", "Face"),
        top(EVENTS, "Events", "Photos of weddings, birthdays, festivals and parties, and invitations.", "Event"),
        top(FORWARDS, "Memes & Forwards", "Memes, WhatsApp forwards and good-morning wishes. Handy to clean up.", "Forward"),
    )

    /** Subcategories, grouped by parent. */
    val SUBS: List<CategoryDef> = listOf(
        sub(POLITICS, "leaders", "Political leaders"),
        sub(POLITICS, "parties", "Political parties"),
        sub(POLITICS, "campaign_posters", "Election campaign posters"),
        sub(POLITICS, "ads", "Political advertisements"),
        sub(POLITICS, "rallies", "Political rallies"),
        sub(POLITICS, "quotes", "Political quotations"),
        sub(POLITICS, "schemes", "Government schemes"),
        sub(POLITICS, "news", "Political news graphics"),

        sub(AI, "portraits", "AI portraits"),
        sub(AI, "artwork", "AI artwork"),
        sub(AI, "landscapes", "AI landscapes"),
        sub(AI, "illustrations", "AI illustrations"),
        sub(AI, "avatars", "AI avatars"),
        sub(AI, "promotional", "AI promotional images"),
        sub(AI, "realistic", "AI realistic images"),

        sub(NEWS, "posters", "News posters"),
        sub(NEWS, "breaking", "Breaking news"),
        sub(NEWS, "newspaper", "Newspaper screenshots"),
        sub(NEWS, "channel", "News channel screenshots"),
        sub(NEWS, "infographics", "Current affairs infographics"),

        sub(MEMES, "funny", "Funny memes"),
        sub(MEMES, "jokes", "Jokes"),
        sub(MEMES, "reaction", "Reaction images"),
        sub(MEMES, "viral", "Viral images"),
        sub(MEMES, "comedy_posters", "Comedy posters"),
        sub(MEMES, "movie_posters", "Movie posters"),
        sub(MEMES, "celebrity", "Celebrity images"),

        sub(ADS, "product", "Product ads"),
        sub(ADS, "discounts", "Discount offers"),
        sub(ADS, "banners", "Promotional banners"),
        sub(ADS, "business", "Business ads"),
        sub(ADS, "creatives", "Marketing creatives"),
        sub(ADS, "shopping", "Shopping promotions"),

        sub(EDUCATION, "infographics", "Educational infographics"),
        sub(EDUCATION, "science", "Science diagrams"),
        sub(EDUCATION, "tech_explain", "Technology explanations"),
        sub(EDUCATION, "materials", "Learning materials"),
        sub(EDUCATION, "notes", "Study notes"),
        sub(EDUCATION, "tutorials", "Tutorials"),

        sub(RELIGIOUS, "hindu", "Hindu"),
        sub(RELIGIOUS, "christian", "Christian"),
        sub(RELIGIOUS, "islamic", "Islamic"),
        sub(RELIGIOUS, "quotes", "Religious quotations"),
        sub(RELIGIOUS, "posters", "Temple & church posters"),
        sub(RELIGIOUS, "devotional", "Devotional images"),

        sub(FESTIVALS, "onam", "Onam"),
        sub(FESTIVALS, "vishu", "Vishu"),
        sub(FESTIVALS, "christmas", "Christmas"),
        sub(FESTIVALS, "eid", "Eid"),
        sub(FESTIVALS, "diwali", "Diwali"),
        sub(FESTIVALS, "new_year", "New Year"),
        sub(FESTIVALS, "birthday", "Birthday wishes"),
        sub(FESTIVALS, "anniversary", "Anniversary wishes"),

        sub(FINANCE, "stock_charts", "Stock market charts"),
        sub(FINANCE, "trading", "Trading screenshots"),
        sub(FINANCE, "banking", "Banking screenshots"),
        sub(FINANCE, "investment", "Investment infographics"),
        sub(FINANCE, "business_ads", "Business ads"),
        sub(FINANCE, "awareness", "Financial awareness"),

        sub(TECH, "phones", "Mobile phones"),
        sub(TECH, "computers", "Computers"),
        sub(TECH, "software", "Software screenshots"),
        sub(TECH, "ai", "AI technology"),
        sub(TECH, "gadgets", "Gadgets"),
        sub(TECH, "infographics", "Technology infographics"),

        sub(TRAVEL, "destinations", "Tourist destinations"),
        sub(TRAVEL, "posters", "Travel posters"),
        sub(TRAVEL, "maps", "Maps"),
        sub(TRAVEL, "hotels", "Hotels"),
        sub(TRAVEL, "beaches", "Beaches"),
        sub(TRAVEL, "mountains", "Mountains"),
        sub(TRAVEL, "historical", "Historical places"),

        sub(FOOD, "photos", "Food photos"),
        sub(FOOD, "recipes", "Recipe posters"),
        sub(FOOD, "menus", "Restaurant menus"),
        sub(FOOD, "cooking", "Cooking instructions"),
        sub(FOOD, "ads", "Food ads"),

        sub(SPORTS, "cricket", "Cricket"),
        sub(SPORTS, "football", "Football"),
        sub(SPORTS, "players", "Sports players"),
        sub(SPORTS, "ads", "Sports ads"),
        sub(SPORTS, "match_info", "Match information"),

        sub(DOCUMENTS, "receipts", "Receipts"),
        sub(DOCUMENTS, "invoices", "Invoices"),
        sub(DOCUMENTS, "certificates", "Certificates"),
        sub(DOCUMENTS, "identity", "Identity documents"),
        sub(DOCUMENTS, "business_cards", "Business cards"),
        sub(DOCUMENTS, "tickets", "Tickets"),
        sub(DOCUMENTS, "bills", "Bills"),

        sub(PERSONAL, "aadhaar", "Aadhaar"),
        sub(PERSONAL, "pan", "PAN card"),
        sub(PERSONAL, "driving_licence", "Driving licence"),
        sub(PERSONAL, "passport", "Passport"),
        sub(PERSONAL, "voter_id", "Voter ID"),
        sub(PERSONAL, "id_cards", "Other ID cards"),
        sub(PERSONAL, "certificates", "Certificates"),

        sub(SOCIAL, "whatsapp", "WhatsApp forwards"),
        sub(SOCIAL, "instagram", "Instagram posts"),
        sub(SOCIAL, "facebook", "Facebook posts"),
        sub(SOCIAL, "screenshots", "Social media screenshots"),
        sub(SOCIAL, "status", "Status images"),

        sub(WALLPAPERS, "mobile", "Mobile wallpapers"),
        sub(WALLPAPERS, "nature", "Nature wallpapers"),
        sub(WALLPAPERS, "abstract", "Abstract wallpapers"),
        sub(WALLPAPERS, "artistic", "Artistic backgrounds"),

        sub(BILLS, "electricity", "Electricity"),
        sub(BILLS, "phone", "Phone & internet"),
        sub(BILLS, "gas", "Gas"),
        sub(BILLS, "water", "Water"),
        sub(BILLS, "invoices", "Invoices"),

        sub(MEDICAL, "prescriptions", "Prescriptions"),
        sub(MEDICAL, "lab_reports", "Lab reports"),
        sub(MEDICAL, "hospital_bills", "Hospital bills"),
        sub(MEDICAL, "vaccination", "Vaccination"),

        sub(TICKETS, "flights", "Flights"),
        sub(TICKETS, "trains", "Trains"),
        sub(TICKETS, "buses", "Buses"),
        sub(TICKETS, "movies", "Movies"),
        sub(TICKETS, "events", "Shows & events"),

        sub(QR, "upi", "UPI QR"),
        sub(QR, "wifi", "Wi-Fi"),
        sub(QR, "coupons", "Coupons"),
        sub(QR, "barcodes", "Barcodes"),

        sub(NOTES, "handwritten", "Handwritten"),
        sub(NOTES, "whiteboards", "Whiteboards"),
        sub(NOTES, "slides", "Slides"),

        sub(WARRANTY, "cards", "Warranty cards"),
        sub(WARRANTY, "serial_numbers", "Serial numbers"),
        sub(WARRANTY, "manuals", "Manuals"),

        sub(NATURE, "sky", "Sky & sunsets"),
        sub(NATURE, "mountains", "Mountains"),
        sub(NATURE, "beaches", "Beaches & sea"),
        sub(NATURE, "water", "Rivers & waterfalls"),
        sub(NATURE, "greenery", "Trees & flowers"),

        sub(EVENTS, "weddings", "Weddings"),
        sub(EVENTS, "birthdays", "Birthdays"),
        sub(EVENTS, "festivals", "Festivals"),
        sub(EVENTS, "parties", "Parties & concerts"),
        sub(EVENTS, "invitations", "Invitations"),

        sub(FORWARDS, "memes", "Memes"),
        sub(FORWARDS, "whatsapp", "WhatsApp forwards"),
        sub(FORWARDS, "wishes", "Good morning & wishes"),
    )

    /** The Unclassified category (membership is worked out, never stored). */
    val UNCLASSIFIED_DEF = CategoryDef(
        UNCLASSIFIED, "Unclassified",
        "Analysed images that no category fits with enough confidence. Assign them by hand, or leave them here.", "HelpOutline",
    )

    // ---------------------------------------------------------------- video categories (v2.3)
    /** Key: Camera Videos (recorded with the phone's camera, from the camera folder). */
    const val VID_CAMERA = "vid_camera"
    /** Key: WhatsApp Videos (saved in WhatsApp's folders). */
    const val VID_WHATSAPP = "vid_whatsapp"
    /** Key: Screen Recordings (screen-recorder folders or file names). */
    const val VID_SCREEN = "vid_screen_recordings"
    /** Key: Downloaded Videos (Download folder). */
    const val VID_DOWNLOADS = "vid_downloads"
    /** Key: Movies (feature-length films, with clear evidence only). */
    const val VID_MOVIES = "vid_movies"
    /** Key: AI Generated Videos (provenance metadata or a known AI video tool). */
    const val VID_AI = "vid_ai_generated"
    /** Key: Social Media Videos (Instagram, Facebook, Telegram, Snapchat... folders). */
    const val VID_SOCIAL = "vid_social"
    /** Key: Large Videos (worked out live from the file size, never stored). */
    const val VID_LARGE = "vid_large"
    /** Key: Long Videos (worked out live from the duration, never stored). */
    const val VID_LONG = "vid_long"
    /** Key: Recently Added videos (worked out live from the date added, never stored). */
    const val VID_RECENT = "vid_recent"

    /** Video category keys start with this; the user's own video categories with "custom_vid_". */
    const val VIDEO_PREFIX = "vid_"

    /** True for video categories (built-in or the user's own). */
    fun isVideoKey(key: String): Boolean = key.startsWith(VIDEO_PREFIX) || key.startsWith("custom_vid_")

    /** The 10 video categories, in display order. */
    val VIDEO: List<CategoryDef> = listOf(
        top(VID_CAMERA, "Camera Videos", "Recorded with this phone's camera (videos in the camera folder).", "Videocam"),
        top(VID_WHATSAPP, "WhatsApp Videos", "Videos received or saved through WhatsApp.", "Chat"),
        top(VID_SCREEN, "Screen Recordings", "Recordings of the phone's screen, from screen-recorder folders or file names.", "ScreenShare"),
        top(VID_DOWNLOADS, "Downloaded Videos", "Videos saved in the Download folder.", "Download"),
        top(VID_MOVIES, "Movies", "Feature-length films: over an hour, or 40+ minutes with film-style file names. Never your camera or screen recordings.", "Movie"),
        top(VID_AI, "AI Generated Videos", "Only videos whose file declares AI provenance (C2PA / IPTC) or that come from a known AI video tool. Never decided from looks.", "AutoAwesome"),
        top(VID_SOCIAL, "Social Media Videos", "Videos from Instagram, Facebook, Telegram, Snapchat, ShareChat and similar apps' folders.", "Forum"),
        top(VID_LARGE, "Large Videos", "Videos of 100 MB or more.", "SdStorage"),
        top(VID_LONG, "Long Videos", "Videos of 10 minutes or longer.", "Timer"),
        top(VID_RECENT, "Recently Added", "Videos added to the phone in the last 30 days.", "Schedule"),
    )

    /** Everything to seed, parents before children. */
    val ALL: List<CategoryDef> = TOP + UNCLASSIFIED_DEF + SUBS + VIDEO

    /** Look-up table by key. */
    private val byKey = ALL.associateBy { it.key }
    /** A category definition by key. */
    fun def(key: String): CategoryDef? = byKey[key]
    /** The parent key of a subcategory (null for top-level and custom categories). */
    fun parentOf(key: String): String? = byKey[key]?.parentKey ?: key.substringBefore('.', "").ifEmpty { null }
    /** Subcategories of a parent. */
    fun subsOf(parentKey: String): List<CategoryDef> = SUBS.filter { it.parentKey == parentKey }
}
