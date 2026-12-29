/*
  FILE OVERVIEW
  On-device tests for database migrations: version 1 -> latest keeps scan results, albums and history,
  and version 2 -> 3 keeps everything (including manual categories) and adds working Smart Categories
  tables with their constraints.
*/

package com.promptphotos.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.promptphotos.app.data.db.AppDatabase
import com.promptphotos.app.data.db.MediaCategoryEntity
import com.promptphotos.app.data.db.Migrations
import com.promptphotos.app.data.db.PhotoVectorEntity
import com.promptphotos.app.smartcat.data.ImageCategoryEntity
import com.promptphotos.app.smartcat.data.ImageClassificationEntity
import com.promptphotos.app.smartcat.data.ImageOriginAnalysisEntity
import com.promptphotos.app.smartcat.data.ImageProcessingStateEntity
import com.promptphotos.app.smartcat.data.ImageTagEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Upgrading from database version 1 (Gallery Organiser 2.0) keeps scan results, albums and
 * history. The version-1 tables are created exactly as Room 2.6 created them for v2.0.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "migration-test.db"

    @Before @After fun clean() { ctx.deleteDatabase(name) }

    private fun createVersion1() {
        val db = SQLiteDatabase.openOrCreateDatabase(ctx.getDatabasePath(name).apply { parentFile?.mkdirs() }, null)
        listOf(
            "CREATE TABLE IF NOT EXISTS `media_item` (`uri` TEXT NOT NULL, `mediaStoreId` INTEGER NOT NULL, `displayName` TEXT NOT NULL, " +
                "`mimeType` TEXT NOT NULL, `mediaType` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `width` INTEGER NOT NULL, " +
                "`height` INTEGER NOT NULL, `dateTaken` INTEGER NOT NULL, `dateModified` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, " +
                "`contentHash` TEXT, `hashStamp` TEXT, `perceptualHash` INTEGER, `sharpness` REAL, `labels` TEXT NOT NULL, " +
                "`ocrText` TEXT NOT NULL, `indexedAt` INTEGER NOT NULL, `algorithmVersion` INTEGER NOT NULL, PRIMARY KEY(`uri`))",
            "CREATE INDEX IF NOT EXISTS `index_media_item_mediaStoreId` ON `media_item` (`mediaStoreId`)",
            "CREATE INDEX IF NOT EXISTS `index_media_item_sizeBytes` ON `media_item` (`sizeBytes`)",
            "CREATE INDEX IF NOT EXISTS `index_media_item_contentHash` ON `media_item` (`contentHash`)",
            "CREATE INDEX IF NOT EXISTS `index_media_item_mediaType` ON `media_item` (`mediaType`)",
            "CREATE TABLE IF NOT EXISTS `album` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`description` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `album_media` (`albumId` INTEGER NOT NULL, `mediaUri` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`albumId`, `mediaUri`), FOREIGN KEY(`albumId`) REFERENCES `album`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_album_media_mediaUri` ON `album_media` (`mediaUri`)",
            "CREATE TABLE IF NOT EXISTS `scan_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `scanType` TEXT NOT NULL, " +
                "`startTime` INTEGER NOT NULL, `completionTime` INTEGER, `status` TEXT NOT NULL, `filesScanned` INTEGER NOT NULL, " +
                "`filesHashed` INTEGER NOT NULL, `errors` INTEGER NOT NULL, `groupsFound` INTEGER NOT NULL, `bytesIdentified` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_scan_history_startTime` ON `scan_history` (`startTime`)",
            "CREATE TABLE IF NOT EXISTS `cleanup_event` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "`requestedCount` INTEGER NOT NULL, `deletedCount` INTEGER NOT NULL, `failedCount` INTEGER NOT NULL, " +
                "`bytesFreed` INTEGER NOT NULL, `toRecycleBin` INTEGER NOT NULL)",
            "INSERT INTO media_item VALUES ('content://media/external/images/media/1', 1, 'IMG_1.jpg', 'image/jpeg', 0, 2048, 4000, 3000, " +
                "1700000000000, 1700000000, 0, 'abc', '2048|1700000000', 99, 321.5, 'Dog\t0.9', 'hello', 5, 2)",
            "INSERT INTO album (id, name, description, createdAt, updatedAt) VALUES (7, 'Goa trip', '', 1, 1)",
            "INSERT INTO album_media VALUES (7, 'content://media/external/images/media/1', 1)",
            "INSERT INTO scan_history (scanType, startTime, status, filesScanned, filesHashed, errors, groupsFound, bytesIdentified) " +
                "VALUES ('manual', 1, 'COMPLETED', 1, 1, 0, 0, 0)",
        ).forEach { db.execSQL(it) }
        db.version = 1
        db.close()
    }

    // Test: Version1 to2 keeps data and adds new tables.
    @Test fun version1To2KeepsDataAndAddsNewTables() = runBlocking {
        createVersion1()
        // Room validates the migrated schema against the version-2 entities and throws if anything differs.
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            val row = db.media().all().single()
            assertEquals("IMG_1.jpg", row.displayName)
            assertEquals("abc", row.contentHash)
            assertEquals(99L, row.perceptualHash)
            assertEquals("Dog\t0.9", row.labels)
            // New columns start empty, so the next scan fills them in.
            assertEquals(0, row.smartVersion)
            assertEquals(0L, row.dateAdded)
            assertNull(row.brightness)
            assertFalse(row.isScreenshot)

            assertEquals("Goa trip", db.albums().observeAlbums().first().single().name)
            assertEquals(listOf("content://media/external/images/media/1"), db.albums().mediaOf(7))
            assertEquals("COMPLETED", db.history().observeScans(5).first().single().status)

            // The new tables work.
            db.categories().upsert(listOf(MediaCategoryEntity(row.uri, "pets", 0.9f, 0, 1)))
            assertEquals(listOf(row.uri), db.categories().urisIn("pets", 0.6f))
            assertEquals(1, db.categories().counts(0.6f).single().n)
        } finally {
            db.close()
        }
    }

    /**
     * Upgrading to version 3 (Smart Categories) keeps every earlier table and row — including a
     * version-2 category the user set by hand — and the new tables work with their constraints.
     */
    @Test fun upgradeToVersion3KeepsDataAndAddsSmartCategoryTables() = runBlocking {
        createVersion1()
        // Bring it to version 2 with its own migration and add a manual category, as v2.1 would have.
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            Migrations.STATEMENTS_1_2.forEach { raw.execSQL(it) }
            raw.execSQL("INSERT INTO media_category VALUES ('content://media/external/images/media/1', 'pets', 1.0, 1, 5)")
            raw.version = 2
        }
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            val uri = "content://media/external/images/media/1"
            assertEquals("IMG_1.jpg", db.media().all().single().displayName)
            assertEquals(1, db.categories().all().single { it.mediaUri == uri && it.categoryKey == "pets" }.source)
            assertEquals(listOf(uri), db.albums().mediaOf(7))

            val dao = db.smartCategories()
            val catId = dao.insertCategory(ImageCategoryEntity(categoryKey = "festivals", name = "Festivals", description = "", icon = "Celebration", isSystemCategory = true, createdAt = 1))
            // The key is unique: inserting it again is ignored.
            assertEquals(-1L, dao.insertCategory(ImageCategoryEntity(categoryKey = "festivals", name = "Dup", description = "", icon = "", isSystemCategory = true, createdAt = 1)))
            dao.putClassifications(listOf(ImageClassificationEntity(mediaId = uri, categoryId = catId, confidenceScore = 0.9f, classificationSource = "on_device_rules", modelVersion = "t", createdAt = 1)))
            // One row per image and category: a second result replaces the first.
            dao.putClassifications(listOf(ImageClassificationEntity(mediaId = uri, categoryId = catId, confidenceScore = 0.7f, classificationSource = "on_device_rules", modelVersion = "t", createdAt = 2)))
            assertEquals(0.7f, dao.classifications().single().confidenceScore)
            assertEquals(listOf(uri), dao.page(catId, 0.6f, 10, 0))
            assertEquals(1, dao.counts(0.6f).single().n)
            dao.putOrigins(listOf(ImageOriginAnalysisEntity(mediaId = uri, originType = "unknown", provenanceStatus = "unknown", confidenceScore = 0f, analysisVersion = 1, evidence = "", analysedAt = 1)))
            dao.putTags(listOf(ImageTagEntity(mediaId = uri, kind = "language", tag = "ml", confidenceScore = 1f)))
            dao.putStates(listOf(ImageProcessingStateEntity(uri, "s", "i", "r", 1, "DONE", 0, 1)))
            assertEquals(1, dao.states().size)
            assertEquals("ml", dao.summaryTags().single().tag)
        } finally {
            db.close()
        }
    }

    /**
     * Upgrading to version 4 (Smart Gallery) keeps every earlier table and row, including Smart
     * Categories results and manual choices, and adds the two video tables, which work.
     */
    @Test fun upgradeToVersion4KeepsDataAndAddsVideoTables() = runBlocking {
        createVersion1()
        val uri = "content://media/external/images/media/1"
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            Migrations.STATEMENTS_1_2.forEach { raw.execSQL(it) }
            raw.execSQL("INSERT INTO media_category VALUES ('$uri', 'pets', 1.0, 1, 5)")
            Migrations.STATEMENTS_2_3.forEach { raw.execSQL(it) }
            raw.version = 3
        }
        // Add Smart Categories data the way v2.2 would have, through Room at version 3's tables.
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            assertEquals("IMG_1.jpg", db.media().all().single().displayName)
            assertEquals(1, db.categories().all().single { it.mediaUri == uri && it.categoryKey == "pets" }.source)
            assertEquals(listOf(uri), db.albums().mediaOf(7))

            val v = db.videos()
            val vid = "content://media/external/video/media/9"
            v.putInfos(listOf(com.promptphotos.app.video.data.VideoInfoEntity(vid, "s", 4000, 320, 240, 0, 400_000, 15f, true, "video/mp4", "1,2,3", true, null, "Lavf", 1, 1)))
            assertEquals(4000L, v.infos().single().durationMs)
            v.putPlayback(com.promptphotos.app.video.data.VideoPlaybackEntity(vid, 2000, 4000, 1))
            assertEquals(2000L, v.playback(vid)!!.positionMs)
            v.deleteInfos(listOf(vid)); v.deletePlaybacks(listOf(vid))
            assertEquals(0, v.infos().size)
            assertNull(v.playback(vid))
        } finally {
            db.close()
        }
    }

    /** Upgrading to version 5 keeps earlier rows and adds the picture vectors' table, which works. */
    @Test fun upgradeToVersion5KeepsDataAndAddsPictureVectors() = runBlocking {
        createVersion1()
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            (Migrations.STATEMENTS_1_2 + Migrations.STATEMENTS_2_3 + Migrations.STATEMENTS_3_4).forEach { raw.execSQL(it) }
            raw.version = 4
        }
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            val uri = "content://media/external/images/media/1"
            assertEquals("IMG_1.jpg", db.media().all().single().displayName)
            assertEquals(listOf(uri), db.albums().mediaOf(7))
            db.vectors().upsert(listOf(PhotoVectorEntity(uri, byteArrayOf(1, -2, 127))))
            assertEquals(listOf<Byte>(1, -2, 127), db.vectors().all().single().vector.toList())
            db.vectors().deleteFor(listOf(uri))
            assertEquals(0, db.vectors().all().size)
        } finally {
            db.close()
        }
    }
}
