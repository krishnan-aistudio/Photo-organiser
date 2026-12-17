/*
  FILE OVERVIEW
  Accuracy check for Smart Categories: a labelled set of realistic pictures (screenshots of Indian
  apps and sites, forwards, documents, camera photos), each with the categories it must get, the
  ones that are also fine, and nothing else. Look-alikes are included on purpose: shopping pages,
  chats, news and app screens that must not land in ID, Bills, Medical or Tickets. The test
  prints every miss and wrong category, and fails if any sample is wrong.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.DocumentIntel
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.ScreenshotIntel
import com.promptphotos.app.smartcat.SmartCatalog.ADS
import com.promptphotos.app.smartcat.SmartCatalog.BILLS
import com.promptphotos.app.smartcat.SmartCatalog.DOCUMENTS
import com.promptphotos.app.smartcat.SmartCatalog.EDUCATION
import com.promptphotos.app.smartcat.SmartCatalog.EVENTS
import com.promptphotos.app.smartcat.SmartCatalog.FESTIVALS
import com.promptphotos.app.smartcat.SmartCatalog.FINANCE
import com.promptphotos.app.smartcat.SmartCatalog.FOOD
import com.promptphotos.app.smartcat.SmartCatalog.FORWARDS
import com.promptphotos.app.smartcat.SmartCatalog.MEDICAL
import com.promptphotos.app.smartcat.SmartCatalog.MEMES
import com.promptphotos.app.smartcat.SmartCatalog.NATURE
import com.promptphotos.app.smartcat.SmartCatalog.NEWS
import com.promptphotos.app.smartcat.SmartCatalog.NOTES
import com.promptphotos.app.smartcat.SmartCatalog.PERSONAL
import com.promptphotos.app.smartcat.SmartCatalog.POLITICS
import com.promptphotos.app.smartcat.SmartCatalog.QR
import com.promptphotos.app.smartcat.SmartCatalog.RELIGIOUS
import com.promptphotos.app.smartcat.SmartCatalog.SOCIAL
import com.promptphotos.app.smartcat.SmartCatalog.SPORTS
import com.promptphotos.app.smartcat.SmartCatalog.TECH
import com.promptphotos.app.smartcat.SmartCatalog.TICKETS
import com.promptphotos.app.smartcat.SmartCatalog.TRAVEL
import com.promptphotos.app.smartcat.SmartCatalog.WARRANTY
import com.promptphotos.app.smartcat.SmartClassifier
import com.promptphotos.app.smartcat.SmartMembership
import com.promptphotos.app.smartcat.SmartTag
import com.promptphotos.app.smartcat.StoredHit
import org.junit.Assert.assertTrue
import org.junit.Test

/** The labelled set and the check. */
class SmartAccuracyTest {
    /** One labelled picture: what it must be in, what else is fine, nothing more. */
    private class Sample(
        val name: String, val text: String, val must: Set<String>, val ok: Set<String> = emptySet(),
        val path: String = SHOTS, val file: String = "Screenshot_20261201-101010_Chrome.jpg",
        val labels: List<Pair<String, Float>> = emptyList(), val w: Int = 1080, val h: Int = 2400,
    )

    /** The photo as the scan leaves it, as in ScanTextCategoriesTest. */
    private fun photo(s: Sample): Photo {
        val m = MediaItem(1, "content://media/external/images/media/1", s.file, s.path, s.path.trimEnd('/').substringAfterLast('/'), 1L, "image/jpeg", s.w, s.h, 1000)
        val dt = DocumentIntel.classify(s.text)
        val shot = if (ScreenshotIntel.confidence(m, s.text) >= 0.5f) ScreenshotIntel.classify(m, s.text) else null
        val doc = if (dt != null || shot != null) DocumentIntel.extract(s.text, dt).copy(screenshotType = shot) else null
        return Photo(m, IndexInfo(s.labels, s.text, 1L, 0L, 500.0), doc = doc)
    }

