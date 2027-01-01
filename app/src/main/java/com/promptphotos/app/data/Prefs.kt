/*
  FILE OVERVIEW
  User settings stored in Android SharedPreferences (small key/value store in the app's private
  storage), plus DeviceInfo which reads phone storage sizes.
*/

package com.promptphotos.app.data

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.promptphotos.app.domain.DeviceStorage
import com.promptphotos.app.domain.SavedView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Typed access to every setting. Each property reads/writes one SharedPreferences key. */
class Prefs(ctx: Context) {
    /** The underlying private preferences file named "settings". */
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** True after the onboarding pages were finished once. */
    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = p.edit().putBoolean("onboarded", v).apply()

    /** Optional Claude API key for "Organise with a prompt". Empty = keyword mode, nothing is sent. */
    var apiKey: String
        get() = p.getString("apiKey", "") ?: ""
        set(v) = p.edit().putString("apiKey", v.trim()).apply()

    /** Claude model name used for prompts. */
    var model: String
        get() = p.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = p.edit().putString("model", v.trim().ifEmpty { DEFAULT_MODEL }).apply()

    /** Whether videos are included in scans and albums. */
    var includeVideos: Boolean
        get() = p.getBoolean("videos", true)
        set(v) = p.edit().putBoolean("videos", v).apply()

    /** true = every folder on the phone; false = only [folders]. */
    var allFolders: Boolean
        get() = p.getBoolean("allFolders", true)
        set(v) = p.edit().putBoolean("allFolders", v).apply()

