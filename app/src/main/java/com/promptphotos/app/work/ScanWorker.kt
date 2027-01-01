/*
  FILE OVERVIEW
  The background scan (WorkManager): first any downloads chosen in the first-scan setup, then stage 1 copy hashing, stage 2 analysis, stage 3 organise. It is
  incremental and resumable, shows a progress notification, records scan history, and queues the
  Smart Categories worker when it completes. Also: the daily auto-scan, the new-photo watcher and
  ScanScheduler, which starts/stops these jobs.
*/

package com.promptphotos.app.work

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.data.db.ScanHistoryEntity
import com.promptphotos.app.domain.Analysis
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.Categoriser
import com.promptphotos.app.domain.DocInfo
import com.promptphotos.app.domain.DocumentIntel
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.ScanSetup
import com.promptphotos.app.domain.ScreenshotIntel
import com.promptphotos.app.domain.ScreenshotType
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.permissions.Access
import com.promptphotos.app.permissions.MediaAccess
import com.promptphotos.app.smartcat.SmartCategoryScheduler
import com.promptphotos.app.video.VideoScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The scanning engine. Runs in WorkManager with a progress notification, so it keeps
 * going if you leave the app, and it is resumable: results are written to the database
 * in batches, so a scan that is stopped or killed carries on where it left off.
 *
 * Downloads – on a scan the user starts, whatever they chose in the first-scan setup (ScanSetup) and
 *           isn't on the phone yet. A failed download never stops the scan; it stays pending.
 * Stage 1 – copies: only files that share a byte size with another file are read and
 *           fingerprinted (SHA-256), so most files are never read at all.
 * Stage 2 – analysis (2 to 4 photos at a time): each new or changed item gets labels, a look-alike fingerprint and
 *           sharpness/brightness estimates from a small thumbnail. Pictures likely to carry text
 *           (screenshots, paper, saved or downloaded images; IndexPolicy.needsScanText) also get one
 *           text read at about 1600 px, unless turned off in Settings. Any other photo is read when
 *           the user taps "Read text" (TextReadWorker).
 * Stage 3 – organise: categories with confidence, screenshot type and document details
 *           are worked out from what stage 2 found (and any text already read). Nothing
 *           leaves the phone.
 *
 * Every stage is incremental: only items that are new, changed, or processed by an
 * older method are touched, so a re-scan of an unchanged library does almost nothing.
 */
class ScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    /** Notification shown if WorkManager starts the job as a foreground service. */
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Getting ready…", 0, 0)

    /** The scan itself, on a background (IO) thread. */
    override suspend fun doWork(): Result = running.withLock { scan() }

    private suspend fun scan(): Result = withContext(Dispatchers.IO) {
        /** Application context. */
        val ctx = applicationContext
        /** The shared index of scan results. */
        val lib = Library.get(ctx)
        lib.ensureLoaded()
        /** User settings (folders, videos, thresholds). */
        val prefs = Prefs(ctx)
        /** Scan history table access. */
        val history = AppDatabase.get(ctx).history()
        /** A history row for this scan, marked RUNNING. */
        val scanId = history.insertScan(
            ScanHistoryEntity(scanType = inputData.getString(KEY_TYPE) ?: "manual", startTime = System.currentTimeMillis())
        )
        history.markInterrupted(scanId)

        /** Final status written to history. */
        var status = "COMPLETED"
        /** Counters for the history row. */
        var analysed = 0
        var hashed = 0
        var errors = 0
        var groups = 0
        var bytes = 0L
        var organised = 0
        /** Speed details for this scan (Insights → Scan history). */
        val timer = ScanTimer()
        val scanStart = System.currentTimeMillis()
        var analyseMs = 0L
        var workersUsed = 0
        var visualOn = false
        /** The files this scan knows about. */
        val seen = HashSet<String>()
        try {
            // ---- chosen downloads (not on automatic scans, which may run on mobile data unnoticed)
            if ((inputData.getString(KEY_TYPE) ?: "manual") == "manual") downloadChosen(prefs)

            /** Every item MediaStore reports. */
            val all = MediaRepo.query(ctx, includeVideos = true)
            all.mapTo(seen) { ScanSaver.key(it) }
            // Forget files deleted elsewhere (never on an empty list or limited access).
            lib.prune(all.mapTo(HashSet()) { it.uri }, MediaAccess.isLimited(ctx))
            /** Only the folders and media types the user chose. */
            val scoped = Scope.filter(all, prefs.allFolders, prefs.folders, prefs.includeVideos)
            /** What this scan may work on: a new-photo scan leaves alone what a stopped scan left, and unreadable files. */
            val newPhotos = inputData.getString(KEY_TYPE) == TYPE_NEW
            val allowed = if (newPhotos) ScanSaver.automatic(scoped, prefs) else scoped
            val allowedUris = if (allowed.size == scoped.size) null else allowed.mapTo(HashSet()) { it.uri }
            /** Files that couldn't be read. */
            val unreadable = ConcurrentHashMap.newKeySet<String>()

            // ---- stage 1: exact-copy candidates
            val toHash = Detection.hashCandidates(scoped).filter { lib.shaFor(it) == null && (allowedUris == null || it.uri in allowedUris) }
            if (toHash.isNotEmpty()) tryForeground("Checking for copies", 0, toHash.size)
            for ((i, m) in toHash.withIndex()) {
                // Stopping the job (user pressed Stop or Android stopped it) ends the scan cleanly.
                if (isStopped) throw CancellationException()
                /** Streams the file through SHA-256 (64 KB at a time). */
                val sha = timer.time(ScanStep.COPIES) { Analyzer.sha256(ctx.contentResolver, Uri.parse(m.uri)) }
                if (sha != null) { lib.putSha(m, sha); hashed++ } else errors++
                val done = i + 1
                if (done % 10 == 0 || done == toHash.size) report(STAGE_COPIES, done, toHash.size)
                // Save progress every 50 files, so a killed scan resumes here.
                if (done % 50 == 0) { lib.save(); tryForeground("Checking for copies", done, toHash.size) }
            }
            lib.save()

            // ---- stage 2: analysis, and text in pictures likely to carry it (screenshots, paper, saved or
            // downloaded images), so bills, tickets, ID cards and news are sorted without asking.
            val readText = prefs.scanReadsText
            /** Text read before a language pack was added is read again. */
            val readAgainBefore = prefs.textLangsAddedAt
            /** "Smart scan": the picture model looks at every photo once (new ones during their analysis). */
            val visual = prefs.visualSort
            visualOn = visual
            val todo = allowed.filter { lib.needsIndex(it) || (readText && lib.needsScanText(it, readAgainBefore)) || (visual && lib.needsVisual(it)) }
            if (todo.isNotEmpty()) {
                tryForeground("Analysing photos", 0, todo.size)
                /** Photos are analysed several at a time: decoding, labelling and text reading overlap. */
                val workers = if (todo.size <= ScanSaver.SMALL_SCAN) 1 else parallelism(ctx)
                workersUsed = workers
                val analyseStart = System.currentTimeMillis()
                /** Exact copies by fingerprint (stage 1): what was found in one holds for the others, so those aren't opened. */
                val copies = scoped.mapNotNull { m -> lib.shaFor(m)?.let { it to m } }.groupBy({ it.first }, { it.second }).filterValues { it.size > 1 }
                /** An exact copy of [m] that was analysed already. */
                fun twin(m: MediaItem) = lib.shaFor(m)?.let { copies[it] }?.firstOrNull { it.uri != m.uri && !lib.needsIndex(it) && !(visual && lib.needsVisual(it)) }
                /** Next photo to hand out, photos finished, failures. */
                val next = AtomicInteger(0)
                val done = AtomicInteger(0)
                val analysedCount = AtomicInteger(0)
                val errorCount = AtomicInteger(0)
                coroutineScope {
                    /** Progress, notification and saves, from one place, while the workers run. */
                    val ticker = launch {
                        var lastSave = System.currentTimeMillis()
                        while (true) {
                            // Every update wakes the notification bar and the app: fewer while the app is away.
                            delay(if (AppOnScreen.state.value == true) PROGRESS_EVERY_MS else PROGRESS_AWAY_MS)
                            val d = done.get()
                            report(STAGE_ANALYSE, d, todo.size)
                            tryForeground("Analysing photos", d, todo.size)
                            // Saved every few seconds (not every few photos), so a killed scan resumes nearby
                            // without the screens rebuilding all the time while the scan runs.
                            if (System.currentTimeMillis() - lastSave >= SAVE_EVERY_MS) { lib.save(); lastSave = System.currentTimeMillis() }
                        }
                    }
                    (1..workers).map {
                        // Each worker and its ML Kit readers work on their own two threads, which slow down while nobody waits.
                        // A few new photos are done at full speed, so they are sorted right away.
                        val gentle = { todo.size > ScanSaver.SMALL_SCAN && GentleThread.gentleNow(ctx) }
                        val thread = GentleThread(gentle)
                        val readers = GentleThread(gentle)
                        launch(thread.asCoroutineDispatcher()) {
                            /** Each worker has its own ML Kit clients and Tesseract reader (Tesseract isn't thread-safe). */
                            val analyzer = Analyzer(ctx, visual, timer, readers)
                            try {
                                while (true) {
                                    if (isStopped) throw CancellationException()
                                    val i = next.getAndIncrement()
                                    if (i >= todo.size) break
                                    val m = todo[i]
                                    /** True once this photo is in the scan history's count. */
                                    var counted = false
                                    if (lib.needsIndex(m)) {
                                        counted = true
                                        /** Items with old results only need the new fingerprints; new/changed items get full analysis. */
                                        val old = lib[m.uri]
                                        val full = old == null || lib.needsFullIndex(m)
                                        val copy = if (full) twin(m)?.let { lib[it.uri] } else null
                                        val info = if (copy != null) copy.copy(text = "", indexedAt = System.currentTimeMillis())
                                        else if (!full) analyzer.addFingerprints(m, old!!)
                                        else analyzer.analyse(m)
                                        if (info != null) { lib.putIndex(m, info); analysedCount.incrementAndGet() } else { errorCount.incrementAndGet(); unreadable += ScanSaver.key(m) }
                                    }
                                    // Looked at by an older version: new scores from the vector kept then, without opening the photo.
                                    if (visual && !counted && lib.needsVisual(m)) lib[m.uri]?.picture?.let { p ->
                                        VisualSorter.rescore(ctx, p)?.let { lib.putVisual(m, it, p); analysedCount.incrementAndGet() }
                                    }
                                    // Photos analysed before the picture model was on: only the model, on a thumbnail decoded at its size.
                                    if (visual && lib.needsVisual(m)) analyzer.visualOnly(m)?.let { lib.putVisual(m, it.scores, it.picture); if (!counted) analysedCount.incrementAndGet() }
                                    if (readText && lib.needsScanText(m, readAgainBefore)) {
                                        /** Text already read in an exact copy. */
                                        val copied = twin(m)?.takeIf { lib.textRead(it.uri) && !lib.needsScanText(it, readAgainBefore) }?.let { lib[it.uri]?.text }
                                        // One read per picture: a check on the thumbnail first cost as much as the read itself (docs/VISUAL_SORT.md).
                                        // If the read fails, keep what was there and don't try again for this file version.
                                        val text = copied ?: analyzer.deepText(m, likelyPlain = lib.quickCheckFirst(m))
                                        lib.putDeepText(m, text ?: lib[m.uri]?.text.orEmpty())
                                        timer.time(ScanStep.ORGANISE) { organiseItem(lib, m) }
                                    }
                                    done.incrementAndGet()
                                }
                            } finally {
                                analyzer.close()
                            }
                        }
                    }.joinAll()
                    ticker.cancel()
                }
                analyseMs = System.currentTimeMillis() - analyseStart
                analysed += analysedCount.get()
                errors += errorCount.get()
                // A worker that saw Stop only ends itself; end the scan here too.
                if (isStopped) throw CancellationException()
                report(STAGE_ANALYSE, todo.size, todo.size)
                ScanSaver.remember(prefs, unreadable, fullScan = !newPhotos)
            }
            lib.save()

            // ---- stage 3: organise
            val toOrganise = allowed.filter { lib.needsSmart(it) }
            if (toOrganise.isNotEmpty()) {
                tryForeground("Organising photos", 0, toOrganise.size)
                // No image is read here, so no ML Kit models are opened.
                for ((i, m) in toOrganise.withIndex()) {
                    if (isStopped) throw CancellationException()
                    timer.time(ScanStep.ORGANISE) { organiseItem(lib, m) }
                    organised++
                    val done = i + 1
                    if (done % 20 == 0 || done == toOrganise.size) report(STAGE_ORGANISE, done, toOrganise.size)
                    if (done % 500 == 0) {
                        lib.save()
                        tryForeground("Organising photos", done, toOrganise.size)
                    }
                }
            }
            lib.save()

            val photos = scoped.map { lib.photo(it) }
            val a = Analysis.compute(photos, lib::shaFor, prefs.largeThresholdMb * MB, VisualSorter.finder(ctx))
            groups = a.exact.size + a.similar.size
            bytes = a.exactBytes + a.similarBytes
        } catch (_: CancellationException) {
            status = "CANCELLED"
        } catch (_: Exception) {
            status = "FAILED"
        } finally {
            withContext(NonCancellable) {
                lib.save()
                history.updateScan(
                    (history.scan(scanId) ?: ScanHistoryEntity(id = scanId, scanType = "manual", startTime = System.currentTimeMillis())).copy(
                        completionTime = System.currentTimeMillis(), status = status,
                        filesScanned = analysed + organised, filesHashed = hashed, errors = errors,
                        groupsFound = groups, bytesIdentified = bytes,
                    )
                )
                try {
                    ScanTimingReport.save(ctx, ScanTimingReport(
                        scanId = scanId, analysed = analysed, analyseMs = analyseMs,
                        totalMs = System.currentTimeMillis() - scanStart, workers = workersUsed,
                        cores = Runtime.getRuntime().availableProcessors(), visual = visualOn, steps = timer.totals(),
                    ))
                } catch (_: Exception) { /* speed details are optional */ }
            }
        }
        // Photos that arrived while this scan ran: asking for a scan does nothing while one runs, so start theirs now.
        if (status == "COMPLETED" && prefs.autoOrganise) try {
            if (ScanSaver.hasNew(MediaRepo.query(ctx, includeVideos = true).filter { ScanSaver.key(it) !in seen }, lib, prefs)) ScanScheduler.runNext(ctx)
        } catch (_: Exception) {}
        // Smart Categories build on this scan's labels and text; sort any new or changed images next.
        if (status == "COMPLETED") try { SmartCategoryScheduler.runSoon(ctx) } catch (_: Exception) {}
        // Videos: metadata and video categories for new or changed videos.
        if (status == "COMPLETED") try { VideoScheduler.runSoon(ctx) } catch (_: Exception) {}
        if (status == "FAILED") Result.retry() else Result.success()
    }

    /**
     * Downloads what the user chose in the first-scan setup. Each finished item is switched on and leaves
     * [Prefs.pendingDownloads]; a failed one stays there, so the scan card can offer it again.
     */
    private suspend fun downloadChosen(prefs: Prefs) {
        val items = ScanSetup.of(prefs.pendingDownloads)
        if (items.isEmpty()) return
        val total = ScanSetup.kb(items.sumOf { it.bytes })
        /** KB downloaded so far, over all items. */
        val done = AtomicInteger(0)
        /** Shows the current amount in the app and in the notification. */
        suspend fun show() {
            report(STAGE_DOWNLOAD, done.get(), total)
            tryForeground("Downloading", done.get(), total, ScanSetup.progressLabel(done.get(), total))
        }
        show()
        coroutineScope {
            val ticker = launch { while (true) { delay(PROGRESS_EVERY_MS); show() } }
            var before = 0L
            var failures = 0
            for (item in items) {
                // Two failures in a row: most likely no connection, so the scan isn't held up by more timeouts.
                if (failures == 2) break
                /** Called for every block; throwing here ends the download when the user presses Stop. */
                val progress = { f: Float ->
                    if (isStopped) throw CancellationException()
                    done.set(ScanSetup.kb(before + (item.bytes * f).toLong()))
                }
                val ok = IndicText.of(item.id)?.let { IndicOcr.download(applicationContext, it, progress) } ?: false
                if (isStopped) throw CancellationException()
                if (ok) {
                    failures = 0
                    prefs.textLangsAddedAt = System.currentTimeMillis()
                    prefs.pendingDownloads = prefs.pendingDownloads - item.id
                } else failures++
                before += item.bytes
                done.set(ScanSetup.kb(before))
            }
            ticker.cancel()
        }
    }

    /** Publishes progress to the UI (WorkManager progress data). */
    private suspend fun report(stage: Int, done: Int, total: Int) =
        setProgress(workDataOf(STAGE to stage, DONE to done, TOTAL to total))

    /** Shows/updates the progress notification; ignores refusals (e.g. started from the background). */
    private suspend fun tryForeground(title: String, done: Int, total: Int, text: String = "$done of $total") {
        try {
            setForeground(foregroundInfo(title, done, total, text))
        } catch (_: Exception) {
            // Android may refuse a foreground notification (e.g. when started in the background); carry on.
        }
    }

    /** Builds the progress notification. */
    private fun foregroundInfo(title: String, done: Int, total: Int, text: String = "$done of $total"): ForegroundInfo {
        /** Ensures the notification channel exists. */
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Photo scanning", NotificationManager.IMPORTANCE_LOW))
        /** Ongoing, silent notification with a progress bar. */
        val n = Notification.Builder(applicationContext, CHANNEL)
            .setContentTitle(title)
            .setContentText(if (total > 0) text else "Getting ready…")
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (total > 0) setProgress(total, done, false) }
            .build()
        return ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    /** Names and keys shared with the UI. */
    companion object {
        /** A stopped scan may still be finishing its last photos when the next one starts: that one waits for it. */
        private val running = Mutex()
        /** Unique work name: only one scan at a time. */
        const val NAME = "photo_scan"
        /** Progress key: current stage. */
        const val STAGE = "stage"
        /** Progress key: items done. */
        const val DONE = "done"
        /** Progress key: items in this stage. */
        const val TOTAL = "total"
        /** Stage number: copy check. */
        const val STAGE_COPIES = 1
        /** Stage number: analysis. */
        const val STAGE_ANALYSE = 2
        /** Stage number: organise. */
        const val STAGE_ORGANISE = 3
        /** Stage number: chosen downloads, before the other stages; counted in KB. */
        const val STAGE_DOWNLOAD = 4
        /** Input key: scan type (manual, auto, new-media). */
        const val KEY_TYPE = "type"
        /** Scan type of a scan started by a new photo or by opening the app. */
        const val TYPE_NEW = "new-media"
        /** Bytes in a megabyte. */
        const val MB = 1024L * 1024L
        /** How often the analysis stage updates its progress bar. */
        private const val PROGRESS_EVERY_MS = 1_000L
        /** The same while the app isn't on the screen. */
        private const val PROGRESS_AWAY_MS = 5_000L
        /** How often the analysis stage writes results to the database. */
        private const val SAVE_EVERY_MS = 15_000L

        /**
         * Photos analysed at the same time: half the CPU cores, 2 to 4 (2 on low-memory phones), so the
         * phone stays usable. Each one holds a ~1600 px picture and its own ML Kit / Tesseract readers.
         */
        fun parallelism(ctx: Context): Int {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am?.isLowRamDevice == true) return 2
            return (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        }
        /** Notification channel id. */
        private const val CHANNEL = "scan"
        /** Notification id for the scan. */
        private const val NOTIFICATION_ID = 1001
    }
}

