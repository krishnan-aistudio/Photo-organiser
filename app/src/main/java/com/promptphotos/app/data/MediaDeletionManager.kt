/*
  FILE OVERVIEW
  The one place in the app that deletes photos and videos. Every screen (Photos, Videos, albums,
  Smart Categories, search, clean-up lists, the photo screen and the video player) hands it a list
  of items; it re-checks which still exist, removes the ones this app created directly, and asks
  Android for consent for everything else (createDeleteRequest / createTrashRequest on Android 11+,
  one file at a time on Android 10). Afterwards it checks the media library to see what was really
  removed, tells the Library, Smart Categories, the video index and albums to forget those files,
  writes a clean-up history row and returns a structured DeletionResult. It never reports success
  that Android did not confirm, and it only deletes the copy on this phone: cloud backups made by
  other apps (Google Photos and the like) are not touched.
*/

package com.promptphotos.app.data

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.data.db.CleanupEventEntity
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.plural
import com.promptphotos.app.smartcat.SmartCategoryStore
import com.promptphotos.app.video.VideoStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a deletion actually did, checked against the media library afterwards. */
data class DeletionResult(
    /** Items the user asked to delete (including ones already gone). */
    val requested: Int,
    /** Items that are really gone (or in the recycle bin) afterwards. */
    val deleted: List<MediaItem>,
    /** Items still on the phone (refused, cancelled or failed). */
    val failed: List<MediaItem>,
    /** URIs that had already been deleted elsewhere before the request. */
    val alreadyGone: List<String>,
    /** true = moved to the recycle bin rather than deleted for good. */
    val toBin: Boolean,
    /** true = the user cancelled Android's confirmation. */
    val cancelled: Boolean = false,
    /** true = Android could not even start the request. */
    val error: Boolean = false,
) {
    /** Space freed by the deleted items. */
    val bytesFreed: Long get() = deleted.sumOf { it.size }
    /** Every URI the app should forget: deleted plus already gone. */
    val goneUris: Set<String> get() = deleted.mapTo(HashSet()) { it.uri } + alreadyGone
    /** Deleted photos. */
    val photosDeleted: Int get() = deleted.count { !it.isVideo }
    /** Deleted videos. */
    val videosDeleted: Int get() = deleted.count { it.isVideo }
    /** True when nothing that was asked for is left on the phone. */
    val complete: Boolean get() = failed.isEmpty() && !cancelled && !error
}

/** Pure wording and counting helpers for deletion, kept separate so they can be unit-tested. */
object DeletionText {
    /** "photo" / "video" / "item" for a set of items. */
    fun kind(items: List<MediaItem>): String = when {
        items.isNotEmpty() && items.all { it.isVideo } -> "video"
        items.isNotEmpty() && items.none { it.isVideo } -> "photo"
        else -> "item"
    }

    /** "3 photos and 2 videos", "1 photo", "4 videos". */
    fun mix(items: List<MediaItem>): String {
        val v = items.count { it.isVideo }
        val p = items.size - v
        return when {
            v == 0 -> plural(p, "photo")
            p == 0 -> plural(v, "video")
            else -> "${plural(p, "photo")} and ${plural(v, "video")}"
        }
    }

    /** One-line feedback after a deletion, based only on what Android confirmed. */
    fun summary(r: DeletionResult): String {
        val verb = if (r.toBin) "Moved to bin" else "Deleted"
        val done = r.deleted.size
        val asked = r.requested - r.alreadyGone.size
        return when {
            r.error -> "Android couldn't start the delete request. Nothing was deleted."
            done == 0 && r.cancelled -> "Cancelled. Nothing was deleted."
            done == 0 && asked == 0 && r.alreadyGone.isNotEmpty() -> "Already deleted elsewhere."
            done == 0 -> "Nothing was deleted. ${plural(r.failed.size, "item")} could not be removed."
            r.failed.isEmpty() -> "$verb ${mix(r.deleted)} · ${formatBytes(r.bytesFreed)} freed"
            else -> "$verb $done of $asked. ${plural(r.failed.size, "item")} ${if (r.failed.size == 1) "is" else "are"} still on your phone."
        }
    }

    /** Splits [items] into ones the app may remove directly (created by it) and ones that need consent. */
    fun split(items: List<MediaItem>, owned: Set<String>): Pair<List<MediaItem>, List<MediaItem>> =
        items.partition { it.uri in owned }
}

/**
 * Runs deletions one at a time. The hosting view model shows Android's consent dialog when
 * [requestConsent] is called and passes the answer back through [onConsentResult].
 */
