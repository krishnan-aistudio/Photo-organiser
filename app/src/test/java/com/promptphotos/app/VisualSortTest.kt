/*
  FILE OVERVIEW
  "Smart scan" (the picture model): the prompt table in the assets, the scores,
  how they are stored next to the ML Kit labels, how Smart Categories uses them, and the accuracy
  on 866 labelled pictures (their model embeddings are in test resources, see docs/VISUAL_SORT.md).
*/

package com.promptphotos.app

import com.promptphotos.app.data.LabelCodec
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Homes
import com.promptphotos.app.domain.NewCategories
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.IndexPolicy
import com.promptphotos.app.domain.PictureVector
import com.promptphotos.app.domain.PromptTable
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartClassifier
import com.promptphotos.app.smartcat.SmartMembership
import com.promptphotos.app.smartcat.StoredHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.Base64

/** Tests of the picture-model part of Smart Categories. */
class VisualSortTest {
    /** The prompt table shipped in the app. */
    private val table: PromptTable = PromptTable.parse(File("src/main/assets/${VisualSort.PROMPTS_ASSET}").readBytes())!!

    /** The subjects table shipped in the app. */
    private val subjects: PromptTable = PromptTable.parse(File("src/main/assets/${VisualSort.SUBJECTS_ASSET}").readBytes())!!
    /** The broad homes table. */
    private val homes: PromptTable = PromptTable.parse(File("src/main/assets/${VisualSort.HOMES_ASSET}").readBytes())!!

    /** Mean of one group's prompt vectors, normalised: a picture that is exactly that group. */
    private fun groupVector(group: String): FloatArray {
        val g = table.groups.indexOf(group)
        val v = FloatArray(table.dim)
        table.owner.forEachIndexed { i, o -> if (o == g) for (d in 0 until table.dim) v[d] += table.vectors[i * table.dim + d] }
        return VisualSort.normalise(v)
    }

    /** Top-level categories of a photo with these picture-model scores. */
    private fun top(visual: List<Pair<String, Float>>, path: String = "DCIM/Camera/", name: String = "IMG_20261201_101010.jpg", text: String = ""): Set<String> {
        val m = MediaItem(1, "content://media/external/images/media/1", name, path, path.trimEnd('/').substringAfterLast('/'), 1L, "image/jpeg", 4000, 3000, 1000)
        val p = Photo(m, IndexInfo(emptyList(), text, 1L, 0L, 500.0, visual = visual))
        return SmartMembership.effective(SmartClassifier.classify(p).hits.map { StoredHit(it.key, it.confidence, it.source) })
            .filterTo(HashSet()) { '.' !in it }
    }

    // Test: The model packed in the app is the exact file the prompt tables were made with, with its licence.
    @Test fun modelIsPackedInTheApp() {
        val model = File("src/main/assets/${VisualSort.MODEL_ASSET}").readBytes()
        val sha = MessageDigest.getInstance("SHA-256").digest(model).joinToString("") { "%02x".format(it) }
        assertEquals("c85a8a1f40c9fba89a945f77342544f49433a053fb0474dd5bc59164494939bb", sha)
        assertTrue(File("src/main/assets/visual/tinyclip-LICENSE.txt").readText().contains("Copyright (c) Microsoft Corporation"))
    }

    // Test: The prompt table in the assets has every group the classifier uses, with unit-length vectors.
    @Test fun promptTableLoads() {
        assertEquals(512, table.dim)
        assertTrue(table.groups.containsAll(listOf("food", "nature", "sports", "religious", "events", "bills", "notes", "travel", "tech", "memes", "selfies", "qr_codes", "documents", "charts",
            "festivals", "wishes", "wallpapers", "news", "id_cards", "medical", "other")))
        for (i in table.owner.indices) {
            var len = 0f
            for (d in 0 until table.dim) len += table.vectors[i * table.dim + d].let { it * it }
            assertEquals(1f, len, 1e-3f)
        }
    }

