/*
  FILE OVERVIEW
  Performance test: 50,000 synthetic items through recompute, albums, insights and search, with
  timing printed and upper limits asserted.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.AlbumContext
import com.promptphotos.app.domain.Analysis
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.KeywordSearcher
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.QueryParser
import com.promptphotos.app.domain.SearchFilters
import com.promptphotos.app.domain.SmartAlbums
import com.promptphotos.app.domain.StorageInsights
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * A 50,000-item library: everything the screens work out after each change (analysis,
 * every smart album, storage insights) and a search must finish in a few seconds on a JVM,
 * so on a phone it stays in the background without blocking the UI.
 */
class LargeLibraryTest {
    private val labels = listOf("Food", "Dog", "Car", "Beach", "Selfie", "Tree", "Sky", "Building", "Cat", "Flower", "Hand")

    private fun library(n: Int): List<Photo> {
        val r = Random(7)
        return (1..n).map { i ->
            val video = i % 20 == 0
            val shot = i % 9 == 0
            val m = Fx.media(
                i.toLong(), size = r.nextLong(200_000, 8_000_000), date = 1_600_000_000_000L + i * 60_000L,
                mime = if (video) "video/mp4" else if (shot) "image/png" else "image/jpeg",
                path = if (shot) "Pictures/Screenshots/" else "DCIM/Camera/",
            )
            val text = when {
                shot && i % 2 == 0 -> "Payment successful ₹${i % 900} paid to Shop $i UPI transaction ID ${100000 + i}"
                i % 50 == 0 -> "TAX INVOICE GSTIN Grand Total ${i % 999}.00 Thank you"
                else -> ""
            }
            Photo(m, IndexInfo(listOf(labels[i % labels.size] to 0.85f, labels[(i * 7) % labels.size] to 0.6f), text, 1L, r.nextLong(), r.nextDouble(20.0, 900.0), r.nextDouble(30.0, 220.0), r.nextDouble(0.0, 0.3)))
        }
    }

    // Test: Fifty thousand items stay fast.
    @Test fun fiftyThousandItemsStayFast() {
        val photos = library(50_000)
        val t0 = System.nanoTime()
        val a = Analysis.compute(photos, { null }, 100L * 1024 * 1024)
        val albums = SmartAlbums.buildAll(photos, AlbumContext(a))
        val storage = StorageInsights.compute(photos, a, 100L * 1024 * 1024)
        val t1 = System.nanoTime()
        val res = KeywordSearcher.search(QueryParser.parse("screenshots containing payment details"), photos, SearchFilters(), Long.MAX_VALUE)
        val res2 = KeywordSearcher.search(QueryParser.parse("shop 4242"), photos, SearchFilters(), Long.MAX_VALUE)
        val t2 = System.nanoTime()
        val recomputeMs = (t1 - t0) / 1_000_000
        val searchMs = (t2 - t1) / 1_000_000
        println("50k items: recompute ${recomputeMs} ms, two searches ${searchMs} ms, albums=${albums.size}, payment results=${res.size}, recoverable=${storage.recoverableCount}")
        assertTrue(res.isNotEmpty() && res2.isNotEmpty())
        assertTrue("recompute took $recomputeMs ms", recomputeMs < 15_000)
        assertTrue("search took $searchMs ms", searchMs < 5_000)
    }
}
