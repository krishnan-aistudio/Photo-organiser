/*
  FILE OVERVIEW
  Smart Categories: the multi-label classifier. Pure Kotlin rules over what the existing scan found
  (labels, OCR text, categories, document/screenshot type, folder) plus the image's origin. Words in
  English, Malayalam script and romanised Malayalam; weighted evidence combined as 1 - product(1 - w).
*/

package com.promptphotos.app.smartcat

import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.DocType
import com.promptphotos.app.domain.IndexPolicy
import com.promptphotos.app.domain.NewCategories
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.ScreenshotType
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.smartcat.SmartCatalog.ADS
import com.promptphotos.app.smartcat.SmartCatalog.BILLS
import com.promptphotos.app.smartcat.SmartCatalog.EVENTS
import com.promptphotos.app.smartcat.SmartCatalog.FORWARDS
import com.promptphotos.app.smartcat.SmartCatalog.MEDICAL
import com.promptphotos.app.smartcat.SmartCatalog.NATURE
import com.promptphotos.app.smartcat.SmartCatalog.NOTES
import com.promptphotos.app.smartcat.SmartCatalog.QR
import com.promptphotos.app.smartcat.SmartCatalog.SELFIES
import com.promptphotos.app.smartcat.SmartCatalog.TICKETS
import com.promptphotos.app.smartcat.SmartCatalog.WARRANTY
import com.promptphotos.app.smartcat.SmartCatalog.AI
import com.promptphotos.app.smartcat.SmartCatalog.DOCUMENTS
import com.promptphotos.app.smartcat.SmartCatalog.PERSONAL
import com.promptphotos.app.smartcat.SmartCatalog.EDUCATION
import com.promptphotos.app.smartcat.SmartCatalog.FESTIVALS
import com.promptphotos.app.smartcat.SmartCatalog.FINANCE
import com.promptphotos.app.smartcat.SmartCatalog.FOOD
import com.promptphotos.app.smartcat.SmartCatalog.MEMES
import com.promptphotos.app.smartcat.SmartCatalog.NEWS
import com.promptphotos.app.smartcat.SmartCatalog.POLITICS
import com.promptphotos.app.smartcat.SmartCatalog.RELIGIOUS
import com.promptphotos.app.smartcat.SmartCatalog.SOCIAL
import com.promptphotos.app.smartcat.SmartCatalog.SPORTS
import com.promptphotos.app.smartcat.SmartCatalog.TECH
import com.promptphotos.app.smartcat.SmartCatalog.TRAVEL
import com.promptphotos.app.smartcat.SmartCatalog.WALLPAPERS

/** Where a classification came from. Stored as text in `image_classification.classificationSource`. */
object Source {
    /** On-device labels, text and file details, combined by the rules below. */
    const val RULES = "on_device_rules"
    /** File metadata (C2PA / IPTC / EXIF / generator settings). */
    const val PROVENANCE = "provenance_metadata"
    /** Keywords of a category the user created. */
    const val CUSTOM = "custom_keywords"
    /** Added by the user. */
    const val MANUAL = "manual"
    /** The user removed an automatic category; scans must not add it back. */
    const val REMOVED = "manual_removed"

    /** True for automatic sources (replaced on each run); false for the user's choices. */
    fun isAuto(s: String) = s == RULES || s == PROVENANCE || s == CUSTOM
}

/** One category of one image, with confidence and source. */
data class SmartHit(val key: String, val confidence: Float, val source: String = Source.RULES)

/** Extra facts kept per image. Kinds: content type, language, the words or labels that matched. */
data class SmartTag(val kind: String, val value: String, val confidence: Float) {
    /** Tag kinds. */
    companion object {
        /** A short "what is this" label. */
        const val CONTENT_TYPE = "content_type"
        /** A text script (language code). */
        const val LANGUAGE = "language"
        /** A word or label that matched. */
        const val EVIDENCE = "evidence"
    }
}

/** The full result for one image. */
data class SmartResult(
    /** Categories (stored at or above KEEP_AT). */
    val hits: List<SmartHit>,
    /** Content type, languages and evidence. */
    val tags: List<SmartTag>,
    /** Main script of the text. */
    val language: TextLanguage?,
    /** Short "what is this" label. */
    val contentType: String?,
) {
    /** The best top-level category, if any is confident enough to show. */
    val primary: SmartHit? get() = hits.filter { '.' !in it.key && it.confidence >= SmartClassifier.SHOW_AT }.maxByOrNull { it.confidence }
}

/** A category the user created, matched by its keywords against labels and text. */
data class CustomRule(val key: String, val keywords: List<String>)

/**
 * Sorts an image into Smart Categories. Pure Kotlin: no Android, no network, no image is read.
 *
 * It reuses what the existing scan already found — ML Kit labels, the OCR text, the existing
 * category guesses, document and screenshot type — plus the file's origin from its metadata.
 * Each matching word, phrase or label adds evidence with a weight; evidence for a category is
 * combined as 1 − Π(1 − w), so one weak hint (0.45) stays below [SHOW_AT] and needs a second
 * one to be shown. Rules cover English, Malayalam script and romanised Malayalam.
 */
object SmartClassifier {
    /** Bump when the rules change; the worker then re-sorts every image (no image is read again). */
    const val VERSION = 9
    /** Stored with every result. */
    const val MODEL_VERSION = "smartcat-rules-$VERSION+mlkit-labels"

    /** Shown in categories at or above this. */
    const val SHOW_AT = 0.6f
    /** Called "likely" at or above this; between [SHOW_AT] and this, "possibly". */
    const val LIKELY = 0.75f
    /** Weaker results are stored (so a future threshold change needs no rescan) but never shown. */
    const val KEEP_AT = 0.4f

    /** Weight of one ordinary word. */
    private const val W = 0.45f // one ordinary word
    /** Weight of a strong phrase. */
    private const val S = 0.8f // a strong phrase
    /** Weight of a Medical word: three are needed, since Medical photos get locked. */
    private const val M = 0.35f

    // ------------------------------------------------------------------ term tables

    /** A word, phrase or regular expression ("re:" prefix) with its weight. */
    private class Term(val raw: String, val weight: Float) {
        /** "w:" terms match only as whole words or phrases, whatever their script (see IndicTerms). */
        val whole = raw.startsWith("w:")
        /** Normalised form used for matching. */
        val norm = normalise(raw.removePrefix("w:"))
        /** True for regular-expression terms. */
        val isRegex = raw.startsWith("re:")
        /** Compiled regular expression. */
        val regex = if (isRegex) Regex(raw.removePrefix("re:")) else null
        /** Pure ASCII terms (and "w:" terms) use token/phrase matching. */
        val ascii = !isRegex && (whole || norm.all { it.code < 128 })
        /** Single ASCII words are looked up in a set (fast). */
        val single = ascii && ' ' !in norm
        /** The phrase with a space on each side, built once (phrase checks run for every image). */
        val spaced = " $norm "
    }

    /** Builds terms with one weight. */
    private fun t(weight: Float, vararg words: String) = words.map { Term(it, weight) }

    /** News sites as their web addresses read once punctuation is dropped (one word each). */
    private val NEWS_SITES = listOf(
        "manoramanews", "onmanorama", "manoramaonline", "mathrubhumi", "asianetnews", "twentyfournews", "reporterlive",
        "mediaoneonline", "kairalinewsonline", "keralakaumudi", "deshabhimani", "madhyamam", "janmabhumi", "sirajlive",
        "suprabhaatham", "chandrikadaily", "metrovaartha", "ndtv", "news18", "indiatoday", "thehindu", "timesofindia",
        "hindustantimes", "indianexpress", "newindianexpress", "thenewsminute", "theprint", "thewire", "inshorts", "dailyhunt",
    )

