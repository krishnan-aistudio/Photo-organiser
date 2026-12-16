/*
  FILE OVERVIEW
  End-to-end test of smart organisation on real MediaStore files: scan, OCR, categories, receipts,
  screenshots, tickets, search, and no repeated work on a second scan.
*/

package com.promptphotos.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.promptphotos.app.work.TextReadWorker
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.DocCollection
import com.promptphotos.app.domain.DocType
import com.promptphotos.app.domain.KeywordSearcher
import com.promptphotos.app.domain.QueryParser
import com.promptphotos.app.domain.ScreenshotType
import com.promptphotos.app.domain.SearchFilters
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole pipeline on a real Android system: files in MediaStore → background scan
 * (ML Kit labels, and OCR of text-like pictures, on the device) → categories, screenshot type and document
 * details in Room → smart albums and search. No mock data.
 */
@RunWith(AndroidJUnit4::class)
class SmartOrganisationE2ETest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = SampleMedia(ctx)

    @After fun tearDown() {
        val uris = media.uris.map { it.toString() }
        media.deleteAll()
        Library.get(ctx).forget(uris)
    }

    // Test: Scan organises real files and does not repeat work.
    @Test fun scanOrganisesRealFilesAndDoesNotRepeatWork() = runBlocking {
        val set = media.createSet().mapValues { it.value.toString() }
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork())

        val lib = Library.get(ctx)
        val items = MediaRepo.query(ctx, includeVideos = true).filter { it.uri in set.values }
        assertEquals("all four test files are visible in MediaStore", 4, items.size)

        // The scan reads text (OCR) in text-like pictures: the receipt and ticket (named so) and the payment screenshot.
        val receiptUri = set.getValue("receipt")
        assertTrue("receipt text read by the scan", lib.textRead(receiptUri))
        assertTrue("receipt text found by the scan", lib[receiptUri]!!.text.isNotBlank())
        assertTrue("screenshot text read by the scan", lib.textRead(set.getValue("payment")))
        assertTrue("ticket text read by the scan", lib.textRead(set.getValue("ticket")))
        assertFalse("ordinary photo left for Read text", lib.textRead(set.getValue("photo")))
        // "Read text in all photos" reads the rest.
        assertTrue(TestListenableWorkerBuilder<TextReadWorker>(ctx).setInputData(workDataOf(TextReadWorker.KEY_ALL to true)).build().doWork() is ListenableWorker.Result.Success)
        assertTrue(lib.textRead(receiptUri))
        val photos = items.associate { m -> set.entries.first { it.value == m.uri }.key to lib.photo(m) }

        // Every file was analysed and categorised, with the result saved.
        items.forEach { m ->
            assertNotNull("analysed: ${m.name}", lib[m.uri])
            assertTrue("categorised: ${m.name}", lib.isCategorised(m.uri))
            assertFalse(lib.needsIndex(m)); assertFalse(lib.needsSmart(m))
        }

        // The receipt: OCR found the text and the totals.
        val receipt = photos.getValue("receipt")
        assertTrue("receipt text: " + receipt.info!!.text.replace("\n", " | "), receipt.info.text.contains("Grand Total", ignoreCase = true))
        assertTrue(receipt.inCategory(Category.RECEIPTS))
        assertTrue(receipt.docType == DocType.INVOICE || receipt.docType == DocType.RECEIPT)
        assertEquals("567.00", receipt.doc?.amount)
        assertEquals("CM-20931", receipt.doc?.reference)

        // The screenshot: found from its name and folder, sorted as a payment by its text.
        val pay = photos.getValue("payment")
        assertTrue(pay.inCategory(Category.SCREENSHOTS))
        assertEquals("screenshot text: " + pay.info?.text?.replace("\n", " | "), ScreenshotType.PAYMENT, pay.screenshotType)

        // The ticket: a travel document.
        val ticket = photos.getValue("ticket")
        assertEquals("ticket text: " + ticket.info?.text?.replace("\n", " | "), DocCollection.TICKETS, ticket.docType?.collection)

        // The plain picture: has quality measurements and is not a document.
        val photo = photos.getValue("photo")
        assertNotNull(photo.quality)
        assertFalse(photo.inCategory(Category.DOCUMENTS))

        // Search over the real results.
        val all = photos.values.toList()
        fun find(q: String) = KeywordSearcher.search(QueryParser.parse(q), all, SearchFilters(), Long.MAX_VALUE).map { it.media.uri }.toSet()
        assertEquals(setOf(pay.media.uri), find("screenshots containing payment details"))
        assertTrue(find("train ticket").contains(ticket.media.uri))
        assertTrue(find("cafe").contains(receipt.media.uri))

        // A second scan finds nothing to redo for these files.
        val before = items.map { lib.photo(it).info!!.indexedAt }
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<ScanWorker>(ctx).build().doWork())
        assertEquals(before, items.map { lib.photo(it).info!!.indexedAt })
    }
}
