package com.promptphotos.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans photos in the background (keeps going if you leave the app), showing a
 * progress notification. Only photos not scanned before are processed.
 */
class ScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, 0)

    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        val ctx = applicationContext
        val lib = Library.get(ctx)
        lib.ensureLoaded()
        val prefs = Prefs(ctx)
        val media = Scope.filter(MediaRepo.query(ctx, includeVideos = true), prefs)
        val todo = media.filter { m -> lib[m.uri].let { it == null || (it.dhash == null && !m.isVideo) } }
        if (todo.isEmpty()) return@withContext Result.success()

        try {
            setForeground(foregroundInfo(0, todo.size))
        } catch (_: Exception) {
            // Android may refuse a foreground notification in some states; carry on regardless.
        }

        val indexer = Indexer(ctx)
        try {
            for ((i, item) in todo.withIndex()) {
                if (isStopped) break
                val old = lib[item.uri]
                val info = if (old != null) indexer.addHash(item, old) else indexer.index(item)
                lib.put(item.uri, info)
                val done = i + 1
                if (done % 10 == 0 || done == todo.size) {
                    setProgress(workDataOf(DONE to done, TOTAL to todo.size))
                }
                if (done % 25 == 0) {
                    lib.save()
                    try { setForeground(foregroundInfo(done, todo.size)) } catch (_: Exception) { }
                }
            }
        } finally {
            indexer.close()
            lib.save()
        }
        Result.success()
    }

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Photo scanning", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(applicationContext, CHANNEL)
            .setContentTitle("Scanning your photos")
            .setContentText(if (total > 0) "$done of $total" else "Getting ready…")
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (total > 0) setProgress(total, done, false) }
            .build()
        return when {
            Build.VERSION.SDK_INT >= 35 ->
                ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
            Build.VERSION.SDK_INT >= 29 ->
                ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else -> ForegroundInfo(NOTIFICATION_ID, n)
        }
    }

    companion object {
        const val NAME = "photo_scan"
        const val DONE = "done"
        const val TOTAL = "total"
        private const val CHANNEL = "scan"
        private const val NOTIFICATION_ID = 1001
    }
}