    /** Terms by category key. Subcategory keys are "parent.sub". */
    private val TERMS: Map<String, List<Term>> = mapOf(
        // ---- Politics
        POLITICS to t(W, "election", "elections", "vote", "votes", "voting", "voter", "voters", "candidate", "campaign", "manifesto",
            "minister", "chief minister", "prime minister", "mla", "parliament", "lok sabha", "rajya sabha", "niyamasabha", "panchayat",
            "corporation election", "government", "govt", "party", "bjp", "congress", "cpi", "cpim", "cpi m", "ldf", "udf", "nda",
            "aap", "iuml", "muslim league", "kerala congress", "dmk", "aiadmk", "trinamool", "democracy", "opposition", "comrade",
            "sthanarthi", "തിരഞ്ഞെടുപ്പ്", "വോട്ട്", "സ്ഥാനാർത്ഥി", "മന്ത്രി", "മുഖ്യമന്ത്രി", "സർക്കാർ", "പാർട്ടി", "നിയമസഭ",
            "പഞ്ചായത്ത്", "എൽഡിഎഫ്", "യുഡിഎഫ്", "ബിജെപി", "കോൺഗ്രസ്", "ജനാധിപത്യ", "സഖാവ്") +
            t(S, "vote for", "vote cheyyuka", "vijayippikkuka", "വിജയിപ്പിക്കുക", "വോട്ട് ചെയ്യുക", "election campaign", "polling booth",
                "general election", "assembly election", "lok sabha election", "panchayat election"),
        "$POLITICS.campaign_posters" to t(W, "symbol", "ചിഹ്നം", "polling", "candidate", "സ്ഥാനാർത്ഥി") +
            t(S, "vote for", "vote cheyyuka", "vijayippikkuka", "വിജയിപ്പിക്കുക", "വോട്ട് ചെയ്യുക"),
        "$POLITICS.parties" to t(0.55f, "bjp", "congress", "cpim", "cpi m", "ldf", "udf", "nda", "aap", "iuml", "muslim league",
            "kerala congress", "dmk", "aiadmk", "trinamool", "എൽഡിഎഫ്", "യുഡിഎഫ്", "ബിജെപി", "കോൺഗ്രസ്"),
        "$POLITICS.rallies" to t(W, "rally", "jatha", "march", "protest", "dharna", "hartal", "ജാഥ", "സമരം", "പ്രതിഷേധം", "ഹർത്താൽ"),
        "$POLITICS.schemes" to t(W, "scheme", "yojana", "welfare", "pension", "subsidy", "beneficiaries", "പദ്ധതി", "ക്ഷേമ", "പെൻഷൻ") +
            t(S, "government scheme", "apply online", "സർക്കാർ പദ്ധതി"),
        "$POLITICS.leaders" to t(W, "leader", "leaders", "നേതാവ്", "comrade", "സഖാവ്"),

        // ---- News
        NEWS to t(W, "news", "breaking", "reporter", "headline", "headlines", "exclusive", "editorial", "correspondent", "bulletin",
            "വാർത്ത", "വാർത്തകൾ", "ബ്രേക്കിംഗ്", "തത്സമയം", "റിപ്പോർട്ട്") +
            t(0.25f, "announced", "published", "updated", "ist", "district", "districts", "alert", "police", "officials",
                "അലർട്ട്", "ജില്ല", "ജില്ലകളിൽ", "പോലീസ്", "hours ago", "mins ago", "minutes ago", "read more") +
            t(0.6f, "onmanorama", "manorama online", "mathrubhumi news", "inshorts", "dailyhunt", "google news", "the print",
                "scroll in", "the wire", "news minute", "ndtv", "asianet news", "manorama news", "mathrubhumi", "malayala manorama", "24 news", "reporter tv", "kairali news",
                "mediaone", "media one", "times of india", "the hindu", "hindustan times", "indian express", "deshabhimani",
                "madhyamam", "bbc", "cnn", "reuters", "al jazeera", "aaj tak", "republic tv", "india today", "news18", "zee news",
                "മനോരമ", "മാതൃഭൂമി", "ദേശാഭിമാനി") +
            // A news site's web address, as channels stamp it on their cards ("manoramanews.com" reads as
            // "manoramanews com"). Often the only Latin text on a Malayalam news card, since the
            // on-device text reader can't read Malayalam script.
            t(0.7f, *NEWS_SITES.toTypedArray(), "re:(?:^| )[a-z0-9]*news[a-z0-9]* (?:com|in|net|org|tv|co in)(?: |$)") +
            t(S, "breaking news", "ബ്രേക്കിംഗ് ന്യൂസ്", "live updates", "news update", "latest news", "big breaking", "staff reporter",
                "special correspondent", "short by", "read more at", "news desk", "press release", "orange alert", "red alert", "yellow alert",
                "ന്യൂസ് ഡെസ്ക്", "follow us on google", "follow us on google news") +
            // A news article's time stamp: "Last Updated: 05 December 2026, 02:04 PM IST", "Published on 5 Dec 2026 10:30 am".
            t(S, "re:(?:updated|published)(?: on)? \\d{1,2} [a-z]{3,9} \\d{4} \\d{1,2} \\d{2} (?:am|pm)") +
            t(W, "ഡെസ്ക്", "min read") + t(0.3f, "follow us on"),
        "$NEWS.breaking" to t(S, "breaking", "ബ്രേക്കിംഗ്", "big breaking", "just in"),
        "$NEWS.newspaper" to t(0.55f, "times of india", "the hindu", "hindustan times", "indian express", "deshabhimani", "madhyamam",
            "malayala manorama", "mathrubhumi", "edition", "e paper", "epaper", "മനോരമ", "മാതൃഭൂമി", "ദേശാഭിമാനി"),
        "$NEWS.channel" to t(0.55f, *NEWS_SITES.toTypedArray(), "ndtv", "asianet news", "manorama news", "24 news", "reporter tv", "kairali news", "mediaone",
            "aaj tak", "republic tv", "news18", "zee news", "live", "തത്സമയം"),

        // ---- Memes & entertainment
        MEMES to t(W, "lol", "lmao", "rofl", "meme", "memes", "troll", "trolls", "funny", "joke", "jokes", "comedy", "nobody",
            "meanwhile", "reaction", "viral", "trending", "movie", "film", "trailer", "teaser", "box office", "ട്രോൾ", "സിനിമ", "തമാശ") +
            t(S, "when you", "be like", "that moment when", "in theatres", "in cinemas", "now showing", "directed by", "releasing on",
                "coming soon to theatres", "first look", "പ്രദർശനത്തിന്"),
        "$MEMES.funny" to t(0.55f, "lol", "lmao", "rofl", "meme", "memes", "troll", "trolls", "funny", "ട്രോൾ") +
            t(S, "when you", "be like", "that moment when"),
        "$MEMES.jokes" to t(0.6f, "joke", "jokes", "തമാശ", "pj"),
        "$MEMES.viral" to t(0.55f, "viral", "trending"),
        "$MEMES.comedy_posters" to t(0.55f, "comedy", "stand up", "standup"),
        "$MEMES.movie_posters" to t(W, "movie", "film", "trailer", "teaser", "box office", "starring", "സിനിമ") +
            t(S, "in theatres", "in cinemas", "now showing", "directed by", "releasing on", "first look", "പ്രദർശനത്തിന്"),

        // ---- Ads
        ADS to t(W, "offer", "offers", "sale", "discount", "discounts", "deal", "deals", "coupon", "cashback", "buy", "shop", "order",
            "hurry", "mrp", "launch", "new arrival", "new arrivals", "showroom", "best price", "lowest price", "free delivery",
            "call now", "contact us", "book now", "ഓഫർ", "വിലക്കുറവ്", "ബന്ധപ്പെടുക", "സൗജന്യ", "ഡിസ്കൗണ്ട്") +
            t(S, "% off", "buy now", "shop now", "order now", "limited offer", "limited period", "mega sale", "flat sale", "grand opening",
                "re:\\b(?:flat|upto|up to)\\s*\\d{1,2}\\s*%", "re:\\b\\d{1,2}\\s*% off\\b"),
        "$ADS.discounts" to t(0.55f, "discount", "discounts", "sale", "cashback", "coupon", "offer", "ഓഫർ", "വിലക്കുറവ്", "ഡിസ്കൗണ്ട്") +
            t(S, "% off", "mega sale", "re:\\b(?:flat|upto|up to)\\s*\\d{1,2}\\s*%"),
        "$ADS.shopping" to t(0.55f, "amazon", "flipkart", "meesho", "myntra", "ajio", "nykaa", "add to cart", "shop now", "buy now"),
        "$ADS.business" to t(W, "services", "showroom", "clinic", "academy", "institute", "agency", "enquiry", "contact us", "call now",
            "admission", "admissions", "ബന്ധപ്പെടുക") + t(S, "grand opening", "now open", "admissions open"),

        // ---- Education
        EDUCATION to t(W, "lesson", "chapter", "notes", "exam", "exams", "question", "questions", "answer", "answers", "syllabus",
            "formula", "theorem", "definition", "diagram", "learn", "learning", "study", "tutorial", "explained", "fact", "facts",
            "physics", "chemistry", "biology", "mathematics", "maths", "science", "geography", "psc", "neet", "jee", "upsc", "gk",
            "പഠനം", "പാഠം", "ചോദ്യം", "ചോദ്യങ്ങൾ", "ഉത്തരം", "പരീക്ഷ", "ശാസ്ത്രം") +
            t(S, "step 1", "how to", "did you know", "general knowledge", "important questions", "previous year", "kerala psc",
                "psc question", "നിങ്ങൾക്കറിയാമോ"),
        "$EDUCATION.infographics" to t(0.55f, "fact", "facts") + t(S, "did you know", "general knowledge", "നിങ്ങൾക്കറിയാമോ"),
        "$EDUCATION.science" to t(0.55f, "physics", "chemistry", "biology", "science", "atom", "molecule", "cell", "formula", "theorem",
            "diagram", "ശാസ്ത്രം"),
        "$EDUCATION.materials" to t(0.55f, "chapter", "lesson", "syllabus", "module", "unit", "പാഠം") +
            t(S, "important questions", "previous year", "question paper", "psc question"),
        "$EDUCATION.notes" to t(0.6f, "notes", "note"),
        "$EDUCATION.tutorials" to t(0.55f, "tutorial", "explained", "guide") + t(S, "step 1", "how to", "step by step"),

        // ---- Religious
        "$RELIGIOUS.hindu" to t(0.55f, "krishna", "shiva", "siva", "ganesh", "ganesha", "ganapathi", "vishnu", "lakshmi", "saraswati",
            "durga", "ayyappa", "ayyappan", "sabarimala", "guruvayur", "guruvayurappan", "hanuman", "mahadev", "bhagavan", "bhagavathi",
            "kshetram", "temple", "pooja", "puja", "namah", "ॐ", "ഭഗവാൻ", "ക്ഷേത്രം", "കൃഷ്ണ", "ശിവ", "ഗണപതി", "അയ്യപ്പ", "ശബരിമല",
            "ഗുരുവായൂർ", "ദേവി", "ഭഗവതി", "പൂജ", "നമഃ") +
            t(S, "om namah shivaya", "hare krishna", "jai shri ram", "jai sri ram", "swamiye saranam", "സ്വാമിയേ ശരണം"),
        "$RELIGIOUS.christian" to t(0.55f, "jesus", "christ", "bible", "amen", "psalm", "psalms", "gospel", "saint", "easter", "pope",
            "ഈശോ", "യേശു", "ക്രിസ്തു", "ബൈബിൾ", "കർത്താവ്", "മാതാവ്") +
            t(S, "praise the lord", "holy spirit", "mother mary", "virgin mary", "good friday", "jesus loves you"),
        "$RELIGIOUS.islamic" to t(0.55f, "allah", "inshallah", "mashallah", "subhanallah", "alhamdulillah", "quran", "prophet",
            "masjid", "mosque", "hadith", "dua", "namaz", "salah", "jumma", "jummah", "അല്ലാഹു", "ഖുർആൻ", "മസ്ജിദ്", "നബി") +
            t(S, "insha allah", "masha allah", "jumma mubarak", "assalamu alaikum"),
        RELIGIOUS to t(W, "god", "lord", "prayer", "pray", "blessed", "blessings", "divine", "faith", "devotional", "spiritual",
            "temple", "church", "ദൈവം", "പ്രാർത്ഥന", "അനുഗ്രഹം", "പള്ളി") + t(S, "god bless", "may god", "ദൈവം അനുഗ്രഹിക്കട്ടെ"),
        "$RELIGIOUS.posters" to t(0.5f, "utsavam", "perunnal", "feast", "thirunal", "festival", "pooram", "ഉത്സവം", "പെരുന്നാൾ", "തിരുനാൾ", "പൂരം"),

        // ---- Festivals
        "$FESTIVALS.onam" to t(0.55f, "onam", "thiruvonam", "pookalam", "pookkalam", "onasadya", "maveli", "ഓണം", "തിരുവോണം",
            "പൂക്കളം", "മാവേലി") + t(0.9f, "happy onam", "onashamsakal", "onam ashamsakal", "ഓണാശംസകൾ"),
        "$FESTIVALS.vishu" to t(0.6f, "vishu", "vishukkani", "kani konna", "വിഷു", "വിഷുക്കണി") +
            t(0.9f, "happy vishu", "vishu ashamsakal", "vishuashamsakal", "വിഷു ആശംസകൾ", "വിഷുആശംസകൾ"),
        "$FESTIVALS.christmas" to t(0.6f, "christmas", "xmas", "santa claus", "ക്രിസ്മസ്", "ക്രിസ്തുമസ്") +
            t(0.4f, "santa", "jingle") + t(0.9f, "merry christmas", "happy christmas", "ക്രിസ്മസ് ആശംസകൾ"),
        "$FESTIVALS.eid" to t(0.55f, "eid", "bakrid", "ramadan", "ramzan", "ഈദ്", "റമദാൻ") +
            t(0.85f, "eid mubarak", "ramadan kareem", "ramadan mubarak", "eid ul fitr", "eid al adha", "perunnal ashamsakal",
                "ചെറിയ പെരുന്നാൾ", "ബലി പെരുന്നാൾ", "പെരുന്നാൾ ആശംസകൾ"),
        "$FESTIVALS.diwali" to t(0.6f, "diwali", "deepavali", "deepawali", "ദീപാവലി") + t(0.9f, "happy diwali", "ദീപാവലി ആശംസകൾ"),
        "$FESTIVALS.new_year" to t(0.5f, "new year", "പുതുവത്സര") +
            t(0.9f, "happy new year", "പുതുവത്സരാശംസകൾ", "re:\\bhappy\\s+20\\d\\d\\b"),
        "$FESTIVALS.birthday" to t(0.55f, "birthday", "bday", "hbd", "പിറന്നാൾ") +
            t(0.9f, "happy birthday", "many happy returns", "ജന്മദിനാശംസകൾ", "പിറന്നാൾ ആശംസകൾ"),
        "$FESTIVALS.anniversary" to t(0.55f, "anniversary", "വാർഷികം") +
            t(0.9f, "happy anniversary", "wedding anniversary", "വിവാഹ വാർഷിക", "വാർഷികാശംസകൾ"),
        FESTIVALS to t(0.3f, "wishes", "greetings", "celebrate", "celebration", "ആശംസകൾ"),

        // ---- Finance
        FINANCE to t(W, "stock", "stocks", "shares", "sensex", "nifty", "nse", "bse", "trading", "intraday", "portfolio", "sip",
            "invest", "investment", "investing", "dividend", "ipo", "crypto", "bitcoin", "bank", "banking", "balance", "ifsc", "upi",
            "transaction", "credited", "debited", "loan", "emi", "insurance", "gst", "zerodha", "groww", "upstox", "kite", "sbi",
            "hdfc", "icici", "rbi", "ഓഹരി", "നിക്ഷേപം", "ബാങ്ക്", "വായ്പ", "പലിശ") +
            t(S, "mutual fund", "mutual funds", "market risk", "account balance", "available balance", "nifty 50", "bank nifty",
                "p&l", "order executed", "interest rate", "fixed deposit", "credit card", "income tax"),
        "$FINANCE.trading" to t(0.55f, "zerodha", "groww", "upstox", "kite", "intraday", "positions", "holdings", "p&l", "f&o",
            "options", "futures") + t(S, "order executed", "buy order", "sell order"),
        "$FINANCE.stock_charts" to t(0.55f, "sensex", "nifty", "nse", "bse", "candlestick", "52w", "52 week") + t(S, "nifty 50", "bank nifty"),
        "$FINANCE.banking" to t(0.55f, "ifsc", "upi", "credited", "debited", "neft", "imps", "rtgs", "ബാങ്ക്") +
            t(S, "account balance", "available balance", "transaction successful", "payment successful"),
        "$FINANCE.investment" to t(0.55f, "invest", "investment", "investing", "sip", "returns", "compounding", "wealth", "നിക്ഷേപം") +
            t(S, "mutual fund", "mutual funds", "market risk"),
        "$FINANCE.awareness" to t(0.55f, "fraud", "scam", "beware", "awareness", "cyber", "phishing", "തട്ടിപ്പ്") +
            t(S, "never share otp", "do not share otp", "cyber fraud", "financial literacy"),

        // ---- Technology
        TECH to t(W, "android", "iphone", "ios", "smartphone", "laptop", "processor", "snapdragon", "mediatek", "software", "windows",
            "linux", "macbook", "gadget", "gadgets", "technology", "coding", "programming", "python", "javascript", "developer",
            "chatgpt", "openai", "ai", "robot", "robotics", "chip", "smartwatch", "ടെക്നോളജി", "സാങ്കേതിക") +
            t(S, "artificial intelligence", "machine learning", "launched in india", "specifications", "tech news", "deep learning"),
        "$TECH.phones" to t(0.55f, "iphone", "android", "smartphone", "galaxy", "pixel", "oneplus", "redmi", "xiaomi", "realme", "vivo",
            "oppo", "motorola", "nothing phone"),
        "$TECH.computers" to t(0.55f, "laptop", "macbook", "windows", "linux", "desktop", "pc", "monitor", "keyboard"),
        "$TECH.ai" to t(0.6f, "chatgpt", "openai", "gemini", "claude", "copilot", "llm", "ai") +
            t(S, "artificial intelligence", "machine learning", "deep learning", "generative ai"),
        "$TECH.gadgets" to t(0.55f, "gadget", "gadgets", "smartwatch", "earbuds", "headphones", "drone", "powerbank", "power bank"),

        // ---- Travel
        TRAVEL to t(W, "tour", "tourism", "tourist", "holiday", "trip", "travel", "itinerary", "hotel", "resort", "homestay",
            "destination", "explore", "munnar", "wayanad", "alleppey", "alappuzha", "kovalam", "varkala", "thekkady", "kumarakom",
            "goa", "kashmir", "ooty", "kodaikanal", "manali", "മൂന്നാർ", "യാത്ര", "ടൂർ") +
            t(S, "tour package", "holiday package", "honeymoon package", "per person", "re:\\b\\d\\s*n\\s*\\d\\s*d\\b"),
        "$TRAVEL.posters" to t(0.55f, "package", "packages", "itinerary") +
            t(S, "tour package", "holiday package", "honeymoon package", "per person", "re:\\b\\d\\s*n\\s*\\d\\s*d\\b"),
        "$TRAVEL.maps" to t(0.5f, "directions", "route", "km", "navigation") + t(S, "google maps", "your location", "fastest route"),
        "$TRAVEL.hotels" to t(0.55f, "hotel", "resort", "homestay", "check in", "check out", "hotel booking", "suite"),
        "$TRAVEL.beaches" to t(0.55f, "beach", "kovalam", "varkala", "cherai"),
        "$TRAVEL.mountains" to t(0.55f, "hills", "hill station", "munnar", "ooty", "manali", "trek", "trekking"),
        "$TRAVEL.historical" to t(0.55f, "fort", "palace", "heritage", "historical", "museum", "monument", "കോട്ട", "കൊട്ടാരം"),

        // ---- Food
        FOOD to t(W, "recipe", "recipes", "ingredients", "tbsp", "tsp", "teaspoon", "tablespoon", "cook", "cooking", "bake", "fry",
            "menu", "restaurant", "biriyani", "biryani", "sadya", "payasam", "dosa", "idli", "porotta", "parotta", "curry", "meals",
            "bakery", "cafe", "swiggy", "zomato", "ബിരിയാണി", "പാചകം", "പായസം") +
            t(S, "how to make", "method of preparation", "preparation method", "തയ്യാറാക്കുന്ന വിധം", "ചേരുവകൾ", "menu card"),
        "$FOOD.recipes" to t(0.6f, "recipe", "recipes", "ingredients", "tbsp", "tsp", "teaspoon", "tablespoon") +
            t(S, "how to make", "തയ്യാറാക്കുന്ന വിധം", "ചേരുവകൾ"),
        "$FOOD.menus" to t(0.55f, "menu", "starters", "main course", "desserts", "beverages") + t(S, "menu card"),
        "$FOOD.cooking" to t(0.5f, "stir", "boil", "simmer", "saute", "marinate", "preheat") + t(S, "method of preparation", "preparation method", "പാചകം ചെയ്യുന്ന"),

        // ---- Sports
        SPORTS to t(W, "cricket", "ipl", "t20", "odi", "wicket", "wickets", "innings", "bcci", "football", "soccer", "fifa", "isl",
            "goal", "goals", "match", "tournament", "league", "champions", "kabaddi", "badminton", "tennis", "hockey", "olympics",
            "athletics", "stadium", "messi", "ronaldo", "kohli", "dhoni", "ക്രിക്കറ്റ്", "ഫുട്ബോൾ", "മത്സരം", "ടൂർണമെന്റ്") +
            t(S, "kerala blasters", "playing xi", "man of the match", "player of the match", "match day", "matchday", "live score",
                "premier league", "world cup", "re:\\bwon by \\d+ (?:runs|wickets)\\b"),
        "$SPORTS.cricket" to t(0.6f, "cricket", "ipl", "t20", "odi", "wicket", "wickets", "innings", "bcci", "kohli", "dhoni", "ക്രിക്കറ്റ്") +
            t(S, "playing xi", "re:\\bwon by \\d+ (?:runs|wickets)\\b"),
        "$SPORTS.football" to t(0.6f, "football", "soccer", "fifa", "isl", "messi", "ronaldo", "ഫുട്ബോൾ") +
            t(S, "kerala blasters", "premier league", "la liga", "champions league"),
        "$SPORTS.players" to t(0.5f, "captain", "messi", "ronaldo", "kohli", "dhoni") + t(S, "man of the match", "player of the match"),
        "$SPORTS.match_info" to t(0.5f, "vs", "venue", "kick off", "fixtures", "fixture") + t(S, "match day", "matchday", "live score"),

        // ---- Documents
        "$DOCUMENTS.certificates" to t(0.6f, "certificate", "certified", "സർട്ടിഫിക്കറ്റ്") +
            t(0.9f, "this is to certify", "certificate of", "certify that"),
        "$DOCUMENTS.tickets" to t(0.55f, "pnr", "e ticket", "eticket", "seat", "coach") + t(S, "boarding pass", "e-ticket"),

        // ---- ID & personal documents (matched only; text with ID numbers is encrypted, see security/IdText)
        PERSONAL to t(W, "aadhaar", "aadhar", "uidai", "passport", "licence", "license", "elector", "dob", "ആധാർ") +
            t(S, "government of india", "income tax department", "permanent account number", "driving licence", "driving license",
                "unique identification authority", "election commission", "identity card", "id card", "republic of india",
                "date of birth", "this is to certify", "certify that", "mark sheet", "marksheet", "birth certificate"),
        "$PERSONAL.aadhaar" to t(0.7f, "aadhaar", "aadhar", "uidai", "ആധാർ") + t(0.9f, "unique identification authority"),
        "$PERSONAL.pan" to t(0.9f, "income tax department", "permanent account number"),
        "$PERSONAL.driving_licence" to t(0.9f, "driving licence", "driving license", "licence to drive", "transport department"),
        "$PERSONAL.passport" to t(0.5f, "passport") + t(0.9f, "republic of india passport"),
        "$PERSONAL.voter_id" to t(0.5f, "elector", "epic") + t(0.9f, "election commission of india", "elector photo identity card"),
        "$PERSONAL.id_cards" to t(0.5f, "employee id", "student id", "college id") + t(0.8f, "identity card", "id card"),
        "$PERSONAL.certificates" to t(0.5f, "certificate", "marksheet", "diploma", "degree") +
            t(0.9f, "this is to certify", "certify that", "mark sheet", "birth certificate", "certificate of"),

        // ---- Bills & invoices
        BILLS to t(W, "bill", "bills", "billing", "invoice", "payable", "consumer", "tariff", "postpaid", "ബിൽ") +
            t(S, "your bill", "due by", "due on", "total amount due", "bill payment", "pay bill", "bill summary", "bill details",
                "current bill", "monthly bill", "bill generated", "statement date", "due date", "amount due", "total due", "bill date", "bill no", "bill number", "billing period", "pay by",
                "amount payable", "bill amount", "net payable", "previous balance", "last date for payment", "tax invoice"),
        "$BILLS.electricity" to t(0.3f, "electricity", "kwh", "units", "meter", "kseb", "tneb", "bescom", "msedcl", "tangedco", "വൈദ്യുതി") +
            t(S, "electricity bill", "energy charges", "units consumed", "kerala state electricity board", "consumer no", "consumer number",
                "meter reading", "fixed charges", "tata power", "adani electricity"),
        "$BILLS.phone" to t(0.3f, "airtel", "jio", "vodafone", "bsnl", "broadband", "fibre", "fiber", "mobile", "data") +
            t(S, "postpaid bill", "broadband bill", "monthly rental", "plan charges", "data usage", "airtel bill", "jio bill"),
        "$BILLS.gas" to t(0.3f, "lpg", "cylinder", "refill", "indane", "bharatgas", "distributor") +
            t(S, "bharat gas", "hp gas", "gas booking", "lpg booking", "cash memo", "refill booking"),
        "$BILLS.water" to t(0.3f, "water", "kwa") + t(S, "water bill", "kerala water authority", "water charges"),
        "$BILLS.invoices" to t(0.55f, "invoice", "gstin", "hsn", "cgst", "sgst", "igst") +
            t(S, "tax invoice", "invoice no", "invoice number", "invoice date", "bill to", "ship to"),

        // ---- Medical (locked like ID documents, see IdLock)
        MEDICAL to t(M, "hospital", "clinic", "doctor", "dr", "patient", "diagnosis", "mbbs", "pharmacy", "chemist", "medical",
            "medicine", "medicines", "tablet", "tablets", "capsule", "syrup", "mg", "opd", "uhid", "physician", "consultant",
            "pathology", "laboratory", "health", "ആശുപത്രി", "ഡോക്ടർ", "മരുന്ന്") +
            t(S, "patient name", "patient id", "medical college", "medical centre", "medical center", "health centre", "reg no",
                "consultation fee", "discharge summary"),
        "$MEDICAL.prescriptions" to t(M, "rx", "tab", "cap", "syp", "dosage", "dose", "prescription", "prescribed", "od", "bd", "tds", "sos") +
            t(S, "after food", "before food", "after meals", "before meals", "twice a day", "once a day", "thrice a day",
                "twice daily", "once daily", "re:\\b[01] [01] [01]\\b", "x 5 days", "for 5 days", "for 3 days"),
        "$MEDICAL.lab_reports" to t(M, "haemoglobin", "hemoglobin", "glucose", "cholesterol", "platelet", "platelets", "creatinine",
            "rbc", "wbc", "tsh", "hba1c", "triglycerides", "bilirubin", "specimen", "serum", "urine", "lab", "report") +
            t(S, "reference range", "biological reference interval", "reference interval", "sample collected", "sample type",
                "complete blood count", "lipid profile", "liver function test", "thyroid profile", "test name"),
        "$MEDICAL.hospital_bills" to t(S, "room rent", "consultation charges", "ip bill", "hospital bill", "pharmacy bill", "medical bill"),
        "$MEDICAL.vaccination" to t(0.55f, "vaccine", "vaccination", "vaccinated", "immunization", "immunisation", "covishield", "covaxin", "cowin") +
            t(S, "vaccination certificate", "dose 1", "dose 2", "booster dose"),

        // ---- Tickets & bookings
        TICKETS to t(W, "ticket", "tickets", "booking", "booked", "pnr", "seat", "seats", "passenger", "passengers", "journey",
            "departure", "arrival", "boarding", "fare", "ടിക്കറ്റ്") +
            t(S, "boarding pass", "e ticket", "booking id", "booking confirmed", "booking reference", "pnr no", "pnr number",
                "happy journey", "ticket id", "ticket no", "your ticket"),
        "$TICKETS.flights" to t(0.3f, "flight", "airline", "airlines", "gate", "terminal", "indigo", "spicejet", "akasa", "vistara", "airport") +
            t(S, "boarding pass", "flight no", "air india", "air india express", "gate closes", "baggage allowance") +
            t(0.5f, "re:\\b(?:6e|ai|ix|sg|qp|uk|ek|ey|qr) ?\\d{3,4}\\b"),
        "$TICKETS.trains" to t(0.3f, "train", "coach", "berth", "sleeper", "railway", "railways", "3a", "2a", "1a", "cc") +
            t(S, "irctc", "train no", "train number", "electronic reservation slip", "booking status", "current status", "chart prepared",
                "indian railways"),
        "$TICKETS.buses" to t(0.3f, "bus", "ksrtc", "redbus", "abhibus", "volvo", "operator") +
            t(S, "boarding point", "dropping point", "bus ticket", "redbus", "ksrtc swift"),
        "$TICKETS.movies" to t(0.3f, "pvr", "inox", "cinepolis", "audi", "cinema", "cinemas", "theatre", "theater") +
            t(S, "bookmyshow", "book my show", "pvr cinemas", "show time", "showtime", "movie ticket") + t(W, "screen 1", "screen 2"),
        "$TICKETS.events" to t(0.3f, "concert", "venue", "entry", "pass", "gates") +
            t(S, "admit one", "entry pass", "event ticket", "gates open", "paytm insider", "district app"),

        // ---- QR codes & barcodes (from the text around the code; the code itself isn't read)
        QR to t(W, "qr", "barcode", "scan") +
            t(S, "qr code", "scan to pay", "scan & pay", "scan and pay", "scan qr", "scan the qr", "scan me", "scan here",
                "scan any upi app", "accepted here", "bhim upi", "upi id"),
        "$QR.upi" to t(0.3f, "upi", "bhim", "phonepe", "gpay", "paytm") +
            t(S, "scan to pay", "scan & pay", "scan and pay", "bhim upi", "upi id", "scan any upi app", "google pay"),
        "$QR.wifi" to t(0.3f, "wifi", "ssid", "wpa", "wpa2", "router") +
            t(S, "wi fi", "wifi password", "wi fi password", "network name", "scan to connect", "connect to wifi"),
        "$QR.coupons" to t(0.3f, "coupon", "voucher", "redeem", "promo") +
            t(S, "coupon code", "promo code", "voucher code", "gift card", "redeem now", "use code") + t(0.3f, "valid till"),
        "$QR.barcodes" to t(0.55f, "barcode", "ean", "upc"),

        // ---- Notes & whiteboards
        NOTES to t(W, "notes", "note", "todo", "lecture", "agenda") +
            t(S, "to do list", "meeting notes", "action items", "class notes", "lecture notes", "key points"),

        // ---- Warranty & product info
        WARRANTY to t(W, "warranty", "guarantee", "dealer", "manufacturer", "manufactured", "mfg", "imei", "manual") +
            t(S, "warranty card", "guarantee card", "warranty period", "extended warranty", "date of purchase", "model no",
                "model number", "serial no", "serial number", "customer care number", "user manual", "instruction manual"),
        "$WARRANTY.cards" to t(0.55f, "warranty", "guarantee") +
            t(S, "warranty card", "guarantee card", "warranty period", "extended warranty", "date of purchase", "warranty void"),
        "$WARRANTY.serial_numbers" to t(W, "imei", "sn", "s n") +
            t(S, "serial no", "serial number", "imei 1", "imei1", "imei no", "model no", "model number", "mac address", "product id"),
        "$WARRANTY.manuals" to t(0.3f, "manual", "instructions", "troubleshooting", "installation") +
            t(S, "user manual", "instruction manual", "operating instructions", "quick start guide", "safety instructions",
                "user guide", "how to use"),

        // ---- Memes & forwards (memes themselves come from the Memes rules, below)
        "$FORWARDS.wishes" to t(W, "gm", "gn", "suprabhatham", "സുപ്രഭാതം", "ശുഭരാത്രി", "ശുഭദിനം") +
            t(S, "good morning", "good night", "good evening", "good afternoon", "have a nice day", "have a great day",
                "shubh prabhat", "happy sunday", "happy monday", "sweet dreams", "സുപ്രഭാതം നേരുന്നു"),
        "$FORWARDS.whatsapp" to t(0.7f, "forwarded") + t(0.9f, "forwarded many times"),

        // ---- Events (invitations from text; the photos themselves from labels, below)
        "$EVENTS.invitations" to t(W, "invitation", "invite", "invites", "rsvp", "venue", "muhurtham", "ക്ഷണം", "മുഹൂർത്തം") +
            t(S, "cordially invite", "cordially invites", "save the date", "request the pleasure", "wedding invitation",
                "you are invited", "with best compliments", "സാദരം ക്ഷണിക്കുന്നു"),
        "$EVENTS.weddings" to t(0.35f, "wedding", "marriage", "reception", "kalyanam", "vivaham", "nikah", "engagement", "വിവാഹം", "കല്യാണം") +
            t(S, "wedding invitation", "save the date", "wedding reception", "marriage reception", "betrothal"),

        // ---- Social
        SOCIAL to t(W, "followers", "following", "likes", "comments", "reels", "reel", "tagged", "repost") +
            t(S, "forwarded many times", "liked by", "view all comments", "seen by"),
        "$SOCIAL.whatsapp" to t(0.7f, "forwarded") + t(0.9f, "forwarded many times"),
        "$SOCIAL.instagram" to t(0.6f, "instagram", "reels") + t(S, "liked by", "view all comments"),
        "$SOCIAL.facebook" to t(0.6f, "facebook") + t(S, "like comment share"),
    ).let { base ->
        // Words in the other Indian languages (IndicTerms), added to the same keys.
        val extra = IndicTerms.GROUPS.groupBy({ it.first }) { (_, w, words) -> words.map { Term(it, w) } }.mapValues { (_, l) -> l.flatten() }
        (base.keys + extra.keys).associateWith { base[it].orEmpty() + extra[it].orEmpty() }
    }

