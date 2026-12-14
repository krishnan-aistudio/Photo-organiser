/*
  FILE OVERVIEW
  Reading text in pictures (OCR) on the user's request. The scan no longer reads text; instead the
  user taps "Read text" on a photo, on a selection, or "Read text in all photos" in Settings. This
  worker reads each picture at about 1600 px with ML Kit (on the phone), saves the text, and works
  out the photo's categories and document details again, so receipts, screenshot types, text search
  and the text rules of Smart Categories pick it up. TextReader queues requests and starts the job.
*/

package com.promptphotos.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.promptphotos.app.data.Library
import com.promptphotos.app.data.MediaRepo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Scope
import com.promptphotos.app.smartcat.SmartCategoryScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/** Reads the text in the queued photos (or in every photo not read yet), then re-organises them. */
class TextReadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val lib = Library.get(ctx)
        lib.ensureLoaded()
        val prefs = Prefs(ctx)
        /** Photos only: videos have no text to read here. */
        val photos = MediaRepo.query(ctx, includeVideos = false)
        val byUri = photos.associateBy { it.uri }
        val targets: List<MediaItem> =
            if (inputData.getBoolean(KEY_ALL, false)) Scope.filter(photos, prefs.allFolders, prefs.folders, false).filter { !lib.textRead(it.uri) }
            else TextReader.take(ctx).mapNotNull { byUri[it] }.distinctBy { it.uri }
        if (targets.isEmpty()) return@withContext Result.success(workDataOf(READ to 0))

        val analyzer = Analyzer(ctx)
        var done = 0
        var read = 0
        try {
            for (m in targets) {
                if (isStopped) break
                // Not scanned yet: labels and fingerprints first, so the text has a row to go with.
                if (lib[m.uri] == null) analyzer.analyse(m)?.let { lib.putIndex(m, it) }
                if (lib[m.uri] != null) {
                    // If the read fails, keep what was there and don't try again for this file version.
                    val text = analyzer.deepText(m)
                    lib.putDeepText(m, text ?: lib[m.uri]?.text.orEmpty())
                    organiseItem(lib, m)
                    if (!text.isNullOrBlank()) read++
                }
                done++
                if (done % 10 == 0 || done == targets.size) setProgress(workDataOf(DONE to done, TOTAL to targets.size))
                if (done % 25 == 0) lib.save()
            }
        } finally {
            analyzer.close()
            withContext(NonCancellable) {
                lib.save()
                // Anything not reached (the job was stopped) stays queued for next time.
                if (!inputData.getBoolean(KEY_ALL, false) && done < targets.size) TextReader.add(ctx, targets.drop(done).map { it.uri })
            }
        }
        // Smart Categories re-sort images whose text changed.
        try { SmartCategoryScheduler.runSoon(ctx) } catch (_: Exception) {}
        Result.success(workDataOf(READ to read, DONE to done))
    }

    companion object {
        /** Unique work name. */
        const val NAME = "read_text"
        /** Input: read every photo whose text hasn't been read yet. */
        const val KEY_ALL = "all"
        /** Progress/output: items handled. */
        const val DONE = "done"
        /** Progress: items in this run. */
        const val TOTAL = "total"
        /** Output: items where text was found. */
        const val READ = "read"
    }
}

/** Queues "Read text" requests and starts [TextReadWorker]. */
object TextReader {
    /** Lock for the queue file. */
    private val lock = Any()

    /** The queue: one content URI per line, in the app's private storage. */
    private fun queue(ctx: Context) = File(ctx.filesDir, "read_text_queue.txt")

    /** Adds [uris] to the queue. */
    fun add(ctx: Context, uris: Collection<String>) = synchronized(lock) {
        if (uris.isNotEmpty()) queue(ctx).appendText(uris.joinToString("\n", postfix = "\n"))
    }

    /** Takes and clears everything queued. */
    fun take(ctx: Context): List<String> = synchronized(lock) {
        val f = queue(ctx)
        if (!f.exists()) return emptyList()
        f.readLines().filter { it.isNotBlank() }.also { f.delete() }
    }

    /** Reads the text in [uris] (photos the user picked). */
    fun request(ctx: Context, uris: Collection<String>) {
        add(ctx, uris)
        enqueue(ctx, all = false)
    }

    /** Reads the text in every photo in the chosen folders that hasn't been read yet. */
    fun requestAll(ctx: Context) = enqueue(ctx, all = true)

    /** Runs after any job already running, so a request made meanwhile isn't lost. */
    private fun enqueue(ctx: Context, all: Boolean) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            TextReadWorker.NAME, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<TextReadWorker>().setInputData(workDataOf(TextReadWorker.KEY_ALL to all)).build(),
        )
    }

    /** Stops reading. Queued photos stay queued. */
    fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(TextReadWorker.NAME)
}
