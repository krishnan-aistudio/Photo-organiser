/*
  FILE OVERVIEW
  Finding photos by how they look (domain/PhotoSearch.kt): the shipped word list, search by description,
  "More like this" and same-scene groups, on the picture-model output of the 866 real pictures in visual-eval.tsv.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.Analysis
import com.promptphotos.app.domain.Confidence
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.KeywordSearcher
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.PictureFinder
import com.promptphotos.app.domain.PictureSearcher
import com.promptphotos.app.domain.PictureVector
import com.promptphotos.app.domain.PromptTable
import com.promptphotos.app.domain.QueryParser
import com.promptphotos.app.domain.SearchFilters
import com.promptphotos.app.domain.SearchWords
import com.promptphotos.app.domain.StorageInsights
import com.promptphotos.app.domain.VisualSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64
import java.util.Random

/** Tests of search by description, "More like this" and same-scene groups. */
class PhotoSearchTest {
    private val words = SearchWords.parse(File("src/main/assets/${PictureFinder.WORDS_ASSET}").readBytes())!!
    private val finder = PictureFinder(words, PromptTable.parse(File("src/main/assets/${VisualSort.SUBJECTS_ASSET}").readBytes())!!)
    private val searcher = PictureSearcher(finder)

    /** The labelled real pictures as photos an hour apart; the file name says what each shows ("sun_ocean_3"). */
    private val library: List<Photo> by lazy {
        javaClass.classLoader!!.getResource("visual-eval.tsv")!!.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.mapIndexed { i, line ->
            val c = line.split('\t')
            photo(i + 1L, i * 3_600_000L, PictureVector(Base64.getDecoder().decode(c[3])), c[0])
        }
    }

    // A neutral file name, so keyword search can't find the photo by it; the label is kept as the text's first word.
    private val label = HashMap<String, String>()
    private fun photo(id: Long, date: Long, v: PictureVector?, name: String = "", path: String = "DCIM/Camera/", sharp: Double = 300.0, visual: List<Pair<String, Float>> = emptyList(), dhash: Long = id * 0x9E3779B97F4A7C1L): Photo {
        val m = Fx.media(id, date = date, path = path)
        label[m.uri] = name
        return Photo(m, IndexInfo(emptyList(), "", 1L, dhash, sharp, visual = visual, picture = v))
    }

    private fun find(q: String, photos: List<Photo> = library) = searcher.search(QueryParser.parse(q), photos, SearchFilters(), Long.MAX_VALUE)
    private fun name(p: Photo) = label.getValue(p.media.uri)

    // Test: Words, plurals, everyday synonyms, phrases and small words are understood; unknown words are not guessed.
    @Test fun understandsDescriptions() {
        assertTrue(words.size > 3000)
        fun split(q: String) = finder.split(QueryParser.parse(q).look)
        assertEquals(listOf("red car"), split("red cars"))
        assertEquals(listOf("child", "beach"), split("kids on a beach"))
        assertEquals(listOf("child", "beach"), split("photos of two little children at the beach"))
        assertEquals(listOf("birthday cake"), split("birthday cake"))
        assertEquals(listOf("cup tea"), split("a cup of tea"))
        assertEquals(listOf("black white"), split("black and white"))
        assertEquals(listOf("auto rickshaw"), split("auto rickshaws"))
        assertNotNull(finder.describe(listOf("saree")))
        assertNull(split("ramesh beach"))
        assertNull(finder.describe(listOf("little")))
        assertNull(finder.describe(emptyList()))
    }

    // Test: No words that would sort people by ethnicity, religion, health or looks.
    @Test fun noWordsAboutWhatPeopleAre() {
        for (w in listOf("muslim", "hindu", "christian", "arab", "african", "asian", "fat", "ugly", "disabled", "gay", "criminal", "terrorist", "nude", "breast")) assertFalse(w, w in words)
    }

