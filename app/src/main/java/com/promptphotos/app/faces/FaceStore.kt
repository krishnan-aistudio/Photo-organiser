/*
  FILE OVERVIEW
  Faces: the store between faces.db and the rest of the app. Saves what the worker finds (sealing
  each embedding), groups new faces into people, and carries out the user's actions: name, hide,
  merge, "not this person", regroup, and turning Faces off (which deletes all face data and keys).
*/

package com.promptphotos.app.faces

import android.content.Context
import com.promptphotos.app.faces.data.FaceDatabase
import com.promptphotos.app.faces.data.FaceEntity
import com.promptphotos.app.faces.data.FaceRef
import com.promptphotos.app.faces.data.FaceScanEntity
import com.promptphotos.app.faces.data.PersonEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the worker found in one photo; [faces] is null if the photo could not be read. */
class FaceResult(val uri: String, val stamp: String, val faces: List<FoundFace>?)

/** A snapshot for the screens: every face (without embeddings) and every person. */
class FaceSnapshot(val faces: List<FaceRef>, val people: List<PersonEntity>, val checked: Set<String>)

/** Faces storage and actions. One instance per process. */
class FaceStore private constructor(private val ctx: Context) {
    /** Settings for Faces. */
    private val prefs = ctx.getSharedPreferences("faces", Context.MODE_PRIVATE)
    /** Bumped after every change so the screens reload. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /** The database (reopened after a delete). */
    private val db get() = FaceDatabase.get(ctx)
    private val dao get() = db.faces()

    /** True once the user turned Faces on. Off by default: face data is only made when asked for. */
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(v) { prefs.edit().putBoolean("enabled", v).apply(); _version.value++ }

    /** Everything the screens need. */
    fun snapshot(): FaceSnapshot = FaceSnapshot(dao.faceRefs(), dao.people(), dao.scans().mapTo(HashSet()) { it.mediaId })

    /** Saved check status per photo. */
    fun scans(): Map<String, FaceScanEntity> = dao.scans().associateBy { it.mediaId }

    /** Forgets photos that are gone from the phone. */
    fun forget(uris: Collection<String>) {
        if (uris.isEmpty()) return
        db.runInTransaction {
            uris.chunked(500).forEach { dao.deleteFacesFor(it); dao.deleteScansFor(it) }
            dao.deleteEmptyPeople()
        }
        _version.value++
    }

    /** Loads every face embedding and the current people, ready to place new faces. */
    fun grouper(): Grouper {
        val vault = FaceVault.get(ctx)
        val rows = dao.embeddings()
        val dim = FaceEngine.DIM
        val clusters = LinkedHashMap<Long, Cluster>()
        val pending = ArrayList<FaceVec>()
        val blocked = HashMap<Long, Set<Long>>()
        for (r in rows) {
            val v = vault.open(r.embedding)?.let { FaceVectors.fromBytes(it) } ?: continue
            if (r.notPeople.isNotBlank()) blocked[r.id] = parseIds(r.notPeople)
            val p = r.personId
            if (p == null) pending += FaceVec(r.id, v) else clusters.getOrPut(p) { Cluster(p, dim) }.add(v)
        }
        return Grouper(clusters.values.toMutableList(), pending, blocked)
    }