    // Labels from ML Kit's general model that point to a category, with a weight.
    private val LABELS: Map<String, Map<String, Float>> = mapOf(
        "$NOTES.handwritten" to mapOf("handwriting" to .7f, "notebook" to .45f),
        "$NOTES.whiteboards" to mapOf("whiteboard" to .8f, "blackboard" to .8f, "chalkboard" to .8f),
        "$NOTES.slides" to mapOf("presentation" to .55f, "projector" to .55f, "projection screen" to .6f),
        "$QR.barcodes" to mapOf("barcode" to .8f, "qr code" to .8f),
        "$TICKETS.flights" to mapOf("boarding pass" to .8f),
        "$MEMES.funny" to mapOf("comics" to .45f, "cartoon" to .4f, "meme" to .7f),
        "$FESTIVALS.christmas" to mapOf("christmas" to .75f),
        "$FESTIVALS.birthday" to mapOf("birthday" to .6f),
        "$RELIGIOUS.hindu" to mapOf("temple" to .5f),
        "$RELIGIOUS.christian" to mapOf("church" to .5f),
        "$RELIGIOUS.islamic" to mapOf("mosque" to .6f),
        "$TECH.phones" to mapOf("mobile phone" to .8f, "cell phone" to .8f),
        "$TECH.computers" to mapOf("computer" to .75f, "laptop" to .8f, "keyboard" to .5f, "monitor" to .5f),
        "$TECH.gadgets" to mapOf("gadget" to .8f, "headphones" to .6f, "camera" to .4f, "television" to .45f),
        "$TRAVEL.beaches" to mapOf("beach" to .75f),
        "$TRAVEL.mountains" to mapOf("mountain" to .7f, "glacier" to .6f, "hill" to .6f),
        "$TRAVEL.historical" to mapOf("monument" to .75f, "castle" to .75f, "palace" to .75f, "ruins" to .8f, "statue" to .5f),
        "$TRAVEL.destinations" to mapOf("landmark" to .75f, "skyscraper" to .5f, "tower" to .45f, "waterfall" to .55f, "lighthouse" to .6f),
        "$TRAVEL.hotels" to mapOf("resort" to .7f, "hotel" to .7f, "swimming pool" to .45f, "pool" to .4f),
        "$TRAVEL.maps" to mapOf("map" to .7f, "atlas" to .6f),
        "$FOOD.menus" to mapOf("menu" to .7f),
        "$SPORTS.cricket" to mapOf("cricket" to .7f),
        "$SPORTS.football" to mapOf("football" to .65f, "soccer" to .65f),
        SPORTS to mapOf("sports" to .5f, "stadium" to .55f, "racket" to .5f, "jersey" to .35f),
        "$EDUCATION.notes" to mapOf("handwriting" to .45f, "notebook" to .45f),
        NEWS to mapOf("newspaper" to .7f, "news" to .6f, "publication" to .3f),
        "$NEWS.newspaper" to mapOf("newspaper" to .5f),
        "$DOCUMENTS.receipts" to mapOf("receipt" to .7f),
        BILLS to mapOf("receipt" to .5f),
        "$PERSONAL.passport" to mapOf("passport" to .65f),
        PERSONAL to mapOf("passport" to .45f),
    )

