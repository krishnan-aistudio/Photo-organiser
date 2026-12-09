package com.promptphotos.app.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaItemDao {
    @Query("SELECT * FROM media_item")
    fun all(): List<MediaItemEntity>

    @Query("SELECT COUNT(*) FROM media_item WHERE indexedAt > 0")
    fun indexedCount(): Int

    @Upsert
    fun upsert(items: List<MediaItemEntity>)

    /** Call with at most ~500 uris; SQLite limits the number of query parameters. */
    @Query("DELETE FROM media_item WHERE uri IN (:uris)")
    fun deleteChunk(uris: List<String>)

    @Query("DELETE FROM media_item")
    fun clear()

    /**
     * Privacy control: forgets labels, text and categories but keeps copy fingerprints,
     * so the next scan reads them again only if the user asks for it.
     */
    @Query("UPDATE media_item SET labels = '', ocrText = '', indexedAt = 0, smartVersion = 0, deepTextAt = 0, isDocument = 0")
    fun clearDerived()

    /** Makes the next scan re-sort every item (no image is read for this). */
    @Query("UPDATE media_item SET smartVersion = 0")
    fun resetCategories()

    @Query("SELECT COUNT(*) FROM media_item WHERE smartVersion > 0")
    fun categorisedCount(): Int
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM media_category")
    fun all(): List<MediaCategoryEntity>

    @Upsert
    fun upsert(rows: List<MediaCategoryEntity>)

    /** Automatic rows are replaced on each categorisation; the user's own choices are kept. */
    @Query("DELETE FROM media_category WHERE source = 0 AND mediaUri IN (:uris)")
    fun deleteAutoFor(uris: List<String>)

    @Query("DELETE FROM media_category WHERE mediaUri = :uri AND categoryKey = :key")
    fun delete(uri: String, key: String)

    @Query("DELETE FROM media_category WHERE mediaUri IN (:uris)")
    fun deleteFor(uris: List<String>)

    @Query("DELETE FROM media_category WHERE source = 0")
    fun clearAuto()

    /** The items in one category at or above a confidence, newest first. Used for album queries and tests. */
    @Query(
        """SELECT c.mediaUri FROM media_category c JOIN media_item m ON m.uri = c.mediaUri
           WHERE c.categoryKey = :key AND ((c.source = 0 AND c.confidence >= :minConfidence) OR c.source = 1)
           AND NOT EXISTS (SELECT 1 FROM media_category r WHERE r.mediaUri = c.mediaUri AND r.categoryKey = c.categoryKey AND r.source = 2)
           ORDER BY m.dateTaken DESC"""
    )
    fun urisIn(key: String, minConfidence: Float): List<String>

    @Query("SELECT categoryKey, COUNT(*) AS n FROM media_category WHERE (source = 0 AND confidence >= :minConfidence) OR source = 1 GROUP BY categoryKey")
    fun counts(minConfidence: Float): List<CategoryCount>
}

data class CategoryCount(val categoryKey: String, val n: Int)

@Dao
interface DocInfoDao {
    @Query("SELECT * FROM doc_info")
    fun all(): List<DocInfoEntity>

    @Query("SELECT * FROM doc_info WHERE mediaUri = :uri")
    fun get(uri: String): DocInfoEntity?

    @Upsert
    fun upsert(rows: List<DocInfoEntity>)

    @Query("DELETE FROM doc_info WHERE mediaUri IN (:uris)")
    fun deleteFor(uris: List<String>)

    /** Keeps corrections the user typed in. */
    @Query("DELETE FROM doc_info WHERE userEdited = 0")
    fun clearAuto()
}

@Dao
interface ActivityDao {
    @Upsert
    suspend fun recordView(v: ViewEntity)

    @Query("SELECT * FROM view_history ORDER BY viewedAt DESC LIMIT :limit")
    fun observeViews(limit: Int): Flow<List<ViewEntity>>

    @Query("DELETE FROM view_history")
    suspend fun clearViews()

    @Query("SELECT * FROM favourite")
    fun observeFavourites(): Flow<List<FavouriteEntity>>

    @Upsert
    suspend fun addFavourite(f: FavouriteEntity)

    @Query("DELETE FROM favourite WHERE mediaUri = :uri")
    suspend fun removeFavourite(uri: String)

    @Query("DELETE FROM view_history WHERE mediaUri IN (:uris)")
    fun deleteViewsFor(uris: List<String>)

    @Query("DELETE FROM favourite WHERE mediaUri IN (:uris)")
    fun deleteFavouritesFor(uris: List<String>)
}

data class AlbumSummary(
    val id: Long,
    val name: String,
    val description: String,
    val updatedAt: Long,
)

@Dao
interface AlbumDao {
    @Query("SELECT id, name, description, updatedAt FROM album ORDER BY updatedAt DESC")
    fun observeAlbums(): Flow<List<AlbumSummary>>