class MediaDeletionManager(
    private val ctx: Context,
    private val scope: CoroutineScope,
    /** Called (on the main thread) when Android's own confirmation dialog must be shown. */
    private val requestConsent: (IntentSender) -> Unit,
) {
    private val resolver: ContentResolver = ctx.contentResolver
    private val db = AppDatabase.get(ctx)

    /** True while a deletion is running (one at a time). */
    @Volatile var busy: Boolean = false
        private set

    /** The run in progress. */
    private var run: Run? = null

    /** State of one deletion run. */
    private class Run(
        val requested: Int,
        val present: List<MediaItem>,
        val alreadyGone: List<String>,
        val toBin: Boolean,
        val onDone: (DeletionResult) -> Unit,
    ) {
        /** Android 10: files still waiting for per-file consent. */
        var legacyQueue: List<MediaItem> = emptyList()
    }

    /**
     * Deletes [items] (photos, videos or both). [toBin] uses the recycle bin on Android 11+.
     * [onDone] receives the checked result on the main thread. Returns false if another deletion
     * is still running.
     */
    fun delete(items: List<MediaItem>, toBin: Boolean, onDone: (DeletionResult) -> Unit): Boolean {
        if (busy || items.isEmpty()) return false
        busy = true
        val bin = toBin && Build.VERSION.SDK_INT >= 30
        scope.launch {
            val uris = items.map { it.uri }
            val present = withContext(Dispatchers.IO) { MediaRepo.stillPresent(ctx, uris) }
            val r = Run(items.size, items.filter { it.uri in present }, uris.filter { it !in present }, bin, onDone)
            run = r
            if (r.present.isEmpty()) { finish(); return@launch }
            try {
                // Items this app created can be removed without asking; the rest need Android's consent.
                val owned = withContext(Dispatchers.IO) { MediaRepo.ownedBy(ctx, r.present.map { it.uri }, ctx.packageName) }
                val (mine, others) = DeletionText.split(r.present, owned)
                val refused = withContext(Dispatchers.IO) { removeOwned(mine, bin) }
                val ask = others + refused
                when {
                    ask.isEmpty() -> finish()
                    Build.VERSION.SDK_INT >= 30 -> {
                        val list = ask.map { Uri.parse(it.uri) }
                        requestConsent(if (bin) Api30.trash(resolver, list) else Api30.delete(resolver, list))
                    }
                    else -> { r.legacyQueue = ask; continueLegacy() }
                }
            } catch (e: Exception) {
                finish(error = true)
            }
        }
        return true
    }

    /** The answer from Android's confirmation dialog. */
    fun onConsentResult(ok: Boolean) {
        val r = run ?: return
        when {
            Build.VERSION.SDK_INT >= 30 -> finish(cancelled = !ok)
            ok -> continueLegacy()
            else -> finish(cancelled = true)
        }
    }

    /** Removes files this app created. Returns the ones Android refused anyway (they go to the consent step). */
    private fun removeOwned(items: List<MediaItem>, bin: Boolean): List<MediaItem> {
        val refused = ArrayList<MediaItem>()
        for (m in items) {
            try {
                val n = if (bin && Build.VERSION.SDK_INT >= 30) {
                    resolver.update(Uri.parse(m.uri), ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }, null, null)
                } else {
                    resolver.delete(Uri.parse(m.uri), null, null)
                }
                if (n <= 0) refused += m
            } catch (_: SecurityException) {
                refused += m
            } catch (_: Exception) {
                refused += m
            }
        }
        return refused
    }

    /** Android 10: files not made by this app need the user's OK one at a time. */
    private fun continueLegacy() {
        val r = run ?: return
        scope.launch(Dispatchers.IO) {
            while (r.legacyQueue.isNotEmpty()) {
                val m = r.legacyQueue.first()
                try {
                    resolver.delete(Uri.parse(m.uri), null, null)
                    r.legacyQueue = r.legacyQueue.drop(1)
                } catch (e: SecurityException) {
                    val sender = (e as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
                    if (sender != null) {
                        withContext(Dispatchers.Main) { requestConsent(sender) }
                        return@launch // carries on in onConsentResult
                    }
                    r.legacyQueue = r.legacyQueue.drop(1)
                } catch (_: Exception) {
                    r.legacyQueue = r.legacyQueue.drop(1)
                }
            }
            withContext(Dispatchers.Main) { finish() }
        }
    }

    /** Checks the media library, updates the app's records, and reports the result. Never assumes success. */
    private fun finish(cancelled: Boolean = false, error: Boolean = false) {
        val r = run ?: return
        scope.launch {
            val still = withContext(Dispatchers.IO) { MediaRepo.stillPresent(ctx, r.present.map { it.uri }) }
            val result = DeletionResult(
                requested = r.requested,
                deleted = r.present.filter { it.uri !in still },
                failed = r.present.filter { it.uri in still },
                alreadyGone = r.alreadyGone,
                toBin = r.toBin,
                cancelled = cancelled,
                error = error,
            )
            withContext(Dispatchers.IO) { forget(result) }
            run = null
            busy = false
            r.onDone(result)
        }
    }

    /**
     * Removes deleted files from everything the app keeps about them: scan results, categories,
     * documents, views and favourites (Library), Smart Categories, video metadata and album links.
     * Also writes a clean-up history row. Runs on a background thread.
     */
    private suspend fun forget(r: DeletionResult) {
        val gone = r.goneUris.toList()
        if (gone.isNotEmpty()) {
            try { Library.get(ctx).forget(gone) } catch (_: Exception) {}
            try { SmartCategoryStore.get(ctx).forget(gone) } catch (_: Exception) {}
            try { VideoStore.get(ctx).forget(gone) } catch (_: Exception) {}
            try { gone.chunked(500).forEach { db.albums().removeMediaEverywhere(it) } } catch (_: Exception) {}
        }
        if (r.deleted.isNotEmpty() || r.failed.isNotEmpty()) {
            try {
                db.history().insertCleanup(
                    CleanupEventEntity(
                        createdAt = System.currentTimeMillis(), requestedCount = r.requested,
                        deletedCount = r.deleted.size, failedCount = r.failed.size,
                        bytesFreed = r.bytesFreed, toRecycleBin = r.toBin,
                    )
                )
            } catch (_: Exception) {}
        }
    }
}

/** Android 11+ consent requests. */
@RequiresApi(30)
private object Api30 {
    /** Consent to move items to the recycle bin. */
    fun trash(r: ContentResolver, uris: List<Uri>): IntentSender = MediaStore.createTrashRequest(r, uris, true).intentSender
    /** Consent to delete items for good. */
    fun delete(r: ContentResolver, uris: List<Uri>): IntentSender = MediaStore.createDeleteRequest(r, uris).intentSender
}