    // Test: A picture that matches the food prompts scores food first; shares add up to at most 1.
    @Test fun scoresPickTheMatchingGroup() {
        for (g in table.groups) {
            val s = VisualSort.scores(groupVector(g), table)
            assertEquals(g, s.first().first)
            assertTrue(s.sumOf { it.second.toDouble() } <= 1.0001)
        }
    }

    // Test: Scores are stored next to ML Kit labels and come back apart; the done mark is kept.
    @Test fun storedScoresSplitFromLabels() {
        val labels = listOf("Food" to 0.9f, "Plate" to 0.7f)
        val visual = VisualSort.toStored(listOf("food" to 0.83f, "other" to 0.21f))
        val (back, vis) = VisualSort.split(LabelCodec.decode(LabelCodec.encode(labels + visual)))
        assertEquals(labels, back)
        assertTrue(VisualSort.done(vis))
        assertEquals(0.83f, VisualSort.share(vis, "food"), 1e-6f)
        assertEquals("food" to 0.83f, VisualSort.best(vis))
        assertFalse(VisualSort.done(emptyList()))
        // Scores of an older version still count until the photo is matched again.
        val older = listOf("@visual_v1" to 1f, "@food" to 0.8f)
        assertFalse(VisualSort.done(older))
        assertTrue(VisualSort.looked(older))
        assertEquals("food" to 0.8f, VisualSort.best(older))
    }

    // Test: A strong match on a camera photo is shown on its own; a weaker one is only a hint.
    @Test fun strongMatchShowsWeakIsHint() {
        assertTrue(SmartCatalog.FOOD in top(VisualSort.toStored(listOf("food" to 0.85f))))
        assertTrue(SmartCatalog.NATURE in top(VisualSort.toStored(listOf("nature" to 0.9f))))
        assertTrue(SmartCatalog.SPORTS in top(VisualSort.toStored(listOf("sports" to 0.75f))))
        assertFalse(SmartCatalog.FOOD in top(VisualSort.toStored(listOf("food" to 0.6f))))
        assertTrue(top(VisualSort.toStored(listOf("other" to 0.9f))).none { it == SmartCatalog.FOOD || it == SmartCatalog.NATURE })
    }

    // Test: On screenshots and text-heavy pictures, and for receipts and boards, the model is only a hint.
    @Test fun hintOnlyForScreenshotsAndPaper() {
        val shot = top(VisualSort.toStored(listOf("food" to 0.9f)), path = "Pictures/Screenshots/", name = "Screenshot_20261201-101010_Chrome.jpg")
        assertFalse(SmartCatalog.FOOD in shot)
        assertFalse(SmartCatalog.DOCUMENTS in top(VisualSort.toStored(listOf("bills" to 0.95f))))
        assertFalse(SmartCatalog.NOTES in top(VisualSort.toStored(listOf("notes" to 0.95f))))
    }

    // Test: Gadgets and memes count on their own; a meme needs no "photo-like" picture (memes carry text) but a
    // screenshot stays a hint; selfies are only ever a hint (the model mixes them up with other photos of people).
    @Test fun gadgetsMemesSelfies() {
        assertTrue(SmartCatalog.TECH in top(VisualSort.toStored(listOf("tech" to 0.8f))))
        assertFalse(SmartCatalog.TECH in top(VisualSort.toStored(listOf("tech" to 0.6f))))
        val caption = "WHEN YOU OPEN THE FRIDGE FOR THE TENTH TIME\nAND STILL NOTHING NEW"
        assertTrue(SmartCatalog.MEMES in top(VisualSort.toStored(listOf("memes" to 0.8f)), path = "WhatsApp/Media/WhatsApp Images/", name = "IMG-20261201-WA0001.jpg", text = caption))
        assertFalse(SmartCatalog.MEMES in top(VisualSort.toStored(listOf("memes" to 0.8f)), path = "Pictures/Screenshots/", name = "Screenshot_20261201-101010_Chrome.jpg"))
        assertFalse(SmartCatalog.SELFIES in top(VisualSort.toStored(listOf("selfies" to 0.95f))))
    }