    /** Folders (relative paths) the user picked when not scanning the whole phone. */
    var folders: Set<String>
        get() = p.getStringSet("folders", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("folders", v).apply()

    /** 0 = follow the phone, 1 = light, 2 = dark, 3 = frosted glass (the default design). */
    var theme: Int
        get() = p.getInt("theme", 3)
        set(v) = p.edit().putInt("theme", v).apply()

    /** Files at or above this size are listed under Large files. */
    var largeThresholdMb: Int
        get() = p.getInt("largeMb", 10)
        set(v) = p.edit().putInt("largeMb", v).apply()

    /** Scan new photos once a day while charging. */
    var autoScan: Boolean
        get() = p.getBoolean("autoScan", false)
        set(v) = p.edit().putBoolean("autoScan", v).apply()

    /** Android 11+: move to the recycle bin (restorable ~30 days) instead of deleting at once. */
    var useRecycleBin: Boolean
        get() = p.getBoolean("recycleBin", true)
        set(v) = p.edit().putBoolean("recycleBin", v).apply()

    /** Organise new photos in the background as soon as they appear (after the first scan). */
    var autoOrganise: Boolean
        get() = p.getBoolean("autoOrganise", true)
        set(v) = p.edit().putBoolean("autoOrganise", v).apply()

    /** When the user pressed Stop on a scan (ms); 0 once they scan again. New-photo scans leave the rest of that scan alone. */
    var scanStoppedAt: Long
        get() = p.getLong("scanStoppedAt", 0L)
        set(v) = p.edit().putLong("scanStoppedAt", v).apply()

    /** Files the last scans couldn't read (ScanSaver.key), so new-photo scans don't try them every time. */
    var unreadable: Set<String>
        get() = p.getStringSet("unreadable", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("unreadable", v).apply()

    /** The scan reads text in screenshots and pictures likely to carry it (bills, tickets, IDs, news). */
    var scanReadsText: Boolean
        get() = p.getBoolean("scanReadsText", true)
        set(v) = p.edit().putBoolean("scanReadsText", v).apply()

    /** "Smart scan" (the picture model packed in the app) is on. [settleSmartSorting] sets it on the first start. */
    var visualSort: Boolean
        get() = p.getBoolean("visualSort", true)
        set(v) = p.edit().putBoolean("visualSort", v).apply()

    /**
     * Decides [visualSort] once, when the app starts. On for new users. Versions that downloaded the model
     * asked in the first-scan popup: someone who left it out there keeps it off, and someone whose
     * download never finished gets it now, without a download.
     */
    fun settleSmartSorting() {
        val waiting = OLD_SMART_SORTING_DOWNLOAD in pendingDownloads
        if (waiting) { visualSort = true; pendingDownloads = pendingDownloads - OLD_SMART_SORTING_DOWNLOAD }
        else if (!p.contains("visualSort")) visualSort = !scanSetupDone
    }

    /** Settings → New categories: the scan may make categories for subjects it finds (NewCategories, needs Smart scan) and homes for photos that fit none (Homes). */
    var newCategories: Boolean
        get() = p.getBoolean("newCategories", true)
        set(v) = p.edit().putBoolean("newCategories", v).apply()

    /** Keys of scan-made categories the user deleted; they are not made again. */
    var deletedFound: Set<String>
        get() = p.getStringSet("deletedFound", null)?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("deletedFound", v).apply()

    /** The first-scan setup popup was answered (Start scan or Skip); it isn't shown again. */
    var scanSetupDone: Boolean
        get() = p.getBoolean("scanSetupDone", false)
        set(v) = p.edit().putBoolean("scanSetupDone", v).apply()

    /** ScanSetup ids chosen in the popup and not downloaded yet; a scan the user starts downloads them first. */
    var pendingDownloads: Set<String>
        get() = p.getStringSet("pendingDownloads", null)?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("pendingDownloads", v).apply()

    /** Basic sorting: ML Kit label rules in Smart Categories. No setting of its own: it does the work whenever Smart scan is off (user rule 2026-12-30). */
    val labelSorting: Boolean get() = !visualSort

    /** When a text language pack was last added; photos read before then are read again by the scan. */
    var textLangsAddedAt: Long
        get() = p.getLong("textLangsAddedAt", 0L)
        set(v) = p.edit().putLong("textLangsAddedAt", v).apply()

    /** Top-level Smart Categories behind the lock. Until the user changes it: ID & Personal Documents and Medical. */
    var lockedCategories: Set<String>
        get() = p.getStringSet("lockedCats", null)?.toSet() ?: DEFAULT_LOCKED
        set(v) = p.edit().putStringSet("lockedCats", v).apply()

    /** How locked categories open (LockMethod id): 0 fingerprint, 1 the app's pattern, 2 the app's password. */
    var lockMethod: Int
        get() = p.getInt("lockMethod", 0)
        set(v) = p.edit().putInt("lockMethod", v).apply()

    /** Salted hash of the app's own pattern or password (LockSecret.hash); empty when none is set. */
    var lockSecret: String
        get() = p.getString("lockSecret", "") ?: ""
        set(v) = p.edit().putString("lockSecret", v).apply()

    /** Wrong pattern/password tries in a row. */
    var lockFails: Int
        get() = p.getInt("lockFails", 0)
        set(v) = p.edit().putInt("lockFails", v).apply()

    /** Time (ms) of the last wrong try, for the wait after too many. */
    var lockFailedAt: Long
        get() = p.getLong("lockFailedAt", 0L)
        set(v) = p.edit().putLong("lockFailedAt", v).apply()

    /** Last searches, newest first. Kept only on this phone. */
    var recentSearches: List<String>
        get() = try {
            val a = JSONArray(p.getString("recentSearches", "[]"))
            (0 until a.length()).map { a.getString(it) }
        } catch (_: Exception) { emptyList() }
        set(v) = p.edit().putString("recentSearches", JSONArray(v.take(MAX_RECENT_SEARCHES)).toString()).apply()

    /** Saved prompt results ("Saved views"), stored as a JSON array. */
    var savedViews: List<SavedView>
        get() = try {
            val a = JSONArray(p.getString("views", "[]"))
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                SavedView(o.getString("prompt"), o.getString("plan"), o.getLong("at"))
            }
        } catch (_: Exception) { emptyList() }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("prompt", it.prompt).put("plan", it.planJson).put("at", it.createdAt)) }
            p.edit().putString("views", a.toString()).apply()
        }

    /** Default values shared by the code. */
    companion object {
        const val DEFAULT_MODEL = "claude-haiku-5-5"
        const val MAX_RECENT_SEARCHES = 10
        /** Id Smart scan had among [pendingDownloads] while its model was a download. */
        const val OLD_SMART_SORTING_DOWNLOAD = "smart_sorting"
        /** Categories locked until the user picks their own. */
        val DEFAULT_LOCKED = setOf(com.promptphotos.app.smartcat.SmartCatalog.PERSONAL, com.promptphotos.app.smartcat.SmartCatalog.MEDICAL)
    }
}

/** Reads device-wide storage figures for the Clean up and Insights screens. */
object DeviceInfo {
    /** Total and free space of the phone's shared storage, as Android reports it. */
    fun storage(): DeviceStorage? = try {
        val s = StatFs(Environment.getDataDirectory().path)
        DeviceStorage(s.totalBytes, s.availableBytes)
    } catch (_: Exception) { null }

    /** Space used by this app itself: its database, settings and thumbnail cache. */
    /** Adds up the size of the app's own folders (database, files, caches). */
    fun appDataBytes(ctx: Context): Long =
        listOfNotNull(ctx.filesDir, ctx.cacheDir, ctx.getDatabasePath("x").parentFile, ctx.codeCacheDir)
            .sumOf { dirSize(it) }

    /** Size of the temporary files (thumbnails and similar), which can always be made again. */
    fun cacheBytes(ctx: Context): Long = dirSize(ctx.cacheDir)

    /** Recursive folder size. */
    private fun dirSize(f: File): Long =
        if (!f.exists()) 0L else if (f.isFile) f.length() else (f.listFiles()?.sumOf { dirSize(it) } ?: 0L)
}
