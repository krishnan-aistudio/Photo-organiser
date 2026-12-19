/*
  FILE OVERVIEW
  JVM unit tests for search (query parsing, relative dates, keyword matching, filters) and smart
  albums (recent, viewed, favourites, documents, best photos, sorting).
*/

package com.promptphotos.app

import com.promptphotos.app.domain.AlbumContext
import com.promptphotos.app.domain.AlbumSort
import com.promptphotos.app.domain.Analysis
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.DateFilter
import com.promptphotos.app.domain.DocCollection
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.KeywordSearcher
import com.promptphotos.app.domain.MediaFilter
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.QueryParser
import com.promptphotos.app.domain.ScreenshotType
import com.promptphotos.app.domain.SearchFilters
import com.promptphotos.app.domain.SmartAlbums
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Tests for QueryParser, KeywordSearcher and SmartAlbums. */
class SearchAndAlbumsTest {
    private val MB = 1024L * 1024
    private val zone = ZoneOffset.UTC
    private val now = LocalDate.of(2024, 6, 15).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun at(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli() + 3_600_000
    private fun info(vararg labels: String, text: String = "", sharp: Double? = 800.0, bright: Double? = 128.0) =
        IndexInfo(labels.map { it to 0.9f }, text, 1L, 0L, sharp, bright, 0.01)

    private val car = Photo(Fx.media(1, date = at(2023, 12, 20)), info("Car"))
    private val food = Photo(Fx.media(2, date = at(2024, 6, 10)), info("Food"))
    private val beach = Photo(Fx.media(3, date = at(2024, 5, 1)), info("Beach", "Sea"))
    private val payShot = Photo(
        Fx.media(4, date = at(2024, 6, 14), path = "Pictures/Screenshots/", name = "Screenshot_1.png", mime = "image/png"),
        info(text = "Payment successful ₹500 paid to Anil UPI transaction ID 1234567"),
    )
    private val bigVideo = Photo(Fx.media(5, date = at(2024, 1, 2), mime = "video/mp4", size = 300 * MB), null)
    private val doc = Photo(Fx.media(6, date = at(2024, 2, 2)), info(text = "Electronic Reservation Slip PNR 8423456789 Train No 12951 Passenger Coach B2 Berth 21 boarding"))
    private val all = listOf(car, food, beach, payShot, bigVideo, doc)

    private fun search(q: String, f: SearchFilters = SearchFilters()) =
        KeywordSearcher.search(QueryParser.parse(q, now, zone), all, f, 100 * MB, now).map { it.media.id }.toSet()

    // ---------------------------------------------------------------- parsing

    // Test: Parser understands the example queries.
    @Test fun parserUnderstandsTheExampleQueries() {
        assertEquals(setOf(Category.VEHICLES), QueryParser.parse("Find my car photos.", now, zone).categories)
        assertEquals(setOf(12), QueryParser.parse("Show photos from December.", now, zone).months)
        assertEquals(setOf(Category.FOOD), QueryParser.parse("Find food pictures.", now, zone).categories)
        val pay = QueryParser.parse("Show screenshots containing payment details.", now, zone)
        assertEquals(setOf(Category.SCREENSHOTS), pay.categories)
        assertEquals(ScreenshotType.PAYMENT, pay.screenshotType)
        assertTrue(pay.terms.isEmpty())
        assertEquals(listOf("beach"), QueryParser.parse("Find all beach photos.", now, zone).terms)
        val vids = QueryParser.parse("Show large videos.", now, zone)
        assertEquals(MediaFilter.VIDEOS, vids.media); assertTrue(vids.largeOnly)
        assertEquals(setOf(Category.DOCUMENTS), QueryParser.parse("Find photos containing documents.", now, zone).categories)
    }

    // Test: Parser screenshot search examples.
    @Test fun parserScreenshotSearchExamples() {
        val bill = QueryParser.parse("Electricity bill", now, zone)
        assertEquals(DocCollection.BILLS, bill.docCollection); assertEquals(listOf("electricity"), bill.terms)
        assertEquals(DocCollection.TICKETS, QueryParser.parse("Train ticket", now, zone).docCollection)
        assertEquals(listOf("order"), QueryParser.parse("Order ID", now, zone).terms)
        assertEquals(ScreenshotType.PAYMENT, QueryParser.parse("Payment confirmation", now, zone).screenshotType)
        assertEquals(DocCollection.TICKETS, QueryParser.parse("Booking details", now, zone).docCollection)
        assertEquals(listOf("#phone"), QueryParser.parse("Phone number", now, zone).terms)
    }

    // Test: Relative dates.
    @Test fun relativeDates() {
        val q = QueryParser.parse("photos last month", now, zone)
        assertEquals(LocalDate.of(2024, 5, 1).atStartOfDay(zone).toInstant().toEpochMilli(), q.from)
        assertEquals(LocalDate.of(2024, 6, 1).atStartOfDay(zone).toInstant().toEpochMilli(), q.until)
        assertEquals(2023, QueryParser.parse("cars 2023", now, zone).year)
        assertEquals(2023, QueryParser.parse("last year", now, zone).year)
    }

    // Test: Explanation is honest.
    @Test fun explanationIsHonest() {
        val e = QueryParser.parse("beach photos from December", now, zone).explain()
        assertTrue(e.any { it.contains("December") })
        assertTrue(e.any { it.contains("beach") && it.contains("labels") })
        assertFalse(KeywordSearcher.understandsImages)
    }

    // ---------------------------------------------------------------- matching

    // Test: Search finds the right items.
    @Test fun searchFindsTheRightItems() {
        assertEquals(setOf(1L), search("find my car photos"))
        assertEquals(setOf(1L), search("photos from December"))
        assertEquals(setOf(2L), search("food pictures"))
        assertEquals(setOf(4L), search("screenshots containing payment details"))
        assertEquals(setOf(3L), search("beach photos"))
        assertEquals(setOf(5L), search("show large videos"))
        assertEquals(setOf(6L), search("train ticket"))
        assertEquals(setOf(4L), search("anil"))
        assertTrue(search("giraffe").isEmpty())
    }

    // Test: Screen filters combine with query.
    @Test fun screenFiltersCombineWithQuery() {
        assertEquals(setOf(5L), search("", SearchFilters(media = MediaFilter.VIDEOS)))
        assertEquals(setOf(2L, 4L), search("", SearchFilters(date = DateFilter.WEEK)))
        assertEquals(setOf(3L, 6L), search("", SearchFilters(category = Category.TRAVEL))) // a train ticket is travel too
        assertTrue(search("car", SearchFilters(date = DateFilter.WEEK)).isEmpty())
    }

    // Test: Terms match whole word prefixes and plurals.
    @Test fun termsMatchWholeWordPrefixesAndPlurals() {
        val words = KeywordSearcher.tokenize("Tickets booked, order #4421")
        assertTrue(KeywordSearcher.termMatches("ticket", words))
        assertTrue(KeywordSearcher.termMatches("tickets", words))
        assertFalse(KeywordSearcher.termMatches("id", KeywordSearcher.tokenize("paid amount"))) // no substring matches
    }

    // ---------------------------------------------------------------- smart albums

    // Test: Smart albums are queries.
    @Test fun smartAlbumsAreQueries() {
        val ctx = AlbumContext(Analysis.compute(all, { null }, 100 * MB), viewed = mapOf(food.media.uri to 5L, car.media.uri to 9L), favourites = setOf(beach.media.uri), now = now)
        val albums = SmartAlbums.buildAll(all, ctx)
        assertEquals(listOf(1L, 2L), albums.getValue("viewed").map { it.media.id }) // most recently viewed first
        assertEquals(listOf(3L), albums.getValue("favourites").map { it.media.id })
        assertEquals(listOf(5L), albums.getValue("videos").map { it.media.id })
        assertEquals(listOf(5L), albums.getValue("large").map { it.media.id })
        assertEquals(listOf(4L), albums.getValue("screenshots").map { it.media.id })
        assertEquals(listOf(4L), albums.getValue("shot_payment").map { it.media.id })
        assertEquals(listOf(6L), albums.getValue("doc_tickets").map { it.media.id })
        assertTrue(albums.getValue("travel").any { it.media.id == 3L })
        // Recently added: last 30 days by date added (falls back to date taken).
        assertEquals(listOf(4L, 2L), albums.getValue("recent").map { it.media.id })
        assertEquals(SmartAlbums.ALL.size, albums.size)
    }

    // Test: screenshot types are chips inside the one Screenshots album, never separate tiles.
    @Test fun screenshotTypesLiveInsideScreenshots() {
        val kids = SmartAlbums.children("screenshots")
        assertEquals(ScreenshotType.entries.map { "shot_${it.key}" }, kids.map { it.key })
        assertEquals(ScreenshotType.entries.map { it.title }, kids.map { it.chip })
        assertTrue(SmartAlbums.ALL.filter { it.parent == null }.none { it.key.startsWith("shot_") })
    }

    // Test: Gallery favourites count.
    @Test fun galleryFavouritesCount() {
        val fav = Photo(Fx.media(9).copy(isFavorite = true), null)
        assertEquals(listOf(fav), SmartAlbums.byKey("favourites")!!.build(listOf(fav, car), AlbumContext()))
    }

    // Test: Best photos need quality and skip screenshots.
    @Test fun bestPhotosNeedQualityAndSkipScreenshots() {
        val blurry = Photo(Fx.media(10), info("Food", sharp = 30.0))
        val dark = Photo(Fx.media(11), info("Food", bright = 20.0))
        val best = SmartAlbums.best(listOf(food, blurry, dark, payShot), Analysis())
        assertEquals(listOf(food), best)
    }

    // Test: Album sorting.
    @Test fun albumSorting() {
        val a = Photo(Fx.media(1, size = 5, name = "b.jpg", date = 3), null)
        val b = Photo(Fx.media(2, size = 9, name = "A.jpg", date = 1), null)
        val c = Photo(Fx.media(3, size = 1, name = "c.jpg", date = 2), null)
        assertEquals(listOf(a, c, b), AlbumSort.NEWEST.apply(listOf(a, b, c)))
        assertEquals(listOf(b, c, a), AlbumSort.OLDEST.apply(listOf(a, b, c)))
        assertEquals(listOf(b, a, c), AlbumSort.LARGEST.apply(listOf(a, b, c)))
        assertEquals(listOf(b, a, c), AlbumSort.NAME.apply(listOf(a, b, c)))
    }

    // Test: Empty query is empty.
    @Test fun emptyQueryIsEmpty() {
        assertTrue(QueryParser.parse("  ", now, zone).isEmpty)
        assertNull(QueryParser.parse("cars", now, zone).screenshotType)
    }
}
