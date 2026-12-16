/*
  FILE OVERVIEW
  In-app updates. On launch the app asks an UpdateSource for the newest build; if it is newer than the
  installed one, AppRoot shows UpdateDialog. Today the source is the GitHub "latest" release
  (version.json written by CI next to the APKs). To move to the Play Store later, replace
  GitHubUpdateSource + ApkInstaller with Google Play in-app updates (com.google.android.play:app-update),
  which shows its own prompt; the rest of the app only talks to Updater.
*/

package com.promptphotos.app.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.promptphotos.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One available build: its version, the "What's new" lines and the APK for this phone. */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val notes: List<String>,
    val apkUrl: String,
)

/** Where the newest build is looked up. Swap the implementation to change update channels. */
interface UpdateSource {
    /** The newest published build, or null when it can't be reached. */
    suspend fun latest(): UpdateInfo?
}

/** Pure helpers, unit-tested. */
object UpdateRules {
    /** True when [available] is a newer build than [installed]. */
    fun isNewer(available: Int, installed: Int) = available > installed

    /** The smaller arm64 APK where the phone supports it, otherwise the universal one. */
    fun pickApk(abis: List<String>, arm64: String?, universal: String?): String? {
        val a = arm64?.takeIf { it.isNotEmpty() }
        val u = universal?.takeIf { it.isNotEmpty() }
        return if ("arm64-v8a" in abis && a != null) a else u ?: a
    }
}

/** Reads version.json from the GitHub "latest" release (a fixed download link, no API limits). */
class GitHubUpdateSource(
    private val url: String = "https://github.com/krishnan-aistudio/Photo-organiser/releases/download/latest/version.json",
) : UpdateSource {
    override suspend fun latest(): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 10_000; useCaches = false
            }
            try {
                if (c.responseCode != 200) return@runCatching null
                val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val notes = j.optJSONArray("notes")
                val apk = UpdateRules.pickApk(
                    Build.SUPPORTED_ABIS.toList(), j.optString("apk_arm64"), j.optString("apk_universal"),
                ) ?: return@runCatching null
                UpdateInfo(
                    versionCode = j.getInt("versionCode"),
                    versionName = j.optString("versionName"),
                    notes = (0 until (notes?.length() ?: 0)).map { notes!!.getString(it) }.filter { it.isNotBlank() },
                    apkUrl = apk,
                )
            } finally { c.disconnect() }
        }.getOrNull()
    }
}

/** Downloads the APK into the app's cache and hands it to Android's installer. */
object ApkInstaller {
    /** Downloads [url], reporting 0..1 progress (or -1 when the size is unknown). */
    suspend fun download(ctx: Context, url: String, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "update.apk")
        val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000 }
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            var done = 0L
            c.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        progress(if (total > 0) done.toFloat() / total else -1f)
                    }
                }
            }
        } finally { c.disconnect() }
        out
    }

    /** Opens Android's installer. The first time, Android asks to allow installs from this app. */
    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", apk)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }
}

/** The app's update state, shared by the dialog. Checked once per app launch. */
object Updater {
    /** The update source; change this one line to switch channels. */
    var source: UpdateSource = GitHubUpdateSource()

    /** A newer build waiting to be shown, or null. */
    var available by mutableStateOf<UpdateInfo?>(null)
    /** Download progress: null when idle, -1 when the size is unknown, else 0..1. */
    var progress by mutableStateOf<Float?>(null)
    /** True after a failed download. */
    var failed by mutableStateOf(false)
    private var checked = false

    /** Looks for a newer build (release builds only, so tests and debug builds never see the popup). */
    suspend fun check() {
        if (checked || !BuildConfig.UPDATE_CHECK) return
        checked = true
        val latest = source.latest() ?: return
        if (UpdateRules.isNewer(latest.versionCode, BuildConfig.VERSION_CODE)) available = latest
    }

    /** "Later": hide until the next launch. */
    fun dismiss() { available = null; progress = null; failed = false }

    /** "Update": download, then open the installer. */
    suspend fun update(ctx: Context) {
        val info = available ?: return
        failed = false
        progress = -1f
        runCatching { ApkInstaller.download(ctx, info.apkUrl) { p -> progress = p } }
            .onSuccess { progress = null; runCatching { ApkInstaller.install(ctx, it) }.onFailure { failed = true } }
            .onFailure { progress = null; failed = true }
    }
}
