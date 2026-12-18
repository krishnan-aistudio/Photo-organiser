/*
  FILE OVERVIEW
  JVM unit tests for Smart Categories: catalog integrity, the classifier (including the Malayalam
  AI-generated political poster example), uncertainty, multi-label results, festivals, Malayalam
  encodings, news/politics, religion, finance, sports, social folders, business cards, wallpapers,
  custom keywords, videos, manual-choice rules, script detection, 50,000-image timing, the ten newer
  categories (NewSmartCategoriesTest) and the origin analyser (OriginAnalyserTest).
*/

package com.promptphotos.app

import com.promptphotos.app.domain.DocumentIntel
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.ScreenshotIntel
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

/** Tests for SmartCatalog, SmartClassifier, SmartMembership and TextLanguage. */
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

    // Test: Catalog has twenty-seven categories with unique keys and real parents.
    @Test fun catalogHasTwentySevenCategoriesWithUniqueKeysAndRealParents() {
        assertEquals(27, SmartCatalog.TOP.size)
        val keys = SmartCatalog.ALL.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        SmartCatalog.SUBS.forEach { s ->
            assertNotNull("parent of ${s.key}", SmartCatalog.def(s.parentKey!!))
            assertTrue(s.key.startsWith(s.parentKey + "."))
        }
        assertTrue(SmartCatalog.TOP.all { it.icon.isNotBlank() })
    }

    // Test: Every key the rules can produce is in the catalog.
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
            photo("INCOME TAX DEPARTMENT GOVT. OF INDIA Permanent Account Number ABCDE1234F Date of Birth Aadhaar 2345 6789 0124 Driving Licence"),
            photo("", listOf("Sky" to 0.9f, "Pattern" to 0.9f), path = "Pictures/Wallpapers/", w = 1080, h = 2400),
            photo("KSEB electricity bill consumer no due date airtel postpaid bill LPG cylinder refill water bill tax invoice GSTIN"),
            photo("Patient name Rx Tab Dolo 650 1-0-1 after food haemoglobin reference range room rent covishield dose 1"),
            photo("Boarding pass IndiGo 6E 123 IRCTC train no PNR redbus boarding point BookMyShow PVR admit one"),
            photo("Scan & Pay BHIM UPI shop@okaxis wifi password coupon code barcode"),
            photo("Warranty card serial no IMEI 1 user manual meeting notes to do list"),
            photo("Good morning! Have a nice day forwarded many times", path = "WhatsApp/Media/WhatsApp Images/"),
            photo("You are cordially invited wedding reception save the date"),
            photo("", listOf("Sunset" to 0.9f, "Sky" to 0.9f, "Mountain" to 0.9f, "Beach" to 0.9f, "Waterfall" to 0.9f, "Flower" to 0.9f)),
            photo("", listOf("Selfie" to 0.9f, "Bride" to 0.9f, "Cake" to 0.9f, "Balloon" to 0.9f, "Fireworks" to 0.9f, "Concert" to 0.9f, "Handwriting" to 0.9f, "Whiteboard" to 0.9f)),
        )
        val known = SmartCatalog.ALL.map { it.key }.toSet()
        for (p in inputs) {
            val r = SmartClassifier.classify(p, confirmedAi)
            r.hits.forEach { assertTrue("unknown key ${it.key}", it.key in known) }
        }
    }

    // ------------------------------------------------------------------ the example from the brief

    // Test: Ai generated malayalam political poster gets all four facts.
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

    // Test: One weak word is not enough.
    @Test fun oneWeakWordIsNotEnough() {
        val r = SmartClassifier.classify(photo("party tonight at 8"))
        assertFalse(SmartCatalog.POLITICS in shown(r))
        assertNull(r.primary)
    }

    // Test: Photo with nothing to go on is unclassified.
    @Test fun photoWithNothingToGoOnIsUnclassified() {
        val r = SmartClassifier.classify(photo("", listOf("Hand" to 0.7f)))
        assertTrue(shown(r).isEmpty())
    }

    // Test: Ai category never comes from looks.
    @Test fun aiCategoryNeverComesFromLooks() {
        // An illustration-looking image with no provenance must not be called AI generated.
        val r = SmartClassifier.classify(photo("", listOf("Illustration" to 0.95f, "Art" to 0.9f, "Cartoon" to 0.9f)), OriginResult.UNKNOWN)
        assertFalse(r.hits.any { it.key.startsWith(SmartCatalog.AI) })
    }

    // Test: An image can be in several categories.
    @Test fun anImageCanBeInSeveralCategories() {
        val r = SmartClassifier.classify(photo("Happy Onam! Mega sale 50% off on all sarees. Buy now at our showroom"))
        val cats = shown(r)
        assertTrue("${SmartCatalog.FESTIVALS}.onam" in cats)
        assertTrue(SmartCatalog.FESTIVALS in cats)
        assertTrue(SmartCatalog.ADS in cats)
        assertTrue("${SmartCatalog.ADS}.discounts" in cats)
    }

    // ------------------------------------------------------------------ categories

    // Test: Festivals in english malayalam and romanised.
    @Test fun festivalsInEnglishMalayalamAndRomanised() {
        assertTrue("${SmartCatalog.FESTIVALS}.onam" in shown(SmartClassifier.classify(photo("എല്ലാവർക്കും ഓണാശംസകൾ"))))
        assertTrue("${SmartCatalog.FESTIVALS}.vishu" in shown(SmartClassifier.classify(photo("Vishu ashamsakal to all"))))
        assertTrue("${SmartCatalog.FESTIVALS}.eid" in shown(SmartClassifier.classify(photo("Eid Mubarak"))))
        assertTrue("${SmartCatalog.FESTIVALS}.birthday" in shown(SmartClassifier.classify(photo("Happy Birthday dear Anu"))))
        assertTrue("${SmartCatalog.FESTIVALS}.christmas" in shown(SmartClassifier.classify(photo("", listOf("Christmas" to 0.9f)))))
    }

    // Test: Old and new malayalam encodings match.
    @Test fun oldAndNewMalayalamEncodingsMatch() {
        // "ആശംസകൾ" written with an atomic chillu vs. the older la + virama + ZWJ sequence.
        val atomic = "ഓണാശംസകൾ"
        val old = "ഓണാശംസകള്‍"
        assertEquals(TextNorm.normalise(atomic), TextNorm.normalise(old))
        assertTrue("${SmartCatalog.FESTIVALS}.onam" in shown(SmartClassifier.classify(photo(old))))
    }

    // Test: News and politics together make political news.
    @Test fun newsAndPoliticsTogetherMakePoliticalNews() {
        val r = SmartClassifier.classify(photo("BREAKING NEWS: Chief Minister announces new government scheme for farmers"))
        val cats = shown(r)
        assertTrue(SmartCatalog.NEWS in cats)
        assertTrue("${SmartCatalog.NEWS}.breaking" in cats)
        assertTrue(SmartCatalog.POLITICS in cats)
        assertTrue("${SmartCatalog.POLITICS}.news" in cats)
    }

    // Test: Religious subcategories.
    @Test fun religiousSubcategories() {
        assertTrue("${SmartCatalog.RELIGIOUS}.hindu" in shown(SmartClassifier.classify(photo("Om Namah Shivaya"))))
        assertTrue("${SmartCatalog.RELIGIOUS}.christian" in shown(SmartClassifier.classify(photo("Praise the Lord. Jesus loves you"))))
        assertTrue("${SmartCatalog.RELIGIOUS}.islamic" in shown(SmartClassifier.classify(photo("Jumma Mubarak, Insha Allah"))))
        assertTrue(SmartCatalog.RELIGIOUS in shown(SmartClassifier.classify(photo("Swamiye Saranam Ayyappa"))))
    }

    // Test: Finance trading and banking.
    @Test fun financeTradingAndBanking() {
        assertTrue("${SmartCatalog.FINANCE}.trading" in shown(SmartClassifier.classify(photo("Zerodha Kite positions P&L intraday"))))
        assertTrue("${SmartCatalog.FINANCE}.awareness" in shown(SmartClassifier.classify(photo("Beware of cyber fraud. Never share OTP with anyone"))))
    }

    // Test: Sports cricket and football.
    @Test fun sportsCricketAndFootball() {
        assertTrue("${SmartCatalog.SPORTS}.cricket" in shown(SmartClassifier.classify(photo("India won by 6 wickets. Player of the match Kohli"))))
        assertTrue("${SmartCatalog.SPORTS}.football" in shown(SmartClassifier.classify(photo("Kerala Blasters match day"))))
    }

    // Test: Whatsapp folder is social.
    @Test fun whatsappFolderIsSocial() {
        val r = SmartClassifier.classify(photo("good morning", path = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"))
        assertTrue("${SmartCatalog.SOCIAL}.whatsapp" in shown(r))
    }

    // Test: Business card is adocument.
    @Test fun businessCardIsADocument() {
        val r = SmartClassifier.classify(photo("Anil Kumar\nSales Manager\n+91 98470 12345\nanil@example.com\nwww.example.com"))
        assertTrue("${SmartCatalog.DOCUMENTS}.business_cards" in shown(r))
    }

    // Test: Wallpapers need no text and aphone shape.
    @Test fun wallpapersNeedNoTextAndAPhoneShape() {
        val wall = SmartClassifier.classify(photo("", listOf("Sky" to 0.9f, "Cloud" to 0.85f), w = 1080, h = 2400))
        assertTrue("${SmartCatalog.WALLPAPERS}.nature" in shown(wall))
        // A camera photo of the sky is a photo, not a wallpaper.
        val camera = OriginResult(OriginType.CAMERA, ProvenanceStatus.UNKNOWN, 0f, emptyList())
        assertTrue(shown(SmartClassifier.classify(photo("", listOf("Sky" to 0.9f), w = 1080, h = 2400), camera)).none { it.startsWith(SmartCatalog.WALLPAPERS) })
        // Text makes it a poster, not a wallpaper.
        assertTrue(shown(SmartClassifier.classify(photo("Happy Onam to all my friends", listOf("Sky" to 0.9f), w = 1080, h = 2400))).none { it.startsWith(SmartCatalog.WALLPAPERS) })
    }

    // Test: Custom category keywords match.
    @Test fun customCategoryKeywordsMatch() {
        val rule = CustomRule("custom_7", listOf("Kathakali", "dog"))
        val r = SmartClassifier.classify(photo("Kathakali performance tonight"), custom = listOf(rule))
        assertTrue("custom_7" in shown(r))
        val byLabel = SmartClassifier.classify(photo("", listOf("Dog" to 0.9f)), custom = listOf(rule))
        assertTrue("custom_7" in shown(byLabel))
        assertEquals(Source.CUSTOM, byLabel.hits.first { it.key == "custom_7" }.source)
    }

    // Test: Videos are not classified.
    @Test fun videosAreNotClassified() {
        val m = MediaItem(2, "content://media/external/video/media/2", "v.mp4", "DCIM/Camera/", "Camera", 1L, "video/mp4", 1920, 1080, 1000)
        assertTrue(SmartClassifier.classify(Photo(m, IndexInfo(emptyList(), "Happy Onam", 1L))).hits.isEmpty())
    }

    // ------------------------------------------------------------------ membership and manual choices

    // Test: Manual choices win and removed never comes back.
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

    // Test: Disabled categories are hidden.
    @Test fun disabledCategoriesAreHidden() {
        val stored = listOf(StoredHit("${SmartCatalog.FESTIVALS}.onam", 0.9f, Source.RULES), StoredHit(SmartCatalog.ADS, 0.9f, Source.RULES))
        assertEquals(setOf(SmartCatalog.ADS), SmartMembership.effective(stored) { it != SmartCatalog.FESTIVALS })
    }

    // Test: Manual changes cover parents and subcategories.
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

    // Test: Language from script.
    @Test fun languageFromScript() {
        assertEquals(TextLanguage.MALAYALAM, TextLanguage.detect("ഓണാശംസകൾ Happy").first())
        assertEquals(TextLanguage.HINDI, TextLanguage.detect("शुभ दीपावली").first())
        assertEquals(TextLanguage.ENGLISH, TextLanguage.detect("Hello world").first())
        assertTrue(TextLanguage.detect("12:45 %").isEmpty())
    }

    // ------------------------------------------------------------------ 50,000 images

    // Test: Fifty thousand images classify quickly.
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

    // ------------------------------------------------------------------ ID & personal documents

    // Test: A PAN card's text puts it in ID & Personal Documents and PAN.
    @Test fun panCardTextIsAPersonalDocument() {
        val r = shown(SmartClassifier.classify(photo("INCOME TAX DEPARTMENT GOVT. OF INDIA\nPermanent Account Number Card\nABCDE1234F\nDate of Birth 01/01/1990")))
        assertTrue(SmartCatalog.PERSONAL in r)
        assertTrue("${SmartCatalog.PERSONAL}.pan" in r)
    }

    // Test: Aadhaar and driving licence texts get their own subcategories.
    @Test fun aadhaarAndDrivingLicenceAreFound() {
        val a = shown(SmartClassifier.classify(photo("Government of India\nUnique Identification Authority of India\n2345 6789 0124\nDOB: 01/01/1990")))
        assertTrue("${SmartCatalog.PERSONAL}.aadhaar" in a)
        val d = shown(SmartClassifier.classify(photo("Union of India Driving Licence\nTransport Department Kerala\nDate of Birth 01-01-1990")))
        assertTrue("${SmartCatalog.PERSONAL}.driving_licence" in d)
    }

    // Test: A certificate is a personal document; a travel ad saying "passport" is not.
    @Test fun certificatesCountButAStrayWordDoesNot() {
        val c = shown(SmartClassifier.classify(photo("This is to certify that Anu has completed the course. Certificate of completion")))
        assertTrue(SmartCatalog.PERSONAL in c)
        assertTrue("${SmartCatalog.PERSONAL}.certificates" in c)
        val ad = shown(SmartClassifier.classify(photo("Tour package Dubai 4 nights. Bring your passport. Book now")))
        assertTrue(SmartCatalog.PERSONAL !in ad)
        assertTrue("${SmartCatalog.PERSONAL}.passport" !in ad)
    }
}

/** Tests for the ten categories added in December 2026. */
class NewSmartCategoriesTest {
    private fun photo(
        text: String = "", labels: List<Pair<String, Float>> = emptyList(), path: String = "DCIM/Camera/", name: String = "IMG_1.jpg",
        w: Int = 1080, h: Int = 1350,
    ): Photo {
        val m = MediaItem(1, "content://media/external/images/media/1", name, path, path.trimEnd('/').substringAfterLast('/'), 1L, "image/jpeg", w, h, 1000)
        return Photo(m, IndexInfo(labels, text, 1L, 0L, 500.0))
    }

    private fun cats(text: String = "", labels: List<Pair<String, Float>> = emptyList(), origin: OriginResult = OriginResult.UNKNOWN, path: String = "DCIM/Camera/", w: Int = 1080, h: Int = 1350) =
        SmartMembership.effective(SmartClassifier.classify(photo(text, labels, path, w = w, h = h), origin).hits.map { StoredHit(it.key, it.confidence, it.source) })

    private val camera = OriginResult(OriginType.CAMERA, ProvenanceStatus.UNKNOWN, 0f, emptyList())

    // Test: Electricity and phone bills, and invoices.
    @Test fun billsAndInvoices() {
        val e = cats("Kerala State Electricity Board\nConsumer No 1234567\nUnits consumed 210\nAmount due Rs 1,450\nDue date 12/01/2027")
        assertTrue(SmartCatalog.BILLS in e)
        assertTrue("${SmartCatalog.BILLS}.electricity" in e)
        val p = cats("Airtel postpaid bill\nBill date 01 Dec\nAmount payable 599")
        assertTrue("${SmartCatalog.BILLS}.phone" in p)
        assertTrue("${SmartCatalog.BILLS}.invoices" in cats("TAX INVOICE\nInvoice No 123\nGSTIN 32ABCDE1234F1Z5\nCGST SGST"))
        // A phone plan ad with no bill words is not a bill.
        assertTrue(SmartCatalog.BILLS !in cats("Jio unlimited data mobile plan"))
    }

    // Test: Prescriptions and lab reports are Medical, which is locked.
    @Test fun medicalIsFoundAndLocked() {
        val rx = cats("Dr. Anil Kumar MBBS\nPatient name: Anu\nRx\nTab Dolo 650 1-0-1 after food x 5 days")
        assertTrue(SmartCatalog.MEDICAL in rx)
        assertTrue("${SmartCatalog.MEDICAL}.prescriptions" in rx)
        val lab = cats("Complete Blood Count\nHaemoglobin 13.2 g/dL\nBiological reference interval 12-16\nSample collected 10:00")
        assertTrue("${SmartCatalog.MEDICAL}.lab_reports" in lab)
        // One health word in a news poster is not enough.
        assertTrue(SmartCatalog.MEDICAL !in cats("New hospital opens in Kochi"))
        val locked = com.promptphotos.app.data.Prefs.DEFAULT_LOCKED
        assertTrue(com.promptphotos.app.ui.screens.IdLock.isPrivateKey(SmartCatalog.MEDICAL, locked))
        assertTrue(com.promptphotos.app.ui.screens.IdLock.isPrivateKey("${SmartCatalog.MEDICAL}.lab_reports", locked))
        assertTrue(com.promptphotos.app.ui.screens.IdLock.isPrivateKey(SmartCatalog.PERSONAL, locked))
        assertFalse(com.promptphotos.app.ui.screens.IdLock.isPrivateKey(SmartCatalog.BILLS, locked))
        // Any category can be locked by the user, and unlocked again.
        assertTrue(com.promptphotos.app.ui.screens.IdLock.isPrivateKey("${SmartCatalog.BILLS}.electricity", locked + SmartCatalog.BILLS))
        assertFalse(com.promptphotos.app.ui.screens.IdLock.isPrivateKey(SmartCatalog.MEDICAL, locked - SmartCatalog.MEDICAL))
        assertFalse(com.promptphotos.app.ui.screens.IdLock.isPrivateKey("${SmartCatalog.MEDICAL}x", locked))
    }

    // Test: Flight, train, bus and movie tickets.
    @Test fun ticketsAndBookings() {
        val f = cats("IndiGo\nBoarding pass\n6E 534 COK - BLR\nGate 4 Seat 12A")
        assertTrue(SmartCatalog.TICKETS in f)
        assertTrue("${SmartCatalog.TICKETS}.flights" in f)
        assertTrue("${SmartCatalog.TICKETS}.trains" in cats("IRCTC Electronic Reservation Slip\nPNR 4512345678\nTrain No 16302 Coach S4 Berth 32"))
        assertTrue("${SmartCatalog.TICKETS}.buses" in cats("redBus ticket\nBoarding point: Vyttila\nDropping point: Majestic"))
        assertTrue("${SmartCatalog.TICKETS}.movies" in cats("BookMyShow\nPVR Lulu Audi 3\nShow time 7:30 PM\nSeats F12, F13"))
        // "train" alone is not a ticket.
        assertTrue(SmartCatalog.TICKETS !in cats("Train your brain every day"))
    }

    // Test: UPI and Wi-Fi QR codes; a payment screenshot is not a QR code.
    @Test fun qrCodes() {
        val upi = cats("Scan & Pay\nBHIM UPI\nanu.store@okaxis")
        assertTrue(SmartCatalog.QR in upi)
        assertTrue("${SmartCatalog.QR}.upi" in upi)
        assertTrue("${SmartCatalog.QR}.wifi" in cats("Wi-Fi password: guest123\nScan to connect"))
        assertTrue(SmartCatalog.QR !in cats("Paid Rs 200 to anu.store@okaxis via UPI. Paytm"))
    }

    // Test: Handwritten notes and whiteboards come from labels; screenshots are not notes.
    @Test fun notesAndWhiteboards() {
        assertTrue("${SmartCatalog.NOTES}.handwritten" in cats("", listOf("Handwriting" to 0.95f)))
        assertTrue("${SmartCatalog.NOTES}.whiteboards" in cats("", listOf("Whiteboard" to 0.9f)))
        assertTrue(SmartCatalog.NOTES in cats("Meeting notes\nAction items: send report"))
    }

    // Test: Warranty cards, serial numbers and manuals.
    @Test fun warrantyAndProductInfo() {
        val w = cats("Warranty card\nDate of purchase 10/10/2026\nSerial No X12345\nDealer: ABC Electronics")
        assertTrue(SmartCatalog.WARRANTY in w)
        assertTrue("${SmartCatalog.WARRANTY}.cards" in w)
        assertTrue("${SmartCatalog.WARRANTY}.serial_numbers" in w)
        assertTrue("${SmartCatalog.WARRANTY}.manuals" in cats("User manual\nSafety instructions\nRead before use"))
    }

    // Test: Memes, WhatsApp forwards and good-morning wishes are Memes & Forwards.
    @Test fun memesAndForwards() {
        assertTrue("${SmartCatalog.FORWARDS}.wishes" in cats("Good morning! Have a nice day"))
        assertTrue("${SmartCatalog.FORWARDS}.whatsapp" in cats("Forwarded many times"))
        assertTrue("${SmartCatalog.FORWARDS}.memes" in cats("When you see the exam results lol"))
        assertTrue(SmartCatalog.FORWARDS in cats("Happy Onam to all"))
        // A family photo in WhatsApp's folder is not a forward.
        assertTrue(SmartCatalog.FORWARDS !in cats("", listOf("Smile" to 0.9f), camera, path = "WhatsApp/Media/WhatsApp Images/"))
    }

    // Test: Scenery photos need two signs of nature and little text.
    @Test fun natureAndScenery() {
        val s = cats("", listOf("Sunset" to 0.9f, "Sky" to 0.9f, "Sea" to 0.8f), camera)
        assertTrue(SmartCatalog.NATURE in s)
        assertTrue("${SmartCatalog.NATURE}.sky" in s)
        assertTrue("${SmartCatalog.NATURE}.mountains" in cats("", listOf("Mountain" to 0.95f, "Cloud" to 0.8f), camera))
        // One plant label is not scenery; nor is a text poster with a sky.
        assertTrue(SmartCatalog.NATURE !in cats("", listOf("Plant" to 0.9f), camera))
        assertTrue(SmartCatalog.NATURE !in cats("Mega sale 50% off on all sarees buy now at our showroom today", listOf("Sky" to 0.9f, "Sunset" to 0.9f)))
    }

    // Test: Selfies from the front camera, the selfie label or the file name.
    @Test fun selfies() {
        val front = OriginAnalyser.analyse(ProvenanceSignals(), ExifFacts(make = "Google", model = "Pixel 8", lensModel = "Pixel 8 front camera 2.2mm f/2.2"), "PXL_1.jpg", "DCIM/Camera/")
        assertTrue(OriginAnalyser.FRONT_CAMERA in front.evidence)
        assertEquals(OriginType.CAMERA, front.type)
        assertTrue(SmartCatalog.SELFIES in cats("", origin = front))
        assertTrue(SmartCatalog.SELFIES in cats("", listOf("Selfie" to 0.9f)))
        val back = OriginAnalyser.analyse(ProvenanceSignals(), ExifFacts(make = "Google", model = "Pixel 8", lensModel = "Pixel 8 back camera 6.9mm f/1.7"), "PXL_2.jpg", "DCIM/Camera/")
        assertTrue(SmartCatalog.SELFIES !in cats("", listOf("Smile" to 0.9f), back))
    }

    // Test: Weddings, birthdays and invitations are Events; one word is not enough.
    @Test fun events() {
        val w = cats("", listOf("Bride" to 0.9f, "Event" to 0.8f), camera)
        assertTrue(SmartCatalog.EVENTS in w)
        assertTrue("${SmartCatalog.EVENTS}.weddings" in w)
        assertTrue("${SmartCatalog.EVENTS}.birthdays" in cats("", listOf("Cake" to 0.9f, "Balloon" to 0.9f), camera))
        assertTrue("${SmartCatalog.EVENTS}.invitations" in cats("We cordially invite you to the wedding of Anu and Arun. Venue: Town Hall"))
        assertTrue(SmartCatalog.EVENTS !in cats("party tonight at 8"))
        assertTrue(SmartCatalog.EVENTS !in cats("", listOf("Cake" to 0.9f), camera))
    }
}

/** Tests for OriginAnalyser: AI is only ever decided from metadata, never from looks. */
class OriginAnalyserTest {
    private fun analyse(p: ProvenanceSignals = ProvenanceSignals(), exif: ExifFacts = ExifFacts(), name: String = "IMG_1.jpg", folder: String = "DCIM/Camera/") =
        OriginAnalyser.analyse(p, exif, name, folder)

    // Test: Iptc trained algorithmic media is confirmed.
    @Test fun iptcTrainedAlgorithmicMediaIsConfirmed() {
        val r = analyse(ProvenanceSignals(sourceTypes = setOf("trainedAlgorithmicMedia"), creatorTool = "Google Imagen"))
        assertEquals(ProvenanceStatus.CONFIRMED_AI, r.status)
        assertTrue(r.isAi)
    }

    // Test: C2pa manifest says signature not verified.
    @Test fun c2paManifestSaysSignatureNotVerified() {
        val r = analyse(ProvenanceSignals(c2paManifest = true, sourceTypes = setOf("trainedAlgorithmicMedia"), claimGenerator = "ChatGPT"))
        assertEquals(ProvenanceStatus.CONFIRMED_AI, r.status)
        assertTrue(r.evidence.any { it.contains("not verified") })
    }

    // Test: Generator settings are confirmed.
    @Test fun generatorSettingsAreConfirmed() {
        assertEquals(ProvenanceStatus.CONFIRMED_AI, analyse(ProvenanceSignals(embeddedGenerator = "Stable Diffusion")).status)
    }

    // Test: Ai edit of areal photo is only possibly edited.
    @Test fun aiEditOfARealPhotoIsOnlyPossiblyEdited() {
        val r = analyse(ProvenanceSignals(sourceTypes = setOf("compositeWithTrainedAlgorithmicMedia")), ExifFacts(make = "Google", model = "Pixel 9"))
        assertEquals(ProvenanceStatus.POSSIBLY_EDITED, r.status)
        assertEquals(OriginType.AI_EDITED, r.type)
        assertFalse(r.isAi)
    }

    // Test: Known tool in software is likely.
    @Test fun knownToolInSoftwareIsLikely() {
        assertEquals(ProvenanceStatus.LIKELY_AI, analyse(ProvenanceSignals(software = "Midjourney v6")).status)
        // …but a camera photo that passed through the same app is only "possibly edited".
        assertEquals(ProvenanceStatus.POSSIBLY_EDITED, analyse(ProvenanceSignals(software = "Adobe Firefly"), ExifFacts(make = "Canon", model = "EOS R6")).status)
    }

    // Test: Ai file names are likely.
    @Test fun aiFileNamesAreLikely() {
        assertEquals(ProvenanceStatus.LIKELY_AI, analyse(name = "DALL·E 2024-05-01 10.22.31 - a cat.webp", folder = "Download/").status)
        assertEquals(ProvenanceStatus.LIKELY_AI, analyse(name = "Gemini_Generated_Image_abc123.jpeg", folder = "Download/").status)
    }

    // Test: Normal camera photo is never ai.
    @Test fun normalCameraPhotoIsNeverAi() {
        val r = analyse(exif = ExifFacts(make = "samsung", model = "SM-S918B", software = "S918BXXU3BWK5", dateTimeOriginal = "2025:08:28 10:00:00"))
        assertEquals(ProvenanceStatus.UNKNOWN, r.status)
        assertEquals(OriginType.CAMERA, r.type)
        assertFalse(r.isAi)
    }

    // Test: Editors are possibly edited.
    @Test fun editorsArePossiblyEdited() {
        assertEquals(ProvenanceStatus.POSSIBLY_EDITED, analyse(ProvenanceSignals(creatorTool = "Adobe Photoshop 25.0 (Windows)")).status)
        assertEquals(ProvenanceStatus.POSSIBLY_EDITED, analyse(exif = ExifFacts(software = "Snapseed 2.0")).status)
    }

    // Test: Nothing known is unknown.
    @Test fun nothingKnownIsUnknown() {
        val r = analyse()
        assertEquals(ProvenanceStatus.UNKNOWN, r.status)
        assertEquals(0f, r.confidence)
    }

    // Test: Words inside other words dont count.
    @Test fun wordsInsideOtherWordsDontCount() {
        // "imagenes" (Spanish folder) must not match "imagen"; "fluxus" must not match "flux".
        assertNull(OriginAnalyser.generatorIn("Mis imagenes"))
        assertNull(OriginAnalyser.generatorIn("fluxus art"))
        assertEquals("imagen", OriginAnalyser.generatorIn("Google Imagen 3"))
    }
}

/**
 * Bills, tickets, ID cards and news as the scan now sees them: text read at about 1600 px for
 * text-like pictures, plus labels, file names and the app named in a screenshot's file name.
 */
class ScanTextCategoriesTest {
    /** A photo as the scan leaves it: document and screenshot details worked out from its text, as organiseItem does. */
    private fun photo(
        text: String = "", labels: List<Pair<String, Float>> = emptyList(), path: String = "DCIM/Camera/", name: String = "IMG_1.jpg",
        w: Int = 1080, h: Int = 1350,
    ): Photo {
        val m = MediaItem(1, "content://media/external/images/media/1", name, path, path.trimEnd('/').substringAfterLast('/'), 1L, "image/jpeg", w, h, 1000)
        val dt = DocumentIntel.classify(text)
        val shot = if (ScreenshotIntel.confidence(m, text) >= 0.5f) ScreenshotIntel.classify(m, text) else null
        val doc = if (dt != null || shot != null) DocumentIntel.extract(text, dt).copy(screenshotType = shot) else null
        return Photo(m, IndexInfo(labels, text, 1L, 0L, 500.0), doc = doc)
    }

    /** Shown categories. */
    private fun cats(p: Photo) = SmartMembership.effective(SmartClassifier.classify(p).hits.map { StoredHit(it.key, it.confidence, it.source) })

    private fun shot(text: String, app: String) = photo(text, path = "Pictures/Screenshots/", name = "Screenshot_20261201-101010_$app.jpg", w = 1080, h = 2400)

    // Test: A phone bill screenshot with "your bill" and "due by" is a bill.
    @Test fun phoneBillScreenshotIsABill() {
        assertTrue(SmartCatalog.BILLS in cats(shot("airtel\nYour bill for Nov 2026\nTotal amount ₹ 599.00\nDue by 05 Dec 2026\nPay now", "Airtel Thanks")))
    }

    // Test: A driving licence's "valid till" is not a coupon.
    @Test fun drivingLicenceValidTillIsNotACoupon() {
        val c = cats(photo("Indian Union Driving Licence\nIssued by Government of Kerala\nName: RAHUL KUMAR\nValid Till 11-05-2040\nBlood Group O+"))
        assertTrue("${SmartCatalog.PERSONAL}.driving_licence" in c)
        assertFalse(SmartCatalog.QR in c)
    }

    // Test: A news app screenshot and an Inshorts card are news.
    @Test fun newsAppScreenshotsAreNews() {
        assertTrue(SmartCatalog.NEWS in cats(shot("Manorama Online\nKerala\nHeavy rain: orange alert in 5 districts\nThe IMD has issued an orange alert.\n2 hours ago", "Manorama")))
        assertTrue(SmartCatalog.NEWS in cats(shot("Govt announces new pension scheme\nshort by Rahul / 10:30 am on 14 Dec 2026\nread more at The Hindu", "Inshorts")))
    }

    // Test: A Malayalam news card seen in a browser is news from the channel's web address alone
    // (the Latin text reader can't read the Malayalam headline, so the address is all it gets).
    @Test fun newsCardWithOnlyTheChannelsWebAddressIsNews() {
        val c = cats(shot("8:05\nhttps://m.facebook.com/ph\nmanoramanews.com\n04 DEC 2026\nmilma", "Chrome"))
        assertTrue(SmartCatalog.NEWS in c)
        assertTrue(SmartCatalog.NEWS in cats(shot("8:05\nwww.asianetnews.com", "Chrome")))
        assertTrue(SmartCatalog.NEWS in cats(shot("keralanews.in\n12 DEC 2026", "Facebook")))
        // A plain Facebook page is still not news.
        assertFalse(SmartCatalog.NEWS in cats(shot("https://m.facebook.com/photo\nLike Comment Share", "Chrome")))
    }

    // Test: A Malayalam news article is news from its English time stamp alone (no language pack),
    // whether or not it was cropped out of a screenshot.
    @Test fun newsArticleTimeStampIsNews() {
        val latin = "st Updated: 05 December 2026, 02:04 PM IST\n2 min\nFollow us on"
        assertTrue(SmartCatalog.NEWS in cats(photo(latin, path = "Pictures/", w = 1010, h = 1377)))
        assertTrue(SmartCatalog.NEWS in cats(shot(latin, "Chrome")))
        // With the Malayalam pack: headline and "news desk" are read too.
        assertTrue(SmartCatalog.NEWS in cats(photo("മണ്ഡല പുനർനിർണയ ബില്ലിനെ പരിഹസിച്ച് ആൻഡ്രിയ\nന്യൂസ് ഡെസ്ക്\n$latin", path = "Pictures/")))
        // An app's "Updated on 5 Dec 2026" (no time of day) is not news.
        assertFalse(SmartCatalog.NEWS in cats(shot("Gallery Organiser\nUpdated on 5 Dec 2026\nInstall", "Play Store")))
    }

    // Test: Generic words alone (an app saying "Updated 10:30 IST") are not news.
    @Test fun genericWordsAloneAreNotNews() {
        assertFalse(SmartCatalog.NEWS in cats(shot("Settings\nApp updated 10:30 IST\nVersion 2.1", "Settings")))
    }

    // Test: Labels alone sort newspapers and receipts; a passport label alone does not lock a photo away.
    @Test fun labelsAloneSortNewspapersAndReceipts() {
        assertTrue(SmartCatalog.NEWS in cats(photo(labels = listOf("Newspaper" to .9f, "Paper" to .6f))))
        assertTrue("${SmartCatalog.DOCUMENTS}.receipts" in cats(photo(labels = listOf("Receipt" to .9f))))
        assertFalse(SmartCatalog.PERSONAL in cats(photo(labels = listOf("Passport" to .9f))))
    }

    // Test: File and folder names sort IDs, tickets and bills before any text is read.
    @Test fun fileNamesSortIdsTicketsAndBills() {
        assertTrue("${SmartCatalog.PERSONAL}.aadhaar" in cats(photo(path = "Download/", name = "Aadhaar_card-front.jpg")))
        assertTrue(SmartCatalog.TICKETS in cats(photo(path = "Download/", name = "eticket_PNR4512345678.jpg")))
        assertTrue(SmartCatalog.BILLS in cats(photo(path = "Pictures/Bills/", name = "IMG_2.jpg")))
        // Only whole words: "billgates" is not a bill.
        assertFalse(SmartCatalog.BILLS in cats(photo(path = "Download/", name = "billgates_quote.jpg")))
    }

    // Test: The app named in a screenshot's file name sorts it; other apps' screenshots stay out.
    @Test fun appInScreenshotNameSortsIt() {
        assertTrue("${SmartCatalog.TICKETS}.trains" in cats(shot("", "IRCTC Rail Connect")))
        assertTrue("${SmartCatalog.TICKETS}.movies" in cats(shot("", "BookMyShow")))
        assertTrue(SmartCatalog.NEWS in cats(shot("", "Manorama")))
        val chat = cats(shot("hi\nok see you", "WhatsApp"))
        assertFalse(SmartCatalog.NEWS in chat || SmartCatalog.TICKETS in chat || SmartCatalog.BILLS in chat || SmartCatalog.PERSONAL in chat)
        // The app name only counts in a screenshot's name.
        assertFalse(SmartCatalog.TICKETS in cats(photo(name = "IMG_irctc.jpg")))
    }

    // Test: Read text of real-looking documents lands in the right category.
    @Test fun readTextOfDocumentsLandsInTheRightCategory() {
        assertTrue("${SmartCatalog.PERSONAL}.aadhaar" in cats(photo("Government of India\nRahul Kumar\nDOB: 12/05/1990\nMALE\n2345 6789 0124")))
        assertTrue("${SmartCatalog.PERSONAL}.pan" in cats(photo("INCOME TAX DEPARTMENT\nGOVT. OF INDIA\nPermanent Account Number\nABCPK1234F")))
        assertTrue("${SmartCatalog.BILLS}.electricity" in cats(photo("KERALA STATE ELECTRICITY BOARD LTD\nConsumer No: 1156789012345\nBill Date 01/12/2026 Due Date 11/12/2026\nUnits 245")))
        assertTrue("${SmartCatalog.TICKETS}.trains" in cats(photo("IRCTC\nElectronic Reservation Slip (ERS)\nPNR 4512345678\nTrain No./Name 16302 VENAD EXP")))
        assertTrue("${SmartCatalog.TICKETS}.flights" in cats(photo("IndiGo\nBoarding Pass\nFrom COK To DEL\nFlight 6E 2345\nGate 4 Seat 12A")))
        assertTrue(SmartCatalog.NEWS in cats(photo("THE HINDU\nKOCHI, MONDAY, DECEMBER 14, 2026\nState to roll out new metro line\nSTAFF REPORTER", labels = listOf("Newspaper" to .85f))))
    }

    // Test: A photo in ID & Personal Documents is shown in no other Smart Category, unless added there by hand.
    @Test fun idDocumentsAreShownOnlyInIdAndPersonalDocuments() {
        val pan = cats(photo("INCOME TAX DEPARTMENT\nGOVT. OF INDIA\nPermanent Account Number\nABCPK1234F\nDate of Birth 12/05/1990"))
        assertTrue(SmartCatalog.PERSONAL in pan)
        assertTrue(pan.all { it == SmartCatalog.PERSONAL || it.startsWith(SmartCatalog.PERSONAL + ".") })
        val stored = listOf(
            StoredHit(SmartCatalog.PERSONAL, 0.9f, Source.RULES), StoredHit(SmartCatalog.DOCUMENTS, 0.9f, Source.RULES),
            StoredHit(SmartCatalog.FINANCE, 0.8f, Source.RULES), StoredHit(SmartCatalog.TRAVEL, 1f, Source.MANUAL),
        )
        assertEquals(setOf(SmartCatalog.PERSONAL, SmartCatalog.TRAVEL), SmartMembership.effective(stored))
        // With ID & Personal Documents turned off, the photo shows in its other categories again.
        assertTrue(SmartCatalog.DOCUMENTS in SmartMembership.effective(stored) { it != SmartCatalog.PERSONAL })
    }

    // Test: News, bills, tickets and wishes in other Indian languages land in the right category.
    @Test fun indianLanguageTextLandsInTheRightCategory() {
        assertTrue(SmartCatalog.NEWS in cats(shot("ब्रेकिंग न्यूज़\nदिल्ली में भारी बारिश", "Chrome")))
        assertTrue(SmartCatalog.NEWS in cats(shot("தமிழ் செய்திகள்\nமுக்கிய செய்தி", "Chrome")))
        assertTrue(SmartCatalog.NEWS in cats(shot("ব্রেকিং নিউজ\nকলকাতা", "Chrome")))
        assertTrue(SmartCatalog.NEWS in cats(shot("బ్రేకింగ్ న్యూస్", "Chrome")))
        assertTrue(SmartCatalog.BILLS in cats(shot("बिजली बिल\nदेय राशि ₹ 1,240", "Chrome")))
        assertTrue("${SmartCatalog.BILLS}.electricity" in cats(shot("மின் கட்டணம்\n₹ 820", "Chrome")))
        assertTrue(SmartCatalog.TICKETS in cats(shot("रेल टिकट\nPNR 4512345678", "Chrome")))
        assertTrue("${SmartCatalog.FORWARDS}.wishes" in cats(photo("शुभ प्रभात\nआपका दिन शुभ हो", path = "WhatsApp/Media/WhatsApp Images/")))
    }

    // Test: Hindi words match whole words only, and with or without the nukta.
    @Test fun hindiWordsMatchWholeWordsWithOrWithoutNukta() {
        // "बिल्डिंग" (building) is not a bill.
        assertFalse(SmartCatalog.BILLS in cats(shot("नई बिल्डिंग\nफ्लैट उपलब्ध", "Chrome")))
        // "ख़बर" with a nukta and "खबर" without are the same word.
        assertTrue(SmartCatalog.NEWS in cats(shot("बड़ी ख़बर\nसमाचार", "Chrome")))
        assertTrue(SmartCatalog.NEWS in cats(shot("बड़ी खबर\nसमाचार", "Chrome")))
    }

    // Test: Everyday Hindi "आधार" (basis) and "भारत सरकार" alone don't make an ID; Aadhaar's own lines do.
    @Test fun hindiGovernmentWordsAloneAreNotAnId() {
        assertFalse(SmartCatalog.PERSONAL in cats(shot("भारत सरकार ने परिणाम के आधार पर फैसला लिया", "Chrome")))
        assertTrue(SmartCatalog.PERSONAL in cats(photo("भारत सरकार\nGovernment of India\nजन्म तिथि/DOB: 12/05/1990\n2345 6789 0124\nमेरा आधार, मेरी पहचान", path = "Download/")))
    }

    // Test: an image already in a category (Smart or album category) is never also in Unclassified.
    @Test fun categorisedImagesStayOutOfUnclassified() {
        assertTrue(SmartMembership.isUnclassified(emptySet(), processed = true) { false })
        assertFalse(SmartMembership.isUnclassified(setOf(SmartCatalog.SPORTS), processed = true) { false })
        assertFalse(SmartMembership.isUnclassified(emptySet(), processed = true) { true })
        assertFalse(SmartMembership.isUnclassified(emptySet(), processed = false) { false })
        // A category added by hand counts too.
        val manual = SmartMembership.effective(listOf(StoredHit(SmartCatalog.SPORTS, 1f, Source.MANUAL)))
        assertFalse(SmartMembership.isUnclassified(manual, processed = true) { false })
    }
}
