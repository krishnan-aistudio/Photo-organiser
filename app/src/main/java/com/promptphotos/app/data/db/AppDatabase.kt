/*
  FILE OVERVIEW
  The Room database: DAOs (the SQL queries), the database class with its singleton, and the
  migrations 1->2 (smart organisation), 2->3 (Smart Categories), 3->4 (videos) and 4->5 (picture vectors). There is deliberately no
  destructive fallback: a failed migration must never wipe the user's albums.
*/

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
import com.promptphotos.app.smartcat.data.ImageCategoryEntity
import com.promptphotos.app.smartcat.data.ImageClassificationEntity
import com.promptphotos.app.smartcat.data.ImageOriginAnalysisEntity
import com.promptphotos.app.smartcat.data.ImageProcessingStateEntity
import com.promptphotos.app.smartcat.data.ImageTagEntity
import com.promptphotos.app.smartcat.data.SmartCategoryDao
import com.promptphotos.app.video.data.VideoDao
import com.promptphotos.app.video.data.VideoInfoEntity
import com.promptphotos.app.video.data.VideoPlaybackEntity
import kotlinx.coroutines.flow.Flow

/** Queries on media_item. */
@Dao
interface MediaItemDao {
    /** Every row (loaded once into the Library). */
    @Query("SELECT * FROM media_item")
    fun all(): List<MediaItemEntity>

    /** Number of analysed items. */
    @Query("SELECT COUNT(*) FROM media_item WHERE indexedAt > 0")
    fun indexedCount(): Int

    /** Insert or update rows by primary key. */
    @Upsert
    fun upsert(items: List<MediaItemEntity>)

    /** Call with at most ~500 uris; SQLite limits the number of query parameters. */
    @Query("DELETE FROM media_item WHERE uri IN (:uris)")
    fun deleteChunk(uris: List<String>)

    /** Deletes every row (Clear scan data). */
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

    /** Number of categorised items. */
    @Query("SELECT COUNT(*) FROM media_item WHERE smartVersion > 0")
    fun categorisedCount(): Int
}

/** Queries on media_category. */
@Dao
interface CategoryDao {
    /** Every category row. */
    @Query("SELECT * FROM media_category")
    fun all(): List<MediaCategoryEntity>

    /** Insert or update category rows. */
    @Upsert
    fun upsert(rows: List<MediaCategoryEntity>)

    /** Automatic rows are replaced on each categorisation; the user's own choices are kept. */
    @Query("DELETE FROM media_category WHERE source = 0 AND mediaUri IN (:uris)")
    fun deleteAutoFor(uris: List<String>)

    /** Deletes one item's row for one category. */
    @Query("DELETE FROM media_category WHERE mediaUri = :uri AND categoryKey = :key")
    fun delete(uri: String, key: String)

    /** Deletes all category rows of some items. */
    @Query("DELETE FROM media_category WHERE mediaUri IN (:uris)")
    fun deleteFor(uris: List<String>)

    /** Deletes all automatic rows (keeps manual choices). */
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

    /** How many items each category has (automatic at/above a confidence, or manual). */
    @Query("SELECT categoryKey, COUNT(*) AS n FROM media_category WHERE (source = 0 AND confidence >= :minConfidence) OR source = 1 GROUP BY categoryKey")
    fun counts(minConfidence: Float): List<CategoryCount>
}

/** Result row of [CategoryDao.counts]. */
data class CategoryCount(val categoryKey: String, val n: Int)

/** Queries on doc_info. */
@Dao
interface DocInfoDao {
    /** Every document row. */
    @Query("SELECT * FROM doc_info")
    fun all(): List<DocInfoEntity>

    /** One item's document details. */
    @Query("SELECT * FROM doc_info WHERE mediaUri = :uri")
    fun get(uri: String): DocInfoEntity?

    /** Insert or update document rows. */
    @Upsert
    fun upsert(rows: List<DocInfoEntity>)

    /** Deletes document rows of some items. */
    @Query("DELETE FROM doc_info WHERE mediaUri IN (:uris)")
    fun deleteFor(uris: List<String>)

    /** Keeps corrections the user typed in. */
    @Query("DELETE FROM doc_info WHERE userEdited = 0")
    fun clearAuto()
}

/** Queries on photo_vector. */
@Dao
interface PhotoVectorDao {
    /** Every row (loaded once into the Library). */
    @Query("SELECT * FROM photo_vector")
    fun all(): List<PhotoVectorEntity>

