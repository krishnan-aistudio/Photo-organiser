/*
  FILE OVERVIEW
  Document Organiser access and file finding. No "All files access": Android 10 uses the same storage
  permission the app asks for photos and videos, and the whole storage is walked. Android 11+ has no
  permission for documents, so the user picks folders or files in Android's own picker (one system
  popup each) and the app keeps read access to only those. DocSources remembers the picks.
*/

package com.promptphotos.app.docs

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import java.io.File

/** Which kind of document access this phone uses, and whether the app has it. */
object DocAccess {
    /** True on Android 10, where the storage permission covers documents and the whole storage is read. */
    fun usesStoragePermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    /** True if the storage permission is granted (Android 10). */
    fun storageGranted(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** True if there is something to scan: the permission (Android 10) or at least one picked folder or file. */
    fun granted(ctx: Context): Boolean =
        if (usesStoragePermission()) storageGranted(ctx) else DocSources.all(ctx).isNotEmpty()

    /** The phone's shared storage (/storage/emulated/0). */
    fun root(): File = Environment.getExternalStorageDirectory()

    /** MIME types offered in the file picker. */
    val PICK_TYPES = arrayOf(
        "application/pdf", "text/*", "application/msword", "application/rtf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.spreadsheet",
        "application/vnd.oasis.opendocument.presentation",
    )
}

/** Folders and files the user picked (Android 11+), with the read access Android keeps for them. */
object DocSources {
    /** SharedPreferences file and key that hold the picks, one "uri<TAB>d|f<TAB>label" line each. */
    private const val PREFS = "doc_sources"
    private const val KEY = "sources"

    /** A picked folder (tree) or single file. */
    data class Source(val uri: String, val isFolder: Boolean, val label: String)

    /** Every pick whose access Android still holds. */
    fun all(ctx: Context): List<Source> {
        // A pick is dropped when Android no longer holds its access (e.g. the folder was deleted).
        val held = ctx.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.mapTo(HashSet()) { it.uri.toString() }
        return saved(ctx).filter { it.uri in held }
    }

    /** Adds a picked folder or file and keeps read access to it after restarts. */
    fun add(ctx: Context, uri: Uri, isFolder: Boolean) {
        try {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Android refused to keep the access: nothing is saved.
            return
        }
        val label = if (isFolder) folderLabel(uri) else displayName(ctx, uri) ?: "File"
        // Replace an earlier pick of the same uri rather than listing it twice.
        val list = saved(ctx).filter { it.uri != uri.toString() } + Source(uri.toString(), isFolder, label)
        write(ctx, list)
    }

    /** Removes a pick and gives its access back to Android. */
    fun remove(ctx: Context, s: Source) {
        try {
            ctx.contentResolver.releasePersistableUriPermission(Uri.parse(s.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        write(ctx, saved(ctx).filter { it.uri != s.uri })
    }

    /** "Download/Bank" from a tree uri like ...tree/primary%3ADownload%2FBank. */
    fun folderLabel(uri: Uri): String = try {
        val id = DocumentsContract.getTreeDocumentId(uri)
        id.substringAfter(':', id).ifEmpty { "Phone storage" }
    } catch (_: Exception) {
        "Folder"
    }

    /** File name of a document uri. */
    fun displayName(ctx: Context, uri: Uri): String? = try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    /** Every saved pick, sorted by label, whether or not Android still holds its access. */
    private fun saved(ctx: Context): List<Source> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size == 3) Source(parts[0], parts[1] == "d", parts[2]) else null
        }.sortedBy { it.label.lowercase() }

    /** Saves [list] as the picks (tabs in labels become spaces so the line format stays intact). */
    private fun write(ctx: Context, list: List<Source>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY, list.mapTo(HashSet()) { "${it.uri}\t${if (it.isFolder) "d" else "f"}\t${it.label.replace('\t', ' ')}" })
            .apply()
    }
}

/** Finds document files: in storage (Android 10) or in the picked folders and files (Android 11+). */
object DocFinder {
    /** Most files listed, so a huge card can't stall the scan. */
    const val MAX_FILES = 20_000
    /** Deepest folder level walked. */
    private const val MAX_DEPTH = 12

    /**
     * A document found. [path] is a file path (Android 10) or a content:// document uri (picked);
     * it is the key in the database.
     */
    data class Found(val path: String, val name: String, val folder: String, val size: Long, val modified: Long)

