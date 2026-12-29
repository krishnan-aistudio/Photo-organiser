/*
  FILE OVERVIEW
  The shared in-memory index of everything the scan learned (labels, text, fingerprints, categories,
  document details), backed by the Room database. Both the screens and the background scan use the
  same singleton, so they always agree. Writes are batched ("dirty" sets) and saved in transactions.
*/

package com.promptphotos.app.data

import com.promptphotos.app.security.IdText
import com.promptphotos.app.security.TextVault
import android.content.Context
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.data.db.DocInfoEntity
import com.promptphotos.app.data.db.MediaCategoryEntity
import com.promptphotos.app.data.db.MediaItemEntity
import com.promptphotos.app.data.db.PhotoVectorEntity
import com.promptphotos.app.domain.Categoriser
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.CategoryHit
import com.promptphotos.app.domain.CategorySource
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.DocInfo
import com.promptphotos.app.domain.DocType
import com.promptphotos.app.domain.ImageQuality
import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.IndexPolicy
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.PictureVector
import com.promptphotos.app.domain.ScreenshotType
import com.promptphotos.app.domain.StoredState
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.domain.report
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * One shared copy of everything the app has learned about your files, used by the
 * screens and the background scan so both always agree. Backed by the Room database
 * in the app's private storage, with an in-memory copy for speed (metadata and short
 * text only, never images). Your photo folders are never written to.
 */
class Library private constructor(ctx: Context) {
    /** Application context (never an Activity, to avoid leaks). */
    private val app = ctx.applicationContext
    /** The Room database. */
    private val db = AppDatabase.get(app)
    /** Database rows by content URI. */
    private val rows = ConcurrentHashMap<String, MediaItemEntity>()
    /** Scan results by URI (only for analysed items). */
    private val infos = ConcurrentHashMap<String, IndexInfo>()
    /** Saved categories by URI. */
    private val cats = ConcurrentHashMap<String, List<CategoryHit>>()
    /** Saved document details by URI. */
    private val docs = ConcurrentHashMap<String, DocInfo>()
    /** URIs whose media_item row changed and must be written on the next save(). */
    private val dirty: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** Items whose automatic categories / document details changed and must be written. */
    private val dirtySmart: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** Photos whose picture vector changed (or went away) and must be written. */
    private val dirtyPictures: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** Counter that changes on every update; observed by the view model. */
    private val _version = MutableStateFlow(0)
    @Volatile private var loaded = false

    /** Changes whenever scan results change, so screens can refresh. */
    val version: StateFlow<Int> = _version.asStateFlow()

    /** Call from a background thread. */
    fun ensureLoaded() {
        // Fast path: already loaded (no lock needed).
        if (loaded) return
        // Double-checked locking so only one thread loads.
        synchronized(this) {
            if (loaded) return
            var all = db.media().all()
            // Empty database: try importing v1.x JSON results once.
            if (all.isEmpty()) {
                val imported = LegacyImport.run(app)
                if (imported.isNotEmpty()) {
                    imported.chunked(500).forEach { db.media().upsert(it) }
                    LegacyImport.cleanUp(app)
                    all = imported
                }
            }
            // Fill the in-memory maps. Text with ID numbers is stored encrypted and opened here.
            val pictures = db.vectors().all().associate { it.mediaUri to PictureVector(it.vector) }
            all.forEach { raw ->
                val e = opened(raw)
                rows[e.uri] = e
                toInfo(e)?.let { infos[e.uri] = it.copy(picture = pictures[e.uri]) }
                // Written before encryption existed: seal it on the save below.
                if (!TextVault.isSealed(raw.ocrText) && IdText.isSensitive(raw.ocrText)) dirty += e.uri
            }
            db.categories().all().groupBy { it.mediaUri }.forEach { (uri, list) -> cats[uri] = list.mapNotNull(::toHit) }
            db.docs().all().forEach { docs[it.mediaUri] = toDoc(it) }
            loaded = true
        }
        if (dirty.isNotEmpty()) save()
        bump()
    }

    /** Scan results of one item (null = not analysed). */
    operator fun get(uri: String): IndexInfo? = infos[uri]

    /** True once the text in this item has been read on the user's request (OCR). */
    fun textRead(uri: String): Boolean = (rows[uri]?.deepTextAt ?: 0L) > 0L
    /** How many items have been analysed. */
    val indexedCount: Int get() = infos.size
    /** How many items have saved categories. */
    val categorisedCount: Int get() = rows.values.count { it.smartVersion > 0 }