    // Test: Once the picture model has looked, ML Kit labels no longer decide food, nature, events or places (user rule
    // 2026-12-19, after an AI rainbow poster with "Food 55%" / "Vegetable 54%" labels went to Food); other labels still count.
    @Test fun modelReplacesOldLabelRules() {
        val m = MediaItem(1, "content://media/external/images/media/1", "IMG_1.jpg", "DCIM/Camera/", "Camera", 1L, "image/jpeg", 4000, 3000, 1000)
        fun topOf(labels: List<Pair<String, Float>>, visual: List<Pair<String, Float>>) =
            SmartMembership.effective(SmartClassifier.classify(Photo(m, IndexInfo(labels, "", 1L, 0L, 500.0, visual = visual))).hits.map { StoredHit(it.key, it.confidence, it.source) })
                .filterTo(HashSet()) { '.' !in it }
        val food = listOf("Food" to .95f, "Cuisine" to .9f, "Dish" to .85f)
        assertTrue(SmartCatalog.FOOD in topOf(food, emptyList()))
        // The model looked and saw "other": the food labels no longer count.
        assertFalse(SmartCatalog.FOOD in topOf(food, VisualSort.toStored(listOf("other" to 0.42f))))
        val beach = listOf("Beach" to .9f, "Sea" to .85f, "Sky" to .8f)
        assertTrue(SmartCatalog.NATURE in topOf(beach, emptyList()))
        assertFalse(SmartCatalog.NATURE in topOf(beach, VisualSort.toStored(listOf("other" to 0.6f))))
        assertTrue(SmartCatalog.NATURE in topOf(beach, VisualSort.toStored(listOf("nature" to 0.85f))))
        // Labels for what the model doesn't cover still count.
        assertTrue(SmartCatalog.TECH in topOf(listOf("Laptop" to .95f, "Computer" to .9f), VisualSort.toStored(listOf("other" to 0.8f))))
    }

    // Test: With Basic sorting off, ML Kit labels decide nothing; text and the picture model still count.
    @Test fun labelSortingOff() {
        val m = MediaItem(1, "content://media/external/images/media/1", "IMG_1.jpg", "DCIM/Camera/", "Camera", 1L, "image/jpeg", 4000, 3000, 1000)
        fun topOf(labels: List<Pair<String, Float>>, text: String, visual: List<Pair<String, Float>>, useLabels: Boolean) =
            SmartMembership.effective(SmartClassifier.classify(Photo(m, IndexInfo(labels, text, 1L, 0L, 500.0, visual = visual)), useLabels = useLabels).hits.map { StoredHit(it.key, it.confidence, it.source) })
                .filterTo(HashSet()) { '.' !in it }
        val food = listOf("Food" to .95f, "Cuisine" to .9f, "Dish" to .85f)
        assertTrue(SmartCatalog.FOOD in topOf(food, "", emptyList(), true))
        assertFalse(SmartCatalog.FOOD in topOf(food, "", emptyList(), false))
        assertFalse(SmartCatalog.TECH in topOf(listOf("Laptop" to .95f, "Computer" to .9f), "", emptyList(), false))
        assertTrue(SmartCatalog.FOOD in topOf(food, "", VisualSort.toStored(listOf("food" to 0.85f)), false))
        assertTrue(SmartCatalog.FOOD in topOf(emptyList(), "Chicken biryani recipe\nIngredients\n2 tbsp oil", emptyList(), false))
    }

    // Test: On a plain photo, words read from it don't decide picture categories (user rule 2026-12-19); they still
    // decide text categories such as bills. Without the picture model, words count as before.
    @Test fun wordsOnlyForTextCategories() {
        val words = "IPL cricket match today wicket innings"
        assertTrue(SmartCatalog.SPORTS in top(emptyList(), text = words))
        assertFalse(SmartCatalog.SPORTS in top(VisualSort.toStored(listOf("food" to 0.9f)), text = words))
        // Not sure it is a plain photo: words count.
        assertTrue(SmartCatalog.SPORTS in top(VisualSort.toStored(listOf("food" to 0.6f)), text = words))
        val bill = "TAX INVOICE\nGSTIN 32ABCDE1234F1Z5\nInvoice No 1234\nTotal amount Rs 540.00\nCGST SGST"
        assertTrue(SmartCatalog.BILLS in top(VisualSort.toStored(listOf("food" to 0.9f)), text = bill))
    }

