package com.promptphotos.app.data.db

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
data class MediaItemEntity(
    @PrimaryKey val uri: String,
    val mediaStoreId: Long,
    val displayName: String,
    val mimeType: String,
    /** 0 = image, 1 = video */
    val mediaType: Int,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateTaken: Long,
    val dateModified: Long,
    val durationMs: Long,
    /** SHA-256 of the file bytes, valid while [hashStamp] matches size|dateModified. */
    val contentHash: String? = null,
    val hashStamp: String? = null,
    /** 64-bit difference hash for look-alike detection. */
    val perceptualHash: Long? = null,
    /** Laplacian variance (sharpness estimate). */
    val sharpness: Double? = null,
    /** ML Kit labels, one "label<TAB>confidence" per line. */
    val labels: String = "",
    val ocrText: String = "",
    /** 0 = never analysed. */
    val indexedAt: Long = 0L,
    val algorithmVersion: Int = 0,
)

@Entity(tableName = "album")
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long,
    val updatedAt: Long,
)

/** A reference from an app album to a MediaStore item. Files are never moved or copied. */
@Entity(
    tableName = "album_media",
    primaryKeys = ["albumId", "mediaUri"],
    foreignKeys = [ForeignKey(entity = AlbumEntity::class, parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("mediaUri")],
)
data class AlbumMediaEntity(
    val albumId: Long,
    val mediaUri: String,
    val addedAt: Long,
)

@Entity(tableName = "scan_history", indices = [Index("startTime")])
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "manual", "auto" or "new-media" */
    val scanType: String,
    val startTime: Long,
    val completionTime: Long? = null,
    /** RUNNING, COMPLETED, CANCELLED, INTERRUPTED, FAILED */
    val status: String = "RUNNING",
    val filesScanned: Int = 0,
    val filesHashed: Int = 0,
    val errors: Int = 0,
    val groupsFound: Int = 0,
    val bytesIdentified: Long = 0,
)

@Entity(tableName = "cleanup_event")
data class CleanupEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val requestedCount: Int,
    val deletedCount: Int,
    val failedCount: Int,
    val bytesFreed: Long,
    val toRecycleBin: Boolean,
)
