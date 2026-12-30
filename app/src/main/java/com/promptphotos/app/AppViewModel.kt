/*
  FILE OVERVIEW
  The main view model: all UI state and actions of the app in one place. It holds the navigation
  stack, the loaded media and analysis results, settings, search, scanning progress, "Organise with a
  prompt", albums, selection and the whole safe-deletion flow (Android consent dialog + receipt).
  Screens read its state (Compose observes it) and call its functions.
*/

package com.promptphotos.app

import android.app.Application
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.promptphotos.app.data.DeviceInfo
import com.promptphotos.app.pro.PlayBilling
import com.promptphotos.app.pro.ProAccess
import com.promptphotos.app.pro.TrialMemory
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.pro.ShopEvent
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.DeletionResult
import com.promptphotos.app.data.DeletionText
import com.promptphotos.app.data.MediaDeletionManager
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.security.LockMethod
import com.promptphotos.app.security.LockSecret
import com.promptphotos.app.data.db.AlbumEntity
import com.promptphotos.app.data.db.AlbumMediaEntity
import com.promptphotos.app.backup.BackupModel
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
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.KeywordSearcher
import com.promptphotos.app.domain.PhotoSearcher
import com.promptphotos.app.domain.PictureSearcher
import com.promptphotos.app.domain.QueryParser
import com.promptphotos.app.domain.SearchFilters
import com.promptphotos.app.domain.StorageInsights
import com.promptphotos.app.domain.StorageReport
import com.promptphotos.app.domain.DeviceStorage
import com.promptphotos.app.domain.DupGroup
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.OrganizeResult
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.PhotoText
import com.promptphotos.app.domain.SavedView
import com.promptphotos.app.domain.ScanEta
import com.promptphotos.app.domain.ScanSetup
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.domain.SmartAlbums
import com.promptphotos.app.organise.Organizer
import com.promptphotos.app.organise.Planner
import com.promptphotos.app.permissions.Access
import com.promptphotos.app.permissions.MediaAccess
import com.promptphotos.app.smartcat.SmartCategoryScheduler
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.video.VideoScheduler
import com.promptphotos.app.video.VideoStore
import com.promptphotos.app.work.Analyzer
import com.promptphotos.app.work.IndicOcr
import com.promptphotos.app.work.ScanScheduler
import com.promptphotos.app.work.ScanWorker
import com.promptphotos.app.work.TextReadWorker
import com.promptphotos.app.work.VisualSorter
import com.promptphotos.app.work.TextReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screens reachable from the main tabs. Kept in the view model so rotation keeps your place. */
sealed interface Route {
    /** The main tabs (bottom navigation). */
    data object Main : Route
    /** Exact copies screen. */
    data object Duplicates : Route
    /** Look-alike photos screen. */
    data object Similar : Route
    /** Large files screen. */
    data object LargeFiles : Route
    /** Blurred photos screen. */
    data object Blurred : Route
    /** Screenshots clean-up screen. */
    data object Screenshots : Route
    /** Side-by-side comparison of one look-alike group. */
    data class Compare(val groupId: String) : Route
    /** Review before deleting. */
    data object ReviewDelete : Route
    /** Result of a deletion. */
    data object Receipt : Route
    /** One album (smart or user). */
    data class AlbumDetail(val ref: AlbumRef) : Route
    /** Full preview of one photo; swipe left/right moves through [list] (the photos it was opened from). */
    data class PhotoDetail(val uri: String, val list: List<String> = emptyList()) : Route
    /** Photos that look like [uri]. */
    data class MoreLikeThis(val uri: String) : Route
    /** "Organise with a prompt". */
    data object Organise : Route
    /** One album from a prompt result. */
    data class OrganiseAlbum(val album: Album) : Route
    /** Pick photos to add to a user album. */
    data class PickPhotos(val albumId: Long) : Route
    /** Add selected photos to an album. */
    data class AddToAlbum(val uris: Set<String>) : Route
    /** Folder picker. */
    data object Folders : Route
    /** Settings (as a full screen). */
    data object Settings : Route
    /** Privacy policy. */
    data object Privacy : Route
    /** System recycle bin (Android 11+). */
    data object RecycleBin : Route
    /** Storage insights. */
    data object Insights : Route
    /** Smart organisation status screen. */
    data object Organisation : Route
    // Smart Categories
    data object SmartCategories : Route
    /** One Smart Category with its images. */
    data class SmartCategoryDetail(val key: String) : Route
    /** Change Smart Categories of some images. */
    data class SmartCategoryAssign(val uris: Set<String>) : Route
    /** Manage Smart Categories (on/off, your own categories). */
    data object SmartCategoryManage : Route
    // Videos and the unified gallery (v2.3)
    /** Built-in player for [uri]; next/previous move through [playlist]. */
    data class VideoPlayer(val uri: String, val playlist: List<String> = emptyList()) : Route
    /** Video Review Centre overview. */
    data object VideoReview : Route
    /** One Video Review Centre list (large, old, long, duplicates, similar, unreadable). */
    data class VideoReviewList(val kind: String) : Route
    /** Unified gallery with Photos, Videos and Albums sections. */
    data class Gallery(val section: Int = 0) : Route
    // Gallery Organiser (v2.4): screens that used to be tabs
    /** Smart search (opened from the Photos top bar). */
    data object Search : Route
    /** Choose categories and albums to back up to Google Drive. */
    data object Backup : Route
    /** A Settings detail page (see SettingsPages). */
    data class SettingsPage(val page: String) : Route
    /** Document Organiser: the files of one category. */
    data class DocCategory(val key: String) : Route
    /** Document Organiser: one file. */
    data class DocFile(val path: String) : Route
}

/** Bottom navigation tabs. Settings opens from the gear at the top right of every tab. */
object Tabs {
    /** All photos (Search opens from its header; photos are grouped by day). */
    const val PHOTOS = 0
    /** All videos. */
    const val VIDEOS = 1
    /** Clean-up tools and storage overview. */
    const val CLEANUP = 2
    /** Document Organiser: PDF, Word, Excel and text files sorted by category. */
    const val DOCS = 3
    /** Docs tab hidden from the bottom bar for now; its code stays in place. Update the privacy policy before turning it on. */
    const val SHOW_DOCS = false
    /** Phone folders, your albums and smart albums. */
    const val ALBUMS = 4
    /** Scan status, smart organisation, Smart Categories and "Organise with a prompt". */
    const val ORGANISE = 5
    /** Left-to-right order of the tabs in the bottom bar (Docs only when [SHOW_DOCS]). */
    val ORDER: List<Int> get() = listOfNotNull(PHOTOS, VIDEOS, ALBUMS, ORGANISE, DOCS.takeIf { SHOW_DOCS }, CLEANUP)
}

