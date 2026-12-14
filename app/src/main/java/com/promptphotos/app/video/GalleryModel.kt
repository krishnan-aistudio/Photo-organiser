/*
  FILE OVERVIEW
  State for the Gallery and the Video Review Centre: video metadata, the review report (rebuilt in
  the background when the photos, the copy groups or the video metadata change) and the video job's
  progress. Kept apart from the main view model; the screens hand it the photos and copy groups the
  main view model already computed, so no data is duplicated or loaded twice.
*/
package com.promptphotos.app.video

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.promptphotos.app.domain.DupGroup
import com.promptphotos.app.domain.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GalleryModel(app: Application) : AndroidViewModel(app) {
    /** Video metadata store. */
    private val store = VideoStore.get(app)
    /** Photos (all media in scope) and the scan's exact-copy groups, from the main view model. */
    private val input = MutableStateFlow<Pair<List<Photo>, List<DupGroup>>>(emptyList<Photo>() to emptyList())

    /** The Video Review Centre's lists and groups. */
    var report by mutableStateOf(VideoReviewReport.EMPTY)
        private set
    /** Videos in scope that have metadata. */
    var analysed by mutableIntStateOf(0)
        private set
    /** True while the video job runs. */
    var running by mutableStateOf(false)
        private set
    /** Videos done / in this run. */
    var progressDone by mutableIntStateOf(0)
        private set
    var progressTotal by mutableIntStateOf(0)
        private set
    /** Changes when video metadata changes (screens re-read facts). */
    var factsVersion by mutableIntStateOf(0)
        private set

    init {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureLoaded()
            // Picks up new or changed videos; does nothing if everything is up to date.
            VideoScheduler.runSoon(getApplication())
        }
        viewModelScope.launch { recomputeLoop() }
        viewModelScope.launch {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(VideoWorker.NAME).collect { infos ->
                val r = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
                running = r != null
                progressDone = r?.progress?.getInt(VideoWorker.DONE, 0) ?: 0
                progressTotal = r?.progress?.getInt(VideoWorker.TOTAL, 0) ?: 0
            }
        }
    }

    /** Called by the screens with the main view model's photos and exact-copy groups. */
    fun setInput(photos: List<Photo>, exact: List<DupGroup>) {
        val v = photos to exact
        if (input.value.first !== photos || input.value.second !== exact) input.value = v
    }

    @OptIn(FlowPreview::class)
    private suspend fun recomputeLoop() {
        combine(input, store.version) { i, v -> i to v }.debounce(200).collectLatest { (i, v) ->
            val (photos, exact) = i
            val r = withContext(Dispatchers.Default) {
                val facts = store.allFacts()
                val vids = photos.filter { it.media.isVideo }
                VideoReview.compute(vids, facts, exact, System.currentTimeMillis()) to vids.count { facts.containsKey(it.media.uri) }
            }
            report = r.first
            analysed = r.second
            factsVersion = v
        }
    }

    /** Metadata of one video, if analysed. */
    fun facts(uri: String): VideoFacts? = store.facts(uri)

    /** A video's length: from its own metadata when known, else MediaStore's. */
    fun durationOf(p: Photo): Long = store.facts(p.media.uri)?.durationMs?.takeIf { it > 0 } ?: p.media.durationMs

    /** Starts a run now. */
    fun analyseNow() = VideoScheduler.runSoon(getApplication())
}
