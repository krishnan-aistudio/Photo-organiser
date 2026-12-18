/*
  FILE OVERVIEW
  Document Organiser storage: its own small Room database (documents.db), kept apart from the photo
  index so the two scans never touch each other's data. One row per document file: where it is, its
  size and date, the text read from it (sealed for ID and Medical files), its categories and the
  user's own category choice. Files themselves are never copied or moved.
*/

package com.promptphotos.app.docs.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One document file found on the phone. */
@Entity(tableName = "doc_file")
data class DocFileEntity(
    /** Absolute file path (Android 10) or picked content:// document uri; the key. */
    @PrimaryKey val path: String,
    /** File name with extension. */
    val name: String,
    /** Folder relative to the phone's storage, e.g. "Download/Bank". */
    val folder: String,
    /** Size in bytes. */
    val size: Long,
    /** Last changed, ms since 1970. */
    val modified: Long,
    /** Text read from the file (first pages); TextVault-sealed for locked categories. Empty if unreadable. */
    val text: String = "",
    /** DocReader version that read [text]; 0 = not read yet. */
    val readVersion: Int = 0,
    /** Category keys, comma separated, from the rules. */
    val categories: String = "",
    /** "Why this category?" lines. */
    val reasons: String = "",
    /** DocClassifier version that sorted it; 0 = not sorted yet. */
    val rulesVersion: Int = 0,
    /** Category key the user picked; wins over the rules. Null = none. */
    val manual: String? = null,
)

/** Queries on doc_file. */
@Dao
interface DocFileDao {
    /** Every document, newest first, updated live. */
    @Query("SELECT * FROM doc_file ORDER BY modified DESC")
    fun observeAll(): Flow<List<DocFileEntity>>

    /** Every document (for the scan). */
    @Query("SELECT * FROM doc_file")
    fun all(): List<DocFileEntity>

    /** One document. */
    @Query("SELECT * FROM doc_file WHERE path = :path")
    fun get(path: String): DocFileEntity?

    /** Insert or update rows. */
    @Upsert
    fun upsert(rows: List<DocFileEntity>)

    /** Forgets files deleted or moved away. */
    @Query("DELETE FROM doc_file WHERE path IN (:paths)")
    fun delete(paths: List<String>)

    /** Forgets every file whose path starts with [prefix] (a removed folder) or equals it (a removed file). */
    @Query("DELETE FROM doc_file WHERE path = :prefix OR substr(path, 1, length(:prefix) + 10) = :prefix || '/document/'")
    fun deleteUnder(prefix: String)

    /** Sets or clears the user's category for a file. */
    @Query("UPDATE doc_file SET manual = :key WHERE path = :path")
    fun setManual(path: String, key: String?)

    /** Forgets everything (Redo). The user's own category choices are kept by path. */
    @Query("UPDATE doc_file SET readVersion = 0, rulesVersion = 0")
    fun resetAll()
}

/** The documents.db Room database (one table, doc_file). */
@Database(entities = [DocFileEntity::class], version = 1, exportSchema = false)
abstract class DocDatabase : RoomDatabase() {
    /** The doc_file queries. */
    abstract fun files(): DocFileDao

    companion object {
        /** Database file name in the app's private storage. */
        private const val NAME = "documents.db"
        /** The one open database, made on first use. */
        @Volatile private var instance: DocDatabase? = null

        /** The shared database. The index can be rebuilt from the files, so a schema change may start fresh. */
        fun get(ctx: Context): DocDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, DocDatabase::class.java, NAME)
                .fallbackToDestructiveMigration()
                .build().also { instance = it }
        }
    }
}