    /** ML Kit labels that suggest nature. */
    private val NATURE_LABELS = setOf("sky", "cloud", "mountain", "flower", "sunset", "sea", "forest", "lake", "plant", "tree", "leaf", "beach", "waterfall", "river", "snow")
    /** Labels that suggest art or illustration. */
    private val ART_LABELS = setOf("art", "painting", "illustration", "drawing", "comics", "cartoon", "poster", "pattern", "modern art", "visual arts")
    /** Labels that suggest abstract images. */
    private val ABSTRACT_LABELS = setOf("pattern", "space", "galaxy", "star", "fractal", "symmetry", "modern art")
    /** Labels that suggest people. */
    private val PEOPLE_LABELS = setOf("selfie", "smile", "face", "hair", "beard", "moustache", "eyelash", "skin", "person", "bride", "baby", "child")
    /** Labels of scenery (Nature & Scenery photos) with a weight, and the subcategory they point to. */
    private val SCENERY: Map<String, Pair<Float, String>> = mapOf(
        "sky" to (.5f to "sky"), "cloud" to (.45f to "sky"), "sunset" to (.8f to "sky"), "sunrise" to (.8f to "sky"),
        "dusk" to (.6f to "sky"), "rainbow" to (.7f to "sky"),
        "mountain" to (.75f to "mountains"), "hill" to (.6f to "mountains"), "glacier" to (.7f to "mountains"),
        "volcano" to (.7f to "mountains"), "canyon" to (.7f to "mountains"), "snow" to (.45f to "mountains"),
        "beach" to (.75f to "beaches"), "sea" to (.65f to "beaches"), "ocean" to (.65f to "beaches"), "coast" to (.6f to "beaches"),
        "river" to (.7f to "water"), "lake" to (.7f to "water"), "waterfall" to (.8f to "water"), "pond" to (.5f to "water"),
        "forest" to (.75f to "greenery"), "jungle" to (.75f to "greenery"), "tree" to (.45f to "greenery"), "flower" to (.55f to "greenery"),
        "garden" to (.55f to "greenery"), "field" to (.4f to "greenery"), "plant" to (.35f to "greenery"), "leaf" to (.35f to "greenery"),
        "grass" to (.3f to "greenery"), "petal" to (.45f to "greenery"), "flora" to (.5f to "greenery"), "desert" to (.6f to "mountains"),
    )
    /** Labels of events (Events photos) with a weight, and the subcategory they point to (null: just Events). */
    private val EVENT_LABELS: Map<String, Pair<Float, String?>> = mapOf(
        "bride" to (.8f to "weddings"), "wedding" to (.85f to "weddings"), "groom" to (.75f to "weddings"), "veil" to (.5f to "weddings"),
        "cake" to (.45f to "birthdays"), "balloon" to (.55f to "birthdays"), "birthday" to (.8f to "birthdays"), "candle" to (.3f to "birthdays"),
        "fireworks" to (.75f to "festivals"), "christmas" to (.7f to "festivals"), "bonfire" to (.5f to "festivals"),
        "party" to (.6f to "parties"), "concert" to (.75f to "parties"), "dance" to (.45f to "parties"), "stage" to (.4f to "parties"),
        "event" to (.55f to null), "crowd" to (.35f to null), "ceremony" to (.6f to null),
    )
    /** Labels of a screen or projection (photos of slides). */
    private val SCREEN_LABELS = setOf("presentation", "projector", "projection screen", "screen", "display device", "monitor", "television")
    /** UPI ids in the raw text (normalising drops the "@"). */
    private val UPI_ID_RX = Regex("""\b[\w.-]{2,}@(?:ok)?(?:axis|hdfcbank|icici|sbi|ybl|paytm|ibl|upi|apl|axl|okhdfcbank|oksbi|okicici|okaxis|kotak|barodampay|pnb)\b""", RegexOption.IGNORE_CASE)
    /** Indian mobile numbers. */
    private val PHONE_RX = Regex("""(?:\+?91[\s-]?)?[6-9]\d{4}[\s-]?\d{5}\b""")
    /** E-mail addresses. */
    private val EMAIL_RX = Regex("""[\w.+-]+@[\w-]+\.[\w.]+""")
    /** Websites. */
    private val WEB_RX = Regex("""\bwww\.[\w-]+\.\w+""", RegexOption.IGNORE_CASE)

