package com.promptphotos.app.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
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
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.ScreenshotIntel
import com.promptphotos.app.domain.ScreenshotType
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.permissions.Access
import com.promptphotos.app.permissions.MediaAccess
import com.promptphotos.app.smartcat.SmartCategoryScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * The scanning engine. Runs in WorkManager with a progress notification, so it keeps
 * going if you leave the app, and it is resumable: results are written to the database
 * in batches, so a scan that is stopped or killed carries on where it left off.
 *
 * Stage 1 – copies: only files that share a byte size with another file are read and
 *           fingerprinted (SHA-256), so most files are never read at all.
 * Stage 2 – analysis: each new or changed item gets labels, text, a look-alike
 *           fingerprint and sharpness/brightness estimates from a small thumbnail.
 * Stage 3 – organise: categories with confidence, screenshot type and document details
 *           are worked out from what stage 2 found. Screenshots and photos with text get
 *           one extra text read at a larger size first. Nothing leaves the phone.
 *
 * Every stage is incremental: only items that are new, changed, or processed by an
 * older method are touched, so a re-scan of an unchanged library does almost nothing.
 */
class ScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Getting ready…", 0, 0)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val lib = Library.get(ctx)
        lib.ensureLoaded()
        val prefs = Prefs(ctx)
        val history = AppDatabase.get(ctx).history()
        val scanId = history.insertScan(
            ScanHistoryEntity(scanType = inputData.getString(KEY_TYPE) ?: "manual", startTime = System.currentTimeMillis())
        )
        history.markInterrupted(scanId)

        var status = "COMPLETED"
        var analysed = 0
        var hashed = 0
        var errors = 0
        var groups = 0
        var bytes = 0L
        var organised = 0
        try {
            val all = MediaRepo.query(ctx, includeVideos = true)
            lib.prune(all.mapTo(HashSet()) { it.uri }, MediaAccess.isLimited(ctx))
            val scoped = Scope.filter(all, prefs.allFolders, prefs.folders, prefs.includeVideos)

            // ---- stage 1: exact-copy candidates
            val toHash = Detection.hashCandidates(scoped).filter { lib.shaFor(it) == null }
            if (toHash.isNotEmpty()) tryForeground("Checking for copies", 0, toHash.size)
            for ((i, m) in toHash.withIndex()) {
                if (isStopped) throw CancellationException()
                val sha = Analyzer.sha256(ctx.contentResolver, Uri.parse(m.uri))
                if (sha != null) { lib.putSha(m, sha); hashed++ } else errors++
                val done = i + 1
                if (done % 10 == 0 || done == toHash.size) report(STAGE_COPIES, done, toHash.size)
                if (done % 50 == 0) { lib.save(); tryForeground("Checking for copies", done, toHash.size) }
            }
            lib.save()

            // ---- stage 2: analysis
            val todo = scoped.filter { lib.needsIndex(it) }
            if (todo.isNotEmpty()) {
                tryForeground("Analysing photos", 0, todo.size)
                val analyzer = Analyzer(ctx)
                try {
                    for ((i, m) in todo.withIndex()) {
                        if (isStopped) throw CancellationException()
                        val old = lib[m.uri]
                        val info = if (old != null && !lib.needsFullIndex(m)) analyzer.addFingerprints(m, old) else analyzer.analyse(m)
                        if (info != null) { lib.putIndex(m, info); analysed++ } else errors++
                        val done = i + 1
                        if (done % 10 == 0 || done == todo.size) report(STAGE_ANALYSE, done, todo.size)
                        if (done % 25 == 0) {
                            lib.save()
                            tryForeground("Analysing photos", done, todo.size)
                        }
                    }
                } finally {
                    analyzer.close()
                }
            }
            lib.save()

            // ---- stage 3: organise
            val toOrganise = scoped.filter { lib.needsSmart(it) }
            if (toOrganise.isNotEmpty()) {
                tryForeground("Organising photos", 0, toOrganise.size)
                val analyzer = Analyzer(ctx)
                try {
                    for ((i, m) in toOrganise.withIndex()) {
                        if (isStopped) throw CancellationException()
                        if (lib.needsDeepText(m)) {
                            // If the larger read fails, keep the quick text and don't try again for this file version.
                            lib.putDeepText(m, analyzer.deepText(m) ?: lib[m.uri]?.text.orEmpty())
                        }
                        organise(lib, m)
                        organised++
                        val done = i + 1
                        if (done % 20 == 0 || done == toOrganise.size) report(STAGE_ORGANISE, done, toOrganise.size)
                        if (done % 100 == 0) {
                            lib.save()
                            tryForeground("Organising photos", done, toOrganise.size)
                        }
                    }
                } finally {
                    analyzer.close()
                }
            }
            lib.save()

            val photos = scoped.map { lib.photo(it) }
            val a = Analysis.compute(photos, lib::shaFor, prefs.largeThresholdMb * MB)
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
            }
        }
        // Smart Categories build on this scan's labels and text; sort any new or changed images next.
        if (status == "COMPLETED") try { SmartCategoryScheduler.runSoon(ctx) } catch (_: Exception) {}
        if (status == "FAILED") Result.retry() else Result.success()
    }

    /** Categories, screenshot type and document details for one analysed item. No image is read here. */
    private fun organise(lib: Library, m: MediaItem) {
        val info = lib[m.uri]
        val text = info?.text.orEmpty()
        val shotType = if (!m.isVideo && ScreenshotIntel.confidence(m, text) >= 0.5f) ScreenshotIntel.classify(m, text) else null
        val docType = if (m.isVideo) null else DocumentIntel.classify(text)
        val worthReading = docType != null || shotType == ScreenshotType.PAYMENT || shotType == ScreenshotType.SHOPPING || shotType == ScreenshotType.TRAVEL
        val doc = when {
            worthReading -> DocumentIntel.extract(text, docType).copy(screenshotType = shotType)
            shotType != null -> DocInfo(screenshotType = shotType)
            else -> null
        }
        lib.putSmart(m, Categoriser.categorise(m, info, doc), doc, Categoriser.VERSION)
    }

    private suspend fun report(stage: Int, done: Int, total: Int) =
        setProgress(workDataOf(STAGE to stage, DONE to done, TOTAL to total))

    private suspend fun tryForeground(title: String, done: Int, total: Int) {
        try {
            setForeground(foregroundInfo(title, done, total))
        } catch (_: Exception) {
            // Android may refuse a foreground notification (e.g. when started in the background); carry on.
        }
    }

    private fun foregroundInfo(title: String, done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Photo scanning", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(applicationContext, CHANNEL)
            .setContentTitle(title)
            .setContentText(if (total > 0) "$done of $total" else "Getting ready…")
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (total > 0) setProgress(total, done, false) }
            .build()
        return if (Build.VERSION.SDK_INT >= 35)
            ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        else ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val NAME = "photo_scan"
        const val STAGE = "stage"
        const val DONE = "done"
        const val TOTAL = "total"
        const val STAGE_COPIES = 1
        const val STAGE_ANALYSE = 2
        const val STAGE_ORGANISE = 3
        const val KEY_TYPE = "type"
        const val MB = 1024L * 1024L
        private const val CHANNEL = "scan"
        private const val NOTIFICATION_ID = 1001
    }
}

