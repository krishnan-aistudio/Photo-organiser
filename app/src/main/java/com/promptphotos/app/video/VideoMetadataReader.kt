/*
  FILE OVERVIEW
  Reads one video's facts on the phone without decoding the whole file: duration, resolution,
  rotation, bit rate, frame rate and audio from Android's MediaMetadataRetriever; three small frame
  fingerprints (64 px frames at 10%, 50% and 90%, the retriever decodes only those frames); and
  provenance from the file's metadata boxes (BmffParser). Corrupted or unsupported files are reported
  as unreadable instead of failing.
*/
package com.promptphotos.app.video

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.smartcat.ExifFacts
import com.promptphotos.app.smartcat.OriginAnalyser
import com.promptphotos.app.smartcat.OriginResult
import com.promptphotos.app.video.data.VideoInfoEntity
import com.promptphotos.app.work.Analyzer
import java.io.BufferedInputStream

object VideoMetadataReader {
    /** Size (px) of the frames used for fingerprints. */
    private const val FRAME_PX = 64

    /** The facts as a database row, plus the video's origin from its metadata. */
    data class Result(val row: VideoInfoEntity, val origin: OriginResult)

    fun read(ctx: Context, m: MediaItem, analysisVersion: Int): Result {
        val uri = Uri.parse(m.uri)
        val now = System.currentTimeMillis()
        var duration = 0L; var w = 0; var h = 0; var rotation = 0; var bitrate = 0L; var fps = 0f; var audio = false
        var mime = m.mime
        val frames = ArrayList<Long>(3)
        var readable = true
        var error: String? = null
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            fun key(k: Int) = r.extractMetadata(k)
            duration = key(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            rotation = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val rw = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rh = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            // Portrait videos are stored landscape with a rotation; report what the viewer sees.
            if (rotation == 90 || rotation == 270) { w = rh; h = rw } else { w = rw; h = rh }
            bitrate = key(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            audio = key(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            mime = key(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: m.mime
            val count = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull() ?: 0L
            fps = key(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
                ?: if (count > 0 && duration > 0) count * 1000f / duration else 0f
            val hasVideo = key(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            if (!hasVideo) {
                readable = false; error = "No video track"
            } else if (duration > 0) {
                // Only three small frames are decoded; the rest of the file is never read into memory.
                for (share in listOf(0.1, 0.5, 0.9)) {
                    val bmp = r.getScaledFrameAtTime((duration * share * 1000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, FRAME_PX, FRAME_PX)
                        ?: continue
                    frames += Analyzer.dHash(bmp)
                    bmp.recycle()
                }
            }
        } catch (e: Exception) {
            readable = false
            error = (e.message ?: e.javaClass.simpleName).take(120)
        } catch (e: OutOfMemoryError) {
            readable = false
            error = "Out of memory"
        } finally {
            try { r.release() } catch (_: Exception) {}
        }

        // Provenance from the file's metadata boxes (never the media data).
        val prov = try {
            ctx.contentResolver.openInputStream(uri)?.use { BmffParser.parse(BufferedInputStream(it, 32 * 1024)) }
        } catch (_: Exception) { null }
        val origin = OriginAnalyser.analyse(
            prov?.signals ?: com.promptphotos.app.smartcat.ProvenanceSignals(), ExifFacts(software = prov?.encoder), m.name, m.relPath + "/" + m.bucket,
        )
        val row = VideoInfoEntity(
            mediaUri = m.uri, contentStamp = m.contentStamp, durationMs = if (duration > 0) duration else m.durationMs,
            width = if (w > 0) w else m.width, height = if (h > 0) h else m.height, rotation = rotation, bitrate = bitrate,
            frameRate = fps, hasAudio = audio, mimeType = mime, frameHashes = frames.joinToString(",") { java.lang.Long.toHexString(it) },
            readable = readable, error = error, encoder = prov?.encoder, analysisVersion = analysisVersion, analysedAt = now,
        )
        return Result(row, origin)
    }
}