    /** Insert or update rows. */
    @Upsert
    fun upsert(rows: List<PhotoVectorEntity>)

    /** Deletes the rows of some photos. */
    @Query("DELETE FROM photo_vector WHERE mediaUri IN (:uris)")
    fun deleteFor(uris: List<String>)

    /** Deletes every row. */
    @Query("DELETE FROM photo_vector")
    fun clear()
}

/** Queries on view_history and favourite. */
@Dao
interface ActivityDao {
    /** Records that a photo was opened. */
    @Upsert
    suspend fun recordView(v: ViewEntity)

    /** Latest viewed photos, as a live stream. */
    @Query("SELECT * FROM view_history ORDER BY viewedAt DESC LIMIT :limit")
    fun observeViews(limit: Int): Flow<List<ViewEntity>>

    /** Clears the viewed history. */
    @Query("DELETE FROM view_history")
    suspend fun clearViews()

    /** Favourites marked in the app, as a live stream. */
    @Query("SELECT * FROM favourite")
    fun observeFavourites(): Flow<List<FavouriteEntity>>

    /** Marks a favourite. */
    @Upsert
    suspend fun addFavourite(f: FavouriteEntity)

    /** Unmarks a favourite. */
    @Query("DELETE FROM favourite WHERE mediaUri = :uri")
    suspend fun removeFavourite(uri: String)

    /** Removes view history of deleted items. */
    @Query("DELETE FROM view_history WHERE mediaUri IN (:uris)")
    fun deleteViewsFor(uris: List<String>)

    /** Removes favourites of deleted items. */
    @Query("DELETE FROM favourite WHERE mediaUri IN (:uris)")
    fun deleteFavouritesFor(uris: List<String>)
}

/** Light album row for lists. */
data class AlbumSummary(
    val id: Long,
    val name: String,
    val description: String,
    val updatedAt: Long,
)

/** Queries on album and album_media. */
@Dao
interface AlbumDao {
    /** All albums, most recently changed first, as a live stream. */
    @Query("SELECT id, name, description, updatedAt FROM album ORDER BY updatedAt DESC")
    fun observeAlbums(): Flow<List<AlbumSummary>>

    /** All album links, as a live stream. */
    @Query("SELECT * FROM album_media ORDER BY addedAt DESC")
    fun observeLinks(): Flow<List<AlbumMediaEntity>>

    /** One album. */
    @Query("SELECT * FROM album WHERE id = :id")
    suspend fun get(id: Long): AlbumEntity?

    /** Creates an album and returns its id. */
    @Insert
    suspend fun insert(album: AlbumEntity): Long