    // ------------------------------------------------------------------ classification

    /** Evidence collected for one image. */
    private class Evidence {
        /** Confidence per category key. */
        val scores = HashMap<String, Float>()
        /** Which source decided each key. */
        val sources = HashMap<String, String>()
        /** Words/labels that matched (for "Why these categories?"). */
        val reasons = LinkedHashMap<String, Float>()

        /** Adds evidence: 1 - (1 - old) * (1 - w), capped at 0.99. */
        fun add(key: String, w: Float, source: String = Source.RULES, reason: String? = null) {
            if (w <= 0f) return
            val prev = scores[key] ?: 0f
            scores[key] = (1f - (1f - prev) * (1f - w.coerceIn(0f, 1f))).coerceAtMost(0.99f)
            if (source != Source.RULES || key !in sources) sources[key] = source
            if (reason != null && reasons.size < 12) reasons.merge(reason, w, ::maxOf)
        }

        /** Current confidence of a key (0 if none). */
        operator fun get(key: String) = scores[key] ?: 0f
    }

    /**
     * Classifies one image. Videos are not classified. With [useLabels] false (Settings → Old label
     * sorting off) the ML Kit label rules are skipped; text, folders, file details and the picture model still count.
     */
    fun classify(p: Photo, origin: OriginResult = OriginResult.UNKNOWN, custom: List<CustomRule> = emptyList(), useLabels: Boolean = true): SmartResult {
        /** The MediaStore item. */
        val m = p.media
        if (m.isVideo) return SmartResult(emptyList(), emptyList(), null, null)
        /** OCR text. */
        val text = p.info?.text.orEmpty()
        /** Normalised text. */
        val norm = normalise(text)
        /** Padded so phrase checks work at the ends. */
        val padded = " $norm "
        /** Words of the text as a set. */
        val tokens = norm.split(' ').filter { it.isNotEmpty() }.toHashSet()
        /** Labels with at least 50% confidence. */
        val labels = if (!useLabels) emptyMap() else p.info?.labels.orEmpty().filter { it.second >= 0.5f }.associate { it.first.lowercase() to it.second }
        /** Categories found by the existing organiser. */
        val existing = p.categories.associate { it.category to it.confidence }
        /** Number of letters (text-heavy or not). */
        val letters = text.count { it.isLetter() }
        /** Screenshot confidence. */
        val shot = existing[Category.SCREENSHOTS] ?: 0f
        /** Treated as a screenshot at 50% or more. */
        val isShot = shot >= 0.5f
        /** Evidence collector. */
        val ev = Evidence()

        // 1. words and phrases in the text. On a plain photo (the picture model is sure it shows food, scenery,
        // a match...) words don't decide the picture categories (user rule 2026-12-19): only text categories.
        if (norm.isNotEmpty()) {
            for ((key, terms) in if (IndexPolicy.plainPhoto(p.info?.visual.orEmpty())) TERMS_TEXT_ONLY else TERMS) {
                val seen = HashSet<String>()
                for (term in terms) {
                    if (term.norm in seen) continue
                    val hit = when {
                        term.regex != null -> term.regex.containsMatchIn(norm)
                        term.single -> term.norm in tokens
                        term.ascii -> padded.contains(term.spaced)
                        else -> norm.contains(term.norm)
                    }
                    if (hit) { seen += term.norm; ev.add(key, term.weight, reason = "“${term.raw.removePrefix("re:").removePrefix("w:")}”") }
                }
            }
        }

        // 2. on-device labels
        // Once the picture model has looked at the photo, it decides the categories it covers (user rule 2026-12-19).
        val seen = VisualSort.looked(p.info?.visual.orEmpty()) || !useLabels
        for ((key, weights) in if (seen) LABELS_UNCOVERED else LABELS) for ((label, conf) in labels) weights[label]?.let { ev.add(key, conf * it, reason = "label: $label") }

        // 3. what the existing organiser found (categories, documents, screenshots, folders)
        val path = (m.relPath + "/" + m.bucket).lowercase()
        legacyRules(ev, existing, p.docType, isShot, labels, seen)
        if (isShot) when (p.screenshotType) {
            ScreenshotType.PAYMENT -> ev.add("$FINANCE.banking", 0.65f, reason = "payment screenshot")
            ScreenshotType.SHOPPING -> ev.add("$ADS.shopping", 0.6f, reason = "shopping screenshot")
            ScreenshotType.SOCIAL -> ev.add("$SOCIAL.screenshots", 0.75f, reason = "social media screenshot")
            ScreenshotType.TRAVEL -> { ev.add("$TRAVEL.hotels", 0.5f); ev.add(TICKETS, 0.5f, reason = "booking screenshot") }
            else -> {}
        }
        if (path.contains("whatsapp")) {
            if (path.contains(".statuses") || path.contains("status")) ev.add("$SOCIAL.status", 0.85f, reason = "WhatsApp status")
            else ev.add("$SOCIAL.whatsapp", 0.85f, reason = "WhatsApp folder")
        }
        if (path.contains("instagram")) ev.add("$SOCIAL.instagram", 0.85f, reason = "Instagram folder")
        if (path.contains("facebook") || path.contains("messenger")) ev.add("$SOCIAL.facebook", 0.85f, reason = "Facebook folder")

        // Business cards: a phone number with an e-mail or website on a short, non-screenshot text, not a chat forward.
        if (!isShot && !existing.containsKey(Category.SOCIAL) && letters in 20..400 && PHONE_RX.containsMatchIn(text) && (EMAIL_RX.containsMatchIn(text) || WEB_RX.containsMatchIn(text))) {
            ev.add("$DOCUMENTS.business_cards", if (labels.containsKey("business card")) 0.85f else 0.65f, reason = "phone + e-mail/web")
        }

        // 3b. file and folder names, and the app named in a screenshot's file name (works before any text is read)
        nameRules(ev, m.name, path, isShot)

        // ID numbers (Aadhaar, PAN, passport code line), only with other ID evidence
        idNumberRules(ev, text, p.docType == DocType.IDENTITY)

        // 4. qualifiers that need two kinds of evidence
        // Certificates are personal documents too.
        if (ev["$DOCUMENTS.certificates"] >= SHOW_AT) ev.add("$PERSONAL.certificates", ev["$DOCUMENTS.certificates"])
        // A weak sub-type word alone (a stray "passport" in a travel ad) isn't an ID; strong phrases stay
        // and lift the top category in step 8.
        if (ev[PERSONAL] < SHOW_AT) listOf("aadhaar", "pan", "driving_licence", "passport", "voter_id", "id_cards", "certificates").forEach {
            if (ev["$PERSONAL.$it"] < LIKELY) ev.scores.remove("$PERSONAL.$it")
        }
        documentAndForwardRules(ev, text, tokens, path, letters, origin, existing)
        if (ev[POLITICS] >= SHOW_AT && ev[NEWS] >= 0.45f) ev.add("$POLITICS.news", minOf(ev[POLITICS], ev[NEWS] + 0.2f))
        if (ev[POLITICS] >= SHOW_AT && ev[ADS] >= 0.45f) ev.add("$POLITICS.ads", minOf(ev[POLITICS], ev[ADS] + 0.15f))
        if (ev[POLITICS] >= SHOW_AT && !isShot && (text.contains('“') || text.contains('”') || text.contains('"'))) ev.add("$POLITICS.quotes", ev[POLITICS] * 0.8f)
        if (ev["$POLITICS.campaign_posters"] > 0f && ev[POLITICS] < SHOW_AT) ev.scores.remove("$POLITICS.campaign_posters") // "symbol" alone isn't politics
        if (ev[NEWS] >= SHOW_AT && isShot && ev["$NEWS.channel"] < 0.5f && ev["$NEWS.newspaper"] < 0.5f) ev.add("$NEWS.channel", 0.5f)
        if (ev[NEWS] >= SHOW_AT && !isShot) ev.add("$NEWS.posters", ev[NEWS] * 0.8f)
        if (ev[NEWS] >= SHOW_AT && Regex("""\d+(?:\.\d+)?\s*%""").findAll(text).count() >= 2) ev.add("$NEWS.infographics", 0.6f)
        if (ev[MEMES] >= SHOW_AT && letters in 1..60) ev.add("$MEMES.reaction", 0.55f)
        if (ev[ADS] >= SHOW_AT && (existing[Category.PRODUCTS] ?: 0f) >= 0.5f) ev.add("$ADS.product", minOf(ev[ADS], 0.8f))
        if (ev[ADS] >= SHOW_AT && !isShot && m.width > 0 && m.width >= m.height * 1.8) ev.add("$ADS.banners", 0.7f)
        if (ev[ADS] >= SHOW_AT && !isShot && ev.scores.keys.none { it.startsWith("$ADS.") }) ev.add("$ADS.creatives", ev[ADS] * 0.75f)
        if (ev[EDUCATION] >= SHOW_AT && ev[TECH] >= 0.45f) ev.add("$EDUCATION.tech_explain", minOf(ev[EDUCATION], ev[TECH] + 0.2f))
        if (ev[TECH] >= SHOW_AT && isShot) ev.add("$TECH.software", 0.65f)
        if (ev[TECH] >= SHOW_AT && !isShot && letters > 80) ev.add("$TECH.infographics", 0.6f)
        if (ev[FINANCE] >= SHOW_AT && ev[ADS] >= 0.45f) ev.add("$FINANCE.business_ads", minOf(ev[FINANCE], ev[ADS] + 0.15f))
        if (ev[FINANCE] >= SHOW_AT && isShot && ev["$FINANCE.trading"] >= 0.5f) ev.add("$FINANCE.trading", 0.6f)
        if (ev[FOOD] >= SHOW_AT && letters < 30 && (existing[Category.FOOD] ?: 0f) >= 0.6f) ev.add("$FOOD.photos", existing.getValue(Category.FOOD))
        if (ev[FOOD] >= SHOW_AT && ev[ADS] >= 0.45f) ev.add("$FOOD.ads", minOf(ev[FOOD], ev[ADS] + 0.15f))
        if (ev[SPORTS] >= SHOW_AT && ev[ADS] >= 0.45f) ev.add("$SPORTS.ads", minOf(ev[SPORTS], ev[ADS] + 0.15f))
        if (ev[TRAVEL] >= SHOW_AT && ev.scores.keys.none { it.startsWith("$TRAVEL.") } && labels.isNotEmpty()) ev.add("$TRAVEL.destinations", ev[TRAVEL] * 0.8f)
        // Religious images: quotes and devotional pictures need a religion first.
        val religion = maxOf(ev["$RELIGIOUS.hindu"], ev["$RELIGIOUS.christian"], ev["$RELIGIOUS.islamic"], ev[RELIGIOUS])
        if (religion >= SHOW_AT) {
            if (!isShot && letters in 20..400) ev.add("$RELIGIOUS.quotes", religion * 0.75f)
            if (letters < 20) ev.add("$RELIGIOUS.devotional", religion * 0.85f)
            if (ev["$RELIGIOUS.posters"] > 0f) ev.add("$RELIGIOUS.posters", 0.3f)
        } else ev.scores.remove("$RELIGIOUS.posters") // "feast" alone isn't religious
        // Arabic script on its own is a weak hint (it is also used for Urdu ads).

        // 5. wallpapers: tall, nearly text-free, not a screenshot, document or camera photo
        val tall = m.width > 0 && m.height >= m.width * 1.9f
        /** In a wallpaper folder or named "wallpaper". */
        val wallFolder = path.contains("wallpaper") || m.name.contains("wallpaper", ignoreCase = true)
        /** Looks like a document. */
        val docLike = (existing[Category.DOCUMENTS] ?: 0f) >= 0.5f
        if (!isShot && !docLike && letters < 15 && (wallFolder || (tall && origin.type != OriginType.CAMERA))) {
            val base = if (wallFolder) 0.8f else 0.45f
            ev.add("$WALLPAPERS.mobile", if (tall) base else base * 0.8f, reason = if (wallFolder) "wallpaper folder" else "phone-shaped, no text")
            val nature = labels.keys.count { it in NATURE_LABELS }
            val art = labels.keys.count { it in ART_LABELS }
            val abstract = labels.keys.count { it in ABSTRACT_LABELS }
            if (nature > 0) ev.add("$WALLPAPERS.nature", minOf(0.85f, base + 0.2f * nature))
            if (abstract > 0) ev.add("$WALLPAPERS.abstract", minOf(0.85f, base + 0.25f * abstract))
            else if (art > 0) ev.add("$WALLPAPERS.artistic", minOf(0.85f, base + 0.2f * art))
        }

        // 5b. Nature & Scenery, Selfies, Events and Notes from labels (own function: keeps classify small enough to be compiled)
        val photoLike = !isShot && !docLike && letters < 40
        visualRules(ev, p.info?.visual.orEmpty(), photoLike, isShot)
        photoRules(ev, labels, m, path, origin, isShot, photoLike, letters, seen)
        // 6. AI generated: from provenance only, never from looks
        if (origin.isAi) {
            val c = origin.confidence
            ev.add(AI, c, Source.PROVENANCE, reason = origin.status.title)
            val people = labels.keys.count { it in PEOPLE_LABELS } + if ((existing[Category.PEOPLE] ?: 0f) >= 0.6f) 1 else 0
            val artish = labels.keys.any { it in ART_LABELS }
            val square = m.width > 0 && kotlin.math.abs(m.width - m.height) <= m.width * 0.05f
            val sub = when {
                people > 0 && square && maxOf(m.width, m.height) <= 1024 -> "avatars"
                ev[ADS] >= 0.45f -> "promotional"
                artish && (labels.containsKey("illustration") || labels.containsKey("cartoon") || labels.containsKey("comics")) -> "illustrations"
                artish -> "artwork"
                people > 0 -> "portraits"
                labels.keys.any { it in NATURE_LABELS } || (existing[Category.NATURE] ?: 0f) >= 0.6f -> "landscapes"
                else -> "realistic"
            }
            ev.add("$AI.$sub", c * 0.9f, Source.PROVENANCE)
        }

        // 7. the user's own categories
        for (rule in custom) {
            for (kw in rule.keywords) {
                val k = normalise(kw)
                if (k.isEmpty()) continue
                val hit = labels.containsKey(k) || when {
                    k.any { it.code >= 128 } -> norm.contains(k)
                    ' ' in k -> padded.contains(" $k ")
                    else -> k in tokens
                }
                if (hit) ev.add(rule.key, 0.75f, Source.CUSTOM, reason = "“$kw”")
            }
        }

        // 8. a subcategory makes its parent at least as likely
        for ((key, score) in ev.scores.toList()) {
            val parent = SmartCatalog.def(key)?.parentKey ?: continue
            if (score > ev[parent]) {
                ev.scores[parent] = score
                ev.sources[parent] = ev.sources[key] ?: Source.RULES
            }
        }

        /** Keep results at or above KEEP_AT, best first. */
        val hits = ev.scores.filter { it.value >= KEEP_AT }
            .map { SmartHit(it.key, it.value, ev.sources[it.key] ?: Source.RULES) }
            .sortedByDescending { it.confidence }

        /** Main script of the text. */
        val language = TextLanguage.detect(text).firstOrNull()
        /** The most confident subcategory decides the content type. */
        val bestSub = hits.filter { '.' in it.key && it.confidence >= SHOW_AT && !it.key.startsWith("custom") }.maxByOrNull { it.confidence }
        /** Content type text. */
        val contentType = bestSub?.let { contentTypeOf(it.key, isShot) }
        /** Tags saved with the result. */
        val tags = buildList {
            contentType?.let { add(SmartTag(SmartTag.CONTENT_TYPE, it, bestSub.confidence)) }
            TextLanguage.detect(text).forEach { add(SmartTag(SmartTag.LANGUAGE, it.code, 1f)) }
            ev.reasons.forEach { (r, w) -> add(SmartTag(SmartTag.EVIDENCE, r.take(60), w)) }
        }
        return SmartResult(hits, tags, language, contentType)
    }