    /** The item with everything known about it: scan results, saved categories, document details. */
    fun photo(m: MediaItem): Photo {
        /** The saved row for this item (may be null). */
        val r = rows[m.uri]
        // Saved categories are used once the item was categorised, or if the user set some by hand.
        val stored = cats[m.uri]?.takeIf { (r?.smartVersion ?: 0) > 0 || it.any { h -> h.source != CategorySource.AUTO } }
        return Photo(m, infos[m.uri], stored?.let { mergeLive(m, it, r) }, docs[m.uri])
    }

    /** Before the scan has categorised an item, manual choices are combined with categories worked out on the fly. */
    private fun mergeLive(m: MediaItem, stored: List<CategoryHit>, r: MediaItemEntity?): List<CategoryHit> {
        if ((r?.smartVersion ?: 0) > 0) return stored
        /** Categories worked out right now from the labels, for items not categorised yet. */
        val live = Categoriser.categorise(m, infos[m.uri], docs[m.uri])
        return stored + live.filter { l -> stored.none { it.category == l.category } }
    }

    /** True once the scan's organise stage saved categories for this item. */
    fun isCategorised(uri: String): Boolean = (rows[uri]?.smartVersion ?: 0) > 0

    /** Everything saved for an item, including manual choices. */
    fun storedCategories(uri: String): List<CategoryHit> = cats[uri].orEmpty()

    /** Converts a database row into the small StoredState used by IndexPolicy. */
    private fun state(r: MediaItemEntity?): StoredState? = r?.let {
        StoredState(
            indexedAt = it.indexedAt, dateModified = it.dateModified, hasFingerprint = it.perceptualHash != null,
            hasSharpness = it.sharpness != null, hasBrightness = it.brightness != null,
            algorithmVersion = it.algorithmVersion, smartVersion = it.smartVersion, deepTextAt = it.deepTextAt,
        )
    }

    /** True if the item has never been analysed, has changed, or lacks a newer fingerprint. */
    fun needsIndex(m: MediaItem): Boolean = IndexPolicy.needsIndex(state(rows[m.uri]), m)

    /** True if labels and text must be (re)read, not just the fingerprints. */
    fun needsFullIndex(m: MediaItem): Boolean = IndexPolicy.needsFullIndex(state(rows[m.uri]), m)

    /** True if categories and document details must be worked out (no image is read). */
    fun needsSmart(m: MediaItem): Boolean = IndexPolicy.needsSmart(state(rows[m.uri]), m)

    /** True if the item should get one extra OCR read at a larger size. */
    fun needsDeepText(m: MediaItem): Boolean = IndexPolicy.needsDeepText(
        state(rows[m.uri]), m, infos[m.uri]?.text.orEmpty(), infos[m.uri]?.labels.orEmpty().filter { it.second >= 0.5f }.map { it.first },
    )

    /** True if the scan should read this item's text (see IndexPolicy.needsScanText). */
    fun needsScanText(m: MediaItem, readAgainBefore: Long = 0L): Boolean = IndexPolicy.needsScanText(
        state(rows[m.uri]), m, infos[m.uri]?.labels.orEmpty().filter { it.second >= 0.5f }.map { it.first }, readAgainBefore,
        infos[m.uri]?.visual.orEmpty(),
    )

    /** True if the scan should check the thumbnail for text before the large read (see IndexPolicy.quickCheckFirst). */
    fun quickCheckFirst(m: MediaItem): Boolean =
        IndexPolicy.quickCheckFirst(m, infos[m.uri]?.labels.orEmpty().filter { it.second >= 0.5f }.map { it.first })

    /** Saves fresh scan results for one item (in memory; written on the next save()). */
    fun putIndex(m: MediaItem, info: IndexInfo) {
        val old = rows[m.uri]
        val base = withMeta(old, m)
        /** "fresh" = new or changed file: its categories and larger text read must be redone. */
        val fresh = old == null || old.indexedAt == 0L || IndexPolicy.changed(state(old)!!, m) || old.indexedAt != info.indexedAt
        // Picture-model scores of an unchanged file are kept when this analysis ran without the model.
        val keepVisual = info.visual.isEmpty() && old != null && old.indexedAt != 0L && !IndexPolicy.changed(state(old)!!, m)
        val visual = if (keepVisual) infos[m.uri]?.visual.orEmpty() else info.visual
        val before = infos[m.uri]?.picture
        val stored = if (keepVisual) info.copy(visual = visual, picture = before) else info
        if (stored.picture !== before) dirtyPictures += m.uri
        rows[m.uri] = base.copy(
            labels = LabelCodec.encode(info.labels + visual),
            ocrText = info.text,
            perceptualHash = info.dhash,
            sharpness = info.sharpness,
            brightness = info.brightness,
            clipped = info.clipped,
            qualityScore = ImageQuality.report(m, info)?.score,
            indexedAt = info.indexedAt,
            algorithmVersion = Detection.ALGORITHM_VERSION,
            // A new or changed file must be categorised and its text re-read.
            smartVersion = if (fresh) 0 else base.smartVersion,
            deepTextAt = if (fresh) 0 else base.deepTextAt,
        )
        infos[m.uri] = stored
        dirty += m.uri
    }