/** Progress of smart organisation over the chosen folders. */
data class OrgStats(
    /** Items in scope. */
    val total: Int = 0,
    /** Items with scan results. */
    val analysed: Int = 0,
    /** Items with saved categories. */
    val categorised: Int = 0,
    /** New, changed or not fully processed items. */
    val pending: Int = 0,
    /** How many items each category has. */
    val byCategory: Map<Category, Int> = emptyMap(),
    /** Documents and receipts. */
    val documents: Int = 0,
    /** Screenshots. */
    val screenshots: Int = 0,
)

/** Which album an album screen shows: a smart album by key, or a user album by id. */
sealed interface AlbumRef {
    /** A smart album. */
    data class Smart(val key: String) : AlbumRef
    /** A user-created album. */
    data class User(val id: Long) : AlbumRef
    /** A folder on the phone (Camera, Screenshots, Downloads, WhatsApp…), by DeviceAlbums key. */
    data class Folder(val key: String) : AlbumRef
}

/** Start-up phases: splash, onboarding, permission request, then the app. */
enum class Phase { SPLASH, ONBOARDING, PERMISSION, APP }

/** The outcome of a deletion, checked against the media library afterwards. */
data class CleanupReceipt(
    /** Files the user asked to delete (including already-gone ones). */
    val requested: Int,
    /** Files that are really gone afterwards. */
    val removed: List<MediaItem>,
    /** Files still there (refused or failed). */
    val stillThere: List<MediaItem>,
    /** Files already deleted elsewhere before the request. */
    val alreadyGone: Int,
    /** true = moved to the recycle bin. */
    val toRecycleBin: Boolean,
    /** true = the user cancelled Android's dialog part-way. */
    val cancelled: Boolean = false,
) {
    /** Space freed by the removed files. */
    val bytesFreed: Long get() = removed.sumOf { it.size }
}

