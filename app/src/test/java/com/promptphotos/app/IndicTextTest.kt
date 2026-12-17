/*
  FILE OVERVIEW
  Unit tests for IndicText: the language list, pinned packs and the filter that keeps only
  Indian-script words from a language pack's output.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.smartcat.TextLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Indian-language reading: packs and clean-up. */
class IndicTextTest {
    // Test: Every pack has a size and a SHA-256, and its download is pinned to one commit.
    @Test fun packsArePinnedAndChecked() {
        assertEquals(12, IndicText.PACKS.size)
        for (p in IndicText.PACKS) {
            assertTrue(p.code, p.bytes > 0)
            assertTrue(p.code, Regex("[0-9a-f]{64}").matches(p.sha256))
            assertTrue(IndicText.url(p.code).startsWith("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/${IndicText.TESSDATA_COMMIT}/"))
        }
        // Hindi and Marathi are optional packs too.
        assertTrue(IndicText.PACKS.take(2).map { it.code } == listOf("hin", "mar"))
    }

    // Test: Only words with an Indian-script letter are kept from a pack's output.
    @Test fun keepsOnlyIndianScriptWords() {
        assertEquals("വില കൂട്ടില്ല\nമിൽമ", IndicText.keepIndic("വില കൂട്ടില്ല ...\nmanoramanews.com 04 DEC\nമിൽമ Milma"))
        assertEquals("", IndicText.keepIndic("Hello 123"))
    }

    // Test: The English text comes first; extra readers add only their Indian-script lines.
    @Test fun mergeKeepsEnglishAndAddsIndianLines() {
        assertEquals("manoramanews.com\nசெய்தி", IndicText.merge("manoramanews.com", "செய்தி abc"))
        assertEquals("only english", IndicText.merge("only english", "garbage"))
    }

    // Test: The new scripts are detected for the language tag.
    @Test fun detectsTheNewScripts() {
        assertEquals(TextLanguage.TELUGU, TextLanguage.detect("బ్రేకింగ్ న్యూస్").first())
        assertEquals(TextLanguage.KANNADA, TextLanguage.detect("ಬ್ರೇಕಿಂಗ್ ನ್ಯೂಸ್").first())
        assertEquals(TextLanguage.BENGALI, TextLanguage.detect("ব্রেকিং নিউজ").first())
        assertEquals(TextLanguage.GUJARATI, TextLanguage.detect("બ્રેકિંગ ન્યૂઝ").first())
        assertEquals(TextLanguage.PUNJABI, TextLanguage.detect("ਬ੍ਰੇਕਿੰਗ ਨਿਊਜ਼").first())
        assertEquals(TextLanguage.ODIA, TextLanguage.detect("ବ୍ରେକିଂ ନ୍ୟୁଜ୍").first())
    }
}