/** Starts a scan when the phone is charging, once a day, if the user turned Auto-scan on. */
class AutoScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    /** Simply starts a normal scan. */
    override suspend fun doWork(): Result {
        ScanScheduler.runNow(applicationContext, "auto")
        return Result.success()
    }
}

/**
 * Wakes up when Android's media library changes (a photo is taken, saved or downloaded),
 * even if the app is closed, and starts an incremental scan so new photos are organised.
 * Uses WorkManager content-URI triggers; a second of quiet (ten at most) is enough, so new
 * photos are sorted right away and a burst is one scan. Only runs if the user has scanned before and kept the setting on.
 */
class NewMediaWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    /** Runs when the media library changed. */
    override suspend fun doWork(): Result {
        /** Application context. */
        val ctx = applicationContext
        /** Settings: is auto-organise still on? */
        val prefs = Prefs(ctx)
        if (!prefs.autoOrganise) return Result.success()
        if (MediaAccess.access(ctx) != Access.NONE) {
            // Android also wakes this for deleted, moved and favourited photos: no scan without something new.
            val start = withContext(Dispatchers.IO) {
                val lib = Library.get(ctx)
                lib.ensureLoaded()
                lib.indexedCount > 0 && ScanSaver.hasNew(MediaRepo.query(ctx, includeVideos = true), lib, prefs)
            }
            if (start) ScanScheduler.runNow(ctx, ScanWorker.TYPE_NEW)
        }
        // A content trigger fires once; arm it again for the next change.
        ScanScheduler.watchNewMedia(ctx, true, rearm = true)
        return Result.success()
    }
}