    /** True if "Smart sorting" still has to look at this analysed photo (see VisualSort), or looked before its picture vector was kept. */
    fun needsVisual(m: MediaItem): Boolean =
        !m.isVideo && !needsIndex(m) && infos[m.uri]?.let { !VisualSort.done(it.visual) || it.picture == null } == true

    /** Saves what the picture model saw in one analysed photo: its scores next to the ML Kit labels, and its vector. */
    fun putVisual(m: MediaItem, visual: List<Pair<String, Float>>, picture: PictureVector) {
        val r = rows[m.uri] ?: return
        val info = infos[m.uri] ?: return
        rows[m.uri] = r.copy(labels = LabelCodec.encode(info.labels + visual))
        infos[m.uri] = info.copy(visual = visual, picture = picture)
        dirtyPictures += m.uri
        dirty += m.uri
    }

    /** Replaces the quick text with the result of the larger-size read. */
    fun putDeepText(m: MediaItem, text: String) {
        val r = rows[m.uri] ?: return
        val now = System.currentTimeMillis()
        rows[m.uri] = r.copy(ocrText = text, deepTextAt = now)
        infos[m.uri]?.let { infos[m.uri] = it.copy(text = text) }
        dirty += m.uri
    }

    /**
     * Saves the automatic categories and document details for one item. Categories the user
     * added or removed are kept; document fields the user corrected are never overwritten.
     */
    fun putSmart(m: MediaItem, auto: List<CategoryHit>, doc: DocInfo?, version: Int) {
        val r = rows[m.uri] ?: return
        val manual = cats[m.uri].orEmpty().filter { it.source != CategorySource.AUTO }
        cats[m.uri] = manual + auto.filter { a -> manual.none { it.category == a.category } }.map { it.copy(source = CategorySource.AUTO) }
        val old = docs[m.uri]
        if (old?.userEdited != true) {
            if (doc != null && (doc.type != null || doc.screenshotType != null)) docs[m.uri] = doc else docs.remove(m.uri)
        }
        rows[m.uri] = r.copy(
            isScreenshot = auto.any { it.category == Category.SCREENSHOTS && it.confidence >= 0.6f },
            isDocument = auto.any { (it.category == Category.DOCUMENTS || it.category == Category.RECEIPTS) && it.confidence >= 0.6f },
            smartVersion = version,
        )
        dirty += m.uri
        dirtySmart += m.uri
    }

    /**
     * The user added ([add] = true) or removed a category. Saved straight away. There is one
     * row per category, so the user's choice replaces the automatic one and later scans keep it.
     */
    fun setManualCategory(uri: String, c: Category, add: Boolean) {
        /** Manual add = confidence 1 + MANUAL; manual remove = REJECTED (scans won't add it back). */
        val hit = CategoryHit(c, if (add) 1f else 0f, if (add) CategorySource.MANUAL else CategorySource.REJECTED)
        cats[uri] = cats[uri].orEmpty().filter { it.category != c } + hit
        db.categories().upsert(listOf(toEntity(uri, hit, System.currentTimeMillis())))
        bump()
    }

    /** The user corrected a document's details. Marked as edited so scans never overwrite it. */
    fun updateDoc(uri: String, doc: DocInfo) {
        /** Marked as edited so later scans never overwrite the user's correction. */
        val d = doc.copy(userEdited = true)
        docs[uri] = d
        db.docs().upsert(listOf(toEntity(uri, d)))
        bump()
    }

    /** Document details of one item, if any. */
    fun doc(uri: String): DocInfo? = docs[uri]

