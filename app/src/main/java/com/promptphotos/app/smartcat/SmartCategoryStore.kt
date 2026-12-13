package com.promptphotos.app.smartcat

import android.content.Context
import com.promptphotos.app.data.db.AppDatabase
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
    val id: Long,
    val key: String,
    val name: String,
    val description: String,
    val icon: String,
    val parentKey: String?,
    val isSystem: Boolean,
    val enabled: Boolean,
    val keywords: List<String>,
    val sortOrder: Int,
) {
    val isTop: Boolean get() = parentKey == null
    val isUnclassified: Boolean get() = key == SmartCatalog.UNCLASSIFIED
}

/** Saved origin of an image, as the screens use it. */
data class OriginSummary(val type: OriginType, val status: ProvenanceStatus, val confidence: Float, val evidence: List<String>, val generator: String?)

/** What the worker hands over for one image. */
data class Processed(
    val uri: String,
    val contentStamp: String,
    val inputStamp: String,
    val result: SmartResult?,
    val origin: OriginResult?,
    val failed: Boolean = false,
)

/**
 * The one shared copy of Smart Categories data, used by the screens and the background
 * worker. Backed by the Room tables added in database version 3, with a small in-memory copy
 * (keys, confidences, statuses — never images) so the category grid opens instantly even for
 * 50,000 photos. Writes go to the database first, in transactions.
 */
class SmartCategoryStore private constructor(ctx: Context) {
    private val db = AppDatabase.get(ctx.applicationContext)
    private val dao = db.smartCategories()

    @Volatile private var cats: List<SmartCategory> = emptyList()
    @Volatile private var byKey: Map<String, SmartCategory> = emptyMap()
    @Volatile private var byId: Map<Long, SmartCategory> = emptyMap()
    private val hits = ConcurrentHashMap<String, List<StoredHit>>()
    private val origins = ConcurrentHashMap<String, OriginSummary>()
    private val language = ConcurrentHashMap<String, String>()
    private val contentType = ConcurrentHashMap<String, String>()
    private val states = ConcurrentHashMap<String, ImageProcessingStateEntity>()
    private val _version = MutableStateFlow(0)
    @Volatile private var loaded = false

    /** Changes whenever anything here changes, so screens can refresh. */
    val version: StateFlow<Int> = _version.asStateFlow()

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

    private fun reloadCategories() {
        val rows = dao.categories()
        val idToKey = rows.associate { it.id to it.categoryKey }
        cats = rows.map { r ->
            SmartCategory(
                r.id, r.categoryKey, r.name, r.description, r.icon, r.parentCategoryId?.let { idToKey[it] }, r.isSystemCategory,
                r.isEnabled, r.keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() }, r.sortOrder,
            )
        }
        byKey = cats.associateBy { it.key }
        byId = cats.associateBy { it.id }
    }

    // ------------------------------------------------------------------ reading

    val categories: List<SmartCategory> get() = cats
    fun category(key: String): SmartCategory? = byKey[key]
    fun subcategories(key: String): List<SmartCategory> = cats.filter { it.parentKey == key }
    fun isEnabled(key: String): Boolean = byKey[key]?.enabled ?: false

    fun hitsFor(uri: String): List<StoredHit> = hits[uri].orEmpty()

    /** Category keys an image is shown in (manual choices, confident results, enabled categories only). */
    fun effective(uri: String): Set<String> = SmartMembership.effective(hits[uri].orEmpty(), ::isEnabled)

    fun isProcessed(uri: String): Boolean = states[uri]?.status == STATUS_DONE
    fun state(uri: String): ImageProcessingStateEntity? = states[uri]
    fun origin(uri: String): OriginSummary? = origins[uri]
    fun language(uri: String): TextLanguage? = TextLanguage.of(language[uri])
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
        val now = System.currentTimeMillis()
        val classRows = ArrayList<ImageClassificationEntity>()
        val tagRows = ArrayList<ImageTagEntity>()
        val originRows = ArrayList<ImageOriginAnalysisEntity>()
        val stateRows = ArrayList<ImageProcessingStateEntity>()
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

    fun knownUris(): Set<String> = HashSet<String>().apply { addAll(states.keys); addAll(hits.keys) }

    // ------------------------------------------------------------------ the user's changes

    /**
     * The user added categories to or removed them from images. Saved straight away, and later
     * scans keep these choices.
     */
    fun setManual(uris: Collection<String>, add: Set<String>, remove: Set<String>) {
        val changes = SmartMembership.manualChanges(add, remove) { k -> subcategories(k).map { it.key } }
            .filter { byKey.containsKey(it.first) }
        if (changes.isEmpty() || uris.isEmpty()) return
        val now = System.currentTimeMillis()
        val rows = uris.flatMap { uri ->
            changes.map { (key, source) ->
                ImageClassificationEntity(
                    mediaId = uri, categoryId = byKey.getValue(key).id, confidenceScore = if (source == Source.MANUAL) 1f else 0f,
                    classificationSource = source, modelVersion = "user", createdAt = now,
                )
            }
        }
        db.runInTransaction { rows.chunked(500).forEach { dao.putClassifications(it) } }
        val changed = changes.toMap()
        uris.forEach { uri ->
            hits[uri] = hits[uri].orEmpty().filter { it.key !in changed } +
                changed.map { (k, s) -> StoredHit(k, if (s == Source.MANUAL) 1f else 0f, s, now) }
        }
        bump()
    }

    fun createCustom(name: String, keywords: List<String>): String {
        val key = "custom_${System.currentTimeMillis()}"
        dao.insertCategory(
            ImageCategoryEntity(
                categoryKey = key, name = name.trim().take(40), description = "Your category", icon = "Label",
                isSystemCategory = false, keywords = cleanKeywords(keywords), sortOrder = 10_000, createdAt = System.currentTimeMillis(),
            )
        )
        reloadCategories(); bump()
        return key
    }

    fun updateCustom(key: String, name: String, keywords: List<String>) {
        val c = byKey[key]?.takeIf { !it.isSystem } ?: return
        val row = dao.categories().firstOrNull { it.id == c.id } ?: return
        dao.updateCategory(row.copy(name = name.trim().take(40).ifEmpty { row.name }, keywords = cleanKeywords(keywords)))
        reloadCategories(); bump()
    }

    /** Deletes one of the user's categories and its assignments. Photos are never touched. */
    fun deleteCustom(key: String) {
        val c = byKey[key]?.takeIf { !it.isSystem } ?: return
        db.runInTransaction {
            dao.deleteClassificationsOf(c.id)
            dao.deleteCustomCategory(c.id)
        }
        hits.replaceAll { _, list -> list.filter { it.key != key } }
        reloadCategories(); bump()
    }

    fun setEnabled(key: String, enabled: Boolean) {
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
        bump()
    }

    private fun cleanKeywords(k: List<String>) = k.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(30).joinToString(",")

    private fun ImageOriginAnalysisEntity.toSummary() = OriginSummary(
        OriginType.of(originType), ProvenanceStatus.of(provenanceStatus), confidenceScore,
        evidence.lines().filter { it.isNotBlank() }, generator,
    )

    companion object {
        const val STATUS_DONE = "DONE"
        const val STATUS_FAILED = "FAILED"
        /** Unreadable files are tried this many times across runs, then left alone until they change. */
        const val MAX_ATTEMPTS = 3

        @Volatile private var instance: SmartCategoryStore? = null
        fun get(ctx: Context): SmartCategoryStore =
            instance ?: synchronized(this) { instance ?: SmartCategoryStore(ctx.applicationContext).also { instance = it } }
    }
}
