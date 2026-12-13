/*
  FILE OVERVIEW
  JVM unit tests for document and screenshot intelligence: document types, totals, dates, merchants,
  references, identity privacy, screenshot detection and screenshot types.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.DocCollection
import com.promptphotos.app.domain.DocType
import com.promptphotos.app.domain.DocumentIntel
import com.promptphotos.app.domain.ScreenshotIntel
import com.promptphotos.app.domain.ScreenshotType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Tests for DocumentIntel and ScreenshotIntel. */
class DocumentAndScreenshotTest {
    private val shot = Fx.media(1, path = "Pictures/Screenshots/", name = "Screenshot_20240305-101010.png", mime = "image/png", w = 1080, h = 2400)

    // ---------------------------------------------------------------- screenshots

    // Test: Screenshot detection uses metadata first.
    @Test fun screenshotDetectionUsesMetadataFirst() {
        assertEquals(0.99f, ScreenshotIntel.confidence(shot, ""), 0.001f)
        assertEquals(0f, ScreenshotIntel.confidence(Fx.media(2), "lots of text here and more and more and more text"), 0.001f)
        // A tall PNG full of text outside the camera folder: only "possibly".
        val png = Fx.media(3, path = "Download/", name = "image.png", mime = "image/png", w = 1080, h = 2340)
        assertEquals(0.6f, ScreenshotIntel.confidence(png, "x".repeat(50)), 0.001f)
        assertEquals(0f, ScreenshotIntel.confidence(Fx.media(4, mime = "video/mp4", path = "Pictures/Screenshots/"), ""), 0.001f)
    }

    // Test: Payment screenshot.
    @Test fun paymentScreenshot() {
        val t = "Payment successful\n₹1,250 paid to Ramesh Kirana\nUPI transaction ID 412345678901\nDebited from HDFC Bank"
        assertEquals(ScreenshotType.PAYMENT, ScreenshotIntel.classify(shot, t))
    }

    // Test: Shopping screenshot.
    @Test fun shoppingScreenshot() {
        val t = "Order ID 403-1234567-1234567\nArriving Tuesday\nTrack package\nSold by Cloudtail\nQty: 1 Price ₹799"
        assertEquals(ScreenshotType.SHOPPING, ScreenshotIntel.classify(shot, t))
    }

    // Test: Travel screenshot.
    @Test fun travelScreenshot() {
        val t = "PNR 4521367890\nTrain 12951 Mumbai Rajdhani\nCoach B2 Berth 34\nDeparture 17:00 Boarding at BCT"
        assertEquals(ScreenshotType.TRAVEL, ScreenshotIntel.classify(shot, t))
    }

    // Test: Chat screenshot from times and app name.
    @Test fun chatScreenshotFromTimesAndAppName() {
        val t = "Mom\nonline\nDid you eat? 10:41 am\nYes 10:42 am\nOk 10:45 am"
        assertEquals(ScreenshotType.CHAT, ScreenshotIntel.classify(shot, t))
        val wa = shot.copy(name = "Screenshot_20240305-101010_WhatsApp.jpg")
        assertEquals(ScreenshotType.CHAT, ScreenshotIntel.classify(wa, "hello"))
    }

    // Test: Social screenshot.
    @Test fun socialScreenshot() {
        val t = "1,204 likes\nLiked by priya and others\nView all 87 comments\nFollowers 2,301 Following 400"
        assertEquals(ScreenshotType.SOCIAL, ScreenshotIntel.classify(shot, t))
    }

    // Test: Unclear screenshot is general information.
    @Test fun unclearScreenshotIsGeneralInformation() {
        assertEquals(ScreenshotType.INFO, ScreenshotIntel.classify(shot, "Settings\nWi-Fi\nBluetooth"))
    }

    // ---------------------------------------------------------------- documents