    /** Renames an album. */
    @Query("UPDATE album SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    /** Marks an album as changed. */
    @Query("UPDATE album SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    /** Deletes an album (its links are removed by the cascade). */
    @Query("DELETE FROM album WHERE id = :id")
    suspend fun delete(id: Long)

    /** Adds items; existing links are ignored. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMedia(links: List<AlbumMediaEntity>)

    /** Removes items from an album (files stay). */
    @Query("DELETE FROM album_media WHERE albumId = :albumId AND mediaUri IN (:uris)")
    suspend fun removeMedia(albumId: Long, uris: List<String>)

    /** Removes deleted files from every album (no schema change; the album itself stays). */
    @Query("DELETE FROM album_media WHERE mediaUri IN (:uris)")
    fun removeMediaEverywhere(uris: List<String>)

    /** URIs in an album. */
    @Query("SELECT mediaUri FROM album_media WHERE albumId = :albumId")
    suspend fun mediaOf(albumId: Long): List<String>
}

/** Queries on scan_history and cleanup_event. */
@Dao
interface HistoryDao {
    /** Starts a scan record and returns its id. */
    @Insert
    fun insertScan(s: ScanHistoryEntity): Long

    /** One scan record. */
    @Query("SELECT * FROM scan_history WHERE id = :id")
    fun scan(id: Long): ScanHistoryEntity?

    /** Updates a scan record. */
    @Upsert
    fun updateScan(s: ScanHistoryEntity)

    /** A scan whose process was killed is still RUNNING; mark it so the UI is honest. */
    @Query("UPDATE scan_history SET status = 'INTERRUPTED' WHERE status = 'RUNNING' AND id != :currentId")
    fun markInterrupted(currentId: Long)

    /** Latest scans, as a live stream. */
    @Query("SELECT * FROM scan_history ORDER BY startTime DESC LIMIT :limit")
    fun observeScans(limit: Int): Flow<List<ScanHistoryEntity>>

    /** Records a deletion. */
    @Insert
    suspend fun insertCleanup(e: CleanupEventEntity): Long

    /** Latest deletions, as a live stream. */
    @Query("SELECT * FROM cleanup_event ORDER BY createdAt DESC LIMIT :limit")
    fun observeCleanups(limit: Int): Flow<List<CleanupEventEntity>>

    /** Clears scan history. */
    @Query("DELETE FROM scan_history")
    fun clearScans()
}

@Database(
    entities = [
        MediaItemEntity::class, AlbumEntity::class, AlbumMediaEntity::class,
        ScanHistoryEntity::class, CleanupEventEntity::class,
        MediaCategoryEntity::class, DocInfoEntity::class, ViewEntity::class, FavouriteEntity::class,
        // version 3: Smart Categories
        ImageCategoryEntity::class, ImageClassificationEntity::class, ImageTagEntity::class,
        ImageOriginAnalysisEntity::class, ImageProcessingStateEntity::class,
        // version 4: videos
        VideoInfoEntity::class, VideoPlaybackEntity::class,
        // version 5: search by description, "More like this"
        PhotoVectorEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
/** The database. Room generates the implementation at build time (KSP). */
abstract class AppDatabase : RoomDatabase() {
    /** media_item queries. */
    abstract fun media(): MediaItemDao
    /** Album queries. */
    abstract fun albums(): AlbumDao
    /** History queries. */
    abstract fun history(): HistoryDao
    /** Category queries. */
    abstract fun categories(): CategoryDao
    /** Document queries. */
    abstract fun docs(): DocInfoDao
    /** Views and favourites queries. */
    abstract fun activity(): ActivityDao
    /** Smart Categories queries (version 3). */
    abstract fun smartCategories(): SmartCategoryDao
    /** Video metadata and playback positions (version 4). */
    abstract fun videos(): VideoDao
    /** What the picture model saw (version 5). */
    abstract fun vectors(): PhotoVectorDao

    /** Singleton holder. */
    companion object {
        @Volatile private var instance: AppDatabase? = null

        /** The one database instance, created on first use (thread-safe). */
        fun get(ctx: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, NAME)
                // v1.x data (JSON files) is imported once by LegacyImport; Room versions migrate below.
                // There is deliberately no destructive fallback: a failed migration must never wipe albums.
                .addMigrations(*Migrations.ALL)
                .build().also { instance = it }
        }

        /** File name of the database in the app's private storage. */
        const val NAME = "photo_organiser.db"
    }
}

/** Schema migrations between database versions. */
object Migrations {
    /**
     * Version 2: smart organisation. Adds quality, screenshot and categorisation columns to
     * media_item, and tables for categories, document details, view history and favourites.
     * Existing rows, albums and history are kept; new columns start empty and the next scan fills them.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        /** Runs the SQL below inside Room's migration transaction. */
        override fun migrate(db: SupportSQLiteDatabase) {
            STATEMENTS_1_2.forEach { db.execSQL(it) }
        }
    }

    /** SQL for 1 -> 2: only adds columns (with defaults) and new tables. */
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

    /**
     * Version 3: Smart Categories. Only adds new tables and indexes; no existing table or column
     * is changed or removed. The categories themselves are seeded by the app on first use.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        /** Runs the SQL below inside Room's migration transaction. */
        override fun migrate(db: SupportSQLiteDatabase) {
            STATEMENTS_2_3.forEach { db.execSQL(it) }
        }
    }

    /** SQL for 2 -> 3: five new tables and their indexes. Matches Room's generated schema 3.json exactly. */
    val STATEMENTS_2_3 = listOf(
        "CREATE TABLE IF NOT EXISTS `image_category` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `categoryKey` TEXT NOT NULL, " +
            "`name` TEXT NOT NULL, `description` TEXT NOT NULL, `icon` TEXT NOT NULL, `parentCategoryId` INTEGER, " +
            "`isSystemCategory` INTEGER NOT NULL, `isEnabled` INTEGER NOT NULL, `keywords` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, " +
            "`createdAt` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_image_category_categoryKey` ON `image_category` (`categoryKey`)",
        "CREATE INDEX IF NOT EXISTS `index_image_category_parentCategoryId` ON `image_category` (`parentCategoryId`)",
        "CREATE TABLE IF NOT EXISTS `image_classification` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `mediaId` TEXT NOT NULL, " +
            "`categoryId` INTEGER NOT NULL, `confidenceScore` REAL NOT NULL, `classificationSource` TEXT NOT NULL, " +
            "`modelVersion` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
            "FOREIGN KEY(`categoryId`) REFERENCES `image_category`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_image_classification_mediaId_categoryId` ON `image_classification` (`mediaId`, `categoryId`)",
        "CREATE INDEX IF NOT EXISTS `index_image_classification_categoryId` ON `image_classification` (`categoryId`)",
        "CREATE TABLE IF NOT EXISTS `image_tag` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `mediaId` TEXT NOT NULL, " +
            "`kind` TEXT NOT NULL, `tag` TEXT NOT NULL, `confidenceScore` REAL NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_image_tag_mediaId_kind_tag` ON `image_tag` (`mediaId`, `kind`, `tag`)",
        "CREATE INDEX IF NOT EXISTS `index_image_tag_tag` ON `image_tag` (`tag`)",
        "CREATE TABLE IF NOT EXISTS `image_origin_analysis` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `mediaId` TEXT NOT NULL, " +
            "`originType` TEXT NOT NULL, `provenanceStatus` TEXT NOT NULL, `confidenceScore` REAL NOT NULL, `analysisVersion` INTEGER NOT NULL, " +
            "`evidence` TEXT NOT NULL, `generator` TEXT, `analysedAt` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_image_origin_analysis_mediaId` ON `image_origin_analysis` (`mediaId`)",
        "CREATE INDEX IF NOT EXISTS `index_image_origin_analysis_provenanceStatus` ON `image_origin_analysis` (`provenanceStatus`)",
        "CREATE TABLE IF NOT EXISTS `image_processing_state` (`mediaId` TEXT NOT NULL, `contentStamp` TEXT NOT NULL, " +
            "`inputStamp` TEXT NOT NULL, `rulesStamp` TEXT NOT NULL, `originVersion` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
            "`attempts` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaId`))",
        "CREATE INDEX IF NOT EXISTS `index_image_processing_state_status` ON `image_processing_state` (`status`)",
    )

    /**
     * Version 4: videos. Only adds two new tables (video metadata, playback positions); no existing
     * table or column is changed or removed.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        /** Runs the SQL below inside Room's migration transaction. */
        override fun migrate(db: SupportSQLiteDatabase) {
            STATEMENTS_3_4.forEach { db.execSQL(it) }
        }
    }

