/*
  FILE OVERVIEW
  Document Organiser access: the photo permission doesn't cover documents, so the organiser needs
  Android's "All files access" (Android 11+). On Android 10 the storage permission the app already
  asks for is enough. Also finds the document files on the phone's storage.
*/

package com.promptphotos.app.docs

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File

object DocAccess {
    /** True if the app can read documents anywhere on the phone's storage. */
    fun granted(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** True if access is a system settings switch (Android 11+), not a permission dialog. */
    fun usesSettingsSwitch(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** Opens the system "All files access" page for this app (falls back to the list of apps). */
    fun openSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val own = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(own)
        } catch (_: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
        }
    }

    /** The phone's shared storage (/storage/emulated/0). */
    fun root(): File = Environment.getExternalStorageDirectory()
}

/** Walks storage for document files. Pure java.io, so it is unit tested with a temp folder. */
object DocFinder {
    /** Most files listed, so a huge card can't stall the scan. */
    const val MAX_FILES = 20_000
    /** Deepest folder level walked. */
    private const val MAX_DEPTH = 12

    /** A document file found on storage. */
    data class Found(val path: String, val name: String, val folder: String, val size: Long, val modified: Long)

    /**
     * Every document under [root]. Hidden folders and app-private Android/data and Android/obb are
     * skipped; Android/media is walked (WhatsApp keeps its documents there). Stops when [stop] says so.
     */
    fun find(root: File, stop: () -> Boolean = { false }): List<Found> {
        val out = ArrayList<Found>()
        val rootPath = root.absolutePath.trimEnd('/')
        fun walk(dir: File, depth: Int) {
            if (depth > MAX_DEPTH || out.size >= MAX_FILES || stop()) return
            val kids = dir.listFiles() ?: return
            for (f in kids) {
                if (out.size >= MAX_FILES) return
                val n = f.name
                if (n.startsWith(".")) continue
                if (f.isDirectory) {
                    val rel = f.absolutePath.removePrefix(rootPath).trimStart('/')
                    if (rel == "Android/data" || rel == "Android/obb") continue
                    walk(f, depth + 1)
                } else if (DocText.kindOf(n) != null && f.length() > 0) {
                    val folder = dir.absolutePath.removePrefix(rootPath).trimStart('/')
                    out += Found(f.absolutePath, n, folder, f.length(), f.lastModified())
                }
            }
        }
        walk(root, 0)
        return out
    }
}