    /** Words in a file or folder name, with the category they point to and a weight. Matched as whole words. */
    private val NAME_HINTS: List<Triple<List<String>, String, Float>> = listOf(
        Triple(listOf("aadhaar", "aadhar", "adhar", "maadhaar", "e aadhaar", "eaadhaar"), "$PERSONAL.aadhaar", 0.8f),
        Triple(listOf("pan card", "pancard", "e pan", "epan"), "$PERSONAL.pan", 0.8f),
        Triple(listOf("driving licence", "driving license", "drivinglicence", "drivinglicense", "dl front", "dl back"), "$PERSONAL.driving_licence", 0.8f),
        Triple(listOf("voter id", "voterid", "election id", "epic card"), "$PERSONAL.voter_id", 0.8f),
        Triple(listOf("id card", "idcard", "identity card"), "$PERSONAL.id_cards", 0.8f),
        Triple(listOf("digilocker"), PERSONAL, 0.7f),
        Triple(listOf("ticket", "tickets", "eticket", "e ticket", "boarding pass", "boardingpass", "pnr", "ers"), TICKETS, 0.7f),
        Triple(listOf("bill", "bills", "invoice", "invoices", "ebill", "e bill"), BILLS, 0.7f),
        Triple(listOf("receipt", "receipts"), "$DOCUMENTS.receipts", 0.7f),
        Triple(listOf("newspaper", "epaper", "e paper"), NEWS, 0.7f),
    )

    /** Apps often named in screenshot file names ("Screenshot_…_IRCTC.jpg"), with the category they point to. */
    private val APP_HINTS: List<Triple<List<String>, String, Float>> = listOf(
        Triple(listOf("irctc", "irctc rail connect", "ixigo trains", "confirmtkt", "uts", "railyatri", "where is my train"), "$TICKETS.trains", 0.7f),
        Triple(listOf("redbus", "abhibus", "ksrtc", "ente ksrtc", "ksrtc swift", "zingbus", "intrcity"), "$TICKETS.buses", 0.7f),
        Triple(listOf("bookmyshow", "pvr", "pvr inox", "inox", "cinepolis", "paytm insider", "district"), "$TICKETS.movies", 0.65f),
        Triple(listOf("indigo", "air india", "akasa", "akasa air", "spicejet", "vistara", "makemytrip", "goibibo", "cleartrip", "easemytrip", "ixigo"), TICKETS, 0.6f),
        Triple(listOf("kseb", "kseb ltd", "tneb", "bescom", "tata power", "adani electricity", "msedcl"), "$BILLS.electricity", 0.65f),
        Triple(listOf("airtel", "airtel thanks", "myjio", "jio", "vi", "bsnl", "my bsnl", "kerala vision", "asianet broadband", "act fibernet"), "$BILLS.phone", 0.3f),
        Triple(listOf("digilocker", "maadhaar", "mparivahan", "umang", "parivahan", "aadhaar"), PERSONAL, 0.7f),
        Triple(listOf("manorama", "manorama online", "onmanorama", "mathrubhumi", "inshorts", "dailyhunt", "google news", "news", "ndtv",
            "toi", "times of india", "the hindu", "hindustan times", "indian express", "deshabhimani", "madhyamam", "asianet news",
            "news18", "24 news", "reporter", "mediaone", "kairali news", "zee news", "india today", "bbc news", "cnn", "reuters"), "$NEWS.channel", 0.65f),
    )

    /** Anything but letters and digits. */
    private val NOT_WORD_RX = Regex("[^\\p{L}\\p{N}]+")
    /** Anything but letters (drops the date and time in a screenshot's name). */
    private val NOT_LETTER_RX = Regex("[^\\p{L}]+")