/** Starts a scan when the phone is charging, once a day, if the user turned Auto-scan on. */
class AutoScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        ScanScheduler.runNow(applicationContext, "auto")
        return Result.success()
    }
}

/**
 * Wakes up when Android's media library changes (a photo is taken, saved or downloaded),
 * even if the app is closed, and starts an incremental scan so new photos are organised.
 * Uses WorkManager content-URI triggers; Android batches changes, so it runs at most every
 * few seconds to minutes. Only runs if the user has scanned before and kept the setting on.
 */
class NewMediaWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val prefs = Prefs(ctx)
        if (!prefs.autoOrganise) return Result.success()
        if (MediaAccess.access(ctx) != Access.NONE) {
            val lib = Library.get(ctx)
            withContext(Dispatchers.IO) { lib.ensureLoaded() }
            if (lib.indexedCount > 0) ScanScheduler.runNow(ctx, "new-media")
        }
        // A content trigger fires once; arm it again for the next change.
        ScanScheduler.watchNewMedia(ctx, true, rearm = true)
        return Result.success()
    }
}

object ScanScheduler {
    private const val AUTO = "photo_scan_auto"
    private const val WATCH = "photo_new_media_watch"

    /** Turns the new-photo watcher on or off. Safe to call often. */
    fun watchNewMedia(ctx: Context, enabled: Boolean, rearm: Boolean = false) {
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork(WATCH); return }
        val c = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(Duration.ofSeconds(10))
            .setTriggerContentMaxDelay(Duration.ofMinutes(2))
            .build()
        val req = OneTimeWorkRequestBuilder<NewMediaWorker>().setConstraints(c).build()
        // From inside the worker the new request is queued after the running one; otherwise keep any waiting one.
        wm.enqueueUniqueWork(WATCH, if (rearm) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP, req)
    }

    /** Only one scan can run at a time; asking again while one runs does nothing. */
    fun runNow(ctx: Context, type: String = "manual") {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            ScanWorker.NAME, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ScanWorker>().setInputData(workDataOf(ScanWorker.KEY_TYPE to type)).build(),
        )
    }

    fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(ScanWorker.NAME)

    fun setAuto(ctx: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork(AUTO); return }
        val req = PeriodicWorkRequestBuilder<AutoScanWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build())
            .build()
        wm.enqueueUniquePeriodicWork(AUTO, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}
