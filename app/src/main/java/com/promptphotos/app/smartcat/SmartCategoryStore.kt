/*
  FILE OVERVIEW
  Smart Categories: the shared store backed by the five Room tables of database version 3, with a
  small in-memory copy for fast screens. Seeds built-in categories, saves worker results, applies
  manual choices, and manages custom categories.
*/

package com.promptphotos.app.smartcat

import android.content.Context
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.domain.Homes
import com.promptphotos.app.domain.NewCategories
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.Subject
import com.promptphotos.app.smartcat.data.ImageCategoryEntity
import com.promptphotos.app.smartcat.data.ImageClassificationEntity
import com.promptphotos.app.smartcat.data.ImageOriginAnalysisEntity
import com.promptphotos.app.smartcat.data.ImageProcessingStateEntity
import com.promptphotos.app.smartcat.data.ImageTagEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/** A category as the screens use it. */
data class SmartCategory(
    /** Database id. */
    val id: Long,
    /** Stable key. */
    val key: String,
    /** Display name. */
    val name: String,
    /** Description. */
    val description: String,
    /** Material icon name. */
    val icon: String,
    /** Parent key for subcategories. */
    val parentKey: String?,
    /** true for built-in categories. */
    val isSystem: Boolean,
    /** false = hidden by the user. */
    val enabled: Boolean,
    /** Keywords of a custom category. */
    val keywords: List<String>,
    /** Seed position in the catalog (screens show categories A to Z instead, see [ALPHABETICAL]). */
    val sortOrder: Int,
    /** Created (ms). */
    val createdAt: Long = 0L,
) {
    /** True for top-level categories. */
    val isTop: Boolean get() = parentKey == null
    /** True for the Unclassified category. */
    val isUnclassified: Boolean get() = key == SmartCatalog.UNCLASSIFIED
    /** True for video categories (built-in "vid_" or the user's "custom_vid_"). */
    val isVideo: Boolean get() = SmartCatalog.isVideoKey(key)
    /** True if the scan made this category (NewCategories). */
    val isFound: Boolean get() = NewCategories.isFound(key)
    /** True for the first week of a category the scan made, when its tile says "New". */
    fun justFound(now: Long = System.currentTimeMillis()): Boolean = isFound && now - createdAt <= 7L * 24 * 60 * 60 * 1000

    companion object {
        /** Display order on every screen: A to Z by name (ignoring case), Unclassified last. */
        val ALPHABETICAL: Comparator<SmartCategory> =
            compareBy<SmartCategory> { it.isUnclassified }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.key }
    }
}

/** Saved origin of an image, as the screens use it. */
data class OriginSummary(val type: OriginType, val status: ProvenanceStatus, val confidence: Float, val evidence: List<String>, val generator: String?)

/** What the worker hands over for one image. */
data class Processed(
    /** Image URI. */
    val uri: String,
    /** File stamp when processed. */
    val contentStamp: String,
    /** Scan-results stamp when processed. */
    val inputStamp: String,
    /** Classification, or null if it failed. */
    val result: SmartResult?,
    /** Newly analysed origin, or null if the saved one was still valid. */
    val origin: OriginResult?,
    /** true = the file couldn't be read. */
    val failed: Boolean = false,
)

/**
 * The one shared copy of Smart Categories data, used by the screens and the background
 * worker. Backed by the Room tables added in database version 3, with a small in-memory copy
 * (keys, confidences, statuses — never images) so the category grid opens instantly even for
 * 50,000 photos. Writes go to the database first, in transactions.
 */
class SmartCategoryStore private constructor(ctx: Context) {
    /** The Room database. */
    private val db = AppDatabase.get(ctx.applicationContext)
    /** Settings (which scan-made categories the user deleted). */
    private val prefs = Prefs(ctx.applicationContext)
    /** Smart Categories queries. */
    private val dao = db.smartCategories()

    /** Saved classifications per image. */
    @Volatile private var cats: List<SmartCategory> = emptyList()
    @Volatile private var byKey: Map<String, SmartCategory> = emptyMap()
    @Volatile private var byId: Map<Long, SmartCategory> = emptyMap()
    private val hits = ConcurrentHashMap<String, List<StoredHit>>()
    /** Saved origin per image. */
    private val origins = ConcurrentHashMap<String, OriginSummary>()
    /** Text script per image. */
    private val language = ConcurrentHashMap<String, String>()
    /** Content type per image. */
    private val contentType = ConcurrentHashMap<String, String>()
    /** Processing status per image. */
    private val states = ConcurrentHashMap<String, ImageProcessingStateEntity>()
    /** Change counter observed by the screens. */
    private val _version = MutableStateFlow(0)
    @Volatile private var loaded = false

