package com.promptphotos.app

import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.smartcat.CustomRule
import com.promptphotos.app.smartcat.ExifFacts
import com.promptphotos.app.smartcat.OriginAnalyser
import com.promptphotos.app.smartcat.OriginResult
import com.promptphotos.app.smartcat.OriginType
import com.promptphotos.app.smartcat.ProvenanceSignals
import com.promptphotos.app.smartcat.ProvenanceStatus
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartClassifier
import com.promptphotos.app.smartcat.SmartMembership
import com.promptphotos.app.smartcat.SmartResult
import com.promptphotos.app.smartcat.SmartTag
import com.promptphotos.app.smartcat.Source
import com.promptphotos.app.smartcat.StoredHit
import com.promptphotos.app.smartcat.TextLanguage
import com.promptphotos.app.smartcat.TextNorm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCategoriesTest {
    private fun photo(
        text: String = "", labels: List<Pair<String, Float>> = emptyList(), path: String = "DCIM/Camera/", name: String = "IMG_1.jpg",
        w: Int = 1080, h: Int = 1350,
    ): Photo {
        val m = MediaItem(1, "content://media/external/images/media/1", name, path, path.trimEnd('/').substringAfterLast('/'), 1L, "image/jpeg", w, h, 1000)
        return Photo(m, IndexInfo(labels, text, 1L, 0L, 500.0))
    }

    private fun shown(r: SmartResult) = SmartMembership.effective(r.hits.map { StoredHit(it.key, it.confidence, it.source) })

    private val confirmedAi = OriginResult(OriginType.AI_GENERATED, ProvenanceStatus.CONFIRMED_AI, 0.97f, listOf("IPTC"))

    // ------------------------------------------------------------------ catalog

    @Test fun catalogHasSixteenCategoriesWithUniqueKeysAndRealParents() {
        assertEquals(16, SmartCatalog.TOP.size)
        val keys = SmartCatalog.ALL.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        SmartCatalog.SUBS.forEach { s ->
            assertNotNull("parent of ${s.key}", SmartCatalog.def(s.parentKey!!))
            assertTrue(s.key.startsWith(s.parentKey + "."))
        }
        assertTrue(SmartCatalog.TOP.all { it.icon.isNotBlank() })
    }

    @Test fun everyKeyTheRulesCanProduceIsInTheCatalog() {
        val inputs = listOf(
            photo("Vote for LDF candidate. Vijayippikkuka! Election 2026 \"Kerala will win\" scheme pension rally news"),
            photo("Happy Onam! Merry Christmas Eid Mubarak Happy Diwali Happy New Year Happy Birthday Happy Anniversary"),
            photo("Mega sale 50% off buy now amazon showroom grand opening"),
            photo("Did you know? Physics chapter notes step 1 how to tutorial machine learning artificial intelligence"),
            photo("Jesus amen praise the lord. Allah insha allah. Krishna temple pooja utsavam"),
            photo("Nifty 50 zerodha intraday order executed mutual funds account balance never share otp"),
            photo("Kerala Blasters vs Bengaluru match day playing xi cricket won by 5 wickets man of the match"),
            photo("Recipe ingredients tbsp menu card how to make biriyani method of preparation"),
            photo("Tour package 3N 4D per person Munnar hotel resort fort beach google maps"),
            photo("This is to certify that boarding pass PNR"),
            photo("Forwarded many times liked by instagram facebook"),
            photo("", listOf("Sky" to 0.9f, "Pattern" to 0.9f), path = "Pictures/Wallpapers/", w = 1080, h = 2400),
        )
        val known = SmartCatalog.ALL.map { it.key }.toSet()
        for (p in inputs) {
            val r = SmartClassifier.classify(p, confirmedAi)
            r.hits.forEach { assertTrue("unknown key ${it.key}", it.key in known) }
        }
    }

    // ------------------------------------------------------------------ the example from the brief

    @Test fun aiGeneratedMalayalamPoliticalPosterGetsAllFourFacts() {
        val text = "ഈ തിരഞ്ഞെടുപ്പിൽ വോട്ട് ചെയ്യുക\nസ്ഥാനാർത്ഥിയെ വിജയിപ്പിക്കുക\nLDF"
        val r = SmartClassifier.classify(photo(text, listOf("Poster" to 0.8f)), confirmedAi)
        assertEquals(SmartCatalog.POLITICS, r.primary?.key)
        val cats = shown(r)
        assertTrue(SmartCatalog.AI in cats)
        assertTrue("${SmartCatalog.POLITICS}.campaign_posters" in cats)
        assertEquals("Political poster", r.contentType)
        assertEquals(TextLanguage.MALAYALAM, r.language)
        assertTrue(r.tags.any { it.kind == SmartTag.LANGUAGE && it.value == "ml" })
        assertEquals(Source.PROVENANCE, r.hits.first { it.key == SmartCatalog.AI }.source)
    }

    // ------------------------------------------------------------------ uncertainty

    @Test fun oneWeakWordIsNotEnough() {
        val r = SmartClassifier.classify(photo("party tonight at 8"))
        assertFalse(SmartCatalog.POLITICS in shown(r))
        assertNull(r.primary)
    }

    @Test fun photoWithNothingToGoOnIsUnclassified() {
        val r = SmartClassifier.classify(photo("", listOf("Hand" to 0.7f)))
        assertTrue(shown(r).isEmpty())
    }

    @Test fun aiCategoryNeverComesFromLooks() {
        // An illustration-looking image with no provenance must not be called AI generated.
        val r = SmartClassifier.classify(photo("", listOf("Illustration" to 0.95f, "Art" to 0.9f, "Cartoon" to 0.9f)), OriginResult.UNKNOWN)
        assertFalse(r.hits.any { it.key.startsWith(SmartCatalog.AI) })
    }

    @Test fun anImageCanBeInSeveralCategories() {
        val r = SmartClassifier.classify(photo("Happy Onam! Mega sale 50% off on all sarees. Buy now at our showroom"))
        val cats = shown(r)
        assertTrue("${SmartCatalog.FESTIVALS}.onam" in cats)
        assertTrue(SmartCatalog.FESTIVALS in cats)
        assertTrue(SmartCatalog.ADS in cats)
        assertTrue("${SmartCatalog.ADS}.discounts" in cats)
    }

    // ------------------------------------------------------------------ categories

    @Test fun festivalsInEnglishMalayalamAndRomanised() {
        assertTrue("${SmartCatalog.FESTIVALS}.onam" in shown(SmartClassifier.classify(photo("എല്ലാവർക്കും ഓണാശംസകൾ"))))
        assertTrue("${SmartCatalog.FESTIVALS}.vishu" in shown(SmartClassifier.classify(photo("Vishu ashamsakal to all"))))
        assertTrue("${SmartCatalog.FESTIVALS}.eid" in shown(SmartClassifier.classify(photo("Eid Mubarak"))))
        assertTrue("${SmartCatalog.FESTIVALS}.birthday" in shown(SmartClassifier.classify(photo("Happy Birthday dear Anu"))))
        assertTrue("${SmartCatalog.FESTIVALS}.christmas" in shown(SmartClassifier.classify(photo("", listOf("Christmas" to 0.9f)))))
    }

    @Test fun oldAndNewMalayalamEncodingsMatch() {
        // "ആശംസകൾ" written with an atomic chillu vs. the older la + virama + ZWJ sequence.
        val atomic = "ഓണാശംസകൾ"
        val old = "ഓണാശംസകള്‍"
        assertEquals(TextNorm.normalise(atomic), TextNorm.normalise(old))
        assertTrue("${SmartCatalog.FESTIVALS}.onam" in shown(SmartClassifier.classify(photo(old))))
    }

    @Test fun newsAndPoliticsTogetherMakePoliticalNews() {
        val r = SmartClassifier.classify(photo("BREAKING NEWS: Chief Minister announces new government scheme for farmers"))
        val cats = shown(r)
        assertTrue(SmartCatalog.NEWS in cats)
        assertTrue("${SmartCatalog.NEWS}.breaking" in cats)
        assertTrue(SmartCatalog.POLITICS in cats)
        assertTrue("${SmartCatalog.POLITICS}.news" in cats)
    }

    @Test fun religiousSubcategories() {
        assertTrue("${SmartCatalog.RELIGIOUS}.hindu" in shown(SmartClassifier.classify(photo("Om Namah Shivaya"))))
        assertTrue("${SmartCatalog.RELIGIOUS}.christian" in shown(SmartClassifier.classify(photo("Praise the Lord. Jesus loves you"))))
        assertTrue("${SmartCatalog.RELIGIOUS}.islamic" in shown(SmartClassifier.classify(photo("Jumma Mubarak, Insha Allah"))))
        assertTrue(SmartCatalog.RELIGIOUS in shown(SmartClassifier.classify(photo("Swamiye Saranam Ayyappa"))))
    }

    @Test fun financeTradingAndBanking() {
        assertTrue("${SmartCatalog.FINANCE}.trading" in shown(SmartClassifier.classify(photo("Zerodha Kite positions P&L intraday"))))
        assertTrue("${SmartCatalog.FINANCE}.awareness" in shown(SmartClassifier.classify(photo("Beware of cyber fraud. Never share OTP with anyone"))))
    }

    @Test fun sportsCricketAndFootball() {
        assertTrue("${SmartCatalog.SPORTS}.cricket" in shown(SmartClassifier.classify(photo("India won by 6 wickets. Player of the match Kohli"))))
        assertTrue("${SmartCatalog.SPORTS}.football" in shown(SmartClassifier.classify(photo("Kerala Blasters match day"))))
    }

    @Test fun whatsappFolderIsSocial() {
        val r = SmartClassifier.classify(photo("good morning", path = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"))
        assertTrue("${SmartCatalog.SOCIAL}.whatsapp" in shown(r))
    }

    @Test fun businessCardIsADocument() {
        val r = SmartClassifier.classify(photo("Anil Kumar\nSales Manager\n+91 98470 12345\nanil@example.com\nwww.example.com"))
        assertTrue("${SmartCatalog.DOCUMENTS}.business_cards" in shown(r))
    }

    @Test fun wallpapersNeedNoTextAndAPhoneShape() {
        val wall = SmartClassifier.classify(photo("", listOf("Sky" to 0.9f, "Cloud" to 0.85f), w = 1080, h = 2400))
        assertTrue("${SmartCatalog.WALLPAPERS}.nature" in shown(wall))
        // A camera photo of the sky is a photo, not a wallpaper.
        val camera = OriginResult(OriginType.CAMERA, ProvenanceStatus.UNKNOWN, 0f, emptyList())
        assertTrue(shown(SmartClassifier.classify(photo("", listOf("Sky" to 0.9f), w = 1080, h = 2400), camera)).none { it.startsWith(SmartCatalog.WALLPAPERS) })
        // Text makes it a poster, not a wallpaper.
        assertTrue(shown(SmartClassifier.classify(photo("Happy Onam to all my friends", listOf("Sky" to 0.9f), w = 1080, h = 2400))).none { it.startsWith(SmartCatalog.WALLPAPERS) })
    }

    @Test fun customCategoryKeywordsMatch() {
        val rule = CustomRule("custom_7", listOf("Kathakali", "dog"))
        val r = SmartClassifier.classify(photo("Kathakali performance tonight"), custom = listOf(rule))
        assertTrue("custom_7" in shown(r))
        val byLabel = SmartClassifier.classify(photo("", listOf("Dog" to 0.9f)), custom = listOf(rule))
        assertTrue("custom_7" in shown(byLabel))
        assertEquals(Source.CUSTOM, byLabel.hits.first { it.key == "custom_7" }.source)
    }

    @Test fun videosAreNotClassified() {
        val m = MediaItem(2, "content://media/external/video/media/2", "v.mp4", "DCIM/Camera/", "Camera", 1L, "video/mp4", 1920, 1080, 1000)
        assertTrue(SmartClassifier.classify(Photo(m, IndexInfo(emptyList(), "Happy Onam", 1L))).hits.isEmpty())
    }

    // ------------------------------------------------------------------ membership and manual choices

    @Test fun manualChoicesWinAndRemovedNeverComesBack() {
        val stored = listOf(
            StoredHit(SmartCatalog.POLITICS, 0.9f, Source.RULES),
            StoredHit("${SmartCatalog.POLITICS}.parties", 0.8f, Source.RULES),
            StoredHit(SmartCatalog.MEMES, 0.3f, Source.RULES),
            StoredHit(SmartCatalog.SPORTS, 1f, Source.MANUAL),
        )
        assertEquals(setOf(SmartCatalog.POLITICS, "${SmartCatalog.POLITICS}.parties", SmartCatalog.SPORTS), SmartMembership.effective(stored))
        val removed = stored + StoredHit(SmartCatalog.POLITICS, 0f, Source.REMOVED)
        assertEquals(setOf(SmartCatalog.SPORTS), SmartMembership.effective(removed))
    }

    @Test fun disabledCategoriesAreHidden() {
        val stored = listOf(StoredHit("${SmartCatalog.FESTIVALS}.onam", 0.9f, Source.RULES), StoredHit(SmartCatalog.ADS, 0.9f, Source.RULES))
        assertEquals(setOf(SmartCatalog.ADS), SmartMembership.effective(stored) { it != SmartCatalog.FESTIVALS })
    }

    @Test fun manualChangesCoverParentsAndSubcategories() {
        val rows = SmartMembership.manualChanges(
            add = setOf("${SmartCatalog.FESTIVALS}.vishu"), remove = setOf(SmartCatalog.POLITICS),
            subsOf = { k -> SmartCatalog.subsOf(k).map { it.key } },
        ).toMap()
        assertEquals(Source.MANUAL, rows["${SmartCatalog.FESTIVALS}.vishu"])
        assertEquals(Source.MANUAL, rows[SmartCatalog.FESTIVALS])
        assertEquals(Source.REMOVED, rows[SmartCatalog.POLITICS])
        assertEquals(Source.REMOVED, rows["${SmartCatalog.POLITICS}.leaders"])
    }

    // ------------------------------------------------------------------ language

    @Test fun languageFromScript() {
        assertEquals(TextLanguage.MALAYALAM, TextLanguage.detect("ഓണാശംസകൾ Happy").first())
        assertEquals(TextLanguage.HINDI, TextLanguage.detect("शुभ दीपावली").first())
        assertEquals(TextLanguage.ENGLISH, TextLanguage.detect("Hello world").first())
        assertTrue(TextLanguage.detect("12:45 %").isEmpty())
    }

    // ------------------------------------------------------------------ 50,000 images

    @Test fun fiftyThousandImagesClassifyQuickly() {
        val texts = listOf("", "Happy Onam", "BREAKING NEWS chief minister", "50% off mega sale buy now", "Zerodha positions", "good morning")
        val photos = (0 until 50_000).map { i ->
            val m = MediaItem(i.toLong(), "content://media/external/images/media/$i", "IMG_$i.jpg", "DCIM/Camera/", "Camera", i.toLong(), "image/jpeg", 1080, 1350, 1000)
            Photo(m, IndexInfo(listOf("Sky" to 0.8f), texts[i % texts.size] + " item $i", 1L, 0L, 500.0))
        }
        val start = System.nanoTime()
        var shownCount = 0
        for (p in photos) shownCount += shown(SmartClassifier.classify(p)).size
        val ms = (System.nanoTime() - start) / 1_000_000
        println("50k smart classifications: $ms ms, $shownCount memberships")
        assertTrue(shownCount > 10_000)
        assertTrue("took $ms ms", ms < 60_000)
    }
}

class OriginAnalyserTest {
    private fun analyse(p: ProvenanceSignals = ProvenanceSignals(), exif: ExifFacts = ExifFacts(), name: String = "IMG_1.jpg", folder: String = "DCIM/Camera/") =
        OriginAnalyser.analyse(p, exif, name, folder)

    @Test fun iptcTrainedAlgorithmicMediaIsConfirmed() {
        val r = analyse(ProvenanceSignals(sourceTypes = setOf("trainedAlgorithmicMedia"), creatorTool = "Google Imagen"))
        assertEquals(ProvenanceStatus.CONFIRMED_AI, r.status)
        assertTrue(r.isAi)
    }

    @Test fun c2paManifestSaysSignatureNotVerified() {
        val r = analyse(ProvenanceSignals(c2paManifest = true, sourceTypes = setOf("trainedAlgorithmicMedia"), claimGenerator = "ChatGPT"))
        assertEquals(ProvenanceStatus.CONFIRMED_AI, r.status)
        assertTrue(r.evidence.any { it.contains("not verified") })
    }

    @Test fun generatorSettingsAreConfirmed() {
        assertEquals(ProvenanceStatus.CONFIRMED_AI, analyse(ProvenanceSignals(embeddedGenerator = "Stable Diffusion")).status)
    }

    @Test fun aiEditOfARealPhotoIsOnlyPossiblyEdited() {
        val r = analyse(ProvenanceSignals(sourceTypes = setOf("compositeWithTrainedAlgorithmicMedia")), ExifFacts(make = "Google", model = "Pixel 9"))
        assertEquals(ProvenanceStatus.POSSIBLY_EDITED, r.status)
        assertEquals(OriginType.AI_EDITED, r.type)
        assertFalse(r.isAi)
    }

    @Test fun knownToolInSoftwareIsLikely() {
        assertEquals(ProvenanceStatus.LIKELY_AI, analyse(ProvenanceSignals(software = "Midjourney v6")).status)
        // …but a camera photo that passed through the same app is only "possibly edited".
        assertEquals(ProvenanceStatus.POSSIBLY_EDITED, analyse(ProvenanceSignals(software = "Adobe Firefly"), ExifFacts(make = "Canon", model = "EOS R6")).status)
    }

    @Test fun aiFileNamesAreLikely() {
        assertEquals(ProvenanceStatus.LIKELY_AI, analyse(name = "DALL·E 2024-05-01 10.22.31 - a cat.webp", folder = "Download/").status)
        assertEquals(ProvenanceStatus.LIKELY_AI, analyse(name = "Gemini_Generated_Image_abc123.jpeg", folder = "Download/").status)
    }

    @Test fun normalCameraPhotoIsNeverAi() {
        val r = analyse(exif = ExifFacts(make = "samsung", model = "SM-S918B", software = "S918BXXU3BWK5", dateTimeOriginal = "2025:08:28 10:00:00"))
        assertEquals(ProvenanceStatus.UNKNOWN, r.status)
        assertEquals(OriginType.CAMERA, r.type)
        assertFalse(r.isAi)
    }

    @Test fun editorsArePossiblyEdited() {
        assertEquals(ProvenanceStatus.POSSIBLY_EDITED, analyse(ProvenanceSignals(creatorTool = "Adobe Photoshop 25.0 (Windows)")).status)
        assertEquals(ProvenanceStatus.POSSIBLY_EDITED, analyse(exif = ExifFacts(software = "Snapseed 2.0")).status)
    }

    @Test fun nothingKnownIsUnknown() {
        val r = analyse()
        assertEquals(ProvenanceStatus.UNKNOWN, r.status)
        assertEquals(0f, r.confidence)
    }

    @Test fun wordsInsideOtherWordsDontCount() {
        // "imagenes" (Spanish folder) must not match "imagen"; "fluxus" must not match "flux".
        assertNull(OriginAnalyser.generatorIn("Mis imagenes"))
        assertNull(OriginAnalyser.generatorIn("fluxus art"))
        assertEquals("imagen", OriginAnalyser.generatorIn("Google Imagen 3"))
    }
}