/** Starts and stops the scan jobs. */
object ScanScheduler {
    /** Unique name of the daily auto-scan. */
    private const val AUTO = "photo_scan_auto"
    /** Unique name of the new-photo watcher. */
    private const val WATCH = "photo_new_media_watch"

    /** Turns the new-photo watcher on or off. Safe to call often. */
    fun watchNewMedia(ctx: Context, enabled: Boolean, rearm: Boolean = false) {
        /** WorkManager instance. */
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork(WATCH); return }
        /** Fires when images or videos change, a second after the last change and ten seconds at most, so a new photo is sorted right away and a burst is one scan. */
        val c = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(Duration.ofSeconds(1))
            .setTriggerContentMaxDelay(Duration.ofSeconds(10))
            .build()
        /** One-shot job; re-armed by the worker each time it runs. */
        val req = OneTimeWorkRequestBuilder<NewMediaWorker>().setConstraints(c).build()
        // From inside the worker the new request is queued after the running one; otherwise keep any waiting one.
        wm.enqueueUniqueWork(WATCH, if (rearm) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP, req)
    }

    /** Only one scan can run at a time; asking again while one runs does nothing. */
    fun runNow(ctx: Context, type: String = "manual") {
        // Any scan but a new-photo one goes through everything, also what a stopped scan left.
        if (type != ScanWorker.TYPE_NEW) Prefs(ctx).scanStoppedAt = 0L
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            ScanWorker.NAME, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ScanWorker>().setInputData(workDataOf(ScanWorker.KEY_TYPE to type)).build(),
        )
    }

    /** From inside a scan: one more for new photos, right after it. */
    fun runNext(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            ScanWorker.NAME, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<ScanWorker>().setInputData(workDataOf(ScanWorker.KEY_TYPE to ScanWorker.TYPE_NEW)).build(),
        )
    }

    /** Stops a running scan. */
    fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(ScanWorker.NAME)

    /** Turns the daily auto-scan (while charging) on or off. */
    fun setAuto(ctx: Context, enabled: Boolean) {
        /** WorkManager instance. */
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork(AUTO); return }
        /** Every 24 hours, only while charging with enough battery. */
        val req = PeriodicWorkRequestBuilder<AutoScanWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build())
            .build()
        wm.enqueueUniquePeriodicWork(AUTO, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

/**
 * Categories, screenshot type and document details for one analysed item, from its labels and any
 * text read so far. No image is read here. Used by the scan and by TextReadWorker.
 */
internal fun organiseItem(lib: Library, m: MediaItem) {
    /** Labels and any text read on request. */
    val info = lib[m.uri]
    val text = info?.text.orEmpty()
    /** Screenshot type, only for confident screenshots. */
    val shotType = if (!m.isVideo && ScreenshotIntel.confidence(m, text) >= 0.5f) ScreenshotIntel.classify(m, text) else null
    /** Document type from the text. */
    val docType = if (m.isVideo) null else DocumentIntel.classify(text)
    /** Only these are worth extracting details (merchant, amount, date...) from. */
    val worthReading = docType != null || shotType == ScreenshotType.PAYMENT || shotType == ScreenshotType.SHOPPING || shotType == ScreenshotType.TRAVEL
    /** Document details to save, if any. */
    val doc = when {
        worthReading -> DocumentIntel.extract(text, docType).copy(screenshotType = shotType)
        shotType != null -> DocInfo(screenshotType = shotType)
        else -> null
    }
    lib.putSmart(m, Categoriser.categorise(m, info, doc), doc, Categoriser.VERSION)
}
