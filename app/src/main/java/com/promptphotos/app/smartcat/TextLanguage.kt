/*
  FILE OVERVIEW
  Smart Categories: detects the script of text (Malayalam, Devanagari, Tamil, Telugu, Kannada, Bengali, Gujarati,
  Gurmukhi, Odia, Arabic, Latin) from
  Unicode blocks, for the "Text language" fact and the language tag.
*/

package com.promptphotos.app.smartcat

/** The writing system of text found in an image. Detected from Unicode blocks, so it is exact for the text it sees. */
enum class TextLanguage(val code: String, val title: String) {
    MALAYALAM("ml", "Malayalam"),
    HINDI("hi", "Hindi / Devanagari"),
    TAMIL("ta", "Tamil"),
    TELUGU("te", "Telugu"),
    KANNADA("kn", "Kannada"),
    BENGALI("bn", "Bengali / Assamese"),
    GUJARATI("gu", "Gujarati"),
    PUNJABI("pa", "Punjabi / Gurmukhi"),
    ODIA("or", "Odia"),
    ARABIC("ar", "Arabic / Urdu"),
    ENGLISH("en", "English / Latin script");

    /** Helpers. */
    companion object {
        /** Look-up from the saved code. */
        fun of(code: String?) = entries.firstOrNull { it.code == code }

        /**
         * The main scripts in [text], most letters first. A script needs at least [MIN_LETTERS]
         * letters to count, so a stray symbol doesn't make a poster "Arabic".
         */
        fun detect(text: String): List<TextLanguage> {
            val n = IntArray(entries.size)
            for (ch in text) {
                val c = ch.code
                val lang = when (c) {
                    in 0x0D00..0x0D7F -> MALAYALAM
                    in 0x0900..0x097F -> HINDI
                    in 0x0B80..0x0BFF -> TAMIL
                    in 0x0C00..0x0C7F -> TELUGU
                    in 0x0C80..0x0CFF -> KANNADA
                    in 0x0980..0x09FF -> BENGALI
                    in 0x0A80..0x0AFF -> GUJARATI
                    in 0x0A00..0x0A7F -> PUNJABI
                    in 0x0B00..0x0B7F -> ODIA
                    in 0x0600..0x06FF, in 0x0750..0x077F -> ARABIC
                    in 'a'.code..'z'.code, in 'A'.code..'Z'.code -> ENGLISH
                    else -> null
                } ?: continue
                n[lang.ordinal]++
            }
            return entries.filter { n[it.ordinal] >= MIN_LETTERS }.sortedByDescending { n[it.ordinal] }
        }

        /** Letters a script needs to count. */
        const val MIN_LETTERS = 4
    }
}