    /** SQL for 3 -> 4. Must match Room's generated schema 4.json exactly. */
    val STATEMENTS_3_4 = listOf(
        "CREATE TABLE IF NOT EXISTS `video_info` (`mediaUri` TEXT NOT NULL, `contentStamp` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, " +
            "`width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `rotation` INTEGER NOT NULL, `bitrate` INTEGER NOT NULL, " +
            "`frameRate` REAL NOT NULL, `hasAudio` INTEGER NOT NULL, `mimeType` TEXT NOT NULL, `frameHashes` TEXT NOT NULL, " +
            "`readable` INTEGER NOT NULL, `error` TEXT, `encoder` TEXT, `analysisVersion` INTEGER NOT NULL, `analysedAt` INTEGER NOT NULL, " +
            "PRIMARY KEY(`mediaUri`))",
        "CREATE TABLE IF NOT EXISTS `video_playback` (`mediaUri` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, " +
            "`durationMs` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))",
    )

    /** Version 5: what the picture model saw in each photo. Only adds one new table; the next scan fills it. */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        /** Runs the SQL below inside Room's migration transaction. */
        override fun migrate(db: SupportSQLiteDatabase) {
            STATEMENTS_4_5.forEach { db.execSQL(it) }
        }
    }

    /** SQL for 4 -> 5. Must match Room's generated schema 5.json exactly. */
    val STATEMENTS_4_5 = listOf(
        "CREATE TABLE IF NOT EXISTS `photo_vector` (`mediaUri` TEXT NOT NULL, `vector` BLOB NOT NULL, PRIMARY KEY(`mediaUri`))",
    )

    /** Every migration, registered with the database builder. */
    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
}
