/*
  FILE OVERVIEW
  State and actions for the Docs tab and its screens: the sorted documents by category, search,
  access, and the document scan's progress (separate from the photo scan).
*/

package com.promptphotos.app.docs

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.promptphotos.app.docs.data.DocDatabase
import com.promptphotos.app.docs.data.DocFileEntity
import com.promptphotos.app.security.TextVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A sorted document, as the screens show it. */
data class DocFile(val row: DocFileEntity, val kind: DocKind, val categories: List<DocCategory>) {
    val path: String get() = row.path
    val name: String get() = row.name
    /** True if the file is in ID or Medical (behind the lock). */
    val locked: Boolean get() = categories.any { it.locked }
}

/** ViewModel shared by the Docs screens. Lists come live from documents.db; progress comes from WorkManager. */
class DocsModel(app: Application) : AndroidViewModel(app) {
    /** Queries on documents.db. */
    private val dao = DocDatabase.get(app).files()

    /** Every document, newest first. */
    var files by mutableStateOf<List<DocFile>>(emptyList())
        private set
    /** Documents per category (a file can be in two). */
    var groups by mutableStateOf<Map<DocCategory, List<DocFile>>>(emptyMap())
        private set
    /** True once the first list arrived from the database. */
    var loaded by mutableStateOf(false)
        private set
    /** True if there is something to scan: the storage permission (Android 10) or picked folders or files. */
    var access by mutableStateOf(DocAccess.granted(app))
        private set
    /** Picked folders and files (Android 11+). */
    var sources by mutableStateOf(DocSources.all(app))
        private set
    /** True while the document scan runs. */
    var scanning by mutableStateOf(false)
        private set
    /** Files read so far in this scan. */
    var done by mutableStateOf(0)
        private set
    /** Files to read in this scan; -1 while finding files. */
    var total by mutableStateOf(-1)
        private set
    /** Search box text on the Docs tab. */
    var query by mutableStateOf("")

    init {
        // Keep files and groups in step with the database; mapping runs off the main thread.
        viewModelScope.launch {
            dao.observeAll().collect { rows ->
                val list = withContext(Dispatchers.Default) { rows.mapNotNull(::toFile) }
                files = list
                groups = withContext(Dispatchers.Default) { group(list) }
                loaded = true
            }
        }
        // Follow the document scan's state and progress (DONE / TOTAL) for the progress bar.
        viewModelScope.launch {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(DocScanWorker.NAME).collect { infos ->
                val running = infos.firstOrNull { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
                scanning = running != null
                done = running?.progress?.getInt(DocScanWorker.DONE, 0) ?: 0
                total = running?.progress?.getInt(DocScanWorker.TOTAL, -1) ?: -1
            }
        }
    }

    /** Checks access again (after a permission dialog or the picker). */
    fun recheck() {
        sources = DocSources.all(getApplication())
        access = DocAccess.granted(getApplication())
    }

    /** Keeps a folder or file picked in Android's picker. */
    fun addSource(uri: android.net.Uri, isFolder: Boolean) {
        DocSources.add(getApplication(), uri, isFolder)
        recheck()
    }

    /** Stops reading a picked folder or file and forgets its documents. */
    fun removeSource(s: DocSources.Source) {
        DocSources.remove(getApplication(), s)
        recheck()
        viewModelScope.launch(Dispatchers.IO) { dao.deleteUnder(s.uri) }
    }

    /** Starts the document scan. */
    fun scan() { if (access) DocScheduler.scan(getApplication()) }

    /** Stops the document scan. */
    fun stop() = DocScheduler.stop(getApplication())

    /** Puts [file] in [category] only (null: back to the automatic categories). */
    fun move(file: DocFile, category: DocCategory?) {
        viewModelScope.launch(Dispatchers.IO) { dao.setManual(file.path, category?.key) }
    }

    /** One document by path. */
    fun byPath(path: String): DocFile? = files.firstOrNull { it.path == path }

    /** Plain text read from [file] (unsealed); "" if none or it can't be opened. */
    fun textOf(file: DocFile): String = TextVault.open(file.row.text).orEmpty()

    /** Files whose name or text holds every word of [q] (text of locked files is not searched). */
    fun search(q: String): List<DocFile> {
        val words = q.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return files.filter { f ->
            val hay = (f.name + " " + f.row.folder + " " + (if (TextVault.isSealed(f.row.text)) "" else f.row.text)).lowercase()
            words.all { hay.contains(it) }
        }
    }

    /** Database row to screen item: the user's own category wins; no category means Other. Non-documents are dropped. */
    private fun toFile(r: DocFileEntity): DocFile? {
        val kind = DocText.kindOf(r.name) ?: return null
        val manual = DocCategory.of(r.manual)
        val cats = if (manual != null) listOf(manual)
        else r.categories.split(',').mapNotNull { DocCategory.of(it) }.ifEmpty { listOf(DocCategory.OTHER) }
        return DocFile(r, kind, cats)
    }

    /** Groups files by category, keeping newest-first order inside each group. */
    private fun group(list: List<DocFile>): Map<DocCategory, List<DocFile>> {
        val out = LinkedHashMap<DocCategory, MutableList<DocFile>>()
        for (f in list) for (c in f.categories) out.getOrPut(c) { ArrayList() } += f
        return out
    }
}
