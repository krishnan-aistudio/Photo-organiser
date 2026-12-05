package com.promptphotos.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * One shared copy of everything the app has learned about your files.
 * Used by the screens and by the background scan, so both always agree.
 * Stored in the app's private folder; your photo folders are never written to.
 */
class Library private constructor(ctx: Context) {
    private val store = IndexStore(ctx)
    private val shaStore = ShaStore(ctx)
    private val index = ConcurrentHashMap<String, IndexInfo>()
    private val sha = ConcurrentHashMap<String, String>()
    private val _version = MutableStateFlow(0)
    @Volatile private var loaded = false

    /** Changes whenever scan results change, so screens can refresh. */
    val version: StateFlow<Int> = _version.asStateFlow()

    /** Call from a background thread. */
    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            index.putAll(store.load())
            sha.putAll(shaStore.load())
            loaded = true
        }
        bump()
    }

    operator fun get(uri: String): IndexInfo? = index[uri]
    fun put(uri: String, info: IndexInfo) { index[uri] = info }
    val size: Int get() = index.size

    fun shaFor(m: MediaItem): String? = sha["${m.uri}|${m.size}"]
    fun putSha(m: MediaItem, value: String) { sha["${m.uri}|${m.size}"] = value }

    fun bump() = _version.update { it + 1 }

    @Synchronized
    fun save() {
        store.save(HashMap(index))
        shaStore.save(HashMap(sha))
        bump()
    }

    /** Forget files that no longer exist on the phone (deleted elsewhere). */
    fun prune(existingUris: Set<String>) {
        if (existingUris.isEmpty()) return // never wipe everything because a query came back empty
        val a = index.keys.removeAll { it !in existingUris }
        val b = sha.keys.removeAll { it.substringBeforeLast('|') !in existingUris }
        if (a || b) save()
    }

    fun forget(uris: Collection<String>) {
        uris.forEach { u -> index.remove(u) }
        sha.keys.removeAll { it.substringBeforeLast('|') in uris }
        save()
    }

    @Synchronized
    fun clearScans() {
        index.clear()
        store.clear()
        bump()
    }

    companion object {
        @Volatile private var instance: Library? = null
        fun get(ctx: Context): Library =
            instance ?: synchronized(this) { instance ?: Library(ctx.applicationContext).also { instance = it } }
    }
}