    // Test: Document types.
    @Test fun documentTypes() {
        assertEquals(DocType.BILL, DocumentIntel.classify("MSEDCL Electricity bill\nConsumer No 0123\nBill amount Rs. 1,840.00\nDue date 15/03/2024"))
        assertEquals(DocType.INVOICE, DocumentIntel.classify("TAX INVOICE\nSold by: Appario Retail\nGSTIN 29AAA\nQty 1 Unit price 999.00\nIGST 18%"))
        assertEquals(DocType.TICKET, DocumentIntel.classify("Electronic Reservation Slip\nPNR 8423456789\nTrain No 12951\nPassenger Coach B2 Berth 21"))
        assertEquals(DocType.IDENTITY, DocumentIntel.classify("GOVERNMENT OF INDIA\nName\nDate of Birth 01/01/1990\nMale"))
        assertEquals(DocType.GENERAL, DocumentIntel.classify("Chapter 4. The water cycle describes how water evaporates from the surface of the earth."))
        assertNull(DocumentIntel.classify("hi"))
        assertEquals(DocCollection.INVOICES, DocType.RECEIPT.collection)
    }

    // Test: Receipt fields are extracted.
    @Test fun receiptFieldsAreExtracted() {
        val text = """
            Cafe Mocha
            Bandra West, Mumbai
            Bill No: CM-20931
            Date: 12/03/2024 Time 8:15 PM
            Cappuccino 2 360.00
            Subtotal 540.00
            CGST 2.5% 13.50
            SGST 2.5% 13.50
            Grand Total ₹567.00
            Thank you, visit again
        """.trimIndent()
        val d = DocumentIntel.extract(text, DocumentIntel.classify(text), ZoneOffset.UTC)
        assertEquals("Cafe Mocha", d.merchant)
        assertEquals("567.00", d.amount)
        assertEquals("INR", d.currency)
        assertEquals("CM-20931", d.reference)
        assertEquals(LocalDate.of(2024, 3, 12).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), d.date)
    }

    // Test: Subtotal is not the total.
    @Test fun subtotalIsNotTheTotal() {
        assertEquals("100.00" to null, DocumentIntel.amount("Subtotal 90.00\nTotal 100.00"))
    }

    // Test: Indian amount format and paid to.
    @Test fun indianAmountFormatAndPaidTo() {
        val text = "Payment successful\n₹1,25,000.00\nPaid to Sharma Electronics\nUPI Ref No 312345678901\n5 Mar 2024, 10:02 am"
        val d = DocumentIntel.extract(text, null, ZoneOffset.UTC)
        assertEquals("125000.00", d.amount)
        assertEquals("Sharma Electronics", d.merchant)
        assertEquals("312345678901", d.reference)
        assertEquals(LocalDate.of(2024, 3, 5), java.time.Instant.ofEpochMilli(d.date!!).atZone(ZoneOffset.UTC).toLocalDate())
    }

    // Test: Dates in several formats.
    @Test fun datesInSeveralFormats() {
        assertEquals(LocalDate.of(2024, 1, 31), DocumentIntel.date("Invoice date 2024-01-31"))
        assertEquals(LocalDate.of(2023, 12, 25), DocumentIntel.date("Dec 25, 2023"))
        assertEquals(LocalDate.of(2024, 2, 7), DocumentIntel.date("07-02-24"))
        // Can't be day-first (13 isn't a month), so it is read month-first.
        assertEquals(LocalDate.of(2024, 3, 13), DocumentIntel.date("03/13/2024"))
        assertNull(DocumentIntel.date("No date here 99/99/9999"))
    }

    // Test: Reference needs adigit.
    @Test fun referenceNeedsADigit() {
        assertNull(DocumentIntel.reference("Order number pending"))
        assertEquals("OD123456789", DocumentIntel.reference("Order ID: OD123456789"))
    }

    // Test: Identity documents get no numbers extracted.
    @Test fun identityDocumentsGetNoNumbersExtracted() {
        val text = "Income Tax Department\nPermanent Account Number\nABCDE1234F\nDate of Birth 01/01/1990"
        val d = DocumentIntel.extract(text, DocumentIntel.classify(text))
        assertEquals(DocType.IDENTITY, d.type)
        assertNull(d.reference); assertNull(d.amount); assertNull(d.date); assertNull(d.merchant)
    }
}
