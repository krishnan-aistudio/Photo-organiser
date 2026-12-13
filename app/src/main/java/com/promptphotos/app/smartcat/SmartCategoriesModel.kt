/*
  FILE OVERVIEW
  Smart Categories: state for the screens (category groups, counts, progress), computed in the
  background from the main view model's photos and the store; also the user actions.
*/

package com.promptphotos.app.smartcat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.SmartAlbums
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One category card: its members (newest first) and how many arrived recently. */
data class CategoryGroup(val category: SmartCategory, val items: List<Photo>, val recent: Int)

/**
 * State for the Smart Categories screens. Kept apart from the main view model so the feature
 * stays a separate module; the screens hand it the photos the main view model already loaded.
 */
class SmartCategoriesModel(app: Application) : AndroidViewModel(app) {
    /** The shared Smart Categories store. */
    private val store = SmartCategoryStore.get(app)
    /** Photos handed over by the screens. */
    private val photosIn = MutableStateFlow<List<Photo>>(emptyList())

    /** All categories (built-in, sub and custom). */
    var categories by mutableStateOf<List<SmartCategory>>(emptyList())
        private set
    /** Members by category key (parents include their subcategories). Images only. */
    var groups by mutableStateOf<Map<String, CategoryGroup>>(emptyMap())
        private set
    /** Images (not videos) in scope. */
    var images by mutableStateOf(0)
        private set
    /** Images sorted by the worker. */
    var processed by mutableStateOf(0)
        private set
    /** Images the photo scan has analysed — Smart Categories can only sort those. */
    var analysed by mutableStateOf(0)
        private set
    /** True while the worker runs. */
    var running by mutableStateOf(false)
        private set
    /** Images done in the current run. */
    var progressDone by mutableStateOf(0)
        private set
    /** Images in the current run. */
    var progressTotal by mutableStateOf(0)
        private set
    /** True after the first computation (avoids flashing "No images yet"). */
    var ready by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureLoaded()
            // Covers upgrades and anything the last scan didn't get to; does nothing if all is up to date.
            SmartCategoryScheduler.runSoon(getApplication())
        }
        viewModelScope.launch { recomputeLoop() }
        viewModelScope.launch {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(SmartCategoryWorker.NAME).collect { infos ->
                val r = infos.firstOrNull { it.state == androidx.work.WorkInfo.State.RUNNING }
                running = r != null
                progressDone = r?.progress?.getInt(SmartCategoryWorker.DONE, 0) ?: 0
                progressTotal = r?.progress?.getInt(SmartCategoryWorker.TOTAL, 0) ?: 0
            }
        }
    }

    /** Called by the screens with the main view model's photos (already limited to the chosen folders). */
    fun setPhotos(list: List<Photo>) { if (photosIn.value !== list) photosIn.value = list }

    /** Recomputes groups whenever the photos or the store change, at most every 200 ms. */
    @OptIn(FlowPreview::class)
    private suspend fun recomputeLoop() {
        combine(photosIn, store.version) { p, _ -> p }.debounce(200).collectLatest { photos ->
            val r = withContext(Dispatchers.Default) { compute(photos) }
            categories = r.categories
            groups = r.groups
            images = r.images
            processed = r.processed
            analysed = r.analysed
            ready = true
        }
    }

    /** Everything compute() produces. */
    private class Computed(val categories: List<SmartCategory>, val groups: Map<String, CategoryGroup>, val images: Int, val processed: Int, val analysed: Int)

    /** Groups images by effective category, newest first, and counts recent ones. */
    private fun compute(photos: List<Photo>): Computed {
        /** Current categories. */
        val cats = store.categories
        /** Category key -> its images. */
        val members = HashMap<String, ArrayList<Photo>>()
        var images = 0; var processed = 0; var analysed = 0
        val now = System.currentTimeMillis()
        /** "Recent" = added in the last 7 days. */
        val week = 7L * 24 * 60 * 60 * 1000
        val recent = HashMap<String, Int>()
        /** Images only, newest first, so groups are already sorted. */
        val sorted = photos.asSequence().filter { !it.media.isVideo }.sortedByDescending { it.media.dateTaken }
        for (p in sorted) {
            images++
            if (p.info != null) analysed++
            val uri = p.media.uri
            val isNew = now - SmartAlbums.addedAt(p.media) <= week
            val eff = store.effective(uri)
            val done = store.isProcessed(uri)
            if (done) processed++
            val keys = if (eff.isEmpty() && done && store.isEnabled(SmartCatalog.UNCLASSIFIED)) setOf(SmartCatalog.UNCLASSIFIED) else eff
            for (k in keys) {
                members.getOrPut(k) { ArrayList() } += p
                if (isNew) recent.merge(k, 1, Int::plus)
            }
        }
        /** One group per category (empty groups included). */
        val groups = cats.associate { c -> c.key to CategoryGroup(c, members[c.key].orEmpty(), recent[c.key] ?: 0) }
        return Computed(cats, groups, images, processed, analysed)
    }

    /** One category's group. */
    fun group(key: String): CategoryGroup? = groups[key]
    /** Subcategories of a category. */
    fun subcategories(key: String): List<SmartCategory> = categories.filter { it.parentKey == key }
    /** Categories an image is shown in. */
    fun effective(uri: String): Set<String> = store.effective(uri)
    /** Saved origin of an image. */
    fun origin(uri: String): OriginSummary? = store.origin(uri)
    /** Script of an image's text. */
    fun language(uri: String): TextLanguage? = store.language(uri)
    /** Content type of an image. */
    fun contentType(uri: String): String? = store.contentType(uri)
    /** True once an image has been sorted. */
    fun isProcessed(uri: String): Boolean = store.isProcessed(uri)
    /** Saved classifications of an image. */
    fun hits(uri: String): List<StoredHit> = store.hitsFor(uri)
    /** All tags of an image (read from the database). */
    suspend fun tags(uri: String): List<SmartTag> = withContext(Dispatchers.IO) { store.tagsFor(uri) }

    // ---------------------------------------------------------------- the user's changes

    /** Adds/removes categories on images by hand (kept by later scans). */
    fun setManual(uris: Collection<String>, add: Set<String>, remove: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) { store.setManual(uris, add, remove) }
    }

    /** Turns a category on or off. */
    fun setEnabled(key: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { store.setEnabled(key, enabled) }
    }

    /** Creates a custom category; if it has keywords, images are re-sorted. */
    fun createCustom(name: String, keywords: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            store.createCustom(name, keywords)
            if (keywords.isNotEmpty()) SmartCategoryScheduler.runSoon(getApplication())
        }
    }

    /** Renames a custom category / changes its keywords, then re-sorts. */
    fun updateCustom(key: String, name: String, keywords: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            store.updateCustom(key, name, keywords)
            SmartCategoryScheduler.runSoon(getApplication())
        }
    }

    /** Removes the category and its assignments only. Photos are never deleted. */
    fun deleteCustom(key: String) {
        viewModelScope.launch(Dispatchers.IO) { store.deleteCustom(key) }
    }

    /** Re-sorts every image (and with [metadata] re-reads provenance). */
    fun rescan(metadata: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { SmartCategoryScheduler.rescan(getApplication(), metadata) }
    }

    /** Starts a run now (does nothing if up to date). */
    fun start() = SmartCategoryScheduler.runSoon(getApplication())
}