/** Created once per Activity by `by viewModels()`; survives rotation. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    /** Settings. */
    private val prefs = Prefs(app)
    /** Shared scan-results index. */
    private val lib = Library.get(app)
    /** Database. */
    private val db = AppDatabase.get(app)
    /** WorkManager, to observe the scan. */
    private val wm = WorkManager.getInstance(app)
    /** Content resolver, for delete/trash requests. */
    private val resolver = app.contentResolver
    /** Google Drive backup state and actions. */
    val backup = BackupModel(app, viewModelScope)

    // ---------- flow & navigation ----------
    var phase by mutableStateOf(Phase.SPLASH)
    /** Navigation back stack; the last entry is the screen on top. */
    var stack by mutableStateOf(listOf<Route>(Route.Main))
        private set
    /** Selected bottom tab. Changing it ends any selection. */
    var tab by mutableStateOf(0)
        private set

    /** True while the Photos or Videos sort-and-filter sheet is open (opened from the round button in the tab header). */
    var filterSheet by mutableStateOf(false)

    /** Switches the bottom tab (and leaves selection mode). */
    fun selectTab(i: Int) { if (i != tab) endSelection(); tab = i }

    /** Opens a screen on top. */
    fun push(r: Route) { stack = stack + r }

    /** True once the user unlocked the locked categories; reset when the app goes to the background. */
    var idUnlocked by mutableStateOf(false)
    /** Photos in the locked categories (kept up to date from Smart Categories by AppRoot). */
    var privateUris by mutableStateOf<Set<String>>(emptySet())

    /** Top-level Smart Categories the user put behind the lock (Settings > Locked categories). */
    var lockedCategories by mutableStateOf(prefs.lockedCategories)
        private set

    /** Locks or unlocks one top-level category. */
    fun setCategoryLocked(key: String, locked: Boolean) {
        // After the trial, new locks need Pro; existing locks can always be opened and removed.
        if (locked && !proAllows(ProFeature.LOCKED_CATEGORIES)) return
        lockedCategories = if (locked) lockedCategories + key else lockedCategories - key
        prefs.lockedCategories = lockedCategories
    }

    /** How locked categories open: fingerprint, or the app's own pattern or password. */
    var lockMethod by mutableStateOf(LockMethod.of(prefs.lockMethod))
        private set

    /** Back to fingerprint (and the phone's screen lock); forgets the app's pattern or password. */
    fun useFingerprintLock() {
        lockMethod = LockMethod.FINGERPRINT
        prefs.lockMethod = LockMethod.FINGERPRINT.id
        prefs.lockSecret = ""
        prefs.lockFails = 0
    }

    /** Saves a new pattern or password ([secret], see LockSecret) and switches to [method]. */
    suspend fun setLockSecret(method: LockMethod, secret: String) {
        val hashed = withContext(Dispatchers.Default) { LockSecret.hash(secret) }
        prefs.lockSecret = hashed
        prefs.lockMethod = method.id
        prefs.lockFails = 0
        lockMethod = method
    }

    /** Milliseconds left before another pattern/password try is allowed (0 = now). */
    fun lockWaitMs(now: Long = System.currentTimeMillis()): Long =
        (LockSecret.waitAfter(prefs.lockFails) - (now - prefs.lockFailedAt)).coerceAtLeast(0L)

    /** Checks a pattern or password; on a match unlocks, otherwise counts the wrong try. */
    suspend fun tryUnlock(secret: String): Boolean {
        if (lockWaitMs() > 0) return false
        val stored = prefs.lockSecret
        val ok = stored.isNotEmpty() && withContext(Dispatchers.Default) { LockSecret.matches(secret, stored) }
        if (ok) { prefs.lockFails = 0; idUnlocked = true }
        else { prefs.lockFails = prefs.lockFails + 1; prefs.lockFailedAt = System.currentTimeMillis() }
        return ok
    }

    /** Unlocked another way (fingerprint or phone lock): clears the wrong-try count too. */
    fun unlockedByPhone() { prefs.lockFails = 0; idUnlocked = true }

    /** The photo shown full screen over any screen (null = none). */
    var viewing by mutableStateOf<String?>(null)
    /** The photos a swipe moves through while one is full screen (the list it was opened from). */
    var viewingList by mutableStateOf<List<String>>(emptyList())

    /** Show [uri] full screen; swipe left/right moves through the photos of [list]. */
    fun view(uri: String, list: List<String> = emptyList()) {
        viewingList = photosOnly(list)
        viewing = uri
    }

    /** View a photo full screen, or play a video ([playlist] lets swipes and next/previous move through the list). */
    fun viewOrPlay(p: Photo, playlist: List<String> = emptyList()) {
        if (p.media.isVideo) push(Route.VideoPlayer(p.media.uri, videosOnly(playlist))) else view(p.media.uri, playlist)
    }

    /** The photos (not videos) of [uris], in order. */
    fun photosOnly(uris: List<String>): List<String> { val m = mediaByUri(); return uris.filter { m[it]?.isVideo == false } }
    /** The videos of [uris], in order. */
    fun videosOnly(uris: List<String>): List<String> { val m = mediaByUri(); return uris.filter { m[it]?.isVideo == true } }
    /** Goes back one screen (never below the main tabs). */
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    /** Replaces the top screen (e.g. review -> receipt). */
    fun replaceTop(r: Route) { stack = stack.dropLast(1) + r }
    /** Back to the main tabs, optionally switching tab. */
    fun home(toTab: Int? = null) { stack = listOf(Route.Main); toTab?.let { selectTab(it) } }
    /** Opens the screen of a shortcut on the app icon ([Shortcuts]), with its tab underneath for Back. */
    fun openShortcut(id: String) {
        viewing = null; filterSheet = false; endSelection()
        when (id) {
            Shortcuts.SEARCH -> { home(Tabs.PHOTOS); push(Route.Search) }
            Shortcuts.CATEGORIES -> home(Tabs.ORGANISE)
            Shortcuts.DUPLICATES -> { home(Tabs.CLEANUP); openCleanup(Route.Duplicates) }
            Shortcuts.CLEANUP -> home(Tabs.CLEANUP)
        }
    }

    // ---------- library ----------
    var access by mutableStateOf(Access.NONE)
    /** True while the first media list loads. */
    var loading by mutableStateOf(false)
    /** Every photo and video the app can see (all folders). */
    var media by mutableStateOf<List<MediaItem>>(emptyList())
    /** Folders with item counts. */
    var allFolderCounts by mutableStateOf<List<Pair<String, Int>>>(emptyList())
    /** Items inside the chosen folders, with whatever the scan found. */
    var photos by mutableStateOf<List<Photo>>(emptyList())
    /** Copies, look-alikes, large/blurred files (Insights.kt). */
    var analysis by mutableStateOf(Analysis())
    /** Smart album contents by key, worked out in the background with the analysis. */
    var smartAlbums by mutableStateOf<Map<String, List<Photo>>>(emptyMap())
    /** Phone storage. */
    var device by mutableStateOf<DeviceStorage?>(null)
    /** Size of the app's own data. */
    var appDataBytes by mutableStateOf(0L)
    /** Storage insights and recommendations. */
    var storage by mutableStateOf<StorageReport?>(null)
    /** Organisation progress numbers. */
    var orgStats by mutableStateOf(OrgStats())
    /** Photos opened in this app: uri → time. */
    var viewed by mutableStateOf<Map<String, Long>>(emptyMap())
    /** Favourites marked in the app. */
    var favourites by mutableStateOf<Set<String>>(emptySet())
    /** Latest scans. */
    var scanHistory by mutableStateOf<List<ScanHistoryEntity>>(emptyList())
    /** Latest deletions. */
    var cleanupHistory by mutableStateOf<List<CleanupEventEntity>>(emptyList())

    // ---------- settings ----------
    var allFolders by mutableStateOf(prefs.allFolders)
    /** Chosen folders (when not the whole phone). */
    var selectedFolders by mutableStateOf(prefs.folders)
    /** Include videos. */
    var includeVideos by mutableStateOf(prefs.includeVideos)
    /** Theme: 0 system, 1 light, 2 dark. */
    var theme by mutableStateOf(prefs.theme)
    /** Large-file threshold in MB. */
    var largeThresholdMb by mutableStateOf(prefs.largeThresholdMb)
    /** Daily auto-scan while charging. */
    var autoScan by mutableStateOf(prefs.autoScan)
    /** Use the recycle bin when deleting. */
    var useRecycleBin by mutableStateOf(prefs.useRecycleBin)
    /** Organise new photos automatically. */
    var autoOrganise by mutableStateOf(prefs.autoOrganise)

    // ---------- search ----------
    var searchText by mutableStateOf("")
        private set
    /** Search filter chips. */
    var searchFilters by mutableStateOf(SearchFilters())
        private set
    /** What the parser recognised in the search text. */
    var searchQuery by mutableStateOf(QueryParser.parse(""))
        private set
    /** Search results. */
    var searchResults by mutableStateOf<List<Photo>>(emptyList())
        private set
    /** True while a search runs. */
    var searching by mutableStateOf(false)
        private set
    /** Last searches. */
    var recentSearches by mutableStateOf(prefs.recentSearches)
        private set
    /** Keywords plus what the photos show. First used on a background thread, because it reads the word list. */
    private val searcher: PhotoSearcher by lazy { VisualSorter.finder(getApplication())?.let { PictureSearcher(it) } ?: KeywordSearcher }
    /** Bumped to (re)run the search. */
    private val searchTrigger = MutableStateFlow(0)

    // ---------- scanning ----------
    var scanning by mutableStateOf(false)
    /** Current scan stage (1-3). */
    var scanStage by mutableStateOf(0)
    /** Items done in this stage. */
    var scanDone by mutableStateOf(0)
    /** Items in this stage. */
    var scanTotal by mutableStateOf(0)
    /** Estimated ms left in this stage, measured on this phone; null until there is enough to go on. */
    var scanLeftMs by mutableStateOf<Long?>(null)
        private set
    /** Measures scan speed for [scanLeftMs]. */
    private val scanEta = ScanEta()
    /** Progress of this stage in words: "120 of 900", or "1.2 of 5.3 MB" while downloading. */
    val scanCount: String get() =
        if (scanStage == ScanWorker.STAGE_DOWNLOAD) ScanSetup.progressLabel(scanDone, scanTotal)
        else "%,d of %,d".format(scanDone, scanTotal)
    /** True while the first-scan setup popup is open. */
    var scanSetup by mutableStateOf(false)
        private set
    /** ScanSetup ids chosen in the popup but not downloaded yet (offline, failed); the scan card offers them again. */
    var pendingDownloads by mutableStateOf(prefs.pendingDownloads)
        private set

    // ---------- organise with a prompt ----------
    var prompt by mutableStateOf("")
    /** True while a prompt is being organised. */
    var organizing by mutableStateOf(false)
    /** Result of the last prompt. */
    var result by mutableStateOf<OrganizeResult?>(null)
    /** Plan JSON of the last result (for "Save view"). */
    var lastPlanJson by mutableStateOf<String?>(null)
    /** Error message for the prompt screen. */
    var error by mutableStateOf<String?>(null)
    /** Saved prompt views. */
    var savedViews by mutableStateOf(prefs.savedViews)

    // ---------- albums ----------
    var albums by mutableStateOf<List<AlbumSummary>>(emptyList())
    /** Album id -> URIs in it. */
    var albumLinks by mutableStateOf<Map<Long, List<String>>>(emptyMap())

    // ---------- selection & deletion ----------
    /** Selected items, by media URI (stable across scrolling, sorting and refreshes). */
    var selection by mutableStateOf<Set<String>>(emptySet())
    /**
     * The screen that owns selection mode (e.g. "photos", "album:12"), or null when no gallery
     * screen is selecting. Clean-up screens use [selection] without a scope, as before.
     */
    var selectionScope by mutableStateOf<String?>(null)
        private set
    /** Items waiting for the user's answer in the delete confirmation dialog (null = no dialog). */
    var deletePrompt by mutableStateOf<List<String>?>(null)
        private set
    /** Short feedback shown as a snackbar after an action; [feedbackId] changes with every message. */
    var feedback by mutableStateOf<String?>(null)
        private set
    var feedbackId by mutableStateOf(0)
        private set
    /** True while a deletion is in progress. */
    var deleting by mutableStateOf(false)
    /** One-line message shown on some screens. */
    var message by mutableStateOf<String?>(null)
    /** When set, the screen must show Android's own confirmation dialog for it. */
    var consentRequest by mutableStateOf<IntentSender?>(null)
    /** Result of the last deletion. */
    var receipt by mutableStateOf<CleanupReceipt?>(null)
    /** Items in the recycle bin. */
    var trashed by mutableStateOf<List<MediaItem>>(emptyList())

    /** Which Android consent request is waiting for an answer. */
    private enum class Pending { DELETE, RESTORE, EMPTY_BIN }
    /** The current one. */
    private var pending = Pending.DELETE

    /** The one deletion service used by every screen. */
    private val deleter = MediaDeletionManager(app, viewModelScope) { sender ->
        pending = Pending.DELETE
        consentRequest = sender
    }

    /** Bumped to rebuild photos, analysis, albums and insights (debounced). */
    private val recompute = MutableStateFlow(0)
    /** Pending media refresh after a library change. */
    private var refreshJob: Job? = null
    /** Listens to MediaStore changes made by other apps (camera, downloads, deletions). */
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        /** Debounced: refresh 1.5 s after the last change. */
        override fun onChange(selfChange: Boolean) {
            // Photos were added or removed by another app: refresh shortly after (debounced).
            refreshJob?.cancel()
            refreshJob = viewModelScope.launch { delay(1500); refreshMedia() }
        }
    }

    // Declared before init: the observers started there write them straight away.
    /** True while text is being read in pictures the user asked about. */
    var readingText by mutableStateOf(false)
        private set
    /** Progress of the text read: items done and items in this run. */
    var readDone by mutableStateOf(0)
        private set
    var readTotal by mutableStateOf(0)
        private set

    // Start-up: load the library, start background loops and observers.
    init {
        viewModelScope.launch(Dispatchers.IO) { lib.ensureLoaded() }
        // The optional Claude API key setting was removed: forget any key saved by an older version.
        viewModelScope.launch(Dispatchers.IO) { if (prefs.apiKey.isNotEmpty()) prefs.apiKey = "" }
        viewModelScope.launch { lib.version.collect { invalidate() } }
        viewModelScope.launch { recomputeLoop() }
        viewModelScope.launch { PlayBilling.events.collect(::onShopEvent) }
        viewModelScope.launch {
            // Mirror the scan job's state and progress into the UI.
            wm.getWorkInfosForUniqueWorkFlow(ScanWorker.NAME).collect { infos ->
                val running = infos.firstOrNull { !it.state.isFinished }
                val was = scanning
                scanning = running != null
                if (running != null) {
                    val stage = running.progress.getInt(ScanWorker.STAGE, 0)
                    if (scanStage == ScanWorker.STAGE_DOWNLOAD && stage != scanStage) refreshDownloads()
                    scanStage = stage
                    scanDone = running.progress.getInt(ScanWorker.DONE, 0)
                    scanTotal = running.progress.getInt(ScanWorker.TOTAL, 0)
                    scanLeftMs = scanEta.update(scanStage, scanDone, scanTotal, System.currentTimeMillis())
                } else {
                    scanEta.reset()
                    scanLeftMs = null
                    if (was) { refreshDownloads(); refreshDevice() }
                }
            }
        }
        viewModelScope.launch {
            // Mirror the text-reading job into the UI, and say when it's done.
            wm.getWorkInfosForUniqueWorkFlow(TextReadWorker.NAME).collect { infos ->
                val running = infos.firstOrNull { !it.state.isFinished }
                val was = readingText
                readingText = running != null
                if (running != null) {
                    readDone = running.progress.getInt(TextReadWorker.DONE, 0)
                    readTotal = running.progress.getInt(TextReadWorker.TOTAL, 0)
                } else if (was) {
                    showFeedback("Finished reading text. Search, receipts and categories now use it.")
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
        // Watch the image and video collections for changes.
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        refreshDevice()
    }

    /** Stop listening when the view model is destroyed. */
    override fun onCleared() {
        resolver.unregisterContentObserver(observer)
    }

    // ---------- start-up ----------

    /** Called when the splash animation ends: decide which phase comes next. */
    fun finishSplash() {
        access = MediaAccess.access(getApplication())
        phase = when {
            !prefs.onboarded -> Phase.ONBOARDING
            access == Access.NONE -> Phase.PERMISSION
            else -> Phase.APP
        }
        if (access != Access.NONE) refreshMedia(autoScan = true)
    }

    /** Called when onboarding ends. */
    fun finishOnboarding() {
        prefs.onboarded = true
        phase = if (access == Access.NONE) Phase.PERMISSION else Phase.APP
    }

    /** Called after the permission dialog and whenever the app comes back to the screen. */
    fun recheckAccess() {
        /** Current access level. */
        val now = MediaAccess.access(getApplication())
        val changed = now != access
        access = now
        if (now != Access.NONE && phase == Phase.PERMISSION) phase = Phase.APP
        if (changed && now != Access.NONE) refreshMedia(autoScan = true)
        if (changed && now == Access.NONE) { media = emptyList(); invalidate() }
    }

    /** "Not now" on the permission screen. */
    fun continueWithoutAccess() { phase = Phase.APP }

    // ---------- library ----------

    /** Reloads the media list from MediaStore and, if asked, scans new items. */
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
            // After the first scan, new or changed items are scanned automatically.
            if (autoScan && lib.indexedCount > 0 && items.any { lib.needsIndex(it) }) startScan("new-media")
        }
    }

    /** Reloads storage figures on a background thread. */
    fun refreshDevice() {
        viewModelScope.launch(Dispatchers.IO) {
            val d = DeviceInfo.storage()
            val a = DeviceInfo.appDataBytes(getApplication())
            withContext(Dispatchers.Main) { device = d; appDataBytes = a }
        }
    }

    /** Requests a recompute of everything derived from the media list. */
    private fun invalidate() { recompute.value = recompute.value + 1 }

    /** Rebuilds photos, analysis, smart albums, insights and stats in the background, at most every 250 ms. */
    @OptIn(FlowPreview::class)
    private suspend fun recomputeLoop() {
        recompute.debounce(250).collectLatest {
            val m = media
            val all = allFolders; val folders = selectedFolders; val videos = includeVideos
            val threshold = largeThresholdMb * ScanWorker.MB
            val seen = viewed; val favs = favourites
            /** Heavy work off the main thread. */
            val r = withContext(Dispatchers.Default) {
                val ps = Scope.filter(m, all, folders, videos).map { lib.photo(it) }
                val a = Analysis.compute(ps, lib::shaFor, threshold, VisualSorter.finder(getApplication()))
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

    /** True while more than a tenth of the analysed photos wait for the picture model's look (a few can't be read). */
    val picturesMissing: Boolean by derivedStateOf {
        var all = 0; var missing = 0
        for (p in photos) if (!p.media.isVideo && p.info != null) { all++; if (p.info.picture == null) missing++ }
        missing * 10 > all
    }

    /** Photos that look like [uri], the most alike first; private ones only while unlocked. */
    suspend fun alike(uri: String): List<Photo> {
        val hidden = if (idUnlocked) emptySet() else privateUris
        val all = photos
        return withContext(Dispatchers.Default) {
            val p = photoByUri(uri) ?: return@withContext emptyList()
            VisualSorter.finder(getApplication())?.alike(p, all.filter { it.media.uri !in hidden }).orEmpty()
        }
    }

    /** Bundle of everything recomputeLoop produces. */
    private class Computed(
        val photos: List<Photo>, val analysis: Analysis, val albums: Map<String, List<Photo>>,
        val storage: StorageReport, val stats: OrgStats,
    )

    /** Counts for the organisation status screen. */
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

    /** Cached uri -> MediaItem map, rebuilt only when the media list changes. */
    private var byUriCache: Pair<List<MediaItem>, Map<String, MediaItem>>? = null

    /** Fast lookup of media by uri, rebuilt only when the media list changes. */
    fun mediaByUri(): Map<String, MediaItem> {
        val m = media
        byUriCache?.let { if (it.first === m) return it.second }
        return m.associateBy { it.uri }.also { byUriCache = m to it }
    }

    /** The Photo for a URI, or null if it no longer exists. */
    fun photoByUri(uri: String): Photo? = mediaByUri()[uri]?.let { lib.photo(it) }

    // ---------- folders & settings ----------

    /** Whole phone vs chosen folders. */
    fun useWholePhone(v: Boolean) { allFolders = v; prefs.allFolders = v; invalidate() }

    /** Adds or removes a folder from the chosen folders. */
    fun toggleFolder(path: String) {
        val s = selectedFolders.toMutableSet()
        if (!s.remove(path)) s.add(path)
        selectedFolders = s
        prefs.folders = s
        if (s.isNotEmpty()) useWholePhone(false) else invalidate()
    }

    /** Adds a folder picked with Android's folder picker (tree document id "primary:DCIM/Camera"). */
    fun addPickedFolder(treeDocId: String) {
        val path = treeDocId.substringAfter(':', "").trim('/')
        val rel = if (path.isEmpty()) "" else "$path/"
        val s = selectedFolders.toMutableSet()
        s.add(rel)
        selectedFolders = s
        prefs.folders = s
        useWholePhone(rel.isEmpty())
    }

    /** Include or exclude videos. */
    fun setVideos(v: Boolean) { includeVideos = v; prefs.includeVideos = v; invalidate() }
    /** Theme setting. */
    fun setThemeMode(v: Int) { theme = v; prefs.theme = v }
    /** Large-file threshold. */
    fun setLargeThreshold(mb: Int) { largeThresholdMb = mb; prefs.largeThresholdMb = mb; invalidate() }
    /** Recycle-bin setting. */
    fun setRecycleBin(v: Boolean) { useRecycleBin = v; prefs.useRecycleBin = v }
    /** Daily auto-scan on/off (schedules or cancels the job). */
    fun setAuto(v: Boolean) {
        autoScan = v; prefs.autoScan = v
        ScanScheduler.setAuto(getApplication(), v)
    }

    /** Read text during scans on/off. */
    var scanReadsText by mutableStateOf(prefs.scanReadsText)
        private set

    /** Read text during scans on/off; turning it on scans so photos not read yet get read. */
    fun updateScanReadsText(v: Boolean) {
        if (v && !proAllows(ProFeature.READ_TEXT)) return
        scanReadsText = v; prefs.scanReadsText = v
        if (v) ScanScheduler.runNow(getApplication())
    }

    /** Auto-organise new photos on/off (arms or cancels the watcher). */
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

    /** Remembers that a photo was opened (Recently Viewed). */
    fun recordView(uri: String) {
        viewModelScope.launch(Dispatchers.IO) { db.activity().recordView(ViewEntity(uri, System.currentTimeMillis())) }
    }

    /** Clears Recently Viewed. */
    fun clearViewHistory() { viewModelScope.launch(Dispatchers.IO) { db.activity().clearViews() } }

    /** A gallery favourite or one marked in this app. */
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

    /** Updates the search text and re-runs the search. */
    fun setSearch(text: String) { searchText = text; searchTrigger.value = searchTrigger.value + 1 }
    /** Updates the filter chips and re-runs the search. */
    fun setFilters(f: SearchFilters) { searchFilters = f; searchTrigger.value = searchTrigger.value + 1 }

    /** Remembers a search the user ran (on this phone only). */
    fun commitSearch(text: String = searchText) {
        /** Trimmed search text. */
        val t = text.trim()
        if (t.isEmpty()) return
        /** Newest first, no duplicates. */
        val list = listOf(t) + recentSearches.filter { !it.equals(t, ignoreCase = true) }
        recentSearches = list.take(Prefs.MAX_RECENT_SEARCHES)
        prefs.recentSearches = recentSearches
    }

    /** Removes one recent search. */
    fun removeRecentSearch(text: String) {
        recentSearches = recentSearches.filter { it != text }
        prefs.recentSearches = recentSearches
    }

    /** Clears recent searches. */
    fun clearRecentSearches() { recentSearches = emptyList(); prefs.recentSearches = emptyList() }

    /** Runs the search 200 ms after the last change, cancelling an older search. */
    @OptIn(FlowPreview::class)
    private suspend fun searchLoop() {
        searchTrigger.debounce(200).collectLatest {
            val text = searchText; val f = searchFilters
            // While locked, the text, document details and look of private photos aren't searched.
            val hidden = if (idUnlocked) emptySet() else privateUris
            val ps = if (hidden.isEmpty()) photos
            else photos.map { if (it.media.uri in hidden) it.copy(info = it.info?.copy(text = "", picture = null), doc = null) else it }
            val threshold = largeThresholdMb * ScanWorker.MB
            searching = true
            val (q, res) = withContext(Dispatchers.Default) {
                val q = QueryParser.parse(text).let { it.copy(pictured = ps.any { p -> p.info?.picture != null } && searcher.looksFor(it)) }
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
        // Video metadata is derived data too; the next run rebuilds it.
        VideoScheduler.stop(getApplication())
        VideoStore.get(getApplication()).apply { ensureLoaded(); clear() }
    }

    // ---------- scanning ----------

    /** Starts a scan (manual, auto or new-media). The first one the user starts opens the setup popup instead. */
    fun startScan(type: String = "manual") {
        if (type == "manual" && !prefs.scanSetupDone && lib.indexedCount == 0 && ProAccess.unlocked(getApplication())) scanSetup = true
        else ScanScheduler.runNow(getApplication(), type)
    }

    /** Closes the first-scan setup without scanning; the next Scan tap shows it again. */
    fun dismissScanSetup() { scanSetup = false }

    /** Start scan (or Skip, with nothing chosen) in the first-scan setup: the scan downloads [chosen] first. */
    fun finishScanSetup(chosen: Set<String>) {
        scanSetup = false
        prefs.scanSetupDone = true
        prefs.pendingDownloads = chosen
        pendingDownloads = chosen
        ScanScheduler.runNow(getApplication())
    }

    /** Stops offering the downloads that didn't finish. */
    fun dismissDownloads() { prefs.pendingDownloads = emptySet(); pendingDownloads = emptySet() }

    /** One download was settled in Settings (finished or turned off), so it isn't offered any more. */
    private fun settleDownload(id: String) {
        prefs.pendingDownloads = prefs.pendingDownloads - id
        pendingDownloads = prefs.pendingDownloads
    }

    /** Shows in Settings and on the scan card what the scan has downloaded. */
    private fun refreshDownloads() {
        pendingDownloads = prefs.pendingDownloads
        textLangs = IndicOcr.installed(getApplication())
    }

    /** Stops a running scan. */
    fun stopScan() = ScanScheduler.stop(getApplication())

    // ---------- reading text (OCR), only on request ----------


    /** Reads the text in [uris] (videos are skipped). */
    fun readText(uris: Collection<String>) {
        if (!proAllows(ProFeature.READ_TEXT)) return
        val videos = media.filter { it.isVideo }.mapTo(HashSet()) { it.uri }
        val photos = uris.filter { it !in videos }
        if (photos.isEmpty()) return
        TextReader.request(getApplication(), photos)
        showFeedback(if (photos.size == 1) "Reading the text in this photo…" else "Reading the text in ${photos.size} photos…")
    }

    /**
     * The words on a photo and where they are, for "Select text" in the full-screen viewer. Read on the
     * phone each time and not saved. Null if the photo can't be read.
     */
    suspend fun wordsOn(uri: String): PhotoText? {
        val item = photoByUri(uri)?.media ?: return null
        // Not cancelled half way: the picture must stay in memory until the text reader is done with it.
        return withContext(NonCancellable + Dispatchers.Default) {
            val reader = Analyzer(getApplication())
            try { reader.words(item) } finally { reader.close() }
        }
    }

    /** Reads the text in every photo whose text hasn't been read yet. */
    fun readAllText() {
        if (!proAllows(ProFeature.READ_TEXT)) return
        TextReader.requestAll(getApplication())
        showFeedback("Reading the text in your photos. This keeps going in the background.")
    }

    /** Stops reading text. */
    fun stopReadingText() = TextReader.stop(getApplication())

    // ---------- text languages (Indian-language packs) ----------

    /** Codes of the language packs on this phone. */
    var textLangs by mutableStateOf(IndicOcr.installed(app))
        private set
    /** Packs being downloaded, with progress from 0 to 1. */
    var textLangProgress by mutableStateOf(mapOf<String, Float>())
        private set

    /**
     * Turns a language pack on (downloads it) or off (deletes it). After a download, text-like photos
     * are read again with it: the next scan, started here if scans read text, picks them up.
     */
    fun setTextLang(code: String, on: Boolean) {
        /** Context for the pack files. */
        val app = getApplication<Application>()
        val lang = IndicText.of(code) ?: return
        if (!on) {
            settleDownload(code)
            IndicOcr.remove(app, code)
            textLangs = IndicOcr.installed(app)
            return
        }
        if (code in textLangProgress || code in textLangs) return
        textLangProgress = textLangProgress + (code to 0f)
        viewModelScope.launch {
            /** Last whole percent shown, so the screen isn't redrawn for every block read. */
            var shown = -1
            val ok = withContext(Dispatchers.IO) {
                IndicOcr.download(app, lang) { f ->
                    val pct = (f * 100).toInt()
                    if (pct != shown) { shown = pct; viewModelScope.launch { if (code in textLangProgress) textLangProgress = textLangProgress + (code to f) } }
                }
            }
            textLangProgress = textLangProgress - code
            textLangs = IndicOcr.installed(app)
            if (ok) {
                settleDownload(code)
                prefs.textLangsAddedAt = System.currentTimeMillis()
                if (scanReadsText) ScanScheduler.runNow(app)
                showFeedback("${lang.title} added")
            } else showFeedback("Couldn't download ${lang.title}. Check your connection.")
        }
    }

    // ---------- smart sorting (picture model) ----------

    /** Settings → Smart sorting: the scan matches photos with the picture model packed in the app. */
    var visualSort by mutableStateOf(prefs.visualSort)
        private set
    /** Settings → Basic sorting: ML Kit label rules in Smart Categories. */
    var labelSorting by mutableStateOf(prefs.labelSorting)
        private set

    /** Turns the old ML Kit label rules on or off; every photo is then re-sorted (no photo is read again). */
    fun updateLabelSorting(on: Boolean) {
        labelSorting = on; prefs.labelSorting = on
        SmartCategoryScheduler.runSoon(getApplication())
    }

    /** Settings → New categories: the scan may make categories by itself. */
    var newCategories by mutableStateOf(prefs.newCategories)
        private set

    /** Turning it on also lets categories the user deleted come back; turning it off keeps the ones already made. */
    fun updateNewCategories(on: Boolean) {
        newCategories = on; prefs.newCategories = on
        if (on) { prefs.deletedFound = emptySet(); SmartCategoryScheduler.runSoon(getApplication()) }
    }

    /** Turning it on starts a scan that looks at every photo once; turning it off keeps the categories it found until the next re-sort. */
    fun updateVisualSort(on: Boolean) {
        if (on && !proAllows(ProFeature.VISUAL_SORT)) return
        visualSort = on; prefs.visualSort = on
        if (on) ScanScheduler.runNow(getApplication())
    }

    // ---------- organise with a prompt ----------

    /** "Organise with a prompt": keyword plan on the phone -> albums. */
    fun organize(text: String = prompt) {
        /** The prompt. */
        val q = text.trim()
        if (q.isEmpty() || organizing) return
        prompt = q
        error = null
        organizing = true
        /** Photos at the moment the request started. */
        val ps = photos
        viewModelScope.launch {
            try {
                /** Network or offline planning, off the main thread. */
                val planJson = withContext(Dispatchers.IO) {
                    // Planned on the phone by keywords; nothing is sent anywhere.
                    Planner.offlinePlan(q, ps)
                }
                // Apply the plan in the background.
                result = withContext(Dispatchers.Default) { Organizer.apply(q, Planner.parsePlan(planJson), ps) }
                lastPlanJson = planJson
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong."
            } finally {
                organizing = false
            }
        }
    }

    /** Re-opens a saved view from its stored plan (no network needed). */
    fun openSaved(v: SavedView) {
        prompt = v.prompt
        error = null
        /** Current photos. */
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

    /** Saves the current result as a "Saved view". */
    fun saveCurrent() {
        val r = result ?: return
        val plan = lastPlanJson ?: return
        val list = savedViews.filter { it.prompt != r.prompt } + SavedView(r.prompt, plan, System.currentTimeMillis())
        savedViews = list
        prefs.savedViews = list
    }

    /** Deletes a saved view. */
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

    /** Contents of a smart album. */
    fun smartItems(key: String): List<Photo> = smartAlbums[key].orEmpty()

    /** Photos in a user album, newest first. */
    fun userItems(id: Long): List<Photo> {
        val byUri = mediaByUri()
        return albumLinks[id].orEmpty().mapNotNull { byUri[it] }.map { lib.photo(it) }
    }

    /** Creates an album and returns its id. */
    suspend fun createAlbum(name: String): Long {
        val now = System.currentTimeMillis()
        return db.albums().insert(AlbumEntity(name = name.trim().ifEmpty { "New album" }, createdAt = now, updatedAt = now))
    }

    /** Creates an album, optionally with photos, and optionally opens it. */
    fun newAlbum(name: String, withUris: Collection<String> = emptyList(), open: Boolean = true) {
        viewModelScope.launch {
            val id = createAlbum(name)
            if (withUris.isNotEmpty()) addToAlbum(id, withUris)
            if (open) push(Route.AlbumDetail(AlbumRef.User(id)))
        }
    }

    /** Renames an album. */
    fun renameAlbum(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { db.albums().rename(id, name.trim(), System.currentTimeMillis()) }
    }

    /** Deletes an album (photos stay). */
    fun deleteAlbum(id: Long) {
        viewModelScope.launch { db.albums().delete(id) }
    }

    /** Adds photos to an album. */
    suspend fun addToAlbum(id: Long, uris: Collection<String>) {
        val now = System.currentTimeMillis()
        db.albums().addMedia(uris.map { AlbumMediaEntity(id, it, now) })
        db.albums().touch(id, now)
    }

    /** Adds photos in the background, then runs [then]. */
    fun addToAlbumAsync(id: Long, uris: Collection<String>, then: () -> Unit = {}) {
        viewModelScope.launch {
            addToAlbum(id, uris)
            val name = albums.firstOrNull { it.id == id }?.name ?: "album"
            message = "Added ${uris.size} to $name"
            then()
        }
    }

    /** Removes photos from an album (files stay). */
    fun removeFromAlbum(id: Long, uris: Collection<String>) {
        viewModelScope.launch {
            uris.toList().chunked(500).forEach { db.albums().removeMedia(id, it) }
            db.albums().touch(id, System.currentTimeMillis())
        }
    }

    // ---------- selection ----------

    /** Selects or deselects one item. */
    fun toggle(uri: String) { selection = if (uri in selection) selection - uri else selection + uri }
    /** Adds items to the selection. */
    fun select(uris: Collection<String>) { selection = selection + uris }
    /** Removes items from the selection. */
    fun deselect(uris: Collection<String>) { selection = selection - uris.toSet() }
    /** Clears the selection. */
    fun clearSelection() { selection = emptySet() }

    /** True while the gallery screen [scope] is in selection mode. */
    fun isSelecting(scope: String): Boolean = selectionScope == scope

    /**
     * Enters selection mode for [scope] (long-press on a tile, or the Select button). Selection on
     * another screen is dropped first, so each screen only ever acts on its own items.
     */
    fun startSelection(scope: String, uri: String? = null) {
        if (selectionScope != scope) { selection = emptySet(); selectionScope = scope }
        if (uri != null) selection = selection + uri
    }

    /** Leaves selection mode (Cancel, Back, tab change). */
    fun endSelection() { selectionScope = null; selection = emptySet() }

    /** Opens a clean-up screen with nothing selected. */
    fun openCleanup(r: Route) { endSelection(); message = null; push(r) }

    /** Selected items that still exist. */
    fun selectedItems(): List<MediaItem> {
        val byUri = mediaByUri()
        return selection.mapNotNull { byUri[it] }
    }

    /** Media items for [uris] that still exist, in the given order. */
    fun itemsFor(uris: Collection<String>): List<MediaItem> {
        val byUri = mediaByUri()
        return uris.mapNotNull { byUri[it] }
    }

    /** A copy or look-alike group by id. */
    fun group(id: String): DupGroup? = (analysis.exact + analysis.similar).firstOrNull { it.id == id }

    /** Shows a snackbar message. */
    fun showFeedback(text: String) { feedback = text; feedbackId++ }

    // ---------- Pro (7-day free trial, then paid) ----------

    /** Trial, trial over, or paid. Refreshed when a Pro screen opens and by the test switches. */
    var proStatus by mutableStateOf(ProAccess.status(app))
        private set
    /** Pro features can be used now. */
    val proUnlocked: Boolean get() = proStatus.unlocked
    /** The feature the Upgrade dialog is shown for, or null. */
    var upgradeFor by mutableStateOf<ProFeature?>(null)

    /** Reads the Pro status again (the trial may have ended while the app was open). */
    fun refreshPro() { proStatus = ProAccess.status(getApplication()) }

    /** Opens the Upgrade dialog for [feature]. */
    fun askUpgrade(feature: ProFeature) { upgradeFor = feature }

    /** True when [feature] can be used now; otherwise opens the Upgrade dialog and returns false. */
    fun proAllows(feature: ProFeature): Boolean {
        refreshPro()
        if (!feature.isPro || proUnlocked) return true
        upgradeFor = feature
        return false
    }

    /** Asks Google Play whether Pro is (still) paid; the answer arrives in [onShopEvent]. Called on every return to the app. */
    fun checkPro() {
        refreshPro()
        // After a reinstall, go on with the earlier trial.
        TrialMemory.sync(getApplication()) { refreshPro() }
        PlayBilling.refresh(getApplication())
    }

    /** Google Play answered: update the Pro status and tell the user what they need to know. */
    private fun onShopEvent(e: ShopEvent) {
        val wasLocked = !proUnlocked
        refreshPro()
        // Smart sorting and text reading paused when the trial ended: catch up on the photos added since.
        if (wasLocked && proUnlocked && access != Access.NONE && lib.indexedCount > 0) startScan("pro")
        when (e) {
            ShopEvent.CHECKED -> {}
            ShopEvent.BOUGHT, ShopEvent.RESTORED -> { upgradeFor = null; showFeedback("Pro is on") }
            ShopEvent.PENDING -> { upgradeFor = null; showFeedback("Payment pending. Pro turns on once Google confirms it.") }
            ShopEvent.FAILED -> { upgradeFor = null; showFeedback("Payment didn't go through") }
            ShopEvent.NOTHING_TO_RESTORE -> { upgradeFor = null; showFeedback("No Pro subscription on this Google account") }
            ShopEvent.UNREACHABLE -> { upgradeFor = null; showFeedback("Can't reach Google Play. Check your internet.") }
        }
    }

    /** Test switches (Settings > Pro test switches): restart the trial, end it, or act as paid. */
    fun proTestStartTrial() { ProAccess.startTrialNow(getApplication()); refreshPro() }
    fun proTestExpire() { ProAccess.expireTrial(getApplication()); refreshPro() }
    fun proTestPaid() { ProAccess.pretendPaid(getApplication()); refreshPro() }

    // ---------- deletion (one central service: MediaDeletionManager) ----------

    /** Opens the delete confirmation dialog for one or more items (any screen). */
    fun askDelete(uris: Collection<String>) {
        if (uris.isEmpty() || deleting) return
        deletePrompt = uris.toList()
    }

    /** Closes the confirmation dialog without deleting. */
    fun dismissDelete() { deletePrompt = null }

    /** The user confirmed the dialog: Android's own confirmation comes next. */
    fun confirmDeletePrompt() {
        val uris = deletePrompt ?: return
        deletePrompt = null
        runDelete(itemsFor(uris), showReceipt = false)
    }

    /** Opens the review screen for the selection (clean-up screens). */
    fun reviewSelection() { if (selection.isNotEmpty()) { message = null; push(Route.ReviewDelete) } }

    /** After the user confirmed on the review screen: delete the selection and show the receipt. */
    fun confirmDelete() { runDelete(selectedItems(), showReceipt = true) }

    /** Hands [items] to the deletion service; the result updates every screen. */
    private fun runDelete(items: List<MediaItem>, showReceipt: Boolean) {
        if (items.isEmpty() || deleting) return
        deleting = true
        message = null
        val started = deleter.delete(items, useRecycleBin) { r -> onDeleted(r, showReceipt) }
        if (!started) { deleting = false; showFeedback("Another deletion is still running.") }
    }

    /** Applies a checked deletion result: lists, counts, storage, selection, feedback. */
    private fun onDeleted(r: DeletionResult, showReceipt: Boolean) {
        val gone = r.goneUris
        if (gone.isNotEmpty()) {
            media = media.filter { it.uri !in gone }
            allFolderCounts = MediaRepo.folders(media)
            invalidate()
        }
        refreshDevice()
        if (r.toBin && r.deleted.isNotEmpty()) loadTrash()
        selection = selection - gone
        if (selectionScope != null && r.deleted.isNotEmpty()) endSelection()
        deleting = false
        if (r.error) message = DeletionText.summary(r)
        showFeedback(DeletionText.summary(r))
        if (showReceipt) {
            receipt = CleanupReceipt(r.requested, r.deleted, r.failed, r.alreadyGone.size, r.toBin, r.cancelled)
            if (r.cancelled && r.deleted.isEmpty()) {
                message = "You cancelled. Nothing was deleted."
                return
            }
            if (r.error) return
            // Show the receipt (replacing the review screen).
            if (stack.lastOrNull() == Route.ReviewDelete) replaceTop(Route.Receipt) else push(Route.Receipt)
        }
    }

    /** Called by AppRoot with the result of Android's own confirmation dialog. */
    fun onConsentResult(ok: Boolean) {
        consentRequest = null
        when (pending) {
            Pending.DELETE -> deleter.onConsentResult(ok)
            Pending.EMPTY_BIN -> if (ok) { message = "Recycle bin emptied."; loadTrash(); refreshDevice() }
            Pending.RESTORE -> if (ok) { message = "Restored ${trashed.size} items."; loadTrash(); refreshMedia() }
        }
    }

    /** Loads the recycle bin. */
    fun loadTrash() {
        viewModelScope.launch {
            trashed = withContext(Dispatchers.IO) { MediaRepo.queryTrashed(getApplication()) }
        }
    }

    /** Restores everything in the recycle bin (Android asks for consent). */
    fun restoreAll() {
        if (Build.VERSION.SDK_INT < 30 || trashed.isEmpty()) return
        pending = Pending.RESTORE
        consentRequest = Api30.trashRequest(resolver, trashed.map { Uri.parse(it.uri) }, false)
    }

    /** Empties the recycle bin for good (Android asks for consent). */
    fun emptyBin() {
        if (Build.VERSION.SDK_INT < 30 || trashed.isEmpty()) return
        pending = Pending.EMPTY_BIN
        consentRequest = Api30.deleteRequest(resolver, trashed.map { Uri.parse(it.uri) })
    }
}

/** Android 11+ helpers for the system trash/delete consent dialogs. */
@RequiresApi(30)
private object Api30 {
    /** Consent request to move to (or restore from) the recycle bin. */
    fun trashRequest(r: android.content.ContentResolver, uris: List<Uri>, trash: Boolean): IntentSender =
        MediaStore.createTrashRequest(r, uris, trash).intentSender

    /** Consent request to delete for good. */
    fun deleteRequest(r: android.content.ContentResolver, uris: List<Uri>): IntentSender =
        MediaStore.createDeleteRequest(r, uris).intentSender
}