    /** Everything to scan on this phone; null if a source couldn't be listed (so nothing is forgotten). */
    fun findAll(ctx: Context, stop: () -> Boolean): List<Found>? {
        if (DocAccess.usesStoragePermission()) {
            val root = DocAccess.root()
            // listFiles() is null when storage can't be read (permission revoked): report failure.
            if (root.listFiles() == null) return null
            return find(root, stop)
        }
        val out = ArrayList<Found>()
        for (s in DocSources.all(ctx)) {
            if (stop()) break
            val uri = Uri.parse(s.uri)
            // One folder that can't be listed fails the whole scan, so its documents aren't treated as deleted.
            if (s.isFolder) out += findInTree(ctx, uri, s.label, stop) ?: return null
            else fileInfo(ctx, uri)?.let { out += it }
        }
        return out.distinctBy { it.path }
    }

    /**
     * Every document under [root] (Android 10). Hidden folders and app-private Android/data and
     * Android/obb are skipped; Android/media is walked (WhatsApp keeps its documents there).
     */
    fun find(root: File, stop: () -> Boolean = { false }): List<Found> {
        val out = ArrayList<Found>()
        val rootPath = root.absolutePath.trimEnd('/')
        /** Depth-first walk; stops at the depth and file limits or when the worker is stopped. */
        fun walk(dir: File, depth: Int) {
            if (depth > MAX_DEPTH || out.size >= MAX_FILES || stop()) return
            val kids = dir.listFiles() ?: return
            for (f in kids) {
                if (out.size >= MAX_FILES) return
                val n = f.name
                if (n.startsWith(".")) continue // hidden files and folders
                if (f.isDirectory) {
                    val rel = f.absolutePath.removePrefix(rootPath).trimStart('/')
                    if (rel == "Android/data" || rel == "Android/obb") continue
                    walk(f, depth + 1)
                } else if (DocText.kindOf(n) != null && f.length() > 0) {
                    // A document type the app can read, and not an empty file.
                    val folder = dir.absolutePath.removePrefix(rootPath).trimStart('/')
                    out += Found(f.absolutePath, n, folder, f.length(), f.lastModified())
                }
            }
        }
        walk(root, 0)
        return out
    }

    /** Columns asked of the document provider, in the order the cursor reads them (0..4). */
    private val COLUMNS = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    /** Documents in a picked folder and its subfolders; null if it can't be listed. */
    private fun findInTree(ctx: Context, tree: Uri, label: String, stop: () -> Boolean): List<Found>? {
        val out = ArrayList<Found>()
        val rootId = try { DocumentsContract.getTreeDocumentId(tree) } catch (_: Exception) { return null }
        /** Set false if the picked folder itself can't be listed. A failing subfolder is only skipped. */
        var ok = true
        fun walk(docId: String, folder: String, depth: Int) {
            if (depth > MAX_DEPTH || out.size >= MAX_FILES || stop()) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val c = try { ctx.contentResolver.query(children, COLUMNS, null, null, null) } catch (_: Exception) { null }
            if (c == null) { if (depth == 0) ok = false; return }
            // Subfolders are walked after the cursor is closed, so only one cursor is open at a time.
            val subfolders = ArrayList<Pair<String, String>>()
            c.use {
                while (it.moveToNext() && out.size < MAX_FILES) {
                    val id = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    if (name.startsWith(".")) continue
                    if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        subfolders += id to "$folder/$name"
                    } else if (DocText.kindOf(name) != null) {
                        val size = if (it.isNull(3)) 0L else it.getLong(3)
                        val modified = if (it.isNull(4)) 0L else it.getLong(4)
                        if (size > 0) out += Found(DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), name, folder, size, modified)
                    }
                }
            }
            for ((id, f) in subfolders) walk(id, f, depth + 1)
        }
        walk(rootId, label, 0)
        return if (ok) out else null
    }

    /** Name, size and date of one picked file; null if it is gone or not a document. */
    private fun fileInfo(ctx: Context, uri: Uri): Found? = try {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it) } ?: return@use null
            if (DocText.kindOf(name) == null) return@use null
            val size = c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { c.getLong(it) } ?: 0L
            val modified = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 && !c.isNull(it) }?.let { c.getLong(it) } ?: 0L
            Found(uri.toString(), name, "Picked files", size, modified)
        }
    } catch (_: Exception) {
        null
    }

    /** True if [path] is a picked document uri rather than a file path. */
    fun isUri(path: String): Boolean = path.startsWith("content://")
}
