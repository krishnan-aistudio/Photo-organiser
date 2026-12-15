/*
  FILE OVERVIEW
  Faces: the background WorkManager job that checks new or changed photos for faces and groups
  them into people, in resumable batches, plus FaceScheduler to queue, restart and stop it.
  Runs only after the user turns Faces on. Nothing leaves the phone.
*/

package com.promptphotos.app.faces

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
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.faces.data.FaceScanEntity
import com.promptphotos.app.permissions.MediaAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Finds and groups faces in photos that are new, changed, or checked by an older version. */
class FaceWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    /** Notification if WorkManager starts the job as a foreground service. */
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, 0)

    /** The job itself. */
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val store = FaceStore.get(ctx)
        if (!store.enabled) return@withContext Result.success()
        try {
            val everything = MediaRepo.query(ctx, includeVideos = false)
            val scans = store.scans()
            // Forget photos deleted elsewhere, but never because of an empty query or limited access.
            if (everything.isNotEmpty() && !MediaAccess.isLimited(ctx)) {
                val present = everything.mapTo(HashSet()) { it.uri }
                store.forget(scans.keys.filter { it !in present })
            }
            val prefs = Prefs(ctx)
            val todo = Scope.filter(everything, prefs.allFolders, prefs.folders, false)
                .filter { needs(it, scans[it.uri]) }
                .sortedByDescending { it.dateTaken }
            val grouper = store.grouper()
            grouper.placePending()
            if (todo.isEmpty()) return@withContext Result.success()
            tryForeground(0, todo.size)
            FaceEngine(ctx).use { engine ->
                val batch = ArrayList<FaceResult>(BATCH)
                for ((i, m) in todo.withIndex()) {
                    if (isStopped || !store.enabled) break
                    batch += FaceResult(m.uri, m.contentStamp, engine.faces(m.uri))
                    val done = i + 1
                    if (batch.size >= BATCH || done == todo.size) {
                        grouper.save(batch)
                        batch.clear()
                        setProgress(workDataOf(DONE to done, TOTAL to todo.size))
                        tryForeground(done, todo.size)
                    }
                }
                if (batch.isNotEmpty() && store.enabled) grouper.save(batch)
            }
            Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.retry()
        }
    }

    /** Names and rules shared with the UI and tests. */
    companion object {
        /** Unique work name. */
        const val NAME = "faces"
        /** Progress key: photos done. */
        const val DONE = "done"
        /** Progress key: photos in this run. */
        const val TOTAL = "total"
        /** Photos per saved batch. */
        const val BATCH = 25
        /** Tries before an unreadable photo is skipped. */
        const val MAX_ATTEMPTS = 3
        private const val CHANNEL = "scan"
        private const val NOTIFICATION_ID = 1004

        /** True if a photo has not been checked, changed since, or was checked by an older version. */
        fun needs(m: MediaItem, s: FaceScanEntity?): Boolean {
            if (m.isVideo) return false
            if (s == null || s.contentStamp != m.contentStamp || s.version < FaceEngine.VERSION) return true
            return !s.ok && s.attempts < MAX_ATTEMPTS
        }
    }

    /** Shows or updates the progress notification; ignores refusals. */
    private suspend fun tryForeground(done: Int, total: Int) {
        try { setForeground(foregroundInfo(done, total)) } catch (_: Exception) { /* not allowed now: carry on */ }
    }

    /** The silent progress notification. */
    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Photo scanning", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(applicationContext, CHANNEL)
            .setContentTitle("Finding faces")
            .setContentText(if (total > 0) "$done of $total" else "Getting ready…")
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (total > 0) setProgress(total, done, false) }
            .build()
        return if (Build.VERSION.SDK_INT >= 35) ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        else ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}

/** Queues, restarts and stops the Faces job. */
object FaceScheduler {
    /** Queues a run if Faces is on (does nothing if one is already queued). */
    fun runSoon(ctx: Context) {
        if (!FaceStore.get(ctx).enabled) return
        enqueue(ctx, ExistingWorkPolicy.KEEP)
    }

    /** Starts again now, so a fresh run picks up the user's changes (merge, regroup...). */
    fun restart(ctx: Context) {
        if (!FaceStore.get(ctx).enabled) return
        enqueue(ctx, ExistingWorkPolicy.REPLACE)
    }

    /** Stops a run. */
    fun stop(ctx: Context) { WorkManager.getInstance(ctx).cancelUniqueWork(FaceWorker.NAME) }

    private fun enqueue(ctx: Context, policy: ExistingWorkPolicy) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            FaceWorker.NAME, policy,
            OneTimeWorkRequestBuilder<FaceWorker>()
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build(),
        )
    }
}