    // Test: Locked categories (user rule 2026-12-19: the model runs on the phone, so it may help with them too).
    // An ID card look is only a hint (bank and membership cards look the same); an x-ray counts for Medical.
    @Test fun lockedCategories() {
        assertFalse(SmartCatalog.PERSONAL in top(VisualSort.toStored(listOf("id_cards" to 0.99f))))
        assertTrue(SmartCatalog.MEDICAL in top(VisualSort.toStored(listOf("medical" to 0.9f))))
        assertFalse(SmartCatalog.MEDICAL in top(VisualSort.toStored(listOf("medical" to 0.6f))))
    }

    // Test: Groups that carry text (documents, greeting cards, festivals, QR codes) count on photos full of
    // text, but not on screenshots; wallpapers need a picture with little text.
    @Test fun textPictures() {
        val text = "Wishing you and your family a joyous Diwali filled with light, love, prosperity and happiness"
        assertTrue(SmartCatalog.FESTIVALS in top(VisualSort.toStored(listOf("festivals" to 0.8f)), text = text))
        assertTrue(SmartCatalog.FORWARDS in top(VisualSort.toStored(listOf("wishes" to 0.8f)), text = text))
        assertTrue(SmartCatalog.DOCUMENTS in top(VisualSort.toStored(listOf("documents" to 0.8f)), text = text))
        assertTrue(SmartCatalog.QR in top(VisualSort.toStored(listOf("qr_codes" to 0.8f))))
        assertTrue(SmartCatalog.WALLPAPERS in top(VisualSort.toStored(listOf("wallpapers" to 0.8f))))
        assertFalse(SmartCatalog.WALLPAPERS in top(VisualSort.toStored(listOf("wallpapers" to 0.8f)), text = text))
        val shot = top(VisualSort.toStored(listOf("documents" to 0.9f)), path = "Pictures/Screenshots/", name = "Screenshot_20261201-101010_Chrome.jpg")
        assertFalse(SmartCatalog.DOCUMENTS in shot)
        assertFalse(SmartCatalog.NEWS in top(VisualSort.toStored(listOf("news" to 0.95f)), text = text))
    }

    /** One labelled real photo: its group(s), the groups that are also fine, and its picture embedding. */
    private class Labelled(val name: String, val must: Set<String>, val ok: Set<String>, val embedding: FloatArray)

