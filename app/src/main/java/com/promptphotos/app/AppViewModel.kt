package com.promptphotos.app

import android.app.Application
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.promptphotos.app.data.DeviceInfo
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.data.db.AlbumEntity
import com.promptphotos.app.data.db.AlbumMediaEntity
import com.promptphotos.app.data.db.AlbumSummary
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.data.db.CleanupEventEntity
import com.promptphotos.app.data.db.FavouriteEntity
import com.promptphotos.app.data.db.ViewEntity
import com.promptphotos.app.data.db.ScanHistoryEntity
import com.promptphotos.app.domain.Album
import com.promptphotos.app.domain.AlbumContext
import com.promptphotos.app.domain.Analysis
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.DocInfo
import com.promptphotos.app.domain.KeywordSearcher
import com.promptphotos.app.domain.PhotoSearcher
import com.promptphotos.app.domain.QueryParser
import com.promptphotos.app.domain.SearchFilters
import com.promptphotos.app.domain.StorageInsights
import com.promptphotos.app.domain.StorageReport
import com.promptphotos.app.domain.DeviceStorage
import com.promptphotos.app.domain.DupGroup
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.OrganizeResult
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.SavedView
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.domain.SmartAlbums
import com.promptphotos.app.organise.Organizer
import com.promptphotos.app.organise.Planner
import com.promptphotos.app.permissions.Access
import com.promptphotos.app.permissions.MediaAccess
import com.promptphotos.app.smartcat.SmartCategoryScheduler
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.work.ScanScheduler
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screens reachable from the main tabs. Kept in the view model so rotation keeps your place. */
sealed interface Route {
    data object Main : Route
    data object Duplicates : Route
    data object Similar : Route
    data object LargeFiles : Route
    data object Blurred : Route
    data object Screenshots : Route
    data class Compare(val groupId: String) : Route
    data object ReviewDelete : Route
    data object Receipt : Route
    data class AlbumDetail(val ref: AlbumRef) : Route
    data class PhotoDetail(val uri: String) : Route
    data object Organise : Route
    data class OrganiseAlbum(val album: Album) : Route
    data class PickPhotos(val albumId: Long) : Route
    data class AddToAlbum(val uris: Set<String>) : Route
    data object Folders : Route
    data object Settings : Route
    data object Privacy : Route
    data object RecycleBin : Route
    data object Insights : Route
    data object Organisation : Route
    data class EditDoc(val uri: String) : Route
    // Smart Categories
    data object SmartCategories : Route
    data class SmartCategoryDetail(val key: String) : Route
    data class SmartCategoryAssign(val uris: Set<String>) : Route
    data object SmartCategoryManage : Route
}

/** Bottom navigation tabs. */
object Tabs {
    const val HOME = 0
    const val ALBUMS = 1
    const val SEARCH = 2
    const val CLEAN = 3
    const val SETTINGS = 4
}

/** Progress of smart organisation over the chosen folders. */
data class OrgStats(
    val total: Int = 0,
    val analysed: Int = 0,
    val categorised: Int = 0,
    /** New, changed or not fully processed items. */
    val pending: Int = 0,
    val byCategory: Map<Category, Int> = emptyMap(),
    val documents: Int = 0,
    val screenshots: Int = 0,
)

sealed interface AlbumRef {
    data class Smart(val key: String) : AlbumRef
    data class User(val id: Long) : AlbumRef
}

enum class Phase { SPLASH, ONBOARDING, PERMISSION, APP }

