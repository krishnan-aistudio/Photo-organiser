/*
  FILE OVERVIEW
  Background job (WorkManager) that keeps video data up to date: reads metadata for new or changed
  videos (VideoMetadataReader), sorts them into the video Smart Categories (VideoClassifier) and saves
  both in batches, so a stopped run resumes. Forgets videos deleted elsewhere. Runs after every
  completed photo scan, when the Gallery or Video Review opens, or by hand. VideoScheduler queues it.
*/
package com.promptphotos.app.video

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.permissions.MediaAccess
import com.promptphotos.app.smartcat.OriginResult
import com.promptphotos.app.smartcat.Processed
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartCategoryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class VideoWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    /** Notification if WorkManager starts the job as a foreground service. */
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, 0)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val prefs = Prefs(ctx)
        val videos = VideoStore.get(ctx).apply { ensureLoaded() }
        val smart = SmartCategoryStore.get(ctx).apply { ensureLoaded() }
        val lib = Library.get(ctx).apply { ensureLoaded() }
        try {
            // One MediaStore query per run.
            val all = MediaRepo.query(ctx, includeVideos = true)
            val vids = all.filter { it.isVideo }
            // Forget videos deleted or moved away, but never because of an empty list or limited access.
            if (all.isNotEmpty() && !MediaAccess.isLimited(ctx)) {
                val present = vids.mapTo(HashSet()) { it.uri }
                videos.forget(videos.knownUris().filter { it !in present })
            }
            if (!prefs.includeVideos) return@withContext Result.success()
            val scoped = Scope.filter(vids, prefs.allFolders, prefs.folders, true)
            val rules = smart.rulesStamp()
            val custom = smart.customRules().filter { SmartCatalog.isVideoKey(it.key) }
            val todo = scoped.filter { needsInfo(videos, it) || needsSort(lib, smart, it, rules) }
            if (todo.isEmpty()) return@withContext Result.success()
            tryForeground(0, todo.size)

            val infos = ArrayList<com.promptphotos.app.video.data.VideoInfoEntity>(BATCH)
            val sorted = ArrayList<Processed>(BATCH)
            for ((i, m) in todo.withIndex()) {
                if (isStopped) break
                var origin: OriginResult? = null
                if (needsInfo(videos, m)) {
                    val r = VideoMetadataReader.read(ctx, m, ANALYSIS_VERSION)
                    infos += r.row
                    origin = r.origin
                }
                val facts = infos.lastOrNull()?.takeIf { it.mediaUri == m.uri }?.let { with(VideoStore) { it.toFacts() } } ?: videos.facts(m.uri)
                // Re-use the saved origin when the metadata wasn't re-read.
                val o = origin ?: smart.origin(m.uri)?.let { OriginResult(it.type, it.status, it.confidence, it.evidence, it.generator) } ?: OriginResult.UNKNOWN
                val result = VideoClassifier.classify(m, facts, o, lib[m.uri]?.labels.orEmpty(), custom)
                sorted += Processed(m.uri, m.contentStamp, inputStamp(lib, m), result, origin)
                val done = i + 1
                if (sorted.size >= BATCH || done == todo.size) {
                    videos.put(infos); smart.saveBatch(sorted, rules)
                    infos.clear(); sorted.clear()
                    setProgress(workDataOf(DONE to done, TOTAL to todo.size))
                    tryForeground(done, todo.size)
                }
            }
            if (sorted.isNotEmpty()) { videos.put(infos); smart.saveBatch(sorted, rules) }
            Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.retry()
        }
    }

    companion object {
        /** Unique work name: one run at a time. */
        const val NAME = "video_index"
        /** Progress key: videos done. */
        const val DONE = "done"
        /** Progress key: videos in this run. */
        const val TOTAL = "total"
        /** Videos per saved batch (metadata reads are slower than for photos). */
        const val BATCH = 20
        /** Bump when the metadata reading changes; videos are then read again. */
        const val ANALYSIS_VERSION = 1
        private const val CHANNEL = "scan"
        private const val NOTIFICATION_ID = 1003

        /** True if the video's metadata is missing, old or the file changed. */
        fun needsInfo(store: VideoStore, m: MediaItem): Boolean {
            val row = store.row(m.uri) ?: return true
            return row.contentStamp != m.contentStamp || row.analysisVersion < ANALYSIS_VERSION
        }

        /** Changes when the scan's labels for the video change (used by the user's own categories). */
        fun inputStamp(lib: Library, m: MediaItem): String = "v${VideoClassifier.VERSION}|${lib[m.uri]?.indexedAt ?: 0}"

        /** True if the video's categories are missing or sorted by older rules or labels. */
        fun needsSort(lib: Library, smart: SmartCategoryStore, m: MediaItem, rules: String): Boolean {
            val st = smart.state(m.uri) ?: return true
            return st.contentStamp != m.contentStamp || st.rulesStamp != rules || st.inputStamp != inputStamp(lib, m)
        }
    }

    /** Shows/updates the progress notification; ignores refusals. */
    private suspend fun tryForeground(done: Int, total: Int) {
        try { setForeground(foregroundInfo(done, total)) } catch (_: Exception) {}
    }

    /** Builds the progress notification. */
    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Photo scanning", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(applicationContext, CHANNEL)
            .setContentTitle("Organising videos")
            .setContentText(if (total > 0) "$done of $total" else "Getting ready…")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (total > 0) setProgress(total, done, false) }
            .build()
        return if (Build.VERSION.SDK_INT >= 35) ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        else ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}

/** Queues and stops the video job. */
object VideoScheduler {
    /** Queues a run (one at a time; waits while the battery is low). Kept across restarts by WorkManager. */
    fun runSoon(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            VideoWorker.NAME, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<VideoWorker>().setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build(),
        )
    }

    /** Stops a run. */
    fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(VideoWorker.NAME)
}
