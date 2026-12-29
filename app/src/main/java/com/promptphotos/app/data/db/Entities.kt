/*
  FILE OVERVIEW
  Room entity classes = the tables of the app's private SQLite database (versions 1-2 tables).
  The Smart Categories tables (version 3) are in smartcat/data/SmartEntities.kt.
*/

package com.promptphotos.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * What the scan learned about one MediaStore item. Holds metadata and fingerprints only,
 * never a copy of the photo. Keyed by the MediaStore content URI.
 */
@Entity(
    tableName = "media_item",
    indices = [Index("mediaStoreId"), Index("sizeBytes"), Index("contentHash"), Index("mediaType")],
)
/** Table media_item: one row per photo/video the scan has seen. */
data class MediaItemEntity(
    /** MediaStore id. */
    @PrimaryKey val uri: String,
    val mediaStoreId: Long,
    /** File name. */
    val displayName: String,
    /** MIME type. */
    val mimeType: String,
    /** 0 = image, 1 = video */
    val mediaType: Int,
    /** File size in bytes. */
    val sizeBytes: Long,
    /** Width in pixels. */
    val width: Int,
    /** Height in pixels. */
    val height: Int,
    /** Date taken (ms). */
    val dateTaken: Long,
    /** MediaStore modified time (s); used to notice edited files. */
    val dateModified: Long,
    /** Video length (ms), 0 for photos. */
    val durationMs: Long,
    /** SHA-256 of the file bytes, valid while [hashStamp] matches size|dateModified. */
    val contentHash: String? = null,
    /** size|dateModified when the hash was computed. */
    val hashStamp: String? = null,
    /** 64-bit difference hash for look-alike detection. */
    val perceptualHash: Long? = null,
    /** Laplacian variance (sharpness estimate). */
    val sharpness: Double? = null,
    /** ML Kit labels, one "label<TAB>confidence" per line. */
    val labels: String = "",
    /** Text read from the picture (OCR). */
    val ocrText: String = "",
    /** 0 = never analysed. */
    val indexedAt: Long = 0L,
    /** Detection.ALGORITHM_VERSION used for the fingerprints. */
    val algorithmVersion: Int = 0,
    // ---- added in database version 2
    /** When MediaStore says the file was added, in ms. */
    @ColumnInfo(defaultValue = "0") val dateAdded: Long = 0L,
    /** Average brightness 0–255 of the analysed thumbnail. */
    val brightness: Double? = null,
    /** Share of nearly black/white pixels (exposure). */
    val clipped: Double? = null,
    /** 0–100 quality estimate (sharpness, exposure, resolution). */
    val qualityScore: Int? = null,
    @ColumnInfo(defaultValue = "0") val isScreenshot: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isDocument: Boolean = false,
    /** Categoriser.VERSION used for the saved categories; 0 = not categorised yet. */
    @ColumnInfo(defaultValue = "0") val smartVersion: Int = 0,
    /** When the larger-size text read ran; 0 = never. */
    @ColumnInfo(defaultValue = "0") val deepTextAt: Long = 0L,
)

/**
 * A category of one item, with the confidence and where it came from
 * (0 = automatic, 1 = added by the user, 2 = removed by the user).
 * Category keys are the fixed `Category.key` values in the code.
 */
@Entity(
    tableName = "media_category",
    primaryKeys = ["mediaUri", "categoryKey"],
    indices = [Index("categoryKey")],
)
/** Table media_category: one row per item and category. */
data class MediaCategoryEntity(
    /** Content URI of the item. */
    val mediaUri: String,
    /** Category.key value. */
    val categoryKey: String,
    /** Confidence 0-1. */
    val confidence: Float,
    /** 0 = automatic, 1 = added by user, 2 = removed by user. */
    val source: Int,
    /** Last change (ms). */
    val updatedAt: Long,
)

/** Details read from a document or screenshot by OCR, and any corrections the user made. */
@Entity(tableName = "doc_info")
data class DocInfoEntity(
    /** DocType key. */
    @PrimaryKey val mediaUri: String,
    val docType: String? = null,
    /** ScreenshotType key. */
    val screenshotType: String? = null,
    /** Shop or organisation. */
    val merchant: String? = null,
    /** Document date (ms, start of day). */
    val docDate: Long? = null,
    /** Total as plain text, e.g. "1249.50". */
    val amount: String? = null,
    /** Currency code. */
    val currency: String? = null,
    /** Invoice/order/booking number. */
    val reference: String? = null,
    /** Last change (ms). */
    @ColumnInfo(defaultValue = "0") val userEdited: Boolean = false,
    val updatedAt: Long,
)

/** What Smart sorting's picture model saw in one photo (PictureVector); kept apart so media_item rows stay small. */
@Entity(tableName = "photo_vector")
data class PhotoVectorEntity(
    /** Content URI of the photo. */
    @PrimaryKey val mediaUri: String,
    /** 512 signed bytes. */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val vector: ByteArray,
)

/** Photos opened in this app, for "Recently viewed". Views in other apps can't be seen. */
@Entity(tableName = "view_history", indices = [Index("viewedAt")])
data class ViewEntity(
    /** When it was opened (ms). */
    @PrimaryKey val mediaUri: String,
    val viewedAt: Long,
)

/** Favourites marked in this app. */
@Entity(tableName = "favourite")
data class FavouriteEntity(
    /** When it was marked (ms). */
    @PrimaryKey val mediaUri: String,
    val addedAt: Long,
)

/** Table album: albums the user created. */
@Entity(tableName = "album")
data class AlbumEntity(
    /** Album name. */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Optional description. */
    val description: String = "",
    /** Created (ms). */
    val createdAt: Long,
    /** Last change (ms), used for ordering. */
    val updatedAt: Long,
)

/** A reference from an app album to a MediaStore item. Files are never moved or copied. */
@Entity(
    tableName = "album_media",
    primaryKeys = ["albumId", "mediaUri"],
    foreignKeys = [ForeignKey(entity = AlbumEntity::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("mediaUri")],
)
/** Table album_media: which items are in which album (deleted with the album). */
data class AlbumMediaEntity(
    /** Album id. */
    val albumId: Long,
    /** Content URI of the item. */
    val mediaUri: String,
    /** When it was added (ms). */
    val addedAt: Long,
)

/** Table scan_history: one row per scan, shown on the Organisation/Insights screens. */
@Entity(tableName = "scan_history", indices = [Index("startTime")])
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "manual", "auto", "new-media" or "pro" (Pro was just turned on) */
    val scanType: String,
    /** Start time (ms). */
    val startTime: Long,
    /** End time (ms), null while running. */
    val completionTime: Long? = null,
    /** RUNNING, COMPLETED, CANCELLED, INTERRUPTED, FAILED */
    val status: String = "RUNNING",
    /** Items analysed or organised. */
    val filesScanned: Int = 0,
    /** Files hashed for copy detection. */
    val filesHashed: Int = 0,
    /** Files that couldn't be read. */
    val errors: Int = 0,
    /** Copy + look-alike groups found. */
    val groupsFound: Int = 0,
    /** Space those groups could free. */
    val bytesIdentified: Long = 0,
)

/** Table cleanup_event: one row per deletion, for the clean-up history. */
@Entity(tableName = "cleanup_event")
data class CleanupEventEntity(
    /** When (ms). */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    /** Files the user asked to delete. */
    val requestedCount: Int,
    /** Files actually removed. */
    val deletedCount: Int,
    /** Files that could not be removed. */
    val failedCount: Int,
    /** Space freed. */
    val bytesFreed: Long,
    /** true = moved to the recycle bin. */
    val toRecycleBin: Boolean,
)