    /** SHA-256 of the file if known and still valid for its current size and date. */
    fun shaFor(m: MediaItem): String? {
        /** Copy hashes are only trusted while the file's size|modified stamp is unchanged. */
        val r = rows[m.uri] ?: return null
        return when (r.hashStamp) {
            m.contentStamp -> r.contentHash
            LegacyImport.legacyStamp(m.size) -> r.contentHash
            else -> null
        }
    }

    /** Saves a copy hash with the stamp it is valid for. */
    fun putSha(m: MediaItem, sha: String) {
        rows[m.uri] = withMeta(rows[m.uri], m).copy(contentHash = sha, hashStamp = m.contentStamp)
        dirty += m.uri
    }

    /** Tells observers (screens) that something changed. */
    fun bump() = _version.update { it + 1 }

    /** Writes changed rows to the database. Call from a background thread. */
    fun save() {
        /** Snapshot and clear the dirty sets first, so changes made meanwhile are kept for the next save. */
        val keys = dirty.toList()
        val smartKeys = dirtySmart.toList()
        val pictureKeys = dirtyPictures.toList()
        if (keys.isEmpty() && smartKeys.isEmpty() && pictureKeys.isEmpty()) return
        dirty.removeAll(keys.toSet())
        dirtySmart.removeAll(smartKeys.toSet())
        dirtyPictures.removeAll(pictureKeys.toSet())
        val list = keys.mapNotNull { rows[it] }.map(::sealed)
        val now = System.currentTimeMillis()
        db.runInTransaction {
            list.chunked(500).forEach { db.media().upsert(it) }
            pictureKeys.chunked(500).forEach { chunk ->
                val kept = chunk.mapNotNull { uri -> infos[uri]?.picture?.let { PhotoVectorEntity(uri, it.bytes) } }
                db.vectors().deleteFor(chunk - kept.mapTo(HashSet()) { it.mediaUri })
                db.vectors().upsert(kept)
            }
            smartKeys.chunked(500).forEach { chunk ->
                db.categories().deleteAutoFor(chunk)
                db.categories().upsert(chunk.flatMap { uri -> cats[uri].orEmpty().filter { it.source == CategorySource.AUTO }.map { toEntity(uri, it, now) } })
                val withDoc = chunk.filter { docs[it] != null }
                db.docs().deleteFor(chunk.filter { docs[it] == null })
                db.docs().upsert(withDoc.map { toEntity(it, docs.getValue(it)) })
            }
        }
        bump()
    }

    /**
     * Forget files that no longer exist on the phone (deleted elsewhere).
     * Skipped when the query came back empty or the user granted only selected photos,
     * so a permission change never wipes the index.
     */
    fun prune(existingUris: Set<String>, limitedAccess: Boolean) {
        if (existingUris.isEmpty() || limitedAccess) return
        /** Rows for files that are no longer in MediaStore. */
        val gone = rows.keys.filter { it !in existingUris }
        if (gone.isNotEmpty()) forget(gone)
    }

    /** Removes items (and their categories, documents, views, favourites) from memory and the database. */
    fun forget(uris: Collection<String>) {
        uris.forEach { rows.remove(it); infos.remove(it); cats.remove(it); docs.remove(it); dirty.remove(it); dirtySmart.remove(it); dirtyPictures.remove(it) }
        db.runInTransaction {
            uris.toList().chunked(500).forEach {
                db.media().deleteChunk(it)
                db.categories().deleteFor(it)
                db.docs().deleteFor(it)
                db.vectors().deleteFor(it)
                db.activity().deleteViewsFor(it)
                db.activity().deleteFavouritesFor(it)
            }
        }
        bump()
    }

    /** Settings -> Clear scan data. Keeps the user's own categories and corrected documents. */
    fun clearScans() {
        synchronized(this) {
            rows.clear(); infos.clear(); cats.clear(); docs.clear(); dirty.clear(); dirtySmart.clear(); dirtyPictures.clear()
            db.runInTransaction {
                db.media().clear()
                db.vectors().clear()
                db.history().clearScans()
                db.categories().clearAuto()
                db.docs().clearAuto()
            }
            // The user's own categories and corrected documents stay.
            db.categories().all().groupBy { it.mediaUri }.forEach { (uri, list) -> cats[uri] = list.mapNotNull(::toHit) }
            db.docs().all().forEach { docs[it.mediaUri] = toDoc(it) }
        }
        bump()
    }