    /** Groups faces into people across a worker run, keeping everything in memory between batches. */
    inner class Grouper internal constructor(
        private val clusters: MutableList<Cluster>,
        private val pending: MutableList<FaceVec>,
        private val blocked: MutableMap<Long, Set<Long>>,
    ) {
        /** Places faces that have no person yet (after a regroup or "not this person"). */
        fun placePending() {
            if (pending.isEmpty()) return
            db.runInTransaction { place(pending.toList()) }
            pending.clear()
            _version.value++
        }

        /** Saves one batch of results and places its new faces, in one transaction. */
        fun save(batch: List<FaceResult>) {
            if (batch.isEmpty()) return
            val vault = FaceVault.get(ctx)
            val now = System.currentTimeMillis()
            val old = scans()
            db.runInTransaction {
                // A changed file: its old faces go first.
                batch.map { it.uri }.chunked(500).forEach { dao.deleteFacesFor(it) }
                val rows = ArrayList<FaceEntity>()
                val vecs = ArrayList<FloatArray>()
                for (r in batch) for (f in r.faces.orEmpty()) {
                    rows += FaceEntity(
                        mediaId = r.uri, left = f.left, top = f.top, right = f.right, bottom = f.bottom,
                        embedding = vault.seal(FaceVectors.toBytes(f.embedding)), createdAt = now,
                    )
                    vecs += f.embedding
                }
                val ids = if (rows.isEmpty()) emptyList() else dao.insertFaces(rows)
                place(ids.mapIndexed { i, id -> FaceVec(id, vecs[i]) })
                dao.putScans(batch.map { r ->
                    FaceScanEntity(
                        r.uri, r.stamp, FaceEngine.VERSION, r.faces?.size ?: 0, ok = r.faces != null,
                        attempts = if (r.faces == null) (old[r.uri]?.attempts ?: 0) + 1 else 0, updatedAt = now,
                    )
                })
                dao.deleteEmptyPeople()
            }
            _version.value++
        }

        /** Puts faces with people (new people get a row). Call inside a transaction. */
        private fun place(faces: List<FaceVec>) {
            if (faces.isEmpty()) return
            val now = System.currentTimeMillis()
            val placed = FaceClusterer.assign(clusters, faces, blocked) { dao.insertPerson(PersonEntity(createdAt = now)) }
            for ((face, person) in placed) dao.setPerson(face, person)
        }
    }

    // ---------------------------------------------------------------- the user's actions

    /** Names a person (empty = unnamed). */
    fun rename(personId: Long, name: String) { dao.rename(personId, name.trim().take(60)); _version.value++ }

    /** Hides or shows a person. */
    fun setHidden(personId: Long, hidden: Boolean) { dao.setHidden(personId, hidden); _version.value++ }

    /** Moves every face of [from] into [into]; [into] keeps its name unless it has none. */
    fun merge(from: Long, into: Long) {
        if (from == into) return
        db.runInTransaction {
            val people = dao.people().associateBy { it.id }
            val fromName = people[from]?.name.orEmpty()
            if (people[into]?.name.isNullOrBlank() && fromName.isNotBlank()) dao.rename(into, fromName)
            dao.movePeople(from, into)
            dao.deletePerson(from)
        }
        _version.value++
    }

    /** "Not this person": the faces of [personId] in these photos leave the person and never rejoin it. */
    fun removePhotos(personId: Long, mediaIds: Set<String>) {
        db.runInTransaction {
            for (f in dao.faceRefs()) {
                if (f.personId != personId || f.mediaId !in mediaIds) continue
                val no = parseIds(dao.notPeopleOf(f.id).orEmpty()) + personId
                dao.reject(f.id, no.joinToString(","))
            }
            dao.deleteEmptyPeople()
        }
        _version.value++
    }

    /** Regroup from scratch (names are lost; "not this person" choices are kept). The worker places the faces again. */
    fun ungroupAll() {
        db.runInTransaction { dao.ungroupAll(); dao.deleteAllPeople() }
        _version.value++
    }

    /** Deletes every face, person, check status and the encryption keys. */
    fun deleteAll() {
        FaceDatabase.deleteAll(ctx)
        FaceVault.destroy(ctx)
        _version.value++
    }

    /** Shared instance and helpers. */
    companion object {
        @Volatile private var instance: FaceStore? = null

        /** The one store. */
        fun get(ctx: Context): FaceStore = instance ?: synchronized(this) {
            instance ?: FaceStore(ctx.applicationContext).also { instance = it }
        }

        /** "3,7" → {3, 7}. */
        fun parseIds(s: String): Set<Long> = s.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()
    }
}
