/*
  FILE OVERVIEW
  Faces: state for the Faces screens (people with their photos, progress), worked out in the
  background from the main view model's photos and faces.db; also the user's actions.
*/

package com.promptphotos.app.faces

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.promptphotos.app.domain.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A face box in 0..1 of its photo. */
data class FaceBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** One person: name, photos (newest first) and the face shown as their picture. */
data class Person(val id: Long, val name: String, val hidden: Boolean, val photos: List<Photo>, val cover: Photo, val coverBox: FaceBox) {
    /** Name, or a stand-in until the user names them. */
    val label: String get() = name.ifBlank { "Unnamed" }
}

/** State and actions for the Faces screens. */
class FacesModel(app: Application) : AndroidViewModel(app) {
    private val store = FaceStore.get(app)
    private val photosIn = MutableStateFlow<List<Photo>>(emptyList())

    /** Faces turned on? */
    var enabled by mutableStateOf(store.enabled)
        private set
    /** People shown (two or more photos), most photos first. Hidden people are included, flagged. */
    var people by mutableStateOf<List<Person>>(emptyList())
        private set
    /** Photos in scope. */
    var images by mutableStateOf(0)
        private set
    /** Photos already checked for faces. */
    var checked by mutableStateOf(0)
        private set
    /** True while the job runs. */
    var running by mutableStateOf(false)
        private set
    var progressDone by mutableStateOf(0)
        private set
    var progressTotal by mutableStateOf(0)
        private set
    /** True after the first computation. */
    var ready by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch(Dispatchers.IO) { FaceScheduler.runSoon(getApplication()) }
        viewModelScope.launch { recomputeLoop() }
        viewModelScope.launch {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(FaceWorker.NAME).collect { infos ->
                val r = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
                running = r != null
                progressDone = r?.progress?.getInt(FaceWorker.DONE, 0) ?: 0
                progressTotal = r?.progress?.getInt(FaceWorker.TOTAL, 0) ?: 0
            }
        }
    }

    /** Called by the screens with the main view model's photos (already limited to the chosen folders). */
    fun setPhotos(list: List<Photo>) { if (photosIn.value !== list) photosIn.value = list }

    /** A person by id. */
    fun person(id: Long): Person? = people.firstOrNull { it.id == id }

    @OptIn(FlowPreview::class)
    private suspend fun recomputeLoop() {
        combine(photosIn, store.version) { p, _ -> p }.debounce(200).collectLatest { photos ->
            val on = store.enabled
            val r = withContext(Dispatchers.IO) { if (on) compute(photos) else null }
            enabled = on
            people = r?.first.orEmpty()
            checked = r?.second ?: 0
            images = photos.count { !it.media.isVideo }
            ready = true
        }
    }

    /** People and the number of checked photos. */
    private fun compute(photos: List<Photo>): Pair<List<Person>, Int> {
        val snap = store.snapshot()
        val byUri = photos.filter { !it.media.isVideo }.associateBy { it.media.uri }
        val order = HashMap<String, Int>(byUri.size).apply { photos.forEachIndexed { i, p -> put(p.media.uri, i) } }
        val names = snap.people.associateBy { it.id }
        val out = snap.faces.filter { it.personId != null && it.mediaId in byUri }
            .groupBy { it.personId!! }
            .mapNotNull { (pid, faces) ->
                val p = names[pid] ?: return@mapNotNull null
                val media = faces.map { it.mediaId }.distinct().sortedBy { order[it] ?: Int.MAX_VALUE }
                if (media.size < FaceClusterer.MIN_PHOTOS && p.name.isBlank()) return@mapNotNull null
                val best = faces.maxBy { (it.right - it.left) * (it.bottom - it.top) }
                Person(
                    pid, p.name, p.hidden, media.mapNotNull { byUri[it] }, byUri.getValue(best.mediaId),
                    FaceBox(best.left, best.top, best.right, best.bottom),
                )
            }
            .sortedWith(compareBy<Person> { it.name.isBlank() }.thenByDescending { it.photos.size })
        return out to snap.checked.count { it in byUri }
    }

    // ---------------------------------------------------------------- actions

    /** Turns Faces on and starts finding faces. */
    fun turnOn() {
        store.enabled = true
        enabled = true
        FaceScheduler.restart(getApplication())
    }

    /** Turns Faces off and deletes all face data and its keys. */
    fun turnOffAndDelete() {
        store.enabled = false
        enabled = false
        FaceScheduler.stop(getApplication())
        viewModelScope.launch(Dispatchers.IO) { store.deleteAll() }
    }

    /** Names a person. */
    fun rename(id: Long, name: String) = io { store.rename(id, name) }

    /** Hides or shows a person. */
    fun setHidden(id: Long, hidden: Boolean) = io { store.setHidden(id, hidden) }

    /** Merges [from] into [into]. */
    fun merge(from: Long, into: Long) = io(restart = true) { store.merge(from, into) }

    /** "Not this person" for some photos. */
    fun removePhotos(id: Long, uris: Set<String>) = io(restart = true) { store.removePhotos(id, uris) }

    /** Groups every face again from scratch. */
    fun regroup() = io(restart = true) { store.ungroupAll() }

    /** Runs a store action off the main thread; [restart] makes the job reload its groups. */
    private fun io(restart: Boolean = false, block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            if (restart) FaceScheduler.stop(getApplication())
            block()
            if (restart) FaceScheduler.restart(getApplication())
        }
    }
}
