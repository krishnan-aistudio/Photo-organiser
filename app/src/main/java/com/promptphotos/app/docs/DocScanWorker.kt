/*
  FILE OVERVIEW
  The document scan: its own background job (WorkManager), separate from the photo scan. Started only
  by the "Scan documents" button. Finds document files (DocFinder: whole storage on Android 10, the picked folders and files on Android 11+), reads new or changed ones
  (DocReader), sorts them (DocClassifier) and saves them in batches to documents.db, so a stopped
  scan resumes. Forgets files that are gone. DocScheduler starts and stops it.
*/

package com.promptphotos.app.docs

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.promptphotos.app.docs.data.DocDatabase
import com.promptphotos.app.docs.data.DocFileEntity
import com.promptphotos.app.security.IdText
import com.promptphotos.app.security.TextVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The background job that finds, reads and sorts documents. Runs as a foreground job with a progress notification. */
class DocScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    /** Notification shown if WorkManager has to start the job in the foreground straight away. */
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, 0)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        // Android 10 without the storage permission: nothing can be read, so end quietly.
        if (DocAccess.usesStoragePermission() && !DocAccess.storageGranted(ctx)) return@withContext Result.success()
        val dao = DocDatabase.get(ctx).files()
        tryForeground(0, 0)
        setProgress(workDataOf(DONE to 0, TOTAL to -1)) // -1: "Finding files…"
        // Step 1: list every document file in the sources.
        val found = DocFinder.findAll(ctx) { isStopped }
        if (isStopped) return@withContext Result.success()
        // Step 2: compare with what the database already knows.
        val known = dao.all().associateBy { it.path }
        // Forget files that are gone or no longer in a picked folder, but never when a source couldn't be listed.
        if (found != null) {
            val present = found.mapTo(HashSet()) { it.path }
            known.keys.filter { it !in present }.chunked(500).forEach { dao.delete(it) }
        }
        if (found == null) return@withContext Result.success()
        // Step 3: only new files, changed files, or files sorted by older rules need work.
        val todo = found.filter { f -> known[f.path].let { it == null || needsRead(it, f) || it.rulesVersion < DocClassifier.VERSION } }
        if (todo.isEmpty()) return@withContext Result.success()
        setProgress(workDataOf(DONE to 0, TOTAL to todo.size))
        val batch = ArrayList<DocFileEntity>(BATCH)
        DocReader(ctx).use { reader ->
            for ((i, f) in todo.withIndex()) {
                if (isStopped) break
                val old = known[f.path]
                val read = old == null || needsRead(old, f)
                // Re-read the file only if needed; otherwise reuse the saved text (unsealed) with the new rules.
                val text = if (read) reader.read(f.path, f.name) else TextVault.open(old!!.text).orEmpty()
                val result = DocClassifier.classify(f.name, f.folder, text)
                val locked = result.categories.any { it.locked }
                // ID and Medical text is encrypted at rest; if the key isn't available, ID numbers are masked instead.
                val stored = if (locked && text.isNotEmpty()) TextVault.seal(text) ?: IdText.mask(text) else text
                batch += DocFileEntity(
                    path = f.path, name = f.name, folder = f.folder, size = f.size, modified = f.modified,
                    text = stored, readVersion = DocReader.VERSION,
                    categories = result.categories.joinToString(",") { it.key }, reasons = result.explain(),
                    rulesVersion = DocClassifier.VERSION, manual = old?.manual,
                )
                val done = i + 1
                // Save every BATCH files, so a stopped scan keeps its work and the list fills in as it goes.
                if (batch.size >= BATCH || done == todo.size) {
                    dao.upsert(batch); batch.clear()
                    setProgress(workDataOf(DONE to done, TOTAL to todo.size))
                    tryForeground(done, todo.size)
                }
            }
            if (batch.isNotEmpty()) dao.upsert(batch)
        }
        Result.success()
    }

    /** True if the file changed since it was read, or reading got better. */
    private fun needsRead(row: DocFileEntity, f: DocFinder.Found): Boolean =
        row.size != f.size || row.modified != f.modified || row.readVersion < DocReader.VERSION

    /** Updates the notification; ignored if Android won't allow a foreground job right now. */
    private suspend fun tryForeground(done: Int, total: Int) {
        try { setForeground(foregroundInfo(done, total)) } catch (_: Exception) {}
    }

    /** The "Sorting documents" notification with "done of total" progress. Shares the photo scan's channel. */
    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Photo scanning", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(applicationContext, CHANNEL)
            .setContentTitle("Sorting documents")
            .setContentText(if (total > 0) "$done of $total" else "Finding files…")
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (total > 0) setProgress(total, done, false) }
            .build()
        // Android 15+ needs the media-processing type; older versions use data sync.
        return if (Build.VERSION.SDK_INT >= 35) ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        else ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        /** Unique work name: one document scan at a time, never shared with the photo scan. */
        const val NAME = "document_scan"
        /** Progress key: files done. */
        const val DONE = "done"
        /** Progress key: files to read in this run; -1 while still finding files. */
        const val TOTAL = "total"
        /** Files per saved batch. */
        const val BATCH = 20
        /** Notification channel, the same "Photo scanning" channel the photo scan uses. */
        private const val CHANNEL = "scan"
        /** Notification id, different from the photo scan's so both can show. */
        private const val NOTIFICATION_ID = 1004
    }
}

/** Starts and stops the document scan. */
object DocScheduler {
    /** Starts a scan now, unless one is running. */
    fun scan(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            DocScanWorker.NAME, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<DocScanWorker>().build(),
        )
    }

    /** Stops a running scan; what's done so far is kept. */
    fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(DocScanWorker.NAME)
}
