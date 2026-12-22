/*
  FILE OVERVIEW
  Pure rules of the Google Drive backup (no Android or network calls, so they are unit-tested):
  how a chosen category or album is named, which items still need uploading, and Drive folder names.
*/

package com.promptphotos.app.backup

import com.promptphotos.app.domain.MediaItem

/** What a backup target is: a Smart Category or one of the user's albums. */
enum class TargetKind { CATEGORY, ALBUM }

/** A category or album the user chose to back up, with the name used for its Drive folder. */
data class BackupTarget(val id: String, val name: String)

/** A file already in Drive: the file stamp it was uploaded at and its Drive file id. */
data class UploadedFile(val stamp: String, val fileId: String)

/** One upload to do. [existingFileId] set = the photo changed since its upload, so that Drive file is replaced. */
data class PlannedUpload(val targetId: String, val item: MediaItem, val existingFileId: String?)

/** Backup rules shared by the worker and the screens. */
object BackupPlanner {
    /** Target id of a Smart Category. */
    fun categoryId(key: String) = "cat:$key"

    /** Target id of one of the user's albums. */
    fun albumId(id: Long) = "album:$id"

    /** Splits a target id into its kind and value, or null if it isn't one. */
    fun parse(targetId: String): Pair<TargetKind, String>? = when {
        targetId.startsWith("cat:") && targetId.length > 4 -> TargetKind.CATEGORY to targetId.substring(4)
        targetId.startsWith("album:") && targetId.substring(6).toLongOrNull() != null -> TargetKind.ALBUM to targetId.substring(6)
        else -> null
    }

    /** Key of the upload record of one item in one target (the same photo can be in two folders). */
    fun recordKey(targetId: String, uri: String) = "$targetId|$uri"

    /**
     * Items still to upload, newest first: never uploaded, or changed since (edited on the phone).
     * The same file in two chosen categories is uploaded to both folders.
     */
    fun plan(members: Map<String, List<MediaItem>>, uploaded: Map<String, UploadedFile>): List<PlannedUpload> =
        members.flatMap { (targetId, items) ->
            items.mapNotNull { m ->
                val done = uploaded[recordKey(targetId, m.uri)]
                when {
                    done == null -> PlannedUpload(targetId, m, null)
                    done.stamp != m.contentStamp -> PlannedUpload(targetId, m, done.fileId)
                    else -> null
                }
            }
        }.sortedByDescending { it.item.dateTaken }

    /** Number of chosen items already in Drive and unchanged. */
    fun backedUpCount(members: Map<String, List<MediaItem>>, uploaded: Map<String, UploadedFile>): Int =
        members.entries.sumOf { (t, items) -> items.count { uploaded[recordKey(t, it.uri)]?.stamp == it.contentStamp } }

    /** A safe Drive folder name: no slashes or control characters, at most 100 characters. */
    fun folderName(name: String): String =
        name.replace(Regex("[\\p{Cntrl}/\\\\]"), " ").replace(Regex("\\s+"), " ").trim().take(100).ifEmpty { "Untitled" }

    /** Name of the top folder in the user's Drive. */
    const val ROOT_FOLDER = "FrameSort Gallery"
}