    /** Step 3b: categories from a file's name and folder, and from the app named in a screenshot's file name. */
    private fun nameRules(ev: Evidence, name: String, path: String, isShot: Boolean) {
        /** Name and folder as words: "Aadhaar_Card-front.jpg" → " aadhaar card front jpg ". */
        val words = " " + "$path/$name".lowercase().replace(NOT_WORD_RX, " ").trim() + " "
        for ((hints, key, w) in NAME_HINTS) if (hints.any { words.contains(" $it ") }) addWithParent(ev, key, w, "file name")
        if (!isShot) return
        /** The words after "screenshot" and the date in the file name are usually the app: "Screenshot_20261201-101010_IRCTC.jpg". */
        val app = " " + name.substringBeforeLast('.').lowercase().replace(NOT_LETTER_RX, " ").replace("screenshot", " ").trim() + " "
        for ((hints, key, w) in APP_HINTS) if (hints.any { app.contains(" $it ") }) addWithParent(ev, key, w, "screenshot of an app")
    }

    /** An Aadhaar-shaped number: 12 digits in groups of 4, not inside a longer number, first digit 2 to 9. */
    private val AADHAAR_RX = Regex("""(?<![\d-])([2-9]\d{3})[ -](\d{4})[ -](\d{4})(?![\d-])""")
    /** A PAN: 5 letters (the 4th is the holder type), 4 digits, 1 letter, in capitals as printed. */
    private val PAN_RX = Regex("""(?<![A-Za-z0-9])[A-Z]{3}[ABCFGHLJPT][A-Z]\d{4}[A-Z](?![A-Za-z0-9])""")
    /** A passport's machine-readable line: "P<IND...". */
    private val MRZ_RX = Regex("""P<IND[A-Z<]{4,}""")

    /**
     * Step 3c: ID numbers. A product page, phone number or order id can look like one, so a number
     * counts fully only with other ID evidence (an ID word or phrase, or an identity document);
     * alone it adds too little to show. Aadhaar numbers must also pass their Verhoeff check digit.
     */
    private fun idNumberRules(ev: Evidence, text: String, identityDoc: Boolean) {
        /** Other ID evidence already found. */
        val backed = identityDoc || ev[PERSONAL] >= W
        val w = if (backed) 0.9f else 0.3f
        if (AADHAAR_RX.findAll(text).any { verhoeff(it.groupValues.drop(1).joinToString("")) }) {
            ev.add("$PERSONAL.aadhaar", w, reason = "Aadhaar number"); ev.add(PERSONAL, w)
        }
        if (PAN_RX.containsMatchIn(text)) { ev.add("$PERSONAL.pan", w, reason = "PAN number"); ev.add(PERSONAL, w) }
        if (MRZ_RX.containsMatchIn(text.replace(" ", ""))) { ev.add("$PERSONAL.passport", w, reason = "passport code line"); ev.add(PERSONAL, w) }
    }