    // Test: Typing what is in a photo finds it among 866 pictures, though no name, label or text mentions it.
    @Test fun findsRealPhotosByDescription() {
        val report = StringBuilder()
        for ((q, part) in listOf("umbrella" to "umbrella", "lighthouse" to "lighthouse", "mosque" to "mosque", "laptop" to "laptop", "headphones" to "headphone",
            "wheelchair" to "wheelchair", "camera" to "camera", "x-ray" to "xray", "receipt paper" to "receipt", "ice cream" to "", "scissors" to "scissors", "chair" to "chair", "golf" to "golf")) {
            val got = find(q)
            if (part.isEmpty()) continue
            val top = got.take(3).count { part in name(it) }
            val found = got.count { part in name(it) }
            report.append("$q: ${got.size} shown, $found of ${library.count { part in name(it) }} found, top 3 right $top; ")
        }
        println(report)
        for ((q, part) in listOf("umbrella" to "umbrella", "lighthouse" to "lighthouse", "mosque" to "mosque", "laptop" to "laptop", "wheelchair" to "wheelchair", "scissors" to "scissors", "golf" to "golf")) {
            val got = find(q)
            assertTrue("$q: ${got.take(5).map(::name)}", got.size in 2..120 && part in name(got[0]) && part in name(got[1]))
        }
    }

    // Test: Dates still count, paper and videos stay with keyword search, and nothing changes without picture vectors.
    @Test fun worksTogetherWithKeywords() {
        val target = library.first { "lighthouse" in name(it) }
        assertTrue(target in find("lighthouse"))
        assertFalse(find("lighthouse from 2020").contains(target)) // taken in 1970
        assertTrue(searcher.looksFor(QueryParser.parse("red car")))
        for (q in listOf("payment screenshots", "receipts", "videos of dogs", "photos from last month", "xqzt")) assertFalse(q, searcher.looksFor(QueryParser.parse(q)))
        val old = library.take(50).map { it.copy(info = it.info!!.copy(picture = null)) }
        assertEquals(KeywordSearcher.search(QueryParser.parse("car"), old, SearchFilters(), Long.MAX_VALUE), find("car", old))
        assertEquals(listOf("Looks like \"red car\""), QueryParser.parse("red car").copy(pictured = true).explain())
    }

    // Test: "More like this" puts the same kind of picture first and never the photo itself.
    @Test fun moreLikeThis() {
        for (kind in listOf("xray", "receipt", "cal_laptop", "cal_watch", "food")) {
            val of = library.filter { name(it).startsWith(kind) }
            val right = of.map { p -> finder.alike(p, library).also { assertFalse(p in it) }.take(5) }.filter { it.isNotEmpty() }
            val share = right.flatten().count { name(it).startsWith(kind) }.toFloat() / right.flatten().size
            println("alike $kind: ${right.size} of ${of.size} have matches, $share right in the first 5")
            assertTrue("$kind $share", right.size >= of.size * 0.6 && share >= 0.8f)
        }
        assertTrue(finder.alike(library[0].copy(info = null), library).isEmpty())
    }

    /** The same picture seen a little differently. */
    private fun nudged(p: Photo, by: Double, seed: Long): PictureVector {
        val r = Random(seed); val b = p.info!!.picture!!
        return PictureVector.of(FloatArray(b.bytes.size) { (b.bytes[it] / b.length + r.nextGaussian() * by).toFloat() })
    }

