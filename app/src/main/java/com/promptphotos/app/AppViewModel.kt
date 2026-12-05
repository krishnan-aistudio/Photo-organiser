package com.promptphotos.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val store = IndexStore(app)
    private var index: MutableMap<String, IndexInfo> = HashMap()
    private var scanJob: Job? = null

    var hasPermission by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var media by mutableStateOf<List<MediaItem>>(emptyList())
    var allFolderCounts by mutableStateOf<List<Pair<String, Int>>>(emptyList())
    var indexVersion by mutableStateOf(0)

    var allFolders by mutableStateOf(prefs.allFolders)
    var selectedFolders by mutableStateOf(prefs.folders)
    var includeVideos by mutableStateOf(prefs.includeVideos)
    var apiKey by mutableStateOf(prefs.apiKey)
    var model by mutableStateOf(prefs.model)

    var scanning by mutableStateOf(false)
    var scanDone by mutableStateOf(0)
    var scanTotal by mutableStateOf(0)

    var prompt by mutableStateOf("")
    var organizing by mutableStateOf(false)
    var result by mutableStateOf<OrganizeResult?>(null)
    var lastPlanJson by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var savedViews by mutableStateOf(prefs.savedViews)

    init {
        viewModelScope.launch {
            index = withContext(Dispatchers.IO) { store.load() }
            indexVersion++
        }
    }

    /** Photos inside the chosen folders, with whatever the scan found. */
    fun photosInScope(): List<Photo> {
        @Suppress("UNUSED_VARIABLE") val v = indexVersion // recompose when the index changes
        val inScope = if (allFolders || selectedFolders.isEmpty()) media
        else media.filter { m -> selectedFolders.any { f -> m.relPath.startsWith(f, ignoreCase = true) } }
        return inScope.map { Photo(it, index[it.uri]) }
    }

    fun scannedCount(photos: List<Photo>) = photos.count { it.info != null }

    fun onPermission(granted: Boolean) {
        hasPermission = granted
        if (granted) refreshMedia()
    }

    fun refreshMedia() {
        viewModelScope.launch {
            loading = true
            val ctx = getApplication<Application>()
            val items = withContext(Dispatchers.IO) { MediaRepo.query(ctx, includeVideos) }
            media = items
            allFolderCounts = MediaRepo.folders(items)
            loading = false
        }
    }

    // ---------- folders ----------

    fun setAllFolders(v: Boolean) { allFolders = v; prefs.allFolders = v }

    fun toggleFolder(path: String) {
        val s = selectedFolders.toMutableSet()
        if (!s.remove(path)) s.add(path)
        selectedFolders = s
        prefs.folders = s
        if (s.isNotEmpty()) setAllFolders(false)
    }

    /** Folder picked with the system file picker, e.g. tree id "primary:DCIM/Camera". */
    fun addPickedFolder(treeDocId: String) {
        val path = treeDocId.substringAfter(':', "").trim('/')
        val rel = if (path.isEmpty()) "" else "$path/"
        val s = selectedFolders.toMutableSet()
        s.add(rel)
        selectedFolders = s
        prefs.folders = s
        setAllFolders(rel.isEmpty())
    }

    // ---------- settings ----------

    fun saveSettings(key: String, mdl: String, videos: Boolean) {
        prefs.apiKey = key; apiKey = prefs.apiKey
        prefs.model = mdl; model = prefs.model
        if (videos != includeVideos) {
            prefs.includeVideos = videos; includeVideos = videos
            refreshMedia()
        }
    }

    fun clearIndex() {
        stopScan()
        index = HashMap()
        viewModelScope.launch(Dispatchers.IO) { store.clear() }
        indexVersion++
    }

    // ---------- scanning ----------

    fun startScan() {
        if (scanning) return
        val todo = photosInScope().filter { it.info == null }.map { it.media }
        if (todo.isEmpty()) return
        scanning = true
        scanDone = 0
        scanTotal = todo.size
        scanJob = viewModelScope.launch {
            val indexer = Indexer(getApplication())
            try {
                for ((i, item) in todo.withIndex()) {
                    if (!isActive) break
                    val info = withContext(Dispatchers.Default) { indexer.index(item) }
                    index[item.uri] = info
                    scanDone = i + 1
                    if ((i + 1) % 25 == 0) {
                        indexVersion++
                        val snapshot = HashMap(index)
                        withContext(Dispatchers.IO) { store.save(snapshot) }
                    }
                }
            } finally {
                indexer.close()
                val snapshot = HashMap(index)
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { store.save(snapshot) }
                indexVersion++
                scanning = false
            }
        }
    }

    fun stopScan() { scanJob?.cancel() }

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

    /** Re-runs a saved plan against the current photos (new photos are included automatically). */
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
}
