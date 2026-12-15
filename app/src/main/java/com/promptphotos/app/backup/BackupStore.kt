/*
  FILE OVERVIEW
  What the Google Drive backup remembers on the phone: the signed-in account's email, the chosen
  categories and albums, the Wi-Fi / charging options, Drive folder ids, the last result, and a log
  of uploaded files (so nothing is uploaded twice). No photos and no access tokens are stored here.
*/

package com.promptphotos.app.backup

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Settings and upload log of the Drive backup, in the app's private storage. */
class BackupStore(ctx: Context) {
    /** Small settings file "drive_backup". */
    private val p = ctx.getSharedPreferences("drive_backup", Context.MODE_PRIVATE)
    /** Append-only log of uploads: target|uri, stamp, Drive file id (tab separated). */
    private val logFile = File(ctx.filesDir, "drive_backup_log.tsv")

    /** Email of the signed-in Google account, empty when signed out. */
    var account: String
        get() = p.getString("account", "") ?: ""
        set(v) = p.edit().putString("account", v).apply()

    /** Chosen target ids (see [BackupPlanner.categoryId] and [BackupPlanner.albumId]). */
    var targets: Set<String>
        get() = p.getStringSet("targets", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("targets", v).apply()

    /** Upload only on Wi-Fi (unmetered networks). On by default. */
    var wifiOnly: Boolean
        get() = p.getBoolean("wifiOnly", true)
        set(v) = p.edit().putBoolean("wifiOnly", v).apply()

    /** Upload only while charging. */
    var chargingOnly: Boolean
        get() = p.getBoolean("chargingOnly", false)
        set(v) = p.edit().putBoolean("chargingOnly", v).apply()

    /** Drive id of the "Gallery Organiser" folder, once created. */
    var rootFolderId: String
        get() = p.getString("root", "") ?: ""
        set(v) = p.edit().putString("root", v).apply()

    /** Drive folder id per target id. */
    var folderIds: Map<String, String>
        get() = try {
            val o = JSONObject(p.getString("folders", "{}") ?: "{}")
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (_: Exception) { emptyMap() }
        set(v) = p.edit().putString("folders", JSONObject(v).toString()).apply()

    /** When the last backup run ended (ms), 0 = never. */
    var lastRunAt: Long
        get() = p.getLong("lastRunAt", 0L)
        set(v) = p.edit().putLong("lastRunAt", v).apply()

    /** Short result of the last run, shown in Settings. */
    var lastResult: String
        get() = p.getString("lastResult", "") ?: ""
        set(v) = p.edit().putString("lastResult", v).apply()

    /** Uploaded files by [BackupPlanner.recordKey]; later lines of the log win. */
    @Synchronized
    fun uploaded(): Map<String, UploadedFile> {
        if (!logFile.exists()) return emptyMap()
        val out = HashMap<String, UploadedFile>()
        var lines = 0
        logFile.forEachLine { line ->
            lines++
            val parts = line.split('\t')
            if (parts.size == 3) out[parts[0]] = UploadedFile(parts[1], parts[2])
        }
        // Rewrite the log once it holds many replaced lines.
        if (lines > 2 * out.size + 100) rewrite(out)
        return out
    }

    /** Records one finished upload. */
    @Synchronized
    fun recordUpload(key: String, file: UploadedFile) {
        logFile.appendText("$key\t${file.stamp}\t${file.fileId}\n")
    }

    /** Writes the log again with one line per file. */
    private fun rewrite(map: Map<String, UploadedFile>) {
        val tmp = File(logFile.parentFile, logFile.name + ".tmp")
        tmp.bufferedWriter().use { w -> map.forEach { (k, v) -> w.write("$k\t${v.stamp}\t${v.fileId}\n") } }
        tmp.renameTo(logFile)
    }

    /** Forgets Drive folders and uploads (after sign-out, or when the folder was deleted in Drive). */
    @Synchronized
    fun forgetDrive() {
        p.edit().remove("root").remove("folders").apply()
        logFile.delete()
    }

    /** Forgets the uploads of one target (its Drive folder was deleted), so they are uploaded again. */
    @Synchronized
    fun forgetTarget(targetId: String) {
        rewrite(uploaded().filterKeys { !it.startsWith("$targetId|") })
        folderIds = folderIds - targetId
    }

    /** Signs out locally: removes the account, choices, folders, upload log and last result. */
    fun clear() {
        forgetDrive()
        p.edit().clear().apply()
    }
}