    /** Changes whenever anything here changes, so screens can refresh. */
    val version: StateFlow<Int> = _version.asStateFlow()

    /** Signals a change. */
    private fun bump() = _version.update { it + 1 }

    /** Seeds built-in categories and loads everything. Call from a background thread. */
    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            seed()
            reloadCategories()
            dao.classifications().groupBy { it.mediaId }.forEach { (uri, rows) ->
                hits[uri] = rows.mapNotNull { r -> byId[r.categoryId]?.let { StoredHit(it.key, r.confidenceScore, r.classificationSource, r.createdAt) } }
            }
            dao.origins().forEach { origins[it.mediaId] = it.toSummary() }
            dao.summaryTags().forEach {
                if (it.kind == SmartTag.LANGUAGE) language.merge(it.mediaId, it.tag) { a, _ -> a }
                else contentType[it.mediaId] = it.tag
            }
            dao.states().forEach { states[it.mediaId] = it }
            loaded = true
        }
        bump()
    }

    /** Inserts built-in categories that are missing and refreshes their names; the user's on/off choice is kept. */
    private fun seed() {
        db.runInTransaction {
            val existing = dao.categories().associateBy { it.categoryKey }.toMutableMap()
            val now = System.currentTimeMillis()
            SmartCatalog.ALL.forEachIndexed { i, d ->
                val parentId = d.parentKey?.let { existing[it]?.id }
                val old = existing[d.key]
                if (old == null) {
                    val e = ImageCategoryEntity(
                        categoryKey = d.key, name = d.name, description = d.description, icon = d.icon,
                        parentCategoryId = parentId, isSystemCategory = true, sortOrder = i, createdAt = now,
                    )
                    val id = dao.insertCategory(e)
                    if (id > 0) existing[d.key] = e.copy(id = id)
                } else if (old.isSystemCategory && (old.name != d.name || old.description != d.description || old.icon != d.icon || old.sortOrder != i || old.parentCategoryId != parentId)) {
                    dao.updateCategory(old.copy(name = d.name, description = d.description, icon = d.icon, sortOrder = i, parentCategoryId = parentId))
                }
            }
        }
    }

    /** Reloads categories from the database into memory. */
    private fun reloadCategories() {
        /** Category rows. */
        val rows = dao.categories()
        /** id -> key, to find parents. */
        val idToKey = rows.associate { it.id to it.categoryKey }
        cats = rows.map { r ->
            SmartCategory(
                r.id, r.categoryKey, r.name, r.description, r.icon, r.parentCategoryId?.let { idToKey[it] }, r.isSystemCategory,
                r.isEnabled, r.keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() }, r.sortOrder, r.createdAt,
            )
        }.sortedWith(SmartCategory.ALPHABETICAL)
        byKey = cats.associateBy { it.key }
        byId = cats.associateBy { it.id }
    }

    // ------------------------------------------------------------------ reading

    /** All categories, A to Z by name with Unclassified last. */
    val categories: List<SmartCategory> get() = cats
    /** A category by key. */
    fun category(key: String): SmartCategory? = byKey[key]
    /** Subcategories of a category. */
    fun subcategories(key: String): List<SmartCategory> = cats.filter { it.parentKey == key }
    /** True if the category is turned on. */
    fun isEnabled(key: String): Boolean = byKey[key]?.enabled ?: false

    /** Saved classifications of an image. */
    fun hitsFor(uri: String): List<StoredHit> = hits[uri].orEmpty()

    /** Category keys an image is shown in (manual choices, confident results, enabled categories only). */
    fun effective(uri: String): Set<String> = SmartMembership.effective(hits[uri].orEmpty(), ::isEnabled)

    /**
     * Like [effective] by URI, but a sorted photo that fits no category is in its home ([Homes]): the first
     * one that exists and that the user didn't remove it from. Worked out live, never stored, so the photo
     * leaves its home by itself once it fits a category.
     */
    fun effective(p: Photo): Set<String> {
        val uri = p.media.uri
        val own = effective(uri)
        if (own.isNotEmpty() || !isProcessed(uri)) return own
        val removed = hits[uri].orEmpty().filter { it.source == Source.REMOVED }.map { it.key }
        return Homes.candidates(p).firstOrNull { isEnabled(it.categoryKey) && it.categoryKey !in removed }?.let { setOf(it.categoryKey) }.orEmpty()
    }

    /**
     * Like [effective], plus live categories that are never stored (a video's Large / Long /
     * Recently Added). The user's manual choices still win over them.
     */
    fun effectiveWith(uri: String, extra: List<StoredHit>): Set<String> =
        if (extra.isEmpty()) effective(uri) else SmartMembership.effective(hits[uri].orEmpty() + extra, ::isEnabled)

    /** True once the image was sorted successfully. */
    fun isProcessed(uri: String): Boolean = states[uri]?.status == STATUS_DONE
    /** Processing status of an image. */
    fun state(uri: String): ImageProcessingStateEntity? = states[uri]
    /** Saved origin of an image. */
    fun origin(uri: String): OriginSummary? = origins[uri]
    /** Script of an image's text. */
    fun language(uri: String): TextLanguage? = TextLanguage.of(language[uri])
    /** Content type of an image. */
    fun contentType(uri: String): String? = contentType[uri]

    /** All tags of one image, including the words that matched. Call from a background thread. */
    fun tagsFor(uri: String): List<SmartTag> = dao.tagsFor(uri).map { SmartTag(it.kind, it.tag, it.confidenceScore) }

    /** The user's categories as rules for the classifier. */
    fun customRules(): List<CustomRule> = cats.filter { !it.isSystem && it.keywords.isNotEmpty() }.map { CustomRule(it.key, it.keywords) }

    /** Changes when the classifier or the user's keywords change, so images are re-sorted. */
    fun rulesStamp(): String = "${SmartClassifier.VERSION}|" + customRules().joinToString(";") { it.key + "=" + it.keywords.joinToString(",") }.hashCode()

    // ------------------------------------------------------------------ results from the worker

    /**
     * Saves one batch of results in a single transaction. Automatic rows are replaced; rows the
     * user set (added or removed) are never overwritten.
     */
    fun saveBatch(batch: List<Processed>, rulesStamp: String) {
        if (batch.isEmpty()) return
        /** Timestamp for all rows of this batch. */
        val now = System.currentTimeMillis()
        /** Rows to write, collected first so the transaction is short. */
        val classRows = ArrayList<ImageClassificationEntity>()
        val tagRows = ArrayList<ImageTagEntity>()
        val originRows = ArrayList<ImageOriginAnalysisEntity>()
        val stateRows = ArrayList<ImageProcessingStateEntity>()
        /** New in-memory classifications. */
        val newHits = HashMap<String, List<StoredHit>>()
        for (p in batch) {
            val prevState = states[p.uri]
            if (p.failed || p.result == null) {
                stateRows += ImageProcessingStateEntity(p.uri, p.contentStamp, p.inputStamp, "", 0, STATUS_FAILED, (prevState?.attempts ?: 0) + 1, now)
                continue
            }
            val user = hits[p.uri].orEmpty().filter { !Source.isAuto(it.source) }
            val userKeys = user.mapTo(HashSet()) { it.key }
            val auto = p.result.hits.filter { it.key !in userKeys && byKey.containsKey(it.key) }
            auto.forEach { h ->
                classRows += ImageClassificationEntity(
                    mediaId = p.uri, categoryId = byKey.getValue(h.key).id, confidenceScore = h.confidence,
                    classificationSource = h.source, modelVersion = SmartClassifier.MODEL_VERSION, createdAt = now,
                )
            }
            newHits[p.uri] = user + auto.map { StoredHit(it.key, it.confidence, it.source, now) }
            p.result.tags.forEach { t -> tagRows += ImageTagEntity(mediaId = p.uri, kind = t.kind, tag = t.value, confidenceScore = t.confidence) }
            p.origin?.let { o ->
                originRows += ImageOriginAnalysisEntity(
                    mediaId = p.uri, originType = o.type.key, provenanceStatus = o.status.key, confidenceScore = o.confidence,
                    analysisVersion = OriginAnalyser.VERSION, evidence = o.evidence.joinToString("\n"), generator = o.generator, analysedAt = now,
                )
            }
            stateRows += ImageProcessingStateEntity(
                p.uri, p.contentStamp, p.inputStamp, rulesStamp,
                if (p.origin != null) OriginAnalyser.VERSION else (prevState?.originVersion ?: 0), STATUS_DONE, 0, now,
            )
        }
        /** Images whose old automatic rows are replaced. */
        val okUris = batch.filter { !it.failed && it.result != null }.map { it.uri }
        db.runInTransaction {
            okUris.chunked(500).forEach { dao.deleteAutoFor(it); dao.deleteTagsFor(it) }
            dao.putClassifications(classRows)
            dao.putTags(tagRows)
            dao.putOrigins(originRows)
            dao.putStates(stateRows)
        }
        hits.putAll(newHits)
        originRows.forEach { origins[it.mediaId] = it.toSummary() }
        for (p in batch) {
            val r = p.result ?: continue
            if (r.language != null) language[p.uri] = r.language.code else language.remove(p.uri)
            if (r.contentType != null) contentType[p.uri] = r.contentType else contentType.remove(p.uri)
        }
        stateRows.forEach { states[it.mediaId] = it }
        bump()
    }

    /** Forget images that no longer exist on the phone. */
    fun forget(uris: Collection<String>) {
        if (uris.isEmpty()) return
        db.runInTransaction {
            uris.toList().chunked(500).forEach {
                dao.deleteClassificationsFor(it); dao.deleteTagsFor(it); dao.deleteOriginsFor(it); dao.deleteStatesFor(it)
            }
        }
        uris.forEach { hits.remove(it); origins.remove(it); language.remove(it); contentType.remove(it); states.remove(it) }
        bump()
    }

    /** Every image the store has a record of. */
    fun knownUris(): Set<String> = HashSet<String>().apply { addAll(states.keys); addAll(hits.keys) }

    // ------------------------------------------------------------------ the user's changes

    /**
     * The user added categories to or removed them from images. Saved straight away, and later
     * scans keep these choices.
     */
    fun setManual(uris: Collection<String>, add: Set<String>, remove: Set<String>) {
        /** Rows to write (parents and subcategories included). */
        val changes = SmartMembership.manualChanges(add, remove) { k -> subcategories(k).map { it.key } }
            .filter { byKey.containsKey(it.first) }
        if (changes.isEmpty() || uris.isEmpty()) return
        /** Timestamp. */
        val now = System.currentTimeMillis()
        /** One row per image and changed category. */
        val rows = uris.flatMap { uri ->
            changes.map { (key, source) ->
                ImageClassificationEntity(
                    mediaId = uri, categoryId = byKey.getValue(key).id, confidenceScore = if (source == Source.MANUAL) 1f else 0f,
                    classificationSource = source, modelVersion = "user", createdAt = now,
                )
            }
        }
        db.runInTransaction { rows.chunked(500).forEach { dao.putClassifications(it) } }
        /** key -> source, for updating memory. */
        val changed = changes.toMap()
        uris.forEach { uri ->
            hits[uri] = hits[uri].orEmpty().filter { it.key !in changed } +
                changed.map { (k, s) -> StoredHit(k, if (s == Source.MANUAL) 1f else 0f, s, now) }
        }
        bump()
    }

    /** Creates a custom category with an optional keyword list; returns its key. */
    fun createCustom(name: String, keywords: List<String>, forVideo: Boolean = false): String {
        /** Unique key ("custom_vid_" for video categories). */
        val key = (if (forVideo) "custom_vid_" else "custom_") + System.currentTimeMillis()
        dao.insertCategory(
            ImageCategoryEntity(
                categoryKey = key, name = name.trim().take(40), description = "Your category", icon = if (forVideo) "VideoLabel" else "Label",
                isSystemCategory = false, keywords = cleanKeywords(keywords), sortOrder = 10_000, createdAt = System.currentTimeMillis(),
            )
        )
        reloadCategories(); bump()
        return key
    }

    /**
     * Makes the categories the scan found ([NewCategories.plan], [Homes.plan]). Their photos are marked to be sorted
     * again in the same transaction, so a run stopped halfway still fills them the next time.
     */
    fun createFound(plan: Map<Subject, List<String>>) {
        val now = System.currentTimeMillis()
        val again = plan.values.flatten().mapNotNull { states[it] }.map { it.copy(rulesStamp = "") }
        db.runInTransaction {
            plan.keys.forEach { s ->
                dao.insertCategory(ImageCategoryEntity(
                    categoryKey = s.categoryKey, name = s.name, description = "Found in your photos by the scan", icon = s.icon,
                    isSystemCategory = false, sortOrder = 10_000, createdAt = now,
                ))
            }
            dao.putStates(again)
        }
        again.forEach { states[it.mediaId] = it }
        reloadCategories(); bump()
    }

    /** Renames a custom category and replaces its keywords. */
    fun updateCustom(key: String, name: String, keywords: List<String>) {
        /** Only custom categories can be renamed. */
        val c = byKey[key]?.takeIf { !it.isSystem } ?: return
        /** The database row. */
        val row = dao.categories().firstOrNull { it.id == c.id } ?: return
        dao.updateCategory(row.copy(name = name.trim().take(40).ifEmpty { row.name }, keywords = cleanKeywords(keywords)))
        reloadCategories(); bump()
    }

    /** Deletes a category of the user's or one the scan made, and its assignments. Photos are never touched. */
    fun deleteCustom(key: String) {
        /** Only custom categories can be deleted. */
        val c = byKey[key]?.takeIf { !it.isSystem } ?: return
        // The next scan must not bring it back.
        if (c.isFound) prefs.deletedFound = prefs.deletedFound + key
        removeCategory(c)
        reloadCategories(); bump()
    }

    /** Removes a category's row and assignments, in the database and in [hits]. */
    private fun removeCategory(c: SmartCategory) {
        db.runInTransaction {
            dao.deleteClassificationsOf(c.id)
            dao.deleteCustomCategory(c.id)
        }
        hits.replaceAll { _, list -> list.filter { it.key != c.key } }
    }

    /** Turns a category on or off (hidden, nothing deleted). */
    fun setEnabled(key: String, enabled: Boolean) {
        /** The category. */
        val c = byKey[key] ?: return
        dao.setEnabled(c.id, enabled)
        reloadCategories(); bump()
    }

    /** Re-sort everything on the next run; with [origin] the metadata is read again too. */
    fun resetForRescan(origin: Boolean) {
        dao.resetStates(origin)
        states.replaceAll { _, s -> s.copy(rulesStamp = "", originVersion = if (origin) 0 else s.originVersion) }
        bump()
    }

    /** Privacy control: forget every automatic result. The user's own choices and categories stay. */
    fun clearAuto() {
        db.runInTransaction {
            dao.clearAutoClassifications(); dao.clearTags(); dao.clearOrigins(); dao.clearStates()
        }
        hits.replaceAll { _, list -> list.filter { !Source.isAuto(it.source) } }
        origins.clear(); language.clear(); contentType.clear(); states.clear()
        // Categories the scan made go too, unless the user made them their own (renamed, keywords, photos added by hand).
        val own = hits.values.flatMapTo(HashSet()) { list -> list.filter { it.source == Source.MANUAL }.map { it.key } }
        cats.filter { it.isFound && it.key !in own && it.keywords.isEmpty() && (it.name == NewCategories.of(it.key)?.name || Homes.isOwnName(it.key, it.name)) }.forEach(::removeCategory)
        reloadCategories(); bump()
    }

    /** Tidies keywords: trimmed, short, unique, at most 30. */
    private fun cleanKeywords(k: List<String>) = k.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(30).joinToString(",")

    /** Database row -> summary used by the screens. */
    private fun ImageOriginAnalysisEntity.toSummary() = OriginSummary(
        OriginType.of(originType), ProvenanceStatus.of(provenanceStatus), confidenceScore,
        evidence.lines().filter { it.isNotBlank() }, generator,
    )

    /** Constants and the singleton. */
    companion object {
        /** Status: sorted successfully. */
        const val STATUS_DONE = "DONE"
        /** Status: file couldn't be read. */
        const val STATUS_FAILED = "FAILED"
        /** Unreadable files are tried this many times across runs, then left alone until they change. */
        const val MAX_ATTEMPTS = 3

        /** The one shared store. */
        @Volatile private var instance: SmartCategoryStore? = null
        fun get(ctx: Context): SmartCategoryStore =
            instance ?: synchronized(this) { instance ?: SmartCategoryStore(ctx.applicationContext).also { instance = it } }
    }
}
