/*
  FILE OVERVIEW
  Smart Categories: the background WorkManager job that sorts new or changed images after each scan,
  in resumable batches, plus SmartCategoryScheduler to queue, rescan and stop it.
*/

package com.promptphotos.app.smartcat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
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
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.Homes
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.NewCategories
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.permissions.MediaAccess
import com.promptphotos.app.work.ScanStep
import com.promptphotos.app.work.ScanTimer
import com.promptphotos.app.work.ScanTimingReport
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Sorts images into Smart Categories in the background, after the photo scan.
 *
 * New image → (the existing scan reads labels and text) → read provenance metadata → check
 * the saved classification → classify → save results → the Smart Categories screen updates.
 *
 * - Only images that are new, changed, re-scanned, or sorted by older rules are processed;
 *   everything else is skipped from the saved processing status.
 * - Work is done in batches of [BATCH], each saved in one transaction, so a stopped or killed
 *   run resumes where it left off (WorkManager restarts it; nothing is lost).
 * - No image is decoded: labels and text come from the existing scan, and the provenance check
 *   reads only the file's metadata blocks. Nothing leaves the phone.
 */
class SmartCategoryWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    /** Notification if WorkManager starts the job as a foreground service. */
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, 0)

    /** The job itself, on a background (IO) thread. */
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        /** Application context. */
        val ctx = applicationContext
        /** Scan results (labels, text, categories) from the existing scan. */
        val lib = Library.get(ctx)
        lib.ensureLoaded()
        /** Smart Categories store. */
        val store = SmartCategoryStore.get(ctx)
        store.ensureLoaded()
        try {
            // Videos are included in the "still present" check (their categories live in the same store),
            // but only images are sorted here; VideoWorker sorts videos.
            val everything = MediaRepo.query(ctx, includeVideos = true)
            val all = everything.filter { !it.isVideo }
            // Forget items deleted elsewhere — but never because of an empty query or limited access.
            if (everything.isNotEmpty() && !MediaAccess.isLimited(ctx)) {
                val present = everything.mapTo(HashSet()) { it.uri }
                store.forget(store.knownUris().filter { it !in present })
            }
            val prefs = Prefs(ctx)
            val scoped = Scope.filter(all, prefs.allFolders, prefs.folders, false)
            /** Basic sorting, used while Smart scan is off; a change re-sorts every image (no image is read again). */
            val useLabels = prefs.labelSorting
            val rules = store.rulesStamp() + if (useLabels) "" else "|nolabels"
            // Only image categories here; the user's video categories are matched by VideoWorker.
            val custom = store.customRules().filter { !SmartCatalog.isVideoKey(it.key) }
            if (prefs.visualSort && prefs.newCategories) findNewCategories(lib, store, scoped, prefs.deletedFound)
            val todo = scoped.filter { needs(lib, store, it, rules) }
            if (todo.isEmpty()) {
                if (prefs.newCategories) makeHomes(lib, store, scoped, prefs.deletedFound)
                return@withContext Result.success()
            }
            tryForeground(0, todo.size)

            /** Images sorted at the same time; reading file metadata is mostly waiting on storage. */
            val workers = ScanWorker.parallelism(ctx)
            /** Time spent per step, added to the latest scan's speed details. */
            val timer = ScanTimer()
            var done = 0
            for (chunk in todo.chunked(BATCH)) {
                if (isStopped) break
                // The batch is split between the workers; each saved batch is still one transaction.
                val batch = coroutineScope {
                    chunk.chunked((chunk.size + workers - 1) / workers).map { slice ->
                        async { slice.map { m -> process(ctx, lib, store, m, custom, useLabels, timer) } }
                    }.awaitAll().flatten()
                }
                store.saveBatch(batch, rules)
                done += chunk.size
                setProgress(workDataOf(DONE to done, TOTAL to todo.size))
                tryForeground(done, todo.size)
            }
            // A scan that finished meanwhile asked for a run while this one was busy: sort its photos next.
            if (!isStopped) {
                val handled = todo.mapTo(HashSet()) { it.uri }
                val now = Scope.filter(MediaRepo.query(ctx, includeVideos = false), prefs.allFolders, prefs.folders, false)
                if (now.any { it.uri !in handled && needs(lib, store, it, rules) }) SmartCategoryScheduler.runNext(ctx)
            }
            if (prefs.newCategories && !isStopped) makeHomes(lib, store, scoped, prefs.deletedFound)
            try { ScanTimingReport.addToLatest(ctx, timer) } catch (_: Exception) { /* optional */ }
            Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.retry()
        }
    }

    /** Makes a category for every subject at least one photo clearly shows; those photos are then sorted (again) in this run. */
    private fun findNewCategories(lib: Library, store: SmartCategoryStore, images: List<MediaItem>, deleted: Set<String>) {
        val matches = images.mapNotNull { m ->
            val subject = VisualSort.subject(lib[m.uri]?.visual.orEmpty()) ?: return@mapNotNull null
            // Same limit as the classifier: a screenshot of a car is a screenshot.
            if (lib.photo(m).categories.any { it.category == Category.SCREENSHOTS && it.confidence >= 0.5f }) null else m.uri to subject
        }
        val cats = store.categories
        val plan = NewCategories.plan(matches, cats.mapTo(HashSet()) { it.key }, deleted, cats.map { it.name })
        if (plan.isNotEmpty()) store.createFound(plan)
    }

    /** Makes the homes needed by sorted photos that fit no category ([Homes]); the photos are in them at once. */
    private fun makeHomes(lib: Library, store: SmartCategoryStore, images: List<MediaItem>, deleted: Set<String>) {
        val leftovers = images.filter { store.isProcessed(it.uri) && store.effective(it.uri).isEmpty() }.map { m ->
            val removed = store.hitsFor(m.uri).mapTo(HashSet()) { it.key }
            Homes.candidates(lib.photo(m)).filter { it.categoryKey !in removed }
        }
        val cats = store.categories
        val plan = Homes.plan(leftovers, cats.filter { it.enabled }.mapTo(HashSet()) { it.key }, deleted, cats.map { it.name })
        if (plan.isNotEmpty()) store.createFound(plan.associateWith { emptyList() })
    }

    /** Processes one image: origin (re-read only if needed) + classification. */
    private fun process(ctx: Context, lib: Library, store: SmartCategoryStore, m: MediaItem, custom: List<CustomRule>, useLabels: Boolean, timer: ScanTimer): Processed {
        /** The image with its scan results. */
        val photo = lib.photo(m)
        /** Stamp of the current scan results. */
        val stamp = inputStamp(lib, m)
        /** Saved processing status. */
        val st = store.state(m.uri)
        /** Saved origin. */
        val saved = store.origin(m.uri)
        /** The saved origin is still valid if the file and the rules didn't change. */
        val originFresh = st != null && st.contentStamp == m.contentStamp && st.originVersion >= OriginAnalyser.VERSION && saved != null
        /** Saved origin, or read the file's metadata now. */
        val origin: OriginResult = if (originFresh) {
            OriginResult(saved!!.type, saved.status, saved.confidence, saved.evidence, saved.generator)
        } else {
            timer.time(ScanStep.METADATA) { MetadataReader.read(ctx, m) }?.let { (signals, exif) -> OriginAnalyser.analyse(signals, exif, m.name, m.relPath + "/" + m.bucket) }
                ?: return Processed(m.uri, m.contentStamp, stamp, null, null, failed = true)
        }
        /** Sort the image. */
        val result = timer.time(ScanStep.SMART) { SmartClassifier.classify(photo, origin, custom, useLabels) }
        return Processed(m.uri, m.contentStamp, stamp, result, if (originFresh) null else origin)
    }

    /** Names, keys and helpers shared with the UI and tests. */
    companion object {
        /** Unique work name: one run at a time. */
        const val NAME = "smart_categories"
        /** Progress key: images done. */
        const val DONE = "done"
        /** Progress key: images in this run. */
        const val TOTAL = "total"
        /** Images per saved batch. */
        const val BATCH = 100
        /** Notification channel (shared with the scan). */
        private const val CHANNEL = "scan"
        /** Notification id. */
        private const val NOTIFICATION_ID = 1002

        /** Changes when the scan's labels, text or picture-model scores for an image change. */
        fun inputStamp(lib: Library, m: MediaItem): String {
            val info = lib[m.uri]
            // Picture-model scores only add to the stamp when there are some, so photos without them keep their stamp.
            val visual = info?.visual?.takeIf { it.isNotEmpty() }?.let { "|${it.hashCode()}" }.orEmpty()
            return "${info?.indexedAt ?: 0}|${info?.text?.hashCode() ?: 0}|${if (lib.isCategorised(m.uri)) 1 else 0}$visual"
        }

        /** True if the image has been analysed by the scan and its Smart Categories are missing or out of date. */
        fun needs(lib: Library, store: SmartCategoryStore, m: MediaItem, rules: String): Boolean {
            if (m.isVideo || lib[m.uri] == null || lib.needsIndex(m)) return false
            val st = store.state(m.uri) ?: return true
            if (st.contentStamp != m.contentStamp) return true
            if (st.status == SmartCategoryStore.STATUS_FAILED) return st.attempts < SmartCategoryStore.MAX_ATTEMPTS
            return st.inputStamp != inputStamp(lib, m) || st.rulesStamp != rules || st.originVersion < OriginAnalyser.VERSION
        }
    }

    /** Shows/updates the progress notification; ignores refusals. */
    private suspend fun tryForeground(done: Int, total: Int) {
        try { setForeground(foregroundInfo(done, total)) } catch (_: Exception) { /* not allowed now: carry on */ }
    }

    /** Builds the progress notification. */
    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        /** Notification manager. */
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Photo scanning", NotificationManager.IMPORTANCE_LOW))
        /** Silent ongoing notification with a progress bar. */
        val n = Notification.Builder(applicationContext, CHANNEL)
            .setContentTitle("Sorting Smart Categories")
            .setContentText(if (total > 0) "$done of $total" else "Getting ready…")
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (total > 0) setProgress(total, done, false) }
            .build()
        return ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}

/** Queues, restarts and stops the Smart Categories job. */
object SmartCategoryScheduler {
    /**
     * Queues a run. Only one runs at a time; asking again while one is queued does nothing.
     * With [restart] a run in progress starts over, so it uses a setting that was just changed (saved batches are kept).
     * Waits while the battery is low; WorkManager keeps the request across app restarts and reboots.
     */
    fun runSoon(ctx: Context, restart: Boolean = false) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            SmartCategoryWorker.NAME, if (restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SmartCategoryWorker>()
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build(),
        )
    }

    /** From inside a run: one more, right after it. */
    fun runNext(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            SmartCategoryWorker.NAME, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<SmartCategoryWorker>()
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build(),
        )
    }

    /** Manual rescan: re-sort every image (and with [metadata], read provenance again), starting now. */
    fun rescan(ctx: Context, metadata: Boolean) {
        /** The store. */
        val store = SmartCategoryStore.get(ctx)
        store.ensureLoaded()
        store.resetForRescan(metadata)
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            SmartCategoryWorker.NAME, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SmartCategoryWorker>().build(),
        )
    }

    /** Stops a run. */
    fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(SmartCategoryWorker.NAME)
}
