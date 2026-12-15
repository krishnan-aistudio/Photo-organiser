/*
  FILE OVERVIEW
  Faces: a separate small Room database (faces.db) for detected faces, the people they are grouped
  into, and which photos were already checked. Kept apart from the main database so turning Faces
  off deletes every trace of face data by deleting one file, and the main schema is untouched.
*/

package com.promptphotos.app.faces.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert

/** One detected face. The box is in 0..1 of the photo's width and height. */
@Entity(tableName = "face", indices = [Index("mediaId"), Index("personId")])
data class FaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Photo content URI. */
    val mediaId: String,
    /** Face box, as a share of the photo's width/height. */
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** Face embedding, encrypted with the app's Keystore-protected key (see FaceVault). */
    val embedding: ByteArray,
    /** Person the face belongs to; null until grouped. */
    val personId: Long? = null,
    /** Comma-separated person ids the user said this face is not. */
    val notPeople: String = "",
    /** When found (ms). */
    val createdAt: Long,
)

/** A person: a group of faces. */
@Entity(tableName = "person")
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Name the user gave; empty = unnamed. */
    val name: String = "",
    /** Hidden by the user. */
    val hidden: Boolean = false,
    /** Created (ms). */
    val createdAt: Long,
)

/** Which photos were checked for faces, so work resumes and each photo is read once. */
@Entity(tableName = "face_scan")
data class FaceScanEntity(
    @PrimaryKey val mediaId: String,
    /** size|dateModified of the file when checked. */
    val contentStamp: String,
    /** FaceEngine.VERSION when checked. */
    val version: Int,
    /** Usable faces found. */
    val faces: Int,
    /** False if the photo could not be read. */
    val ok: Boolean,
    /** Failed attempts. */
    val attempts: Int,
    /** Last change (ms). */
    val updatedAt: Long,
)

/** Light face row for the screens (no embedding). */
data class FaceRef(val id: Long, val mediaId: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val personId: Long?)

/** Embedding row for grouping. */
data class FaceEmbedding(val id: Long, val embedding: ByteArray, val personId: Long?, val notPeople: String)

/** Every Faces query. */
@Dao
interface FaceDao {
    @Query("SELECT id, mediaId, `left`, top, `right`, bottom, personId FROM face")
    fun faceRefs(): List<FaceRef>

    @Query("SELECT id, embedding, personId, notPeople FROM face")
    fun embeddings(): List<FaceEmbedding>

    @Insert
    fun insertFaces(rows: List<FaceEntity>): List<Long>

    @Query("UPDATE face SET personId = :personId WHERE id = :faceId")
    fun setPerson(faceId: Long, personId: Long?)

    @Query("UPDATE face SET personId = :to WHERE personId = :from")
    fun movePeople(from: Long, to: Long)

    @Query("UPDATE face SET personId = NULL, notPeople = :notPeople WHERE id = :faceId")
    fun reject(faceId: Long, notPeople: String)

    @Query("SELECT notPeople FROM face WHERE id = :faceId")
    fun notPeopleOf(faceId: Long): String?

    /** Call with at most ~500 ids. */
    @Query("DELETE FROM face WHERE mediaId IN (:mediaIds)")
    fun deleteFacesFor(mediaIds: List<String>)

    @Query("SELECT * FROM person")
    fun people(): List<PersonEntity>

    @Insert
    fun insertPerson(p: PersonEntity): Long

    @Query("UPDATE person SET name = :name WHERE id = :id")
    fun rename(id: Long, name: String)

    @Query("UPDATE person SET hidden = :hidden WHERE id = :id")
    fun setHidden(id: Long, hidden: Boolean)

    @Query("DELETE FROM person WHERE id = :id")
    fun deletePerson(id: Long)

    /** People with no faces left. */
    @Query("DELETE FROM person WHERE id NOT IN (SELECT DISTINCT personId FROM face WHERE personId IS NOT NULL)")
    fun deleteEmptyPeople()

    @Query("SELECT * FROM face_scan")
    fun scans(): List<FaceScanEntity>

    @Upsert
    fun putScans(rows: List<FaceScanEntity>)

    /** Call with at most ~500 ids. */
    @Query("DELETE FROM face_scan WHERE mediaId IN (:mediaIds)")
    fun deleteScansFor(mediaIds: List<String>)

    /** Regroup: every face loses its person (the user's "not this person" choices are kept). */
    @Query("UPDATE face SET personId = NULL")
    fun ungroupAll()

    @Query("DELETE FROM person")
    fun deleteAllPeople()
}

/** The Faces database. Version 1; it has its own file, so the main database's migrations are untouched. */
@Database(entities = [FaceEntity::class, PersonEntity::class, FaceScanEntity::class], version = 1, exportSchema = false)
abstract class FaceDatabase : RoomDatabase() {
    /** All queries. */
    abstract fun faces(): FaceDao

    /** Singleton holder. */
    companion object {
        /** File name in the app's private storage. */
        const val NAME = "faces.db"
        @Volatile private var instance: FaceDatabase? = null

        /** The one instance, created on first use. */
        fun get(ctx: Context): FaceDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, FaceDatabase::class.java, NAME)
                // Face data can always be found again from the photos, so a future schema change may start fresh.
                .fallbackToDestructiveMigration()
                .build().also { instance = it }
        }

        /** Closes and deletes the database file (Turn off Faces / Clear scan data). */
        fun deleteAll(ctx: Context) = synchronized(this) {
            instance?.close()
            instance = null
            ctx.applicationContext.deleteDatabase(NAME)
        }
    }
}