    @Query("SELECT * FROM album_media ORDER BY addedAt DESC")
    fun observeLinks(): Flow<List<AlbumMediaEntity>>

    @Query("SELECT * FROM album WHERE id = :id")
    suspend fun get(id: Long): AlbumEntity?

    @Insert
    suspend fun insert(album: AlbumEntity): Long

    @Query("UPDATE album SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE album SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("DELETE FROM album WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMedia(links: List<AlbumMediaEntity>)

    @Query("DELETE FROM album_media WHERE albumId = :albumId AND mediaUri IN (:uris)")
    suspend fun removeMedia(albumId: Long, uris: List<String>)

    @Query("SELECT mediaUri FROM album_media WHERE albumId = :albumId")
    suspend fun mediaOf(albumId: Long): List<String>
}

@Dao
interface HistoryDao {
    @Insert
    fun insertScan(s: ScanHistoryEntity): Long

    @Query("SELECT * FROM scan_history WHERE id = :id")
    fun scan(id: Long): ScanHistoryEntity?

    @Upsert
    fun updateScan(s: ScanHistoryEntity)

    /** A scan whose process was killed is still RUNNING; mark it so the UI is honest. */
    @Query("UPDATE scan_history SET status = 'INTERRUPTED' WHERE status = 'RUNNING' AND id != :currentId")
    fun markInterrupted(currentId: Long)

    @Query("SELECT * FROM scan_history ORDER BY startTime DESC LIMIT :limit")
    fun observeScans(limit: Int): Flow<List<ScanHistoryEntity>>

    @Insert
    suspend fun insertCleanup(e: CleanupEventEntity): Long

    @Query("SELECT * FROM cleanup_event ORDER BY createdAt DESC LIMIT :limit")
    fun observeCleanups(limit: Int): Flow<List<CleanupEventEntity>>

    @Query("DELETE FROM scan_history")
    fun clearScans()
}

@Database(
    entities = [
        MediaItemEntity::class, AlbumEntity::class, AlbumMediaEntity::class,
        ScanHistoryEntity::class, CleanupEventEntity::class,
        MediaCategoryEntity::class, DocInfoEntity::class, ViewEntity::class, FavouriteEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun media(): MediaItemDao
    abstract fun albums(): AlbumDao
    abstract fun history(): HistoryDao
    abstract fun categories(): CategoryDao
    abstract fun docs(): DocInfoDao
    abstract fun activity(): ActivityDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(ctx: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, NAME)
                // v1.x data (JSON files) is imported once by LegacyImport; Room versions migrate below.
                // There is deliberately no destructive fallback: a failed migration must never wipe albums.
                .addMigrations(*Migrations.ALL)
                .build().also { instance = it }
        }

        const val NAME = "photo_organiser.db"
    }
}

object Migrations {
    /**
     * Version 2: smart organisation. Adds quality, screenshot and categorisation columns to
     * media_item, and tables for categories, document details, view history and favourites.
     * Existing rows, albums and history are kept; new columns start empty and the next scan fills them.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            STATEMENTS_1_2.forEach { db.execSQL(it) }
        }
    }

    val STATEMENTS_1_2 = listOf(
        "ALTER TABLE `media_item` ADD COLUMN `dateAdded` INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE `media_item` ADD COLUMN `brightness` REAL",
        "ALTER TABLE `media_item` ADD COLUMN `clipped` REAL",
        "ALTER TABLE `media_item` ADD COLUMN `qualityScore` INTEGER",
        "ALTER TABLE `media_item` ADD COLUMN `isScreenshot` INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE `media_item` ADD COLUMN `isDocument` INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE `media_item` ADD COLUMN `smartVersion` INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE `media_item` ADD COLUMN `deepTextAt` INTEGER NOT NULL DEFAULT 0",
        "CREATE TABLE IF NOT EXISTS `media_category` (`mediaUri` TEXT NOT NULL, `categoryKey` TEXT NOT NULL, " +
            "`confidence` REAL NOT NULL, `source` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`, `categoryKey`))",
        "CREATE INDEX IF NOT EXISTS `index_media_category_categoryKey` ON `media_category` (`categoryKey`)",
        "CREATE TABLE IF NOT EXISTS `doc_info` (`mediaUri` TEXT NOT NULL, `docType` TEXT, `screenshotType` TEXT, `merchant` TEXT, " +
            "`docDate` INTEGER, `amount` TEXT, `currency` TEXT, `reference` TEXT, `userEdited` INTEGER NOT NULL DEFAULT 0, " +
            "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))",
        "CREATE TABLE IF NOT EXISTS `view_history` (`mediaUri` TEXT NOT NULL, `viewedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))",
        "CREATE INDEX IF NOT EXISTS `index_view_history_viewedAt` ON `view_history` (`viewedAt`)",
        "CREATE TABLE IF NOT EXISTS `favourite` (`mediaUri` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))",
    )

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
