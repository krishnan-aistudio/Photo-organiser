/*
  FILE OVERVIEW
  Room tables added in database version 4 for videos: video_info (metadata read from each video
  without decoding it, frame fingerprints, readable flag) and video_playback (resume position).
  Nothing here changes any older table. The key is the item's MediaStore content URI, like every
  other table in this database.
*/
package com.promptphotos.app.video.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** Table video_info: one row per analysed video. */
@Entity(tableName = "video_info")
data class VideoInfoEntity(
    /** Content URI of the video. */
    @PrimaryKey val mediaUri: String,
    /** size|dateModified when analysed; a different value means the file changed. */
    val contentStamp: String,
    /** Length from the file itself (ms). */
    val durationMs: Long,
    /** Width after rotation (px). */
    val width: Int,
    /** Height after rotation (px). */
    val height: Int,
    /** Rotation stored in the file (0, 90, 180, 270). */
    val rotation: Int,
    /** Average bit rate (bits/s). */
    val bitrate: Long,
    /** Frames per second (0 if unknown). */
    val frameRate: Float,
    /** The file has an audio track. */
    val hasAudio: Boolean,
    /** Container MIME type reported by the file. */
    val mimeType: String,
    /** dHash fingerprints of frames at 10%, 50% and 90%, as hex, comma-separated. */
    val frameHashes: String,
    /** False if Android could not read the file (corrupted or unsupported). */
    val readable: Boolean,
    /** Why it could not be read, if so. */
    val error: String?,
    /** Encoder tag found in the file, if any. */
    val encoder: String?,
    /** VideoWorker.ANALYSIS_VERSION used. */
    val analysisVersion: Int,
    /** When analysed (ms). */
    val analysedAt: Long,
)

/** Table video_playback: where the user stopped watching each video. */
@Entity(tableName = "video_playback")
data class VideoPlaybackEntity(
    /** Content URI of the video. */
    @PrimaryKey val mediaUri: String,
    /** Position to resume from (ms). */
    val positionMs: Long,
    /** Length when last played (ms). */
    val durationMs: Long,
    /** Last change (ms). */
    val updatedAt: Long,
)

/** Queries on the video tables. */
@Dao
interface VideoDao {
    /** Every analysed video (loaded once into memory). */
    @Query("SELECT * FROM video_info")
    fun infos(): List<VideoInfoEntity>

    /** Inserts or updates analysis rows. */
    @Upsert
    fun putInfos(rows: List<VideoInfoEntity>)

    /** Deletes analysis rows of some videos (call with at most ~500 URIs). */
    @Query("DELETE FROM video_info WHERE mediaUri IN (:uris)")
    fun deleteInfos(uris: List<String>)

    /** Deletes every analysis row (privacy: clear scan data). */
    @Query("DELETE FROM video_info")
    fun clearInfos()

    /** The saved position of one video, if any. */
    @Query("SELECT * FROM video_playback WHERE mediaUri = :uri")
    fun playback(uri: String): VideoPlaybackEntity?

    /** Saves a position. */
    @Upsert
    fun putPlayback(row: VideoPlaybackEntity)

    /** Forgets the position of one video (watched to the end). */
    @Query("DELETE FROM video_playback WHERE mediaUri = :uri")
    fun deletePlayback(uri: String)

    /** Deletes positions of some videos (deleted files). */
    @Query("DELETE FROM video_playback WHERE mediaUri IN (:uris)")
    fun deletePlaybacks(uris: List<String>)
}