    // Test: Shots of one scene minutes apart are one group, whatever their shape; other photos, later shots and paper are not.
    @Test fun sameSceneGroups() {
        val sea = library.first { "sun_ocean" in name(it) }; val food = library.first { name(it).startsWith("food") }
        val a = photo(1, 0, nudged(sea, 0.008, 1), sharp = 100.0)
        val b = photo(2, 60_000, nudged(sea, 0.008, 2), sharp = 800.0).let { it.copy(media = it.media.copy(width = 3000, height = 4000)) }
        val other = photo(3, 90_000, nudged(food, 0.008, 3))
        val later = photo(4, Detection.SCENE_WINDOW_MS + 1, nudged(sea, 0.008, 4))
        val g = Detection.sceneGroups(listOf(a, b, other, later), emptySet(), emptyList(), finder).single()
        assertEquals(listOf(a, b), g.items); assertEquals(b, g.keep); assertEquals(Confidence.SCENE, g.confidence)
        assertTrue(Detection.sceneGroups(listOf(a, b), setOf(a.media.uri), emptyList(), finder).isEmpty())

        val page = listOf(VisualSort.DONE to 1f, "@documents" to 0.9f)
        fun paper(p: Photo) = p.copy(info = p.info!!.copy(visual = page))
        assertTrue(Detection.sceneGroups(listOf(paper(a), paper(b)), emptySet(), emptyList(), finder).isEmpty())
        val shots = listOf(a, b).map { it.copy(media = it.media.copy(relPath = "Pictures/Screenshots/")) }
        assertTrue(Detection.sceneGroups(shots, emptySet(), emptyList(), finder).isEmpty())
    }

    // Test: Unrelated real photos taken in one go are almost never called one scene.
    @Test fun differentPhotosAreNotOneScene() {
        val everyday = library.filter { name(it).startsWith("flickr") || name(it).startsWith("food") }.mapIndexed { i, p -> p.copy(media = p.media.copy(dateTaken = i * 1000L)) }
        val n = Detection.sceneGroups(everyday, emptySet(), emptyList(), finder).size
        assertTrue("$n groups in ${everyday.size} photos", n <= 2)
    }

    // Test: Same-scene shots are listed but never suggested for deletion, and no photo's size counts twice.
    @Test fun sceneShotsAreNeverSuggestedForDeletion() {
        val sea = library.first { "sun_ocean" in name(it) }
        val a = photo(1, 0, nudged(sea, 0.008, 1), sharp = 900.0, dhash = 0L)
        val b = photo(2, 1000, nudged(sea, 0.008, 2), sharp = 300.0, dhash = 1L)
        val angle = photo(3, 60_000, nudged(sea, 0.008, 3), sharp = 1200.0, dhash = 0xFFFFFFFFL)
        val r = Analysis.compute(listOf(a, b, angle), { null }, Long.MAX_VALUE, finder)
        assertEquals(setOf(Confidence.HIGH, Confidence.SCENE), r.similar.map { it.confidence }.toSet())
        assertEquals(listOf(Confidence.HIGH), r.nearlySame.map { it.confidence })
        assertEquals(3, r.similarFiles)
        assertEquals(a.media.size + b.media.size, r.similarBytes)
        val advice = StorageInsights.compute(listOf(a, b, angle), r, Long.MAX_VALUE).recommendations.first { it.key == "similar" }
        assertEquals(setOf(b.media.uri), advice.uris)
    }

    // Test: 50,000 photos are searched, compared and grouped quickly enough for the background.
    @Test fun largeLibraryStaysFast() {
        val many = (1..50_000).map { i -> library[i % library.size].let { p -> p.copy(media = p.media.copy(id = i.toLong(), uri = "u$i", dateTaken = i * 30_000L)) } }
        finder.matching(finder.describe(listOf("beach"))!!, many.take(500)) // warm up
        val t0 = System.nanoTime(); find("red car", many)
        val t1 = System.nanoTime(); finder.alike(many[7], many)
        val t2 = System.nanoTime(); Detection.sceneGroups(many, emptySet(), emptyList(), finder)
        val t3 = System.nanoTime()
        val ms = listOf(t1 - t0, t2 - t1, t3 - t2).map { it / 1_000_000 }
        println("50k photos: search ${ms[0]} ms, alike ${ms[1]} ms, scenes ${ms[2]} ms")
        assertTrue("$ms", ms.all { it < 5_000 })
    }
}