    /** The 866 labelled pictures (food, receipts, scenery, sports, places, temples, everyday photos, app screenshots, gadgets and everyday objects, greeting cards, x-rays). */
    private val labelled: List<Labelled> by lazy {
        javaClass.classLoader!!.getResource("visual-eval.tsv")!!.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
            val (name, must, ok, b64) = line.split('\t')
            val bytes = Base64.getDecoder().decode(b64)
            Labelled(name, must.split(',').filter { it.isNotEmpty() }.toSet(), ok.split(',').filter { it.isNotEmpty() }.toSet(),
                VisualSort.normalise(FloatArray(bytes.size) { bytes[it].toFloat() }))
        }
    }

    /** (right, wrong, found, should be found) at a share threshold, as in docs/VISUAL_SORT.md. */
    private fun accuracy(at: Float): IntArray {
        val r = IntArray(4)
        for (p in labelled) {
            val best = VisualSort.best(VisualSort.toStored(VisualSort.scores(p.embedding, table)))?.takeIf { it.second >= at }?.first
            if (p.must.isNotEmpty()) { r[3]++; if (best in p.must) r[2]++ }
            if (best != null) { if (best in p.must || best in p.ok) r[0]++ else r[1]++ }
        }
        return r
    }

    // Test: Accuracy on the labelled photos stays where it was measured (hint 96%, strong 99% right).
    @Test fun accuracyOnLabelledPhotos() {
        assertEquals(866, labelled.size)
        val hint = accuracy(0.5f)
        val strong = accuracy(0.7f)
        val line = { r: IntArray -> "right ${r[0]}, wrong ${r[1]}, found ${r[2]} of ${r[3]}" }
        println("hint (0.5): ${line(hint)}\nstrong (0.7): ${line(strong)}")
        assertNotNull(hint)
        assertTrue(line(hint), hint[0] >= 0.92 * (hint[0] + hint[1]) && hint[2] >= 0.72 * hint[3])
        assertTrue(line(strong), strong[0] >= 0.97 * (strong[0] + strong[1]) && strong[2] >= 0.55 * strong[3])
    }

    // Test: Gadgets (phones, laptops, cameras, headphones) are found and everyday objects are not called gadgets.
    @Test fun gadgetAccuracy() {
        val shown = labelled.filter { it.name.startsWith("cal_") }.map { p ->
            p to VisualSort.best(VisualSort.toStored(VisualSort.scores(p.embedding, table)))?.takeIf { it.second >= 0.7f }?.first
        }
        val gadgets = shown.filter { "tech" in it.first.must }
        val found = gadgets.count { it.second == "tech" }
        val wrong = shown.count { (p, best) -> best != null && best !in p.must && best !in p.ok }
        println("gadgets: found $found of ${gadgets.size}, wrong $wrong")
        assertTrue(found >= 0.8 * gadgets.size)
        assertEquals(0, wrong)
    }

    // Test: Greeting cards go to festivals or wishes and x-rays to Medical.
    @Test fun cardsAndXrays() {
        for ((prefix, group, need) in listOf(Triple("greet_", null, 0.85), Triple("xray_", "medical", 0.9))) {
            val set = labelled.filter { it.name.startsWith(prefix) }
            val got = set.map { p -> p to VisualSort.best(VisualSort.toStored(VisualSort.scores(p.embedding, table)))?.takeIf { it.second >= 0.5f }?.first }
            val found = got.count { (p, best) -> best in p.must && (group == null || best == group) }
            val wrong = got.count { (p, best) -> best != null && best !in p.must && best !in p.ok }
            println("$prefix: found $found of ${set.size}, wrong $wrong")
            assertTrue("$prefix $found", found >= need * set.size)
            assertTrue("$prefix wrong $wrong", wrong <= 1)
        }
    }

    // Test: The subjects table and the app's list of subjects are the same, every one has its own name, and a
    // picture that is exactly a subject is found as that subject.
    @Test fun subjectsTableMatchesTheList() {
        assertEquals(NewCategories.SUBJECTS.map { it.key } + "other", subjects.groups)
        assertEquals(NewCategories.SUBJECTS.size, NewCategories.SUBJECTS.map { it.name.lowercase() }.toSet().size)
        val builtIn = SmartCatalog.TOP.map { it.name.lowercase() }
        assertTrue(NewCategories.SUBJECTS.none { it.name.lowercase() in builtIn })
        subjects.groups.forEachIndexed { g, name ->
            val v = FloatArray(subjects.dim)
            subjects.owner.forEachIndexed { i, o -> if (o == g) for (d in 0 until subjects.dim) v[d] += subjects.vectors[i * subjects.dim + d] }
            val found = VisualSort.subjectOf(VisualSort.normalise(v), subjects)
            if (name == "other") assertEquals(null, found) else assertEquals(name, found?.first)
        }
    }

    // Test: A stored subject comes back apart from the category groups, and only makes sense of its own prefix.
    @Test fun subjectIsStoredNextToGroups() {
        val vis = VisualSort.toStored(listOf("nature" to 0.4f), "dogs" to 0.9f)
        assertEquals("dogs" to 0.9f, VisualSort.subject(vis))
        assertEquals("nature" to 0.4f, VisualSort.best(vis))
        assertEquals(null, VisualSort.subject(VisualSort.toStored(listOf("nature" to 0.4f))))
        assertTrue("found_dogs" in top(vis))
        assertFalse("found_dogs" in top(vis, path = "Pictures/Screenshots/", name = "Screenshot_20261201-101010_Chrome.jpg"))
    }

    // Test: On the labelled pictures, watches are found, and receipts, dishes, greeting cards, x-rays and the app's
    // own screenshots never have a subject.
    @Test fun subjectsOnLabelledPictures() {
        val found = labelled.associate { it.name to VisualSort.subjectOf(it.embedding, subjects)?.first }
        val watches = found.filterKeys { it.startsWith("cal_watch_") }
        assertTrue("watches ${watches.values}", watches.values.count { it == "watches" } >= 12)
        val wrong = found.filter { (n, s) -> s != null && listOf("receipt", "food", "greet_", "xray_", "shot_").any(n::startsWith) }
        assertTrue("wrong $wrong", wrong.isEmpty())
    }

    // Test: Every broad home of the table is a home of the app, and it is stored apart from groups and subjects.
    @Test fun broadHomesAreStoredApart() {
        assertEquals(Homes.BROAD.keys - "things" + "other", homes.groups.toSet())
        val vis = VisualSort.toStored(listOf("nature" to 0.4f), null, "people" to 0.5f)
        assertEquals("people", VisualSort.home(vis))
        assertEquals(null, VisualSort.subject(vis))
        assertEquals("nature" to 0.4f, VisualSort.best(vis))
        assertEquals(null, VisualSort.home(VisualSort.toStored(listOf("nature" to 0.4f), "dogs" to 0.9f)))
    }

    // Test: Broad homes on the labelled pictures: offices and bedrooms are rooms, buildings and fields are outdoors,
    // and greeting cards, x-rays and the app's own screenshots have none.
    @Test fun broadHomesOnLabelledPictures() {
        val found = labelled.associate { it.name to VisualSort.homeOf(it.embedding, homes)?.first }
        fun of(vararg prefix: String) = found.filterKeys { n -> prefix.any(n::startsWith) }.values
        val rooms = of("sun_office", "sun_dorm_room", "sun_hotel_room", "sun_home_office", "sun_dining_room")
        val outside = of("sun_house", "sun_highway", "sun_kasbah", "sun_hayfield", "sun_abbey", "sun_mausoleum")
        assertTrue("rooms $rooms", rooms.count { it == "rooms" } >= 0.8 * rooms.size)
        assertTrue("outside $outside", outside.count { it == "outdoors" } >= 0.8 * outside.size)
        val graphics = found.filter { (n, h) -> h != null && listOf("greet_", "xray_", "shot_").any(n::startsWith) }
        assertTrue("graphics $graphics", graphics.size <= 3)
    }

    /** Ordinary photos from chat folders need no text read; anything with text on it still gets one. */
    @Test fun everydayPhotosNeedNoTextRead() {
        val skipped = labelled.filter { IndexPolicy.noTextLikely(VisualSort.stored(it.embedding, table, subjects, homes)) }.map { it.name }
        val withText = skipped.filter { n -> listOf("receipt", "greet_", "xray_", "shot_").any(n::startsWith) }
        assertTrue("with text: $withText", withText.isEmpty())
        val everyday = skipped.count { it.startsWith("flickr_") }
        assertTrue("everyday photos skipped: $everyday", everyday >= 110)
    }

    /** Scores worked out again from the kept vector (after an update) sort the photos like the model's own output. */
    @Test fun keptVectorGivesTheSameSorting() {
        var same = 0
        for (p in labelled) {
            val full = VisualSort.stored(p.embedding, table, subjects, homes)
            val kept = VisualSort.stored(PictureVector.of(p.embedding).embedding(), table, subjects, homes)
            fun sure(v: List<Pair<String, Float>>) = VisualSort.best(v)?.takeIf { it.second >= 0.7f }?.first
            if (sure(full) == sure(kept) && VisualSort.subject(full)?.first == VisualSort.subject(kept)?.first) same++
        }
        println("Same sorting from the kept vector: $same of ${labelled.size}")
        assertTrue("$same of ${labelled.size}", same >= labelled.size * 0.98)
    }
}
