/*
  FILE OVERVIEW
  The background job that copies the chosen categories and albums to Google Drive, and the
  scheduler that runs it once a day (and on "Back up now"), on Wi-Fi only unless the user allows
  mobile data. Each category or album gets its own folder inside "FrameSort" in My Drive.
*/

package com.promptphotos.app.backup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.smartcat.SmartCategoryStore
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Uploads new and changed photos of the chosen categories and albums to the user's Drive. */
class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    companion object {
        /** Progress keys. */
        const val DONE = "done"
        const val TOTAL = "total"
        private const val CHANNEL = "drive_backup"
        private const val NOTIFICATION_ID = 4107
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, 0)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val store = BackupStore(ctx)
        val email = store.account
        if (email.isEmpty() || store.targets.isEmpty()) return Result.success()

        val outcome = try {
            run(ctx, store, email)
        } catch (_: DriveAuthException) {
            "Sign in again to keep backing up"
        } catch (e: DriveHttpException) {
            if (e.quotaExceeded) "Your Google Drive is full" else return retryOr(store, "Couldn't reach Google Drive")
        } catch (_: IOException) {
            return retryOr(store, "Couldn't reach Google Drive")
        }
        finish(store, outcome)
        return Result.success()
    }

    /** Network trouble: try again later (WorkManager backs off), up to a few times. */
    private fun retryOr(store: BackupStore, message: String): Result {
        finish(store, message)
        return if (runAttemptCount < 4) Result.retry() else Result.success()
    }

    /** Saves the result line shown in Settings. */
    private fun finish(store: BackupStore, message: String) {
        store.lastResult = message
        store.lastRunAt = System.currentTimeMillis()
    }

    /** The backup itself; returns the result line. */
    private suspend fun run(ctx: Context, store: BackupStore, email: String): String {
        val drive = DriveClient(DriveAuth.silentToken(ctx, email)) { old ->
            DriveAuth.clearToken(ctx, old)
            DriveAuth.silentToken(ctx, email)
        }
        // Which items each chosen target holds right now.
        val media = MediaRepo.query(ctx, includeVideos = true)
        val targets = resolveTargets(ctx, store.targets, media)
        val members = targets.associate { it.first.id to it.second }
        val names = targets.associate { it.first.id to it.first.name }

        // Start again with fresh folders if "FrameSort" was deleted in Drive.
        if (store.rootFolderId.isNotEmpty() && !drive.folderAlive(store.rootFolderId)) store.forgetDrive()
        val todo = BackupPlanner.plan(members, store.uploaded())
        if (todo.isEmpty()) return "Up to date"

        tryForeground(0, todo.size)
        var done = 0
        var skipped = 0
        val checkedFolders = HashSet<String>()
        val remade = HashSet<String>()
        for (p in todo) {
            if (isStopped) break
            val folder = folderFor(drive, store, p.targetId, names[p.targetId].orEmpty(), checkedFolders, remade)
            // If the target's folder had to be made again, its old copies are gone: upload as new files.
            val replaceId = if (p.targetId in remade) null else p.existingFileId
            try {
                val id = uploadOne(ctx, drive, p.item, folder, replaceId)
                store.recordUpload(BackupPlanner.recordKey(p.targetId, p.item.uri), UploadedFile(p.item.contentStamp, id))
                done++
            } catch (_: FileNotFoundException) {
                skipped++ // deleted from the phone meanwhile
            } catch (e: DriveHttpException) {
                if (e.code == 404 && replaceId != null) {
                    // The old copy was deleted in Drive: upload it as a new file.
                    val id = uploadOne(ctx, drive, p.item, folder, null)
                    store.recordUpload(BackupPlanner.recordKey(p.targetId, p.item.uri), UploadedFile(p.item.contentStamp, id))
                    done++
                } else throw e
            }
            setProgress(workDataOf(DONE to done + skipped, TOTAL to todo.size))
            tryForeground(done + skipped, todo.size)
        }
        return when {
            isStopped -> "Paused after $done of ${todo.size}"
            skipped > 0 -> "Backed up $done, skipped $skipped"
            else -> "Backed up $done"
        }
    }

    /** Uploads one item and returns its Drive file id. */
    private suspend fun uploadOne(ctx: Context, drive: DriveClient, m: MediaItem, folder: String, replaceId: String?): String {
        val uri = Uri.parse(m.uri)
        // The real length of what Android hands over (it can differ from the library's size).
        val length = ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }?.takeIf { it >= 0 } ?: m.size
        return drive.upload(m.name.ifEmpty { "photo" }, m.mime.ifEmpty { "application/octet-stream" }, length, folder, replaceId) {
            ctx.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(m.uri)
        }
    }

    /** The Drive folder of a target, created (with "FrameSort" above it) when missing. */
    private suspend fun folderFor(
        drive: DriveClient, store: BackupStore, targetId: String, name: String,
        checked: MutableSet<String>, remade: MutableSet<String>,
    ): String {
        var root = store.rootFolderId
        if (root.isEmpty()) {
            root = drive.createFolder(BackupPlanner.ROOT_FOLDER, null)
            store.rootFolderId = root
        }
        val known = store.folderIds[targetId]
        if (known != null && (targetId in checked || drive.folderAlive(known))) {
            checked += targetId
            return known
        }
        if (known != null) { store.forgetTarget(targetId); remade += targetId }
        val id = drive.createFolder(BackupPlanner.folderName(name), root)
        store.folderIds = store.folderIds + (targetId to id)
        checked += targetId
        return id
    }

    /** Shows the progress notification; ignored when Android doesn't allow it right now. */
    private suspend fun tryForeground(done: Int, total: Int) {
        try { setForeground(foregroundInfo(done, total)) } catch (_: Exception) { }
    }

    /** Silent notification with a progress bar. */
    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Google Drive backup", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(applicationContext, CHANNEL)
            .setContentTitle("Backing up to Google Drive")
            .setContentText(if (total > 0) "$done of $total" else "Getting ready…")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { if (total > 0) setProgress(total, done, false) }
            .build()
        return ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}