    /** Top-level categories shown for a sample. */
    private fun top(s: Sample): Set<String> =
        SmartMembership.effective(SmartClassifier.classify(photo(s)).hits.map { StoredHit(it.key, it.confidence, it.source) })
            .filterTo(HashSet()) { '.' !in it }

    // Test: Every labelled sample gets exactly its categories (plus the acceptable extras).
    @Test fun labelledSamplesGetTheirCategories() {
        val wrong = SAMPLES.mapNotNull { s ->
            val got = top(s)
            val missed = s.must - got
            // Pictures saved by WhatsApp are always in Social media (WhatsApp) and may be Forwards; that's by design.
            val ok = s.ok + if (s.path == WA) setOf(SOCIAL, FORWARDS) else emptySet()
            val extra = got - s.must - ok
            if (missed.isEmpty() && extra.isEmpty()) null
            else "${s.name}: missed $missed, wrong $extra; matched " + SmartClassifier.classify(photo(s)).tags.filter { it.kind == SmartTag.EVIDENCE }.joinToString { it.value }
        }
        println("Smart Categories accuracy: ${SAMPLES.size - wrong.size} of ${SAMPLES.size} right")
        wrong.forEach { println("  ✗ $it") }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    private companion object {
        const val SHOTS = "Pictures/Screenshots/"
        const val CAMERA = "DCIM/Camera/"
        const val WA = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"
        fun shot(app: String) = "Screenshot_20261201-101010_$app.jpg"

        val SAMPLES = listOf(
            // ---------------------------------------------------------------- shopping (must not be ID / bills / medical)
            Sample("amazon detergent", "10K+ bought in past month\n46% off\nBRAND OF THE YEAR 2026-27\nmee mee\nWe wish the world would be just as pure\nMee Mee Mild Laundry Detergent\ncleans your baby's clothes\n1.5 Ltr\nHypoallergenic\nFIGHTS STAINS\n-46% ₹299\nM.R.P.: ₹549\nInclusive of all taxes\nFREE delivery Friday, 5 December\nAdd to Cart\nBuy Now\nVisit the Mee Mee Store\n4.2 out of 5 stars 2,345 ratings",
                setOf(ADS), file = shot("Amazon Shopping")),
            Sample("amazon product details", "Product details\nBrand Mee Mee\nItem Weight 1.5 kg\nManufacturer Mee Mee, Mumbai\nCountry of Origin India\nItem model number MM-LD-1500\nASIN B07XYZ1234\nCustomer care 1800 1020 3456\nLicence No 10014011001234\nDate First Available 12 March 2024\nAdd to Cart",
                setOf(ADS), ok = setOf(WARRANTY), file = shot("Amazon Shopping")),
            Sample("flipkart phone", "Flipkart\nSAMSUNG Galaxy M35 5G (Thunder Grey, 128 GB)\n6 GB RAM\n4.3 ★ 12,345 Ratings\n₹14,999 ₹24,499 38% off\nBank Offer 10% instant discount\nBuy now Add to cart\nDelivery by 3 Dec",
                setOf(ADS), ok = setOf(TECH), file = shot("Flipkart")),
            Sample("meesho saree", "Meesho\nTrendy Banarasi Silk Saree\n₹389 ₹1,299 70% off\nFree Delivery\n4.1 ★ 3,210 Reviews\nBuy Now",
                setOf(ADS), file = shot("Meesho")),
            Sample("amazon order placed", "Order placed, thank you!\nConfirmation will be sent to your email.\nShipping to Rahul, Kochi 682001\nOrder #405-1234567-1234567\nArriving Tuesday",
                setOf(ADS), file = shot("Amazon Shopping")),
            Sample("swiggy menu", "Swiggy\nParagon Restaurant\nBiryani, Kerala\n4.5 ★ 10K+ ratings\nChicken Biryani ₹320\nAdd\nBeef Fry ₹260\nAdd\nView Cart",
                setOf(FOOD), ok = setOf(ADS), file = shot("Swiggy")),

            // ---------------------------------------------------------------- news
            Sample("manorama news card", "8:05\nhttps://m.facebook.com/ph\nmanoramanews.com\n04 DEC 2026\nmilma", setOf(NEWS), ok = setOf(SOCIAL)),
            Sample("malayalam article", "മണ്ഡല പുനർനിർണയ ബില്ലിനെ പരിഹസിച്ച് ആൻഡ്രിയ\nവീസ് ഡെസ്ക്\nst Updated: 05 December 2026, 02:04 PM IST\n2 min\nFollow us on", setOf(NEWS), ok = setOf(POLITICS)),
            Sample("english news app", "The Hindu\nKerala\nHeavy rain: orange alert in five districts\nSpecial Correspondent\nThiruvananthapuram, December 04, 2026 10:12 am IST\nThe IMD has issued an orange alert for Idukki and Wayanad.", setOf(NEWS), file = shot("The Hindu")),
            Sample("inshorts", "Govt announces new pension scheme for farmers\nshort by Rahul / 10:30 am on 14 Dec 2026\nThe Centre on Monday announced a new pension scheme.\nread more at The Hindu", setOf(NEWS), ok = setOf(POLITICS), file = shot("Inshorts")),
            Sample("breaking malayalam", "ബ്രേക്കിംഗ് ന്യൂസ്\nതിരുവനന്തപുരം\nasianetnews.com", setOf(NEWS)),

            // ---------------------------------------------------------------- bills
            Sample("kseb bill", "KSEB Ltd\nConsumer No 1156789012345\nBill Date 01/12/2026\nDue Date 11/12/2026\nUnits consumed 210\nBill Amount ₹1,240.00\nPay Now", setOf(BILLS), ok = setOf(DOCUMENTS), file = shot("KSEB")),
            Sample("airtel postpaid", "airtel\nYour bill for Nov 2026\nTotal amount ₹ 599.00\nDue by 05 Dec 2026\nPay now", setOf(BILLS), file = shot("Airtel Thanks")),
            Sample("gpay payment success", "Google Pay\nPaid to KSEB Ltd\n₹1,240\nPayment successful\nUPI transaction ID 434512345678\n4 Dec 2026, 10:15 am", setOf(FINANCE), ok = setOf(BILLS), file = shot("Google Pay")),

            // ---------------------------------------------------------------- tickets
            Sample("irctc ticket", "IRCTC\nPNR 4512345678\nTrain No 12625 KERALA EXP\nFrom ERS To NDLS\nDate of Journey 12-Dec-2026\nCoach S5 Berth 32\nPassenger Rahul Kumar 32 M CNF", setOf(TICKETS), ok = setOf(DOCUMENTS, TRAVEL), file = shot("IRCTC Rail Connect")),
            Sample("bookmyshow", "BookMyShow\nLokah Chapter 1 (U/A)\nMalayalam, 2D\nSat, 06 Dec | 07:30 PM\nPVR Lulu Kochi\nAUDI 3 Seats: H12, H13\nBooking ID: ABCD123\nTicket", setOf(TICKETS), ok = setOf(MEMES), file = shot("BookMyShow")),
            Sample("indigo boarding pass", "IndiGo\nBoarding Pass\nCOK → BLR\n6E 6421\nGate 4 Seat 12A\nBoarding 06:10\nPNR ABC123", setOf(TICKETS), ok = setOf(TRAVEL, DOCUMENTS), file = shot("IndiGo")),

            // ---------------------------------------------------------------- IDs (real ones)
            Sample("aadhaar card", "Government of India\nRahul Kumar\nDOB: 12/05/1990\nMALE\n2345 6789 0124\nAadhaar - Aam Aadmi ka Adhikar", setOf(PERSONAL), path = "Download/", file = "aadhaar.jpg", w = 1200, h = 800),
            Sample("pan card", "INCOME TAX DEPARTMENT\nGOVT. OF INDIA\nPermanent Account Number Card\nABCPK1234F\nRAHUL KUMAR\nDate of Birth 12/05/1990", setOf(PERSONAL), path = CAMERA, file = "IMG_20261201_101010.jpg", w = 4000, h = 3000),
            Sample("driving licence", "Union of India\nDriving Licence\nKL07 20190001234\nName: Rahul Kumar\nDate of Birth 12-05-1990\nValid Till 11-05-2040\nTransport Department Kerala", setOf(PERSONAL), path = CAMERA, file = "IMG_2.jpg", w = 4000, h = 3000),

            // ---------------------------------------------------------------- ID look-alikes
            Sample("passport seva appointment news", "How to apply for a passport online\nVisit the Passport Seva website, fill the form and book an appointment.\nRead more", setOf(), ok = setOf(NEWS, EDUCATION, TRAVEL)),
            Sample("chat mentioning aadhaar", "Amma\nDid you send the aadhaar copy?\nYes sent\nOk thanks\nType a message", setOf(), ok = setOf(SOCIAL), file = shot("WhatsApp")),
            Sample("order id digits", "Your order 4012 3456 7890 has shipped\nTrack package\nAmazon", setOf(), ok = setOf(ADS), file = shot("Amazon Shopping")),
            Sample("phone number contact", "Rahul\nMobile 98470 12345\nWhatsApp\nCall\nMessage", setOf(), ok = setOf(SOCIAL), file = shot("Contacts")),
            Sample("gst invoice not pan", "TAX INVOICE\nInvoice No 123\nGSTIN 32ABCPK1234F1Z5\nCGST 9% SGST 9%\nTotal ₹1,180", setOf(BILLS), ok = setOf(DOCUMENTS)),

            // ---------------------------------------------------------------- medical
            Sample("prescription", "Dr. Anil Kumar MBBS MD\nCity Hospital, Kochi\nPatient: Rahul 32/M\nRx\nTab Paracetamol 650 mg 1-0-1 x 5 days\nSyp Ascoril 10 ml TDS", setOf(MEDICAL), ok = setOf(DOCUMENTS), path = CAMERA, file = "IMG_3.jpg", w = 3000, h = 4000),
            Sample("lab report", "DDRC Agilus\nComplete Blood Count\nHaemoglobin 14.2 g/dL 13.0-17.0\nWBC 7800 /cumm\nPlatelet count 2.5 lakhs\nReferred by Dr. Anil", setOf(MEDICAL), ok = setOf(DOCUMENTS), path = "Download/", file = "report.jpg", w = 1240, h = 1754),
            Sample("hospital ad", "Aster Medcity\nBook a doctor appointment\nCardiology | Orthopaedics\nCall 0484 6699999", setOf(), ok = setOf(MEDICAL, ADS)),

            // ---------------------------------------------------------------- forwards, wishes, festivals, religion
            Sample("good morning forward", "Good Morning\nHave a blessed day", setOf(FORWARDS), ok = setOf(RELIGIOUS), path = WA, file = "IMG-20261201-WA0001.jpg", w = 1080, h = 1080),
            Sample("onam wishes", "Happy Onam\nഎല്ലാവർക്കും ഓണാശംസകൾ", setOf(FESTIVALS), ok = setOf(FORWARDS), path = WA, file = "IMG-20261201-WA0002.jpg", w = 1080, h = 1080),
            Sample("christmas", "Merry Christmas and a Happy New Year", setOf(FESTIVALS), ok = setOf(FORWARDS, RELIGIOUS), path = WA, file = "IMG-20261201-WA0003.jpg", w = 1080, h = 1080),
            Sample("temple festival poster", "Sree Krishna Temple\nUtsavam 2026\nDecember 10 to 17\nAll devotees are welcome", setOf(RELIGIOUS), ok = setOf(EVENTS, FESTIVALS, FORWARDS), path = WA, file = "IMG-20261201-WA0004.jpg", w = 1080, h = 1350),

            // ---------------------------------------------------------------- memes, social
            Sample("meme", "When you open the fridge for the 10th time\nand nothing new appears\nlol", setOf(MEMES), ok = setOf(FORWARDS), path = WA, file = "IMG-20261201-WA0005.jpg", w = 1080, h = 1080),
            Sample("instagram post", "Instagram\nkochi_foodie\nLiked by rahul and 1,234 others\nView all 56 comments\nReels", setOf(SOCIAL), ok = setOf(FOOD), file = shot("Instagram")),
            Sample("whatsapp chat", "Rahul\nonline\nhi\nare you coming today?\nyes, 5 pm\nok see you\nType a message", setOf(), ok = setOf(SOCIAL), file = shot("WhatsApp")),

            // ---------------------------------------------------------------- finance, tech, sports, politics, education
            Sample("zerodha", "Kite\nPositions\nNIFTY 24500 CE\nP&L +1,250.00\nHoldings\nSENSEX 81,200 ▲ 0.45%", setOf(FINANCE), file = shot("Kite")),
            Sample("bank sms debited", "Messages\nYour A/c XX1234 debited by Rs 2,000.00 on 04-12-26 UPI Ref 434512345678. Not you? Call 1800...", setOf(FINANCE), file = shot("Messages")),
            Sample("phone specs", "Samsung Galaxy S25 Ultra\nSpecifications\nSnapdragon 8 Elite\n12 GB RAM, 256 GB\n200 MP camera\n5000 mAh battery\nAndroid 15", setOf(TECH), ok = setOf(ADS)),
            Sample("cricket score", "India vs Australia\n3rd ODI\nIND 287/6 (50 ov)\nAUS 210/4 (38.2 ov)\nKohli 102 (98)\nwicket", setOf(SPORTS), ok = setOf(NEWS), file = shot("Cricbuzz")),
            Sample("election poster", "Vote for LDF\nVijayippikkuka\nSymbol: Hammer, Sickle and Star\nNiyamasabha Election 2026", setOf(POLITICS), ok = setOf(FORWARDS), path = WA, file = "IMG-20261201-WA0006.jpg", w = 1080, h = 1350),
            Sample("study notes", "Chapter 4: Photosynthesis\nNotes\n6CO2 + 6H2O → C6H12O6 + 6O2\nChlorophyll absorbs light energy\nImportant for exam", setOf(EDUCATION), ok = setOf(NOTES), path = CAMERA, file = "IMG_4.jpg", w = 3000, h = 4000),

            // ---------------------------------------------------------------- travel, food, QR, warranty, events
            Sample("hotel booking", "MakeMyTrip\nHotel booking confirmed\nThe Leela Kovalam\nCheck-in 20 Dec 2026\nCheck-out 22 Dec 2026\n2 Adults\nBooking ID NH7123456", setOf(TRAVEL), ok = setOf(TICKETS), file = shot("MakeMyTrip")),
            Sample("recipe", "Kerala Fish Curry Recipe\nIngredients\n500 g fish\n2 tbsp coconut oil\n1 tsp mustard seeds\nMethod: heat oil, add mustard", setOf(FOOD), path = WA, file = "IMG-20261201-WA0007.jpg", w = 1080, h = 1350),
            Sample("upi qr", "Scan & Pay\nUPI\nBHIM\nPhonePe GPay Paytm\nRahul Stores", setOf(QR), ok = setOf(FINANCE), path = CAMERA, file = "IMG_5.jpg", w = 3000, h = 4000),
            Sample("warranty card", "Warranty Card\nModel: LG 1.5 Ton AC\nSerial No: 409KXYZ1234\nDate of purchase 10/11/2026\nWarranty period: 1 year comprehensive", setOf(WARRANTY), ok = setOf(DOCUMENTS), path = CAMERA, file = "IMG_6.jpg", w = 3000, h = 4000),
            Sample("wedding invitation", "Wedding Invitation\nRahul weds Priya\nOn Sunday, 14 December 2026 at 11 am\nVenue: St. Mary's Church, Kochi\nReception at 6 pm", setOf(EVENTS), ok = setOf(RELIGIOUS, FORWARDS), path = WA, file = "IMG-20261201-WA0008.jpg", w = 1080, h = 1350),

            // ---------------------------------------------------------------- photos and posters by their labels
            Sample("rainbow poster", "മഴവില്ലിന് ഏഴ് നിറങ്ങൾ എങ്ങനെ വരുന്നു", setOf(NATURE), ok = setOf(EDUCATION),
                path = "Download/", file = "1000028702.png", w = 941, h = 1672,
                labels = listOf("Sky" to .92f, "Cloud" to .88f, "Rainbow" to .8f, "Leaf" to .75f, "Plant" to .7f, "Vegetable" to .7f, "Fruit" to .62f)),
            Sample("biryani photo", "", setOf(FOOD), path = CAMERA, file = "IMG_7.jpg", w = 4000, h = 3000,
                labels = listOf("Food" to .95f, "Cuisine" to .9f, "Dish" to .85f, "Tableware" to .7f)),
            Sample("beach photo", "", setOf(NATURE), ok = setOf(TRAVEL), path = CAMERA, file = "IMG_8.jpg", w = 4000, h = 3000,
                labels = listOf("Beach" to .9f, "Sea" to .85f, "Sky" to .8f, "Cloud" to .7f)),

            Sample("sunset wallpaper-like photo", "", setOf(NATURE), path = CAMERA, file = "IMG_9.jpg", w = 4000, h = 3000,
                labels = listOf("Sunset" to .9f, "Sky" to .85f, "Cloud" to .7f, "Tree" to .6f)),
            Sample("coffee cup on table", "", setOf(FOOD), path = CAMERA, file = "IMG_10.jpg", w = 4000, h = 3000,
                labels = listOf("Coffee" to .9f, "Cup" to .85f, "Tableware" to .7f, "Drink" to .7f)),
            Sample("motivational quote over mountains", "Believe in yourself\nand all that you are", setOf(), ok = setOf(NATURE, FORWARDS, MEMES),
                path = "Download/", file = "quote.jpg", w = 1080, h = 1350, labels = listOf("Mountain" to .85f, "Sky" to .8f)),
            Sample("malayalam health tips poster", "ആരോഗ്യ ടിപ്സ്\nദിവസവും 8 ഗ്ലാസ് വെള്ളം കുടിക്കുക", setOf(), ok = setOf(MEDICAL, EDUCATION, FORWARDS),
                path = WA, file = "IMG-20261201-WA0009.jpg", w = 1080, h = 1350, labels = listOf("Drink" to .7f, "Water" to .6f)),

            // ---------------------------------------------------------------- more look-alikes
            Sample("youtube video page", "YouTube\nKerala Fish Curry | Easy Recipe\n1.2M views 2 years ago\nSubscribe\nLike Share Download", setOf(FOOD), ok = setOf(SOCIAL), file = shot("YouTube")),
            Sample("food delivery receipt", "Zomato\nOrder delivered\nChicken Biryani x 2\nItem total ₹640\nTaxes ₹32\nGrand total ₹672\nPaid via UPI", setOf(FOOD), ok = setOf(BILLS, FINANCE, ADS), file = shot("Zomato")),
            Sample("job offer forward", "We are hiring!\nSales Executive\nSalary 15,000 - 25,000\nSend CV to hr@abc.com\nCall 9847012345", setOf(), ok = setOf(ADS, FORWARDS),
                path = WA, file = "IMG-20261201-WA0010.jpg", w = 1080, h = 1350),
            Sample("electricity tariff news", "KSEB revises electricity tariff from January\nThe Kerala State Electricity Regulatory Commission approved the hike.\nUpdated: 04 December 2026, 06:10 PM IST", setOf(NEWS), ok = setOf(POLITICS, BILLS)),
            Sample("medicine shopping", "1mg\nDolo 650 Tablet\nstrip of 15 tablets\n₹30.91 MRP ₹33.60 8% off\nAdd to cart", setOf(), ok = setOf(ADS, MEDICAL), file = shot("Tata 1mg")),
            Sample("chat with bill words", "Shop\nyour bill is ready\nok I will pay tomorrow\nType a message", setOf(), ok = setOf(SOCIAL, BILLS), file = shot("WhatsApp")),
            Sample("train live status", "Where is my Train\n16301 Venad Express\nArrived Ernakulam Jn 10:12\nDelay 5 min\nNext: Aluva", setOf(), ok = setOf(TICKETS, TRAVEL), file = shot("Where is my Train")),

            // ---------------------------------------------------------------- course ads with "certificate" (must not be Documents or ID)
            Sample("course ad digital profit", "വീട്ടിലിരുന്ന് വിൽക്കാം\nവരുമാനം നേടാം\nVineesh Rohini's\nDIGITAL PROFIT\nBlue Print\nPDF\n2 hr Recorded Session\nMalayalam Language\n7 Modules\nCertificate\nSPECIAL OFFER\nNow Only ₹1000\nVINEESH ROHINI\nGoogle & amazon Certified",
                setOf(ADS), ok = setOf(EDUCATION, FINANCE, TECH), path = WA, file = "IMG-20250909-WA0076.jpg", w = 1280, h = 1280),
            Sample("course ad passive income", "ഓൺലൈൻ ആയി സമ്പാദിക്കുക\nനിങ്ങളുടെ ഒരു സ്വപ്നമാണോ ?\nPassive Income\nMastery\nCourse | മലയാളം\nDaily 100 To Rs 1000\nBy using Internet / Smart Phone / Computer\nMalayalam Language\nFree Certificate\nFree Online Jobs Mastery Book\nFree Digital Marketing Course\nFree 1 Lakh Worth Digital Products\nFEES : 3000/-\nREGISTER NOW\nVineesh Rohini\nGoogle & Amazon Certified",
                setOf(ADS), ok = setOf(EDUCATION, FINANCE, TECH), path = WA, file = "IMG-20250911-WA0042.jpg", w = 1600, h = 1600),
            Sample("course ad 7 days", "VINEESH ROHINI'S\nPASSIVE INCOME\nMASTERY\nPASSIVE INCOME MASTERY COURSE\nDaily 100 To Rs 1000\nBy using Internet / Smart Phone / Computer\nDaily 15 Min Training\nMalayalam Language\nFree Certificate\nFree Online Jobs Mastery Book\nFree Digital Marketing Course\nSPECIAL OFFER\n7 DAYS ONLINE SESSION\nJOIN NOW\nFees : Rs 3000/-",
                setOf(ADS), ok = setOf(EDUCATION, FINANCE, TECH), path = WA, file = "IMG-20250908-WA0013.jpg", w = 720, h = 1280),
            Sample("course ad ecommerce", "ഇനി നിങ്ങൾക്കും തുടങ്ങാം\nഇ കോമേഴ്സ്\nബിസിനസ്\nVineesh Rohini\nGoogle & Amazon Certified\nE-commerce\nBootcamp\nCourse | മലയാളം\n6 Modules\nMalayalam Language\nFree Certificate\nProfessional Digital Marketing Course\nPremium Digital Marketing E-Books\nFree 1 Lakh Worth Digital Products\nlearn.vineeshrohini.com\nFee : Rs 5000/-",
                setOf(ADS), ok = setOf(EDUCATION, FINANCE, TECH), path = WA, file = "IMG-20250916-WA0039.jpg", w = 1600, h = 1600),
            Sample("real course certificate", "CERTIFICATE OF COMPLETION\nThis is to certify that\nRahul Kumar\nhas successfully completed the course\nDigital Marketing Fundamentals\nDate: 10 November 2026\nDirector", setOf(PERSONAL), ok = setOf(DOCUMENTS, EDUCATION),
                path = "Download/", file = "certificate.jpg", w = 1754, h = 1240),

            // ---------------------------------------------------------------- app screens that should stay unsorted
            Sample("settings screen", "Settings\nNetwork & internet\nConnected devices\nApps\nNotifications\nBattery 78%\nStorage 64% used", setOf(), ok = setOf(TECH), file = shot("Settings")),
            Sample("play store update", "Gallery Organiser\nUpdated on 5 Dec 2026\nInstall\n4.5 ★ 1K reviews", setOf(), ok = setOf(TECH), file = shot("Play Store")),
            Sample("maps", "Google Maps\nKochi to Munnar\n4 hr 10 min (128 km)\nvia NH85\nStart", setOf(TRAVEL), file = shot("Maps")),
        )
    }
}
