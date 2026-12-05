package com.promptphotos.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Saves the scan results inside the app's private storage (not in your photo folders). */
class IndexStore(ctx: Context) {
    private val file = File(ctx.filesDir, "index.json")

    fun load(): MutableMap<String, IndexInfo> {
        val map = HashMap<String, IndexInfo>()
        if (!file.exists()) return map
        try {
            val items = JSONObject(file.readText()).getJSONObject("items")
            val keys = items.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = items.getJSONObject(k)
                val la = o.optJSONArray("l") ?: JSONArray()
                val labels = (0 until la.length()).map {
                    val p = la.getJSONArray(it)
                    p.getString(0) to p.getDouble(1).toFloat()
                }
                val h = if (o.has("h")) o.optLong("h") else null
                map[k] = IndexInfo(labels, o.optString("t"), o.optLong("a"), h)
            }
        } catch (_: Exception) {
            // Corrupt or old file: start fresh.
        }
        return map
    }

    fun save(map: Map<String, IndexInfo>) {
        val items = JSONObject()
        for ((k, v) in map) {
            val la = JSONArray()
            v.labels.forEach { la.put(JSONArray().put(it.first).put(it.second.toDouble())) }
            val o = JSONObject().put("l", la).put("t", v.text).put("a", v.indexedAt)
            v.dhash?.let { o.put("h", it) }
            items.put(k, o)
        }
        val tmp = File(file.parentFile, "index.tmp")
        tmp.writeText(JSONObject().put("v", 1).put("items", items).toString())
        tmp.renameTo(file)
    }

    fun clear() { file.delete() }
}

/** Remembers full-file fingerprints (SHA-256) keyed by "uri|size", so files are only read once. */
class ShaStore(ctx: Context) {
    private val file = File(ctx.filesDir, "sha.json")

    fun load(): Map<String, String> = try {
        if (!file.exists()) emptyMap() else {
            val o = JSONObject(file.readText())
            o.keys().asSequence().associateWith { o.getString(it) }
        }
    } catch (_: Exception) { emptyMap() }

    fun save(map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        val tmp = File(file.parentFile, "sha.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file)
    }

    fun clear() { file.delete() }
}

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var apiKey: String
        get() = p.getString("apiKey", "") ?: ""
        set(v) = p.edit().putString("apiKey", v.trim()).apply()

    var model: String
        get() = p.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = p.edit().putString("model", v.trim().ifEmpty { DEFAULT_MODEL }).apply()

    var includeVideos: Boolean
        get() = p.getBoolean("videos", true)
        set(v) = p.edit().putBoolean("videos", v).apply()

    /** true = every folder on the phone; false = only [folders]. */
    var allFolders: Boolean
        get() = p.getBoolean("allFolders", true)
        set(v) = p.edit().putBoolean("allFolders", v).apply()

    var folders: Set<String>
        get() = p.getStringSet("folders", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("folders", v).apply()

    /** 0 = follow the phone, 1 = light, 2 = dark */
    var theme: Int
        get() = p.getInt("theme", 0)
        set(v) = p.edit().putInt("theme", v).apply()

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

    companion object {
        const val DEFAULT_MODEL = "claude-haiku-5-5"
    }
}