/** The outcome of a deletion, checked against the media library afterwards. */
data class CleanupReceipt(
    val requested: Int,
    val removed: List<MediaItem>,
    val stillThere: List<MediaItem>,
    val alreadyGone: Int,
    val toRecycleBin: Boolean,
    val cancelled: Boolean = false,
) {
    val bytesFreed: Long get() = removed.sumOf { it.size }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val lib = Library.get(app)
    private val db = AppDatabase.get(app)
    private val wm = WorkManager.getInstance(app)
    private val resolver = app.contentResolver

    // ---------- flow & navigation ----------
    var phase by mutableStateOf(Phase.SPLASH)
    var stack by mutableStateOf(listOf<Route>(Route.Main))
        private set
    var tab by mutableStateOf(0)

    fun push(r: Route) { stack = stack + r }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun replaceTop(r: Route) { stack = stack.dropLast(1) + r }
    fun home(toTab: Int? = null) { stack = listOf(Route.Main); toTab?.let { tab = it } }

    // ---------- library ----------
    var access by mutableStateOf(Access.NONE)
    var loading by mutableStateOf(false)
    /** Every photo and video the app can see (all folders). */
    var media by mutableStateOf<List<MediaItem>>(emptyList())
    var allFolderCounts by mutableStateOf<List<Pair<String, Int>>>(emptyList())
    /** Items inside the chosen folders, with whatever the scan found. */
    var photos by mutableStateOf<List<Photo>>(emptyList())
    var analysis by mutableStateOf(Analysis())
    /** Smart album contents by key, worked out in the background with the analysis. */
    var smartAlbums by mutableStateOf<Map<String, List<Photo>>>(emptyMap())
    var device by mutableStateOf<DeviceStorage?>(null)
    var appDataBytes by mutableStateOf(0L)
    var storage by mutableStateOf<StorageReport?>(null)
    var orgStats by mutableStateOf(OrgStats())
    /** Photos opened in this app: uri → time. */
    var viewed by mutableStateOf<Map<String, Long>>(emptyMap())
    var favourites by mutableStateOf<Set<String>>(emptySet())
    var scanHistory by mutableStateOf<List<ScanHistoryEntity>>(emptyList())
    var cleanupHistory by mutableStateOf<List<CleanupEventEntity>>(emptyList())

    // ---------- settings ----------
    var allFolders by mutableStateOf(prefs.allFolders)
    var selectedFolders by mutableStateOf(prefs.folders)
    var includeVideos by mutableStateOf(prefs.includeVideos)
    var apiKey by mutableStateOf(prefs.apiKey)
    var model by mutableStateOf(prefs.model)
    var theme by mutableStateOf(prefs.theme)
    var largeThresholdMb by mutableStateOf(prefs.largeThresholdMb)
    var autoScan by mutableStateOf(prefs.autoScan)
    var useRecycleBin by mutableStateOf(prefs.useRecycleBin)
    var autoOrganise by mutableStateOf(prefs.autoOrganise)

    // ---------- search ----------
    var searchText by mutableStateOf("")
        private set
    var searchFilters by mutableStateOf(SearchFilters())
        private set
    var searchQuery by mutableStateOf(QueryParser.parse(""))
        private set
    var searchResults by mutableStateOf<List<Photo>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var recentSearches by mutableStateOf(prefs.recentSearches)
        private set
    /** Keyword search today; an on-device embedding searcher can be swapped in here later. */
    private val searcher: PhotoSearcher = KeywordSearcher
    val searchUnderstandsImages: Boolean get() = searcher.understandsImages
    private val searchTrigger = MutableStateFlow(0)

    // ---------- scanning ----------
    var scanning by mutableStateOf(false)
    var scanStage by mutableStateOf(0)
    var scanDone by mutableStateOf(0)
    var scanTotal by mutableStateOf(0)

    // ---------- organise with a prompt ----------
    var prompt by mutableStateOf("")
    var organizing by mutableStateOf(false)
    var result by mutableStateOf<OrganizeResult?>(null)
    var lastPlanJson by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var savedViews by mutableStateOf(prefs.savedViews)

    // ---------- albums ----------
    var albums by mutableStateOf<List<AlbumSummary>>(emptyList())
    var albumLinks by mutableStateOf<Map<Long, List<String>>>(emptyMap())

    // ---------- selection & deletion ----------
    var selection by mutableStateOf<Set<String>>(emptySet())
    var deleting by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    /** When set, the screen must show Android's own confirmation dialog for it. */
    var consentRequest by mutableStateOf<IntentSender?>(null)
    var receipt by mutableStateOf<CleanupReceipt?>(null)
    var trashed by mutableStateOf<List<MediaItem>>(emptyList())

    private enum class Pending { TRASH, DELETE, LEGACY, RESTORE, EMPTY_BIN }
    private var pending = Pending.TRASH
    @Volatile private var requested: List<MediaItem> = emptyList()
    @Volatile private var legacyQueue: List<MediaItem> = emptyList()
    private var alreadyGone = 0

    private val recompute = MutableStateFlow(0)
    private var refreshJob: Job? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            // Photos were added or removed by another app: refresh shortly after (debounced).
            refreshJob?.cancel()
            refreshJob = viewModelScope.launch { delay(1500); refreshMedia() }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) { lib.ensureLoaded() }
        viewModelScope.launch { lib.version.collect { invalidate() } }
        viewModelScope.launch { recomputeLoop() }
        viewModelScope.launch {
            wm.getWorkInfosForUniqueWorkFlow(ScanWorker.NAME).collect { infos ->
                val running = infos.firstOrNull { !it.state.isFinished }
                val was = scanning
                scanning = running != null
                if (running != null) {
                    scanStage = running.progress.getInt(ScanWorker.STAGE, 0)
                    scanDone = running.progress.getInt(ScanWorker.DONE, 0)
                    scanTotal = running.progress.getInt(ScanWorker.TOTAL, 0)
                } else if (was) {
                    refreshDevice()
                }
            }
        }
        viewModelScope.launch { searchLoop() }
        viewModelScope.launch {
            db.activity().observeViews(SmartAlbums.VIEWED_LIMIT).collect { list -> viewed = list.associate { it.mediaUri to it.viewedAt }; invalidate() }
        }
        viewModelScope.launch { db.activity().observeFavourites().collect { list -> favourites = list.mapTo(HashSet()) { it.mediaUri }; invalidate() } }
        viewModelScope.launch { db.history().observeScans(20).collect { scanHistory = it } }
        viewModelScope.launch { db.history().observeCleanups(20).collect { cleanupHistory = it } }
        viewModelScope.launch { db.albums().observeAlbums().collect { albums = it } }
        viewModelScope.launch {
            db.albums().observeLinks().collect { links -> albumLinks = links.groupBy({ it.albumId }, { it.mediaUri }) }
        }
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        refreshDevice()
    }

    override fun onCleared() {
        resolver.unregisterContentObserver(observer)
    }

    // ---------- start-up ----------

    fun finishSplash() {
        access = MediaAccess.access(getApplication())
        phase = when {
            !prefs.onboarded -> Phase.ONBOARDING
            access == Access.NONE -> Phase.PERMISSION
            else -> Phase.APP
        }
        if (access != Access.NONE) refreshMedia(autoScan = true)
    }

    fun finishOnboarding() {
        prefs.onboarded = true
        phase = if (access == Access.NONE) Phase.PERMISSION else Phase.APP
    }

    /** Called after the permission dialog and whenever the app comes back to the screen. */
    fun recheckAccess() {
        val now = MediaAccess.access(getApplication())
        val changed = now != access
        access = now
        if (now != Access.NONE && phase == Phase.PERMISSION) phase = Phase.APP
        if (changed && now != Access.NONE) refreshMedia(autoScan = true)
        if (changed && now == Access.NONE) { media = emptyList(); invalidate() }
    }

    fun continueWithoutAccess() { phase = Phase.APP }

    // ---------- library ----------

    fun refreshMedia(autoScan: Boolean = false) {
        viewModelScope.launch {
            loading = media.isEmpty()
            val ctx = getApplication<Application>()
            val items = withContext(Dispatchers.IO) {
                lib.ensureLoaded()
                MediaRepo.query(ctx, includeVideos = true).also { list ->
                    // Forget files deleted elsewhere, so counts and thumbnails stay correct.
                    lib.prune(list.mapTo(HashSet()) { it.uri }, MediaAccess.isLimited(ctx))
                }
            }
            media = items
            allFolderCounts = MediaRepo.folders(items)
            loading = false
            invalidate()
            // New photos are picked up automatically once the user has scanned before.
            if (autoScan && lib.indexedCount > 0 && items.any { lib.needsIndex(it) }) startScan("new-media")
        }
    }

    fun refreshDevice() {
        viewModelScope.launch(Dispatchers.IO) {
            val d = DeviceInfo.storage()
            val a = DeviceInfo.appDataBytes(getApplication())
            withContext(Dispatchers.Main) { device = d; appDataBytes = a }
        }
    }

    private fun invalidate() { recompute.value = recompute.value + 1 }

    @OptIn(FlowPreview::class)
    private suspend fun recomputeLoop() {
        recompute.debounce(250).collectLatest {
            val m = media
            val all = allFolders; val folders = selectedFolders; val videos = includeVideos
            val threshold = largeThresholdMb * ScanWorker.MB
            val seen = viewed; val favs = favourites
            val r = withContext(Dispatchers.Default) {
                val ps = Scope.filter(m, all, folders, videos).map { lib.photo(it) }
                val a = Analysis.compute(ps, lib::shaFor, threshold)
                Computed(
                    ps, a,
                    SmartAlbums.buildAll(ps, AlbumContext(a, seen, favs)),
                    StorageInsights.compute(ps, a, threshold),
                    stats(ps),
                )
            }
            photos = r.photos
            analysis = r.analysis
            smartAlbums = r.albums
            storage = r.storage
            orgStats = r.stats
            searchTrigger.value = searchTrigger.value + 1
        }
    }

    private class Computed(
        val photos: List<Photo>, val analysis: Analysis, val albums: Map<String, List<Photo>>,
        val storage: StorageReport, val stats: OrgStats,
    )

    private fun stats(ps: List<Photo>): OrgStats {
        val byCat = HashMap<Category, Int>()
        var analysed = 0; var categorised = 0; var pending = 0; var docs = 0; var shots = 0
        for (p in ps) {
            if (p.info != null) analysed++
            if (lib.isCategorised(p.media.uri)) categorised++
            if (lib.needsIndex(p.media) || lib.needsSmart(p.media)) pending++
            for (h in p.categories) byCat.merge(h.category, 1, Int::plus)
            if (p.inCategory(Category.DOCUMENTS) || p.inCategory(Category.RECEIPTS)) docs++
            if (p.inCategory(Category.SCREENSHOTS)) shots++
        }
        return OrgStats(ps.size, analysed, categorised, pending, byCat, docs, shots)
    }

    private var byUriCache: Pair<List<MediaItem>, Map<String, MediaItem>>? = null

    /** Fast lookup of media by uri, rebuilt only when the media list changes. */
    fun mediaByUri(): Map<String, MediaItem> {
        val m = media
        byUriCache?.let { if (it.first === m) return it.second }
        return m.associateBy { it.uri }.also { byUriCache = m to it }
    }

    fun photoByUri(uri: String): Photo? = mediaByUri()[uri]?.let { lib.photo(it) }

    // ---------- folders & settings ----------

    fun useWholePhone(v: Boolean) { allFolders = v; prefs.allFolders = v; invalidate() }

    fun toggleFolder(path: String) {
        val s = selectedFolders.toMutableSet()
        if (!s.remove(path)) s.add(path)
        selectedFolders = s
        prefs.folders = s
        if (s.isNotEmpty()) useWholePhone(false) else invalidate()
    }

    fun addPickedFolder(treeDocId: String) {
        val path = treeDocId.substringAfter(':', "").trim('/')
        val rel = if (path.isEmpty()) "" else "$path/"
        val s = selectedFolders.toMutableSet()
        s.add(rel)
        selectedFolders = s
        prefs.folders = s
        useWholePhone(rel.isEmpty())
    }

    fun setVideos(v: Boolean) { includeVideos = v; prefs.includeVideos = v; invalidate() }
    fun setThemeMode(v: Int) { theme = v; prefs.theme = v }
    fun setLargeThreshold(mb: Int) { largeThresholdMb = mb; prefs.largeThresholdMb = mb; invalidate() }
    fun setRecycleBin(v: Boolean) { useRecycleBin = v; prefs.useRecycleBin = v }
    fun setAuto(v: Boolean) {
        autoScan = v; prefs.autoScan = v
        ScanScheduler.setAuto(getApplication(), v)
    }
    fun saveClaude(key: String, mdl: String) {
        prefs.apiKey = key; apiKey = prefs.apiKey
        prefs.model = mdl; model = prefs.model
    }

    fun updateAutoOrganise(v: Boolean) {
        autoOrganise = v; prefs.autoOrganise = v
        ScanScheduler.watchNewMedia(getApplication(), v)
    }

    /** Privacy control: forgets labels, text, automatic categories and document details. Keeps copy fingerprints and your own edits. */
    fun clearDerived() {
        stopScan()
        viewModelScope.launch(Dispatchers.IO) { lib.clearDerived(); clearSmartCategories(); refreshDevice() }
    }

    /** Sorts every photo into categories again with the current rules, then scans. */
    fun recategoriseAll() {
        viewModelScope.launch(Dispatchers.IO) {
            lib.resetCategories()
            withContext(Dispatchers.Main) { startScan() }
        }
    }

    // ---------- smart organisation: per-photo actions ----------

    fun recordView(uri: String) {
        viewModelScope.launch(Dispatchers.IO) { db.activity().recordView(ViewEntity(uri, System.currentTimeMillis())) }
    }

    fun clearViewHistory() { viewModelScope.launch(Dispatchers.IO) { db.activity().clearViews() } }

    fun isFavourite(p: Photo) = p.media.isFavorite || p.media.uri in favourites

    /** Favourites marked here are kept in the app. The gallery's own favourites are shown but not changed. */
    fun toggleFavourite(uri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (uri in favourites) db.activity().removeFavourite(uri)
            else db.activity().addFavourite(FavouriteEntity(uri, System.currentTimeMillis()))
        }
    }

    /** The user adds or removes a category. Kept across scans. */
    fun setCategory(uri: String, c: Category, add: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { lib.setManualCategory(uri, c, add) }
    }

    /** Saves the user's corrections to a document's details. */
    fun saveDoc(uri: String, doc: DocInfo) {
        viewModelScope.launch(Dispatchers.IO) { lib.updateDoc(uri, doc) }
    }

    // ---------- search ----------

    fun setSearch(text: String) { searchText = text; searchTrigger.value = searchTrigger.value + 1 }
    fun setFilters(f: SearchFilters) { searchFilters = f; searchTrigger.value = searchTrigger.value + 1 }

    /** Remembers a search the user ran (on this phone only). */
    fun commitSearch(text: String = searchText) {
        val t = text.trim()
        if (t.isEmpty()) return
        val list = listOf(t) + recentSearches.filter { !it.equals(t, ignoreCase = true) }
        recentSearches = list.take(Prefs.MAX_RECENT_SEARCHES)
        prefs.recentSearches = recentSearches
    }

    fun clearRecentSearches() { recentSearches = emptyList(); prefs.recentSearches = emptyList() }

    @OptIn(FlowPreview::class)
    private suspend fun searchLoop() {
        searchTrigger.debounce(200).collectLatest {
            val text = searchText; val f = searchFilters; val ps = photos
            val threshold = largeThresholdMb * ScanWorker.MB
            searching = true
            val (q, res) = withContext(Dispatchers.Default) {
                val q = QueryParser.parse(text)
                q to if (q.isEmpty && f == SearchFilters()) emptyList() else searcher.search(q, ps, f, threshold)
            }
            searchQuery = q
            searchResults = res
            searching = false
        }
    }

    /** Removes the app's own scan data. Your photos are not touched. */
    fun clearIndex() {
        stopScan()
        viewModelScope.launch(Dispatchers.IO) { lib.clearScans(); clearSmartCategories(); refreshDevice() }
    }

    /** Smart Categories are worked out from the same labels and text, so they are forgotten with them. Your own choices stay. */
    private fun clearSmartCategories() {
        SmartCategoryScheduler.stop(getApplication())
        SmartCategoryStore.get(getApplication()).apply { ensureLoaded(); clearAuto() }
    }

    // ---------- scanning ----------

    fun startScan(type: String = "manual") = ScanScheduler.runNow(getApplication(), type)
    fun stopScan() = ScanScheduler.stop(getApplication())

    // ---------- organise with a prompt ----------

    fun organize(text: String = prompt) {
        val q = text.trim()
        if (q.isEmpty() || organizing) return
        prompt = q
        error = null
        organizing = true
        val ps = photos
        viewModelScope.launch {
            try {
                val planJson = withContext(Dispatchers.IO) {
                    if (apiKey.isNotBlank()) Planner.askClaude(apiKey, model, q, ps)
                    else Planner.offlinePlan(q, ps)
                }
                result = withContext(Dispatchers.Default) { Organizer.apply(q, Planner.parsePlan(planJson), ps) }
                lastPlanJson = planJson
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong."
            } finally {
                organizing = false
            }
        }
    }

    fun openSaved(v: SavedView) {
        prompt = v.prompt
        error = null
        val ps = photos
        viewModelScope.launch {
            try {
                result = withContext(Dispatchers.Default) { Organizer.apply(v.prompt, Planner.parsePlan(v.planJson), ps) }
                lastPlanJson = v.planJson
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    fun saveCurrent() {
        val r = result ?: return
        val plan = lastPlanJson ?: return
        val list = savedViews.filter { it.prompt != r.prompt } + SavedView(r.prompt, plan, System.currentTimeMillis())
        savedViews = list
        prefs.savedViews = list
    }

    fun deleteSaved(v: SavedView) {
        val list = savedViews - v
        savedViews = list
        prefs.savedViews = list
    }

    /** Saves a prompt result album as one of your own albums. */
    fun keepAsAlbum(a: Album) {
        viewModelScope.launch {
            val id = createAlbum(a.name)
            addToAlbum(id, a.items.map { it.media.uri })
        }
    }

    // ---------- albums ----------

    fun smartItems(key: String): List<Photo> = smartAlbums[key].orEmpty()

    fun userItems(id: Long): List<Photo> {
        val byUri = mediaByUri()
        return albumLinks[id].orEmpty().mapNotNull { byUri[it] }.map { lib.photo(it) }
    }

    suspend fun createAlbum(name: String): Long {
        val now = System.currentTimeMillis()
        return db.albums().insert(AlbumEntity(name = name.trim().ifEmpty { "New album" }, createdAt = now, updatedAt = now))
    }

    fun newAlbum(name: String, withUris: Collection<String> = emptyList(), open: Boolean = true) {
        viewModelScope.launch {
            val id = createAlbum(name)
            if (withUris.isNotEmpty()) addToAlbum(id, withUris)
            if (open) push(Route.AlbumDetail(AlbumRef.User(id)))
        }
    }

    fun renameAlbum(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { db.albums().rename(id, name.trim(), System.currentTimeMillis()) }
    }

    fun deleteAlbum(id: Long) {
        viewModelScope.launch { db.albums().delete(id) }
    }

    suspend fun addToAlbum(id: Long, uris: Collection<String>) {
        val now = System.currentTimeMillis()
        db.albums().addMedia(uris.map { AlbumMediaEntity(id, it, now) })
        db.albums().touch(id, now)
    }

    fun addToAlbumAsync(id: Long, uris: Collection<String>, then: () -> Unit = {}) {
        viewModelScope.launch {
            addToAlbum(id, uris)
            val name = albums.firstOrNull { it.id == id }?.name ?: "album"
            message = "Added ${uris.size} to $name"
            then()
        }
    }

    fun removeFromAlbum(id: Long, uris: Collection<String>) {
        viewModelScope.launch {
            uris.toList().chunked(500).forEach { db.albums().removeMedia(id, it) }
            db.albums().touch(id, System.currentTimeMillis())
        }
    }

    // ---------- selection ----------

    fun toggle(uri: String) { selection = if (uri in selection) selection - uri else selection + uri }
    fun select(uris: Collection<String>) { selection = selection + uris }
    fun deselect(uris: Collection<String>) { selection = selection - uris.toSet() }
    fun clearSelection() { selection = emptySet() }

    /** Opens a clean-up screen with nothing selected. */
    fun openCleanup(r: Route) { selection = emptySet(); message = null; push(r) }

    fun selectedItems(): List<MediaItem> {
        val byUri = mediaByUri()
        return selection.mapNotNull { byUri[it] }
    }

    fun group(id: String): DupGroup? = (analysis.exact + analysis.similar).firstOrNull { it.id == id }

    // ---------- safe deletion ----------

    fun reviewSelection() { if (selection.isNotEmpty()) { message = null; push(Route.ReviewDelete) } }

    /** After the user confirmed on the review screen: re-check the files, then ask Android. */
    fun confirmDelete() {
        val items = selectedItems()
        if (items.isEmpty() || deleting) return
        deleting = true
        message = null
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val present = withContext(Dispatchers.IO) { MediaRepo.stillPresent(ctx, items.map { it.uri }) }
            alreadyGone = items.count { it.uri !in present }
            requested = items.filter { it.uri in present }
            if (requested.isEmpty()) { reconcile(); return@launch }
            val uris = requested.map { Uri.parse(it.uri) }
            try {
                when {
                    Build.VERSION.SDK_INT >= 30 && useRecycleBin -> {
                        pending = Pending.TRASH
                        consentRequest = Api30.trashRequest(resolver, uris, true)
                    }
                    Build.VERSION.SDK_INT >= 30 -> {
                        pending = Pending.DELETE
                        consentRequest = Api30.deleteRequest(resolver, uris)
                    }
                    else -> {
                        pending = Pending.LEGACY
                        legacyQueue = requested
                        continueLegacyDelete()
                    }
                }
            } catch (e: Exception) {
                deleting = false
                message = "Android couldn't start the delete request. Nothing was deleted."
            }
        }
    }

    /** Called with the result of Android's own confirmation dialog. */
    fun onConsentResult(ok: Boolean) {
        consentRequest = null
        when (pending) {
            Pending.TRASH, Pending.DELETE ->
                if (ok) reconcile() else { deleting = false; message = "You cancelled. Nothing was deleted." }
            Pending.LEGACY -> if (ok) continueLegacyDelete() else reconcile(cancelled = true)
            Pending.EMPTY_BIN -> if (ok) { message = "Recycle bin emptied."; loadTrash(); refreshDevice() }
            Pending.RESTORE -> if (ok) { message = "Restored ${trashed.size} items."; loadTrash(); refreshMedia() }
        }
    }

    /** Android 10: files not made by this app need the user's OK one at a time. */
    private fun continueLegacyDelete() {
        viewModelScope.launch(Dispatchers.IO) {
            while (legacyQueue.isNotEmpty()) {
                val m = legacyQueue.first()
                try {
                    resolver.delete(Uri.parse(m.uri), null, null)
                    legacyQueue = legacyQueue.drop(1)
                } catch (e: SecurityException) {
                    val sender = Api29.consentSender(e)
                    if (sender != null) {
                        withContext(Dispatchers.Main) { consentRequest = sender }
                        return@launch // carries on in onConsentResult
                    }
                    legacyQueue = legacyQueue.drop(1)
                } catch (_: Exception) {
                    legacyQueue = legacyQueue.drop(1)
                }
            }
            withContext(Dispatchers.Main) { reconcile() }
        }
    }

    /** Checks the media library to see what was really removed. Never assumes success. */
    private fun reconcile(cancelled: Boolean = false) {
        val asked = requested
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val still = withContext(Dispatchers.IO) { MediaRepo.stillPresent(ctx, asked.map { it.uri }) }
            val removed = asked.filter { it.uri !in still }
            val stillThere = asked.filter { it.uri in still }
            val toBin = pending == Pending.TRASH
            val r = CleanupReceipt(asked.size + alreadyGone, removed, stillThere, alreadyGone, toBin, cancelled)
            val gone = removed.map { it.uri }.toSet() + selection.filter { s -> asked.none { it.uri == s } }
            media = media.filter { it.uri !in gone }
            allFolderCounts = MediaRepo.folders(media)
            withContext(Dispatchers.IO) {
                if (gone.isNotEmpty()) lib.forget(gone)
                db.history().insertCleanup(
                    CleanupEventEntity(
                        createdAt = System.currentTimeMillis(), requestedCount = r.requested,
                        deletedCount = removed.size, failedCount = stillThere.size,
                        bytesFreed = r.bytesFreed, toRecycleBin = toBin,
                    )
                )
            }
            invalidate()
            refreshDevice()
            if (toBin) loadTrash()
            requested = emptyList()
            alreadyGone = 0
            receipt = r
            selection = selection - gone
            deleting = false
            if (stack.lastOrNull() == Route.ReviewDelete) replaceTop(Route.Receipt) else push(Route.Receipt)
        }
    }

    fun loadTrash() {
        viewModelScope.launch {
            trashed = withContext(Dispatchers.IO) { MediaRepo.queryTrashed(getApplication()) }
        }
    }

    fun restoreAll() {
        if (Build.VERSION.SDK_INT < 30 || trashed.isEmpty()) return
        pending = Pending.RESTORE
        consentRequest = Api30.trashRequest(resolver, trashed.map { Uri.parse(it.uri) }, false)
    }

    fun emptyBin() {
        if (Build.VERSION.SDK_INT < 30 || trashed.isEmpty()) return
        pending = Pending.EMPTY_BIN
        consentRequest = Api30.deleteRequest(resolver, trashed.map { Uri.parse(it.uri) })
    }
}

@RequiresApi(30)
private object Api30 {
    fun trashRequest(r: android.content.ContentResolver, uris: List<Uri>, trash: Boolean): IntentSender =
        MediaStore.createTrashRequest(r, uris, trash).intentSender

    fun deleteRequest(r: android.content.ContentResolver, uris: List<Uri>): IntentSender =
        MediaStore.createDeleteRequest(r, uris).intentSender
}

private object Api29 {
    fun consentSender(e: SecurityException): IntentSender? =
        (e as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
}
