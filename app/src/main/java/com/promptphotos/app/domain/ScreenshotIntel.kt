package com.promptphotos.app.domain

/** What a screenshot seems to show. Found from its file name and on-device text (OCR), never a server. */
enum class ScreenshotType(val key: String, val title: String) {
    PAYMENT("payment", "Payments"),
    SHOPPING("shopping", "Shopping"),
    TRAVEL("travel", "Travel & bookings"),
    CHAT("chat", "Chats"),
    SOCIAL("social", "Social media"),
    INFO("info", "Other information");

    companion object {
        fun of(key: String?): ScreenshotType? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Screenshot detection and sorting. Pure Kotlin so it can be unit-tested.
 *
 * Detection relies on metadata first (folder and file name, which Android's screenshot
 * tool sets), and only then on a weaker shape-and-text guess, which is reported with a
 * lower confidence so the app never presents it as fact.
 */
object ScreenshotIntel {
    /** Confidence that [m] is a screenshot: 0 = no, ~0.6 = possibly, 0.99 = named as one. */
    fun confidence(m: MediaItem, text: String): Float {
        if (m.isVideo) return 0f
        if (m.isScreenshot) return 0.99f
        val n = m.name.lowercase()
        if (n.startsWith("scr_") || n.startsWith("screen_") || n.contains("screen shot") || n.contains("screencap")) return 0.95f
        // A PNG with a phone-screen shape and plenty of text is probably a screenshot saved elsewhere.
        val tall = m.width > 0 && m.height > 0 && m.height.toFloat() / m.width >= 1.9f
        if (m.mime == "image/png" && tall && text.length >= 40 && !m.relPath.startsWith("DCIM", true)) return 0.6f
        return 0f
    }

    private val APP_HINTS: List<Pair<ScreenshotType, List<String>>> = listOf(
        ScreenshotType.PAYMENT to listOf("gpay", "googlepay", "google pay", "phonepe", "paytm", "bhim", "paypal", "cred", "bank"),
        ScreenshotType.SHOPPING to listOf("amazon", "flipkart", "myntra", "meesho", "ajio", "nykaa", "swiggy", "zomato", "blinkit", "zepto", "bigbasket"),
        ScreenshotType.TRAVEL to listOf("irctc", "makemytrip", "goibibo", "redbus", "uber", "ola", "rapido", "booking", "airbnb", "indigo", "cleartrip", "ixigo", "maps"),
        ScreenshotType.CHAT to listOf("whatsapp", "telegram", "messages", "messenger", "signal", "messaging"),
        ScreenshotType.SOCIAL to listOf("instagram", "facebook", "twitter", "youtube", "linkedin", "snapchat", "reddit", "threads", "sharechat"),
    )

    private val KEYWORDS: Map<ScreenshotType, List<String>> = mapOf(
        ScreenshotType.PAYMENT to listOf(
            "payment successful", "paid to", "paid", "payment", "transaction id", "transaction", "upi", "upi ref", "utr",
            "debited", "credited", "sent to", "received from", "txn", "bank", "a/c", "wallet", "refund",
        ),
        ScreenshotType.SHOPPING to listOf(
            "order id", "order", "add to cart", "cart", "buy now", "checkout", "delivery", "delivered", "shipped", "arriving",
            "mrp", "price", "discount", "offer", "qty", "seller", "return", "track",
        ),
        ScreenshotType.TRAVEL to listOf(
            "pnr", "boarding", "flight", "train", "booking", "check-in", "check in", "departure", "arrival", "seat", "coach",
            "berth", "hotel", "reservation", "itinerary", "terminal", "gate", "pickup", "drop", "trip", "journey", "platform",
        ),
        ScreenshotType.CHAT to listOf("typing", "online", "last seen", "message", "reply", "forwarded", "voice call", "video call", "tap for more info"),
        ScreenshotType.SOCIAL to listOf("likes", "followers", "following", "comments", "retweet", "repost", "reels", "views", "subscribe", "posts", "liked by"),
    )

    private val TIME = Regex("""\b\d{1,2}:\d{2}\s?(am|pm)?\b""")
    private val CURRENCY_AMOUNT = Regex("""(₹|rs\.?|inr|\$|€|£)\s?\d""")

    /**
     * Sorts a screenshot by what it shows. The file name hint (many phones add the app
     * name, e.g. "Screenshot_…_WhatsApp.jpg") counts most, then keywords in its text.
     * Falls back to [ScreenshotType.INFO] when nothing is clear.
     */
    fun classify(m: MediaItem, text: String): ScreenshotType {
        val name = m.name.lowercase()
        val t = " " + text.lowercase().replace(Regex("\\s+"), " ") + " "
        val score = HashMap<ScreenshotType, Double>()
        for ((type, hints) in APP_HINTS) if (hints.any { name.contains(it.replace(" ", "")) }) score.merge(type, 3.0, Double::plus)
        for ((type, words) in KEYWORDS) {
            val hits = words.count { w -> t.contains(" $w") || t.contains("$w ") }
            if (hits > 0) score.merge(type, hits.toDouble(), Double::plus)
        }
        if (CURRENCY_AMOUNT.containsMatchIn(t)) score.merge(ScreenshotType.PAYMENT, 0.5, Double::plus)
        // Chats show many message times.
        if (TIME.findAll(t).count() >= 3) score.merge(ScreenshotType.CHAT, 2.0, Double::plus)
        val best = score.maxByOrNull { it.value } ?: return ScreenshotType.INFO
        return if (best.value >= 2.0) best.key else ScreenshotType.INFO
    }
}
