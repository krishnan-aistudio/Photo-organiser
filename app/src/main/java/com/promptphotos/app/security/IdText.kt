/*
  FILE OVERVIEW
  Finds identity numbers (Aadhaar, Aadhaar VID, PAN, passport, voter ID, driving licence) in text
  read from a photo, and masks them so only the last 4 characters show. Text that holds one is
  kept encrypted on the phone (TextVault) and shown in full only after the user unlocks it
  (IdUnlock). Pure Kotlin, so it is unit-tested on the JVM.
*/

package com.promptphotos.app.security

/** Identity-number detection and masking. */
object IdText {
    /** Regex option: ignore case. */
    private val I = setOf(RegexOption.IGNORE_CASE)

    /** Words that say the text is from an ID document; they turn on the looser number patterns. */
    private val KEYWORDS = Regex(
        "aadhaar|aadhar|uidai|unique identification|income tax department|permanent account number|" +
            "passport|republic of india|election commission|elector|voter|driving licen[cs]e|transport department",
        I,
    )

    /** Patterns that are ID numbers wherever they appear. Longest first, so a VID isn't read as an Aadhaar number. */
    private val ALWAYS = listOf(
        Regex("""\b\d{4}[ -]\d{4}[ -]\d{4}[ -]\d{4}\b"""), // Aadhaar Virtual ID
        Regex("""\b\d{4}[ -]\d{4}[ -]\d{4}\b"""), // Aadhaar, printed in groups of 4
        Regex("""\b[A-Z]{5}\d{4}[A-Z]\b""", I), // PAN
    )

    /** Patterns that are ID numbers only on a page that also has an ID keyword. */
    private val WITH_KEYWORD = listOf(
        Regex("""\b[A-Z]{2}[ -]?\d{2}[ -]?(?:19|20)\d{2}[ -]?\d{7}\b""", I), // driving licence
        Regex("""\b\d{12}\b"""), // Aadhaar without spaces
        Regex("""\b[A-Z]{3}\d{7}\b""", I), // voter ID (EPIC)
        Regex("""\b[A-Z]\d{7}\b""", I), // passport
    )

    /**
     * The patterns to use on [text]. The looser ones (bare 12 digits, passport, voter ID, licence)
     * would match ordinary numbers, so they are used only when the page also has an ID keyword.
     */
    private fun patterns(text: String): List<Regex> =
        if (KEYWORDS.containsMatchIn(text)) ALWAYS + WITH_KEYWORD else ALWAYS

    /** True if [text] holds at least one identity number. */
    fun isSensitive(text: String): Boolean =
        text.isNotBlank() && patterns(text).any { it.containsMatchIn(text) }

    /** [text] with every identity number masked: "1234 5678 9012" becomes "XXXX XXXX 9012". */
    fun mask(text: String): String {
        if (text.isBlank()) return text
        var out = text
        // Longest patterns first, so a Virtual ID is masked as a whole and not as an Aadhaar number plus 4 digits.
        for (rx in patterns(text)) out = rx.replace(out) { maskOne(it.value) }
        return out
    }

    /** Masks every letter and digit except the last 4, keeping spaces and dashes. */
    private fun maskOne(s: String): String {
        val total = s.count { it.isLetterOrDigit() } // characters that count
        var seen = 0 // how many of them we've passed
        return buildString {
            for (c in s) {
                if (c.isLetterOrDigit()) {
                    seen++
                    append(if (seen > total - 4) c else 'X')
                } else append(c)
            }
        }
    }
}
