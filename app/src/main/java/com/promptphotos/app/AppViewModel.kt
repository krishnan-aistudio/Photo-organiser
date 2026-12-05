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
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val lib = Library.get(app)
    private val wm = WorkManager.getInstance(app)
    private val resolver = app.contentResolver

    // ---------- library ----------
    var hasPermission by mutableStateOf(false)
    var loading by mutableStateOf(false)
    /** Every photo and video on the phone (all folders). */
    var media by mutableStateOf<List<MediaItem>>(emptyList())
    var allFolderCounts by mutableStateOf<List<Pair<String, Int>>>(emptyList())
    var indexVersion by mutableStateOf(0)

    var allFolders by mutableStateOf(prefs.allFolders)
    var selectedFolders by mutableStateOf(prefs.folders)
    var includeVideos by mutableStateOf(prefs.includeVideos)
    var apiKey by mutableStateOf(prefs.apiKey)
    var model by mutableStateOf(prefs.model)
    var theme by mutableStateOf(prefs.theme)

    var scanning by mutableStateOf(false)
    var scanDone by mutableStateOf(0)
    var scanTotal by mutableStateOf(0)

    // ---------- organise ----------
    var prompt by mutableStateOf("")
    var organizing by mutableStateOf(false)
    var result by mutableStateOf<OrganizeResult?>(null)
    var lastPlanJson by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var savedViews by mutableStateOf(prefs.savedViews)

    // ---------- clean up ----------
    var cleanupRunning by mutableStateOf(false)
    var cleanupStatus by mutableStateOf("")
    var exactGroups by mutableStateOf<List<DupGroup>>(emptyList())
    var similarGroups by mutableStateOf<List<DupGroup>>(emptyList())
    var cleanupDone by mutableStateOf(false)
    /** uris the user has marked for deletion */
    var marked by mutableStateOf<Set<String>>(emptySet())
    var message by mutableStateOf<String?>(null)
    /** When set, the screen must show Android's confirmation dialog for it. */
    var consentRequest by mutableStateOf<IntentSender?>(null)
    var trashed by mutableStateOf<List<MediaItem>>(emptyList())

    private enum class Pending { DELETE, TRASH, RESTORE, EMPTY_BIN }
    private var pendingAction = Pending.DELETE
    @Volatile private var pendingItems: List<MediaItem> = emptyList()
    private val legacyDeleted = ArrayList<MediaItem>()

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
        viewModelScope.launch { lib.version.collect { indexVersion = it } }
        viewModelScope.launch {
            wm.getWorkInfosForUniqueWorkFlow(ScanWorker.NAME).collect { infos ->
                val running = infos.firstOrNull { !it.state.isFinished }
                scanning = running != null
                if (running != null) {
                    scanDone = running.progress.getInt(ScanWorker.DONE, 0)
                    scanTotal = running.progress.getInt(ScanWorker.TOTAL, 0)
                }
            }
        }
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    override fun onCleared() {
        resolver.unregisterContentObserver(observer)
    }

    /** Items inside the chosen folders, with whatever the scan found. */
    fun photosInScope(): List<Photo> {
        @Suppress("UNUSED_VARIABLE") val v = indexVersion
        return Scope.filter(media, allFolders, selectedFolders, includeVideos).map { Photo(it, lib[it.uri]) }
    }

    fun scannedCount(photos: List<Photo>) = photos.count { it.info != null }

    fun onPermission(granted: Boolean) {
        hasPermission = granted
        if (granted) refreshMedia(autoScan = true)
    }

    fun refreshMedia(autoScan: Boolean = false) {
        viewModelScope.launch {
            loading = media.isEmpty()
            val ctx = getApplication<Application>()
            val items = withContext(Dispatchers.IO) {
                lib.ensureLoaded()
                MediaRepo.query(ctx, includeVideos = true).also { list ->
                    // Forget files deleted elsewhere, so counts and thumbnails stay correct.
                    lib.prune(list.mapTo(HashSet()) { it.uri })
                }
            }
            media = items
            allFolderCounts = MediaRepo.folders(items)
            loading = false
            // Pick up new photos automatically once the user has scanned before.
            if (autoScan && lib.size > 0 && photosInScope().any { it.info == null }) startScan()
        }
    }

    // ---------- folders & settings ----------

    fun useWholePhone(v: Boolean) { allFolders = v; prefs.allFolders = v }

    fun toggleFolder(path: String) {
        val s = selectedFolders.toMutableSet()
        if (!s.remove(path)) s.add(path)
        selectedFolders = s
        prefs.folders = s
        if (s.isNotEmpty()) useWholePhone(false)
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

    fun saveSettings(key: String, mdl: String, videos: Boolean, themeMode: Int) {
        prefs.apiKey = key; apiKey = prefs.apiKey
        prefs.model = mdl; model = prefs.model
        prefs.includeVideos = videos; includeVideos = videos
        prefs.theme = themeMode; theme = themeMode
    }

    fun clearIndex() {
        stopScan()
        viewModelScope.launch(Dispatchers.IO) { lib.clearScans() }
    }

    // ---------- scanning (runs in the background via WorkManager) ----------

    fun startScan() {
        wm.enqueueUniqueWork(
            ScanWorker.NAME, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ScanWorker>().build(),
        )
    }

    fun stopScan() { wm.cancelUniqueWork(ScanWorker.NAME) }

    // ---------- organising ----------

    fun organize(text: String = prompt) {
        val q = text.trim()
        if (q.isEmpty() || organizing) return
        prompt = q
        error = null
        organizing = true
        val photos = photosInScope()
        viewModelScope.launch {
            try {
                val planJson = withContext(Dispatchers.IO) {
                    if (apiKey.isNotBlank()) Planner.askClaude(apiKey, model, q, photos)
                    else Planner.offlinePlan(q, photos)
                }
                val res = withContext(Dispatchers.Default) { Organizer.apply(q, Planner.parsePlan(planJson), photos) }
                lastPlanJson = planJson
                result = res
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
        val photos = photosInScope()
        viewModelScope.launch {
            try {
                result = withContext(Dispatchers.Default) { Organizer.apply(v.prompt, Planner.parsePlan(v.planJson), photos) }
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

    // ---------- clean up ----------

    fun findDuplicates() {
        if (cleanupRunning) return
        cleanupRunning = true
        message = null
        cleanupStatus = "Looking for copies…"
        val photos = photosInScope()
        viewModelScope.launch {
            try {
                val exact = withContext(Dispatchers.IO) {
                    Cleanup.exactGroups(
                        photos,
                        sha = { m ->
                            lib.shaFor(m) ?: Cleanup.sha256(resolver, Uri.parse(m.uri))?.also { lib.putSha(m, it) }
                        },
                        onProgress = { d, t ->
                            viewModelScope.launch(Dispatchers.Main) { cleanupStatus = "Checking possible copies: $d of $t" }
                        },
                    ).also { lib.save() }
                }
                cleanupStatus = "Looking for similar shots…"
                val inExact = exact.flatMap { g -> g.items.map { it.media.uri } }.toSet()
                val similar = withContext(Dispatchers.Default) { Cleanup.similarGroups(photos, inExact) }
                exactGroups = exact
                similarGroups = similar
                // Suggest deleting every exact copy except the one to keep.
                // Look-alikes are only suggestions, so nothing is pre-selected there.
                marked = exact.flatMap { g -> g.items.filter { it !== g.keep }.map { it.media.uri } }.toSet()
                cleanupDone = true
                val unscanned = photos.count { !it.media.isVideo && it.info?.dhash == null }
                cleanupStatus = if (unscanned > 0) "$unscanned photos aren't scanned yet, so they weren't checked for similar shots. Tap Scan on the Organise tab." else ""
            } catch (e: Exception) {
                cleanupStatus = "Something went wrong: ${e.message}"
            } finally {
                cleanupRunning = false
            }
        }
    }

    fun toggleMark(uri: String) {
        marked = if (uri in marked) marked - uri else marked + uri
    }

    fun keepBestOnly(g: DupGroup) {
        marked = marked - g.items.map { it.media.uri }.toSet() + g.items.filter { it !== g.keep }.map { it.media.uri }
    }

    fun markedItems(): List<MediaItem> {
        val byUri = media.associateBy { it.uri }
        return marked.mapNotNull { byUri[it] }
    }

    /** Moves to the recycle bin (Android 11+) or deletes (Android 10 and older), after Android asks the user. */
    fun deleteMarked() {
        val items = markedItems()
        if (items.isEmpty()) return
        pendingItems = items
        if (Build.VERSION.SDK_INT >= 30) {
            pendingAction = Pending.TRASH
            consentRequest = Api30.trashRequest(resolver, items.map { Uri.parse(it.uri) }, true)
        } else {
            pendingAction = Pending.DELETE
            legacyDeleted.clear()
            continueLegacyDelete()
        }
    }

    /** Called with the result of Android's confirmation dialog. */
    fun onConsentResult(ok: Boolean) {
        consentRequest = null
        when (pendingAction) {
            Pending.DELETE -> if (ok) continueLegacyDelete() else finishRemoval(legacyDeleted.toList(), "deleted")
            Pending.TRASH -> if (ok) finishRemoval(pendingItems, "moved to the recycle bin") else message = "Nothing was deleted."
            Pending.EMPTY_BIN -> if (ok) { message = "Recycle bin emptied."; loadTrash() }
            Pending.RESTORE -> if (ok) { message = "Restored ${pendingItems.size} items."; loadTrash(); refreshMedia() }
        }
    }

    private fun continueLegacyDelete() {
        viewModelScope.launch(Dispatchers.IO) {
            while (pendingItems.isNotEmpty()) {
                val m = pendingItems.first()
                try {
                    resolver.delete(Uri.parse(m.uri), null, null)
                    legacyDeleted += m
                    pendingItems = pendingItems.drop(1)
                } catch (e: SecurityException) {
                    val sender = if (Build.VERSION.SDK_INT == 29) Api29.consentSender(e) else null
                    if (sender != null) {
                        withContext(Dispatchers.Main) { consentRequest = sender }
                        return@launch // carries on in onConsentResult
                    }
                    pendingItems = pendingItems.drop(1)
                }
            }
            withContext(Dispatchers.Main) { finishRemoval(legacyDeleted.toList(), "deleted") }
        }
    }

    private fun finishRemoval(items: List<MediaItem>, verb: String) {
        pendingItems = emptyList()
        if (items.isEmpty()) { message = "Nothing was deleted."; return }
        val uris = items.map { it.uri }.toSet()
        val freed = items.sumOf { it.size }
        media = media.filter { it.uri !in uris }
        allFolderCounts = MediaRepo.folders(media)
        marked = marked - uris
        fun trim(groups: List<DupGroup>) = groups.mapNotNull { g ->
            val left = g.items.filter { it.media.uri !in uris }
            if (left.size < 2) null else g.copy(items = left, keep = if (g.keep.media.uri in uris) left.first() else g.keep)
        }
        exactGroups = trim(exactGroups)
        similarGroups = trim(similarGroups)
        val inBin = verb.contains("bin")
        message = "${items.size} item${if (items.size == 1) "" else "s"} $verb · ${formatBytes(freed)} freed" +
            if (inBin) ". You can restore them from the recycle bin for about 30 days." else "."
        viewModelScope.launch(Dispatchers.IO) { lib.forget(uris) }
        if (inBin) loadTrash()
    }

    fun loadTrash() {
        viewModelScope.launch {
            trashed = withContext(Dispatchers.IO) { MediaRepo.queryTrashed(getApplication()) }
        }
    }

    fun restoreAll() {
        if (Build.VERSION.SDK_INT < 30 || trashed.isEmpty()) return
        pendingItems = trashed
        pendingAction = Pending.RESTORE
        consentRequest = Api30.trashRequest(resolver, trashed.map { Uri.parse(it.uri) }, false)
    }

    fun emptyBin() {
        if (Build.VERSION.SDK_INT < 30 || trashed.isEmpty()) return
        pendingAction = Pending.EMPTY_BIN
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

@RequiresApi(29)
private object Api29 {
    fun consentSender(e: SecurityException): IntentSender? =
        (e as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
}