/**
 * The chosen targets that still exist, each with its Drive folder name and current items.
 * Smart Categories use their effective membership (including subcategories); albums their links.
 */
internal suspend fun resolveTargets(ctx: Context, ids: Set<String>, media: List<MediaItem>): List<Pair<BackupTarget, List<MediaItem>>> {
    val byUri = media.associateBy { it.uri }
    val store = SmartCategoryStore.get(ctx).apply { ensureLoaded() }
    val lib = Library.get(ctx).apply { ensureLoaded() }
    val albums = AppDatabase.get(ctx).albums()
    // Membership of every item, worked out once.
    val catIds = ids.mapNotNull { BackupPlanner.parse(it) }.filter { it.first == TargetKind.CATEGORY }.map { it.second }.toSet()
    val inCat = HashMap<String, MutableList<MediaItem>>()
    if (catIds.isNotEmpty()) for (m in media) {
        for (k in store.effective(lib.photo(m))) if (k in catIds) inCat.getOrPut(k) { ArrayList() } += m
    }
    return ids.sorted().mapNotNull { id ->
        val (kind, value) = BackupPlanner.parse(id) ?: return@mapNotNull null
        when (kind) {
            TargetKind.CATEGORY -> store.category(value)?.let { BackupTarget(id, it.name) to inCat[value].orEmpty() }
            TargetKind.ALBUM -> albums.get(value.toLong())?.let { a ->
                BackupTarget(id, a.name) to albums.mediaOf(a.id).mapNotNull { byUri[it] }
            }
        }
    }
}

/** Starts, schedules and stops the backup. */
object BackupScheduler {
    private const val DAILY = "drive_backup_daily"
    const val NOW = "drive_backup_now"

    /** Network and charging rules from the user's choices. */
    private fun constraints(store: BackupStore) = Constraints.Builder()
        .setRequiredNetworkType(if (store.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresCharging(store.chargingOnly)
        .setRequiresBatteryNotLow(true)
        .build()

    /** Sets up (or removes) the daily backup to match the current choices. */
    fun reschedule(ctx: Context) {
        val store = BackupStore(ctx)
        val wm = WorkManager.getInstance(ctx)
        if (store.account.isEmpty() || store.targets.isEmpty()) { wm.cancelUniqueWork(DAILY); return }
        val req = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints(store))
            .build()
        wm.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Backs up as soon as the network (and charging) rules allow. */
    fun runNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<BackupWorker>().setConstraints(constraints(BackupStore(ctx))).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
    }

    /** Stops a running "Back up now". */
    fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(NOW)

    /** Stops everything (sign-out). */
    fun cancelAll(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.cancelUniqueWork(DAILY)
        wm.cancelUniqueWork(NOW)
    }
}
