/*
  FILE OVERVIEW
  Indian-language text reading: the languages the app can read beyond English (each a Tesseract
  language pack, downloaded only when the user turns it on), the pinned download of each pack with its SHA-256, and the filter that keeps only the words in
  Indian scripts from a pack's output. Pure Kotlin, so it is unit-tested on the JVM.
*/

package com.promptphotos.app.domain

/** A language the app can read text in, besides English. */
data class TextLang(
    /** Tesseract language code and file name ("mal" → mal.traineddata). */
    val code: String,
    /** Shown in Settings. */
    val title: String,
    /** Pack size in bytes. */
    val bytes: Long,
    /** SHA-256 of the pack, checked after download. */
    val sha256: String,
)

/** The languages, their packs and the clean-up of what the packs read. */
object IndicText {
    /**
     * tessdata_fast commit the packs are downloaded from. Pinned, with each file's SHA-256 below,
     * so a changed or tampered file is refused.
     */
    const val TESSDATA_COMMIT = "87416418657359cb625c412a48b6e1d6d41c29bd"

    /** Where a pack is downloaded from. */
    fun url(code: String) = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$TESSDATA_COMMIT/$code.traineddata"

    /** Every language pack, in the order shown in Settings. */
    val PACKS: List<TextLang> = listOf(
        TextLang("hin", "Hindi", 1_122_751, "4c73ffc59d497c186b19d1e90f5d721d678ea6b2e277b719bee4e2af12271825"),
        TextLang("mar", "Marathi", 2_118_233, "0ba3f2d116972e72fe9e176bc84c38e81dfb6670f4ed1f7f6c8e16a27da7cb61"),
        TextLang("mal", "Malayalam", 5_275_996, "bd05cbf1b197e7810d2903419aedb06f9ef77bfedf50b358673c1d18d707cdb4"),
        TextLang("tam", "Tamil", 3_237_963, "d02fbec24be4b07e32e80d0ccfc3b6b67a3c5d61c9d0a7c8532677990912c6ec"),
        TextLang("tel", "Telugu", 2_769_654, "d10691fddd5b67802e1c12800ebb321d3b8bcd8d24a2ac3ff206f93188c04ab5"),
        TextLang("kan", "Kannada", 3_608_331, "bd31e6b6ae93271e3bcf5383d306d8eefbb91542937cd6d735a5930c970e61d8"),
        TextLang("ben", "Bengali", 855_841, "31163084c279aaebd376216f0c3d5c17ad4b5fee8db49dae79c20000b5de5964"),
        TextLang("asm", "Assamese", 2_045_427, "299c7f6135ac72ca4820d4c39e3cf65b32b24127fc78c4938d11153adbb9fa77"),
        TextLang("guj", "Gujarati", 1_418_394, "fa69658614b4946a9afae8853d67e0689838803dfa3d12c2e35ec53ee6f8df34"),
        TextLang("pan", "Punjabi", 497_721, "1ec0907fc3534065ea9ae190c6bb7ec9e5c74fd9d2fa996aaec7407f11ad8131"),
        TextLang("ori", "Odia", 1_480_066, "36f3135e61d501a3acfad41f5fe60b8e791274fff4c5375c969fdcca980cdbac"),
        TextLang("urd", "Urdu", 1_398_718, "62e8250ce2a994106e313a82e26a516a39e2cf159d0ce3c5b5008387fd0d555f"),
    )

    /** Look-up by code. */
    fun of(code: String): TextLang? = PACKS.firstOrNull { it.code == code }

    /** Size as shown in Settings: "5.3 MB". */
    fun sizeLabel(bytes: Long): String = String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)

    /** True for a letter of an Indian script (Devanagari to Malayalam) or Arabic / Urdu. */
    // 0x0900..0x0DFF: Devanagari, Bengali, Gurmukhi, Gujarati, Odia, Tamil, Telugu, Kannada, Malayalam.
    // 0x0600..0x06FF and 0x0750..0x077F: Arabic and its supplement (Urdu).
    fun isIndic(ch: Char): Boolean = ch.code in 0x0900..0x0DFF || ch.code in 0x0600..0x06FF || ch.code in 0x0750..0x077F

    /**
     * Keeps only the words with an Indian-script letter, line by line. A pack reads English
     * and numbers badly (the English reader already has those), so its Latin guesses are dropped.
     */
    fun keepIndic(text: String): String =
        text.lines().map { line -> line.split(' ', '\t').filter { w -> w.any(::isIndic) }.joinToString(" ") }
            .filter { it.isNotBlank() }.joinToString("\n")

    /** ML Kit reads clear English lines with a confidence above this; Indian-script lines it can't read score lower. */
    const val CLEAR_LATIN = 0.7f

    /**
     * True if the language packs (Tesseract, the slowest step of the scan by far) are worth running on a
     * picture, from ML Kit's lines and confidences: only when some line is not clear English, which is how
     * ML Kit's Latin reader sees Malayalam, Hindi and other Indian scripts. No text at all, or only clear
     * English (bills, tickets, chats in English), skips them.
     */
    fun worthPackRead(lines: List<Pair<String, Float>>): Boolean =
        // A line with at least two letters or digits that ML Kit isn't sure of.
        lines.any { (text, confidence) -> text.count { it.isLetterOrDigit() } >= 2 && confidence < CLEAR_LATIN }

    /**
     * The English reader's text with the extra lines from the other readers added below it. Only
     * Indian-script words of each extra reader are kept (keepIndic), and empty parts are dropped.
     */
    fun merge(latin: String, vararg extra: String): String =
        (listOf(latin) + extra.map(::keepIndic)).filter { it.isNotBlank() }.joinToString("\n")
}