    /**
     * Privacy control: forgets labels, text, automatic categories and document details,
     * but keeps copy fingerprints and everything the user set by hand.
     */
    fun clearDerived() {
        synchronized(this) {
            db.runInTransaction {
                db.media().clearDerived()
                db.vectors().clear()
                db.categories().clearAuto()
                db.docs().clearAuto()
            }
            rows.replaceAll { _, r -> r.copy(labels = "", ocrText = "", indexedAt = 0, smartVersion = 0, deepTextAt = 0, isDocument = false) }
            infos.clear()
            dirtyPictures.clear()
            cats.replaceAll { _, list -> list.filter { it.source != CategorySource.AUTO } }
            docs.entries.removeIf { !it.value.userEdited }
        }
        bump()
    }

    /** Re-sort every item on the next scan (cheap: no image is read). */
    fun resetCategories() {
        db.media().resetCategories()
        rows.replaceAll { _, r -> r.copy(smartVersion = 0) }
        bump()
    }

    /** Builds a row with the latest MediaStore metadata, keeping any saved scan results. */
    private fun withMeta(old: MediaItemEntity?, m: MediaItem): MediaItemEntity {
        val meta = MediaItemEntity(
            uri = m.uri, mediaStoreId = m.id, displayName = m.name, mimeType = m.mime,
            mediaType = if (m.isVideo) 1 else 0, sizeBytes = m.size, width = m.width, height = m.height,
            dateTaken = m.dateTaken, dateModified = m.dateModified, durationMs = m.durationMs, dateAdded = m.dateAdded,
        )
        return old?.copy(
            mediaStoreId = meta.mediaStoreId, displayName = meta.displayName, mimeType = meta.mimeType,
            mediaType = meta.mediaType, sizeBytes = meta.sizeBytes, width = meta.width, height = meta.height,
            dateTaken = meta.dateTaken, dateModified = meta.dateModified, durationMs = meta.durationMs, dateAdded = meta.dateAdded,
        ) ?: meta
    }

    /**
     * The row as written to the database: text holding ID numbers is encrypted with the Keystore
     * key; if the Keystore fails, only the masked text is kept, never the numbers in plain text.
     */
    private fun sealed(e: MediaItemEntity): MediaItemEntity =
        if (!IdText.isSensitive(e.ocrText)) e
        else e.copy(ocrText = TextVault.seal(e.ocrText) ?: IdText.mask(e.ocrText))

    /** A database row with its text decrypted. Text that can't be decrypted is dropped, to be read again. */
    private fun opened(e: MediaItemEntity): MediaItemEntity {
        if (!TextVault.isSealed(e.ocrText)) return e
        val plain = TextVault.open(e.ocrText)
        return if (plain != null) e.copy(ocrText = plain) else e.copy(ocrText = "", deepTextAt = 0L)
    }

    /** Database row -> IndexInfo (null if never analysed). */
    private fun toInfo(e: MediaItemEntity): IndexInfo? =
        if (e.indexedAt == 0L) null
        else VisualSort.split(LabelCodec.decode(e.labels)).let { (labels, visual) ->
            IndexInfo(labels, e.ocrText, e.indexedAt, e.perceptualHash, e.sharpness, e.brightness, e.clipped, visual)
        }

    /** Singleton access and conversion helpers between database rows and domain objects. */
    companion object {
        /** The one shared Library instance. */
        @Volatile private var instance: Library? = null
        fun get(ctx: Context): Library =
            instance ?: synchronized(this) { instance ?: Library(ctx.applicationContext).also { instance = it } }

        /** Database category row -> CategoryHit (unknown keys are skipped). */
        fun toHit(e: MediaCategoryEntity): CategoryHit? =
            Category.of(e.categoryKey)?.let { CategoryHit(it, e.confidence, CategorySource.of(e.source)) }

        /** CategoryHit -> database row. */
        fun toEntity(uri: String, h: CategoryHit, now: Long) =
            MediaCategoryEntity(uri, h.category.key, h.confidence, h.source.code, now)

        /** Database document row -> DocInfo. */
        fun toDoc(e: DocInfoEntity) = DocInfo(
            DocType.of(e.docType), ScreenshotType.of(e.screenshotType), e.merchant, e.docDate, e.amount, e.currency, e.reference, e.userEdited,
        )

        /** DocInfo -> database row. */
        fun toEntity(uri: String, d: DocInfo) = DocInfoEntity(
            mediaUri = uri, docType = d.type?.key, screenshotType = d.screenshotType?.key, merchant = d.merchant, docDate = d.date,
            amount = d.amount, currency = d.currency, reference = d.reference?.let(IdText::mask), userEdited = d.userEdited, updatedAt = System.currentTimeMillis(),
        )
    }
}