    /** Verhoeff check-digit test, used by Aadhaar numbers (1 random 12-digit number in 10 passes). */
    fun verhoeff(digits: String): Boolean {
        var c = 0
        digits.reversed().forEachIndexed { i, ch -> c = VD[c][VP[i % 8][ch - '0']] }
        return c == 0
    }
    /** Verhoeff multiplication table. */
    private val VD = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), intArrayOf(1, 2, 3, 4, 0, 6, 7, 8, 9, 5), intArrayOf(2, 3, 4, 0, 1, 7, 8, 9, 5, 6),
        intArrayOf(3, 4, 0, 1, 2, 8, 9, 5, 6, 7), intArrayOf(4, 0, 1, 2, 3, 9, 5, 6, 7, 8), intArrayOf(5, 9, 8, 7, 6, 0, 4, 3, 2, 1),
        intArrayOf(6, 5, 9, 8, 7, 1, 0, 4, 3, 2), intArrayOf(7, 6, 5, 9, 8, 2, 1, 0, 4, 3), intArrayOf(8, 7, 6, 5, 9, 3, 2, 1, 0, 4),
        intArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0),
    )
    /** Verhoeff permutation table. */
    private val VP = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), intArrayOf(1, 5, 7, 6, 2, 8, 3, 0, 9, 4), intArrayOf(5, 8, 0, 3, 7, 9, 6, 1, 4, 2),
        intArrayOf(8, 9, 1, 6, 0, 4, 3, 5, 2, 7), intArrayOf(9, 4, 5, 3, 1, 2, 7, 6, 8, 0), intArrayOf(4, 2, 8, 6, 5, 7, 3, 9, 0, 1),
        intArrayOf(2, 7, 9, 3, 8, 0, 6, 4, 1, 5), intArrayOf(7, 0, 4, 6, 9, 1, 3, 2, 5, 8),
    )

    /** Text categories that make a picture "something", so the organiser's generic guesses (document, meme) step back. */
    private val TEXT_TOPICS = listOf(NEWS, FESTIVALS, RELIGIOUS, POLITICS, EVENTS, FOOD, EDUCATION, FINANCE, SPORTS, TECH, ADS, TRAVEL, "$FORWARDS.wishes")

    /** True if [ev] shows one of [topics] or a subcategory of one. */
    private fun shows(ev: Evidence, topics: List<String>) =
        ev.scores.any { (k, v) -> v >= SHOW_AT && topics.any { k == it || k.startsWith("$it.") } }

    /**
     * Step 3: what the existing organiser found. Its broad guesses are only used where they mean
     * something: "document" for paper (a known document type, paper-like labels, or a photo with no
     * clearer topic), never for screenshots or forwards; "meme-like" only when the text says nothing
     * clearer (a good-morning wish or a poster isn't a meme); "travel" and "receipt" from a screenshot
     * only through the text rules.
     */
    private fun legacyRules(ev: Evidence, existing: Map<Category, Float>, docType: DocType?, isShot: Boolean, labels: Map<String, Float>, seen: Boolean) {
        /** The text already names a topic (then it isn't "just a meme"), or a meme (then it isn't "a document"). */
        val topical = shows(ev, TEXT_TOPICS)
        val named = topical || shows(ev, listOf(MEMES))
        /** Saved from a chat or social app: a forward, not a paper document, unless the text says so. */
        val social = existing.containsKey(Category.SOCIAL)
        /** Known paper document types. */
        val paper = docType != null && docType != DocType.GENERAL
        // Leaves, wet leaves and green scenery get "fruit" / "vegetable" / "drink" labels; scenery wins unless a dish is seen.
        val scenery = labels.any { (l, c) -> c >= 0.6f && l in SCENERY }
        // A weak "Food" label (wet leaves on a poster get "Food 55%", "Vegetable 54%") isn't a dish.
        val dish = labels.any { (l, c) -> c >= 0.6f && l in DISH_LABELS }
        // The old food and travel guesses come from ML Kit labels; the picture model replaces them once it has looked.
        if (!seen && (!scenery || dish)) existing[Category.FOOD]?.let { ev.add(FOOD, it * 0.95f, reason = "food photo") }
        if (!seen && !isShot) existing[Category.TRAVEL]?.let { ev.add(TRAVEL, it * 0.9f, reason = "travel photo") }
        // A caption over a scenery photo is a poster, not a meme.
        // On its own (a caption on a shared picture) it is a hint, not a meme; meme words or labels make it one.
        if (!topical && !scenery) existing[Category.MEMES]?.let { ev.add(MEMES, it * 0.75f, reason = "meme-like") }
        existing[Category.SOCIAL]?.let { ev.add(SOCIAL, it, reason = "social app folder") }
        val docLabel = labels.keys.any { it in DOC_LABELS }
        if (!isShot && (paper || docLabel || (!named && !social))) existing[Category.DOCUMENTS]?.let { ev.add(DOCUMENTS, it, reason = "document") }
        if (!isShot || docType?.isReceiptLike == true) existing[Category.RECEIPTS]?.let { ev.add("$DOCUMENTS.receipts", it, reason = "receipt") }
        // Bills, tickets and IDs have their own categories; a screenshot of one isn't also a "document".
        val doc = !isShot
        when (docType) {
            DocType.RECEIPT -> ev.add("$DOCUMENTS.receipts", 0.85f)
            DocType.INVOICE -> { if (doc) ev.add("$DOCUMENTS.invoices", 0.85f); ev.add("$BILLS.invoices", 0.85f, reason = "invoice") }
            DocType.BILL -> { if (doc) ev.add("$DOCUMENTS.bills", 0.85f); ev.add(BILLS, 0.85f, reason = "bill") }
            DocType.TICKET -> { if (doc) ev.add("$DOCUMENTS.tickets", 0.85f); ev.add(TICKETS, 0.85f, reason = "ticket") }
            DocType.IDENTITY -> { if (doc) ev.add("$DOCUMENTS.identity", 0.8f); ev.add(PERSONAL, 0.8f, reason = "identity document") }
            DocType.GENERAL, null -> {}
        }
    }

    /** Labels that mean food on a plate or in a pack, not just something green. */
    private val DISH_LABELS = setOf("food", "cuisine", "dish", "meal", "dessert", "cake", "pizza", "bread", "baked goods", "fast food",
        "sushi", "noodle", "pasta", "sandwich", "salad", "soup", "cookie", "chocolate", "cheeseburger", "hot dog", "bento", "tableware", "cutlery")

    /** Labels of paper documents. */
    private val DOC_LABELS = setOf("paper", "receipt", "menu", "document", "newspaper", "passport")

    /** Adds evidence to [key] and to its parent category, so the sub-type rules of step 4 keep it. */
    private fun addWithParent(ev: Evidence, key: String, w: Float, reason: String) {
        ev.add(key, w, reason = reason)
        SmartCatalog.def(key)?.parentKey?.let { ev.add(it, w) }
    }

    /** Step 4 for Bills, Medical, Tickets, QR, Warranty and Memes & Forwards. */
    private fun documentAndForwardRules(
        ev: Evidence, text: String, tokens: Set<String>, path: String, letters: Int, origin: OriginResult, existing: Map<Category, Float>,
    ) {
        // Bills, Medical, Tickets, QR, Warranty: a sub-type word alone ("airtel", "train", "upi") needs a word
        // of the category itself; strong phrases stay.
        for (parent in listOf(BILLS, MEDICAL, TICKETS, QR, WARRANTY)) {
            val need = if (parent == MEDICAL) 0.35f else 0.45f
            // A QR sub-type always needs a QR word: "Google Pay" on a payment screen isn't a QR code.
            if (ev[parent] < need) SmartCatalog.subsOf(parent).forEach { if (parent == QR || ev[it.key] < LIKELY) ev.scores.remove(it.key) }
        }
        if (ev[MEDICAL] >= SHOW_AT && ev[BILLS] >= 0.45f) ev.add("$MEDICAL.hospital_bills", minOf(ev[MEDICAL], ev[BILLS] + 0.15f))
        // A UPI id next to "scan" or "QR" is a UPI QR code (a payment screenshot only shows the id).
        if (UPI_ID_RX.containsMatchIn(text) && (tokens.contains("scan") || tokens.contains("qr"))) ev.add("$QR.upi", 0.8f, reason = "UPI id + scan")
        // Memes & Forwards: memes, WhatsApp images with text, forwarded messages, good-morning wishes, festival greetings.
        val meme = maxOf(ev["$MEMES.funny"], ev["$MEMES.jokes"], ev["$MEMES.viral"], ev["$MEMES.comedy_posters"], ev[MEMES])
        if (meme >= SHOW_AT) ev.add("$FORWARDS.memes", meme)
        if (path.contains("whatsapp") && !path.contains("status") && letters >= 15 && origin.type != OriginType.CAMERA) ev.add("$FORWARDS.whatsapp", 0.65f, reason = "WhatsApp image with text")
        val festival = SmartCatalog.subsOf(FESTIVALS).maxOfOrNull { ev[it.key] } ?: 0f
        if (festival >= SHOW_AT && letters >= 5 && origin.type != OriginType.CAMERA) ev.add("$FORWARDS.wishes", festival * 0.85f)
    }

    /**
     * "Smart sorting": what the optional picture model saw (VisualSort). A strong match on a
     * photo with little text counts on its own; a weaker one, or any match on a screenshot or a
     * picture full of text, is a hint that needs a second sign. Pictures that always carry text
     * (memes, documents, greeting cards, ID cards) only need not to be a screenshot.
     */
    private fun visualRules(ev: Evidence, visual: List<Pair<String, Float>>, photoLike: Boolean, isShot: Boolean) {
        // The photo's subject (dogs, cars...) counts for its new category; dropped when saving if there is no such category.
        if (!isShot) VisualSort.subject(visual)?.let { (s, share) -> ev.add(NewCategories.PREFIX + s, share, reason = "looks like: ${s.replace('_', ' ')}") }
        val (group, share) = VisualSort.best(visual) ?: return
        val key = VISUAL_KEYS[group] ?: return
        if (share < VISUAL_HINT) return
        val looks = if (group in VISUAL_WITH_TEXT) !isShot else photoLike
        val strong = looks && share >= VISUAL_STRONG && group !in VISUAL_HINT_ONLY
        ev.add(key, if (strong) VISUAL_W else W, reason = "looks like: ${group.replace('_', ' ')}")
        if (strong && key == FOOD) ev.add("$FOOD.photos", VISUAL_W)
    }

    /** Categories decided by how a picture looks, not by its words, once the picture model is sure it is a plain photo. */
    private val PICTURE_TOPS = setOf(FOOD, NATURE, SPORTS, RELIGIOUS, EVENTS, TRAVEL, TECH, SELFIES, WALLPAPERS)
    /** The text rules for everything else (bills, IDs, tickets, documents, medical, news...). */
    private val TERMS_TEXT_ONLY by lazy { TERMS.filterKeys { it.substringBefore('.') !in PICTURE_TOPS } }

    /** Picture-model groups and the category each points to (the "other" group points nowhere). */
    private val VISUAL_KEYS = mapOf(
        "food" to FOOD, "nature" to NATURE, "sports" to SPORTS, "religious" to RELIGIOUS, "events" to EVENTS,
        "travel" to TRAVEL, "notes" to NOTES, "bills" to "$DOCUMENTS.receipts",
        "tech" to "$TECH.gadgets", "memes" to MEMES, "selfies" to SELFIES, "qr_codes" to "$QR.barcodes",
        "documents" to DOCUMENTS, "charts" to "$EDUCATION.infographics", "festivals" to FESTIVALS,
        "wishes" to "$FORWARDS.wishes", "wallpapers" to "$WALLPAPERS.mobile", "news" to NEWS,
        "id_cards" to PERSONAL, "medical" to MEDICAL,
    )
    /** Groups whose pictures carry text by nature: a strong match counts on any picture but a screenshot. */
    private val VISUAL_WITH_TEXT = setOf("memes", "documents", "charts", "festivals", "wishes", "news", "id_cards", "medical", "qr_codes")
    /** Top-level categories the picture model decides once it has looked at a photo (no ML Kit label rules for them). */
    private val VISUAL_COVERED = setOf(FOOD, NATURE, SPORTS, RELIGIOUS, EVENTS, TRAVEL)
    /** The label rules still used after the picture model has looked (gadgets, QR codes, boards, documents, maps...). */
    private val LABELS_UNCOVERED by lazy { LABELS.filterKeys { it.substringBefore('.') !in VISUAL_COVERED || it == "$TRAVEL.maps" } }
    /**
     * Groups that are only ever a hint: paper and boards are better told apart by their text, selfies
     * by the front camera (the model mixes them up with other photos of people), charts and news by
     * their topic, and ID cards by their words (a bank or membership card looks the same).
     */
    private val VISUAL_HINT_ONLY = setOf("notes", "bills", "selfies", "charts", "news", "id_cards")
    /** Picture-model share for a hint (94% right on the test photos, docs/VISUAL_SORT.md). */
    private const val VISUAL_HINT = 0.5f
    /** Share that counts on its own (99% right on the test photos). */
    private const val VISUAL_STRONG = 0.7f
    /** Weight of a strong picture-model match: shown on its own (above SHOW_AT). */
    private const val VISUAL_W = 0.7f

    /** Nature & Scenery, Selfies and Events from labels on photos with little text; Notes from labels. [seen]: the picture model has looked. */
    private fun photoRules(
        ev: Evidence, labels: Map<String, Float>, m: com.promptphotos.app.domain.MediaItem, path: String, origin: OriginResult,
        isShot: Boolean, photoLike: Boolean, letters: Int, seen: Boolean,
    ) {
        if (photoLike) {
            // Scenery and event labels are skipped once the picture model has looked (it decides those).
            if (!seen) for ((label, conf) in labels) SCENERY[label]?.let { (w, sub) ->
                ev.add(NATURE, conf * w, reason = "label: $label"); ev.add("$NATURE.$sub", conf * w)
            }
            // A sub-type needs the category first.
            if (ev[NATURE] < SHOW_AT) SmartCatalog.subsOf(NATURE).forEach { ev.scores.remove(it.key) }

            labels["selfie"]?.let { ev.add(SELFIES, it * 0.9f, reason = "label: selfie") }
            if (origin.evidence.contains(OriginAnalyser.FRONT_CAMERA)) ev.add(SELFIES, 0.9f, reason = "front camera")
            if (m.name.contains("selfie", true) || path.contains("selfie")) ev.add(SELFIES, 0.8f, reason = "named selfie")

            if (!seen) for ((label, conf) in labels) EVENT_LABELS[label]?.let { (w, sub) ->
                ev.add(EVENTS, conf * w, reason = "label: $label"); if (sub != null) ev.add("$EVENTS.$sub", conf * w)
            }
            if (ev[EVENTS] < SHOW_AT) listOf("birthdays", "festivals", "parties").forEach { ev.scores.remove("$EVENTS.$it") }
        } else listOf("birthdays", "festivals", "parties").forEach { ev.scores.remove("$EVENTS.$it") }

        // 5c. Notes & Whiteboards: handwriting and boards from labels; slides are camera photos of a wide screen with text
        if (!isShot) {
            val wide = m.width > 0 && m.width >= m.height * 1.25f
            if (origin.type == OriginType.CAMERA && wide && letters >= 40 && labels.keys.any { it in SCREEN_LABELS }) ev.add("$NOTES.slides", 0.65f, reason = "photo of a screen")
        } else listOf("handwritten", "whiteboards", "slides").forEach { ev.scores.remove("$NOTES.$it") }
    }

    /** A short "what is this" label, e.g. "Political poster". */
    fun contentTypeOf(subKey: String, screenshot: Boolean): String {
        /** Content types with a better wording than the subcategory name. */
        val special = mapOf(
            "$POLITICS.campaign_posters" to "Political poster", "$POLITICS.ads" to "Political advertisement",
            "$POLITICS.news" to "Political news graphic", "$POLITICS.quotes" to "Political quotation",
            "$NEWS.posters" to "News poster", "$MEMES.movie_posters" to "Movie poster", "$FOOD.recipes" to "Recipe poster",
            "$TRAVEL.posters" to "Travel poster", "$RELIGIOUS.posters" to "Religious poster",
            "$BILLS.electricity" to "Electricity bill", "$BILLS.phone" to "Phone bill", "$BILLS.gas" to "Gas bill",
            "$BILLS.water" to "Water bill", "$BILLS.invoices" to "Invoice", "$MEDICAL.prescriptions" to "Prescription",
            "$MEDICAL.lab_reports" to "Lab report", "$MEDICAL.hospital_bills" to "Hospital bill",
            "$TICKETS.flights" to "Flight ticket", "$TICKETS.trains" to "Train ticket", "$TICKETS.buses" to "Bus ticket",
            "$TICKETS.movies" to "Movie ticket", "$TICKETS.events" to "Event ticket", "$QR.upi" to "UPI QR code",
            "$QR.wifi" to "Wi-Fi QR code", "$QR.coupons" to "Coupon", "$QR.barcodes" to "Barcode",
            "$NOTES.handwritten" to "Handwritten note", "$NOTES.whiteboards" to "Whiteboard", "$NOTES.slides" to "Slide",
            "$WARRANTY.cards" to "Warranty card", "$WARRANTY.manuals" to "Manual", "$EVENTS.invitations" to "Invitation",
            "$FORWARDS.wishes" to "Wishes forward", "$FORWARDS.whatsapp" to "WhatsApp forward", "$FORWARDS.memes" to "Meme",
        )
        special[subKey]?.let { return it }
        /** Default: the subcategory's name. */
        val name = SmartCatalog.def(subKey)?.name ?: return "Image"
        /** Festival subcategories become "... greeting". */
        val festival = subKey.startsWith("$FESTIVALS.")
        return when {
            festival && !subKey.endsWith("birthday") && !subKey.endsWith("anniversary") -> "$name greeting"
            screenshot && !name.contains("screenshot", true) -> "$name (screenshot)"
            else -> name
        }
    }

    /** See [TextNorm.normalise]. */
    fun normalise(s: String): String = TextNorm.normalise(s)
}

/** Text clean-up shared by the rules and their terms. Its own object so it is ready before the term tables are built. */
object TextNorm {
    /** Lower case, punctuation turned into single spaces; keeps letters of every script with their vowel signs, digits, % ₹ &. */
    fun normalise(s: String): String {
        /** Output. */
        val sb = StringBuilder(s.length)
        /** True after a space (collapses runs of punctuation). */
        var space = true
        for (ch in java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFC)) {
            // Joiners are dropped and atomic chillu letters spelt out, so old and new Malayalam encodings match.
            if (ch == ZWNJ || ch == ZWJ) continue
            // Nuktas are dropped, so "ख़बर" and "खबर" (both seen in print and in OCR) match.
            if (ch in NUKTAS) continue
            val chillu = CHILLU[ch]
            if (chillu != null) { sb.append(chillu); space = false; continue }
            val keep = ch.isLetterOrDigit() || ch == '%' || ch == '₹' || ch == '&' ||
                Character.getType(ch).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() }
            if (keep) { sb.append(ch); space = false }
            else if (!space) { sb.append(' '); space = true }
        }
        return sb.toString().trim()
    }

    /** Nukta signs of Devanagari, Bengali, Gurmukhi, Gujarati and Odia. */
    private const val NUKTAS = "\u093C\u09BC\u0A3C\u0ABC\u0B3C"
    /** Zero-width non-joiner. */
    private const val ZWNJ = '\u200C'
    /** Zero-width joiner. */
    private const val ZWJ = '\u200D'
    /** Malayalam virama (vowel killer). */
    private const val VIRAMA = "\u0D4D"
    /** Atomic chillu letters spelt out as consonant + virama. */
    private val CHILLU: Map<Char, String> = mapOf(
        '\u0D7A' to "\u0D23$VIRAMA", '\u0D7B' to "\u0D28$VIRAMA", '\u0D7C' to "\u0D30$VIRAMA",
        '\u0D7D' to "\u0D32$VIRAMA", '\u0D7E' to "\u0D33$VIRAMA", '\u0D7F' to "\u0D15$VIRAMA",
    )
}
