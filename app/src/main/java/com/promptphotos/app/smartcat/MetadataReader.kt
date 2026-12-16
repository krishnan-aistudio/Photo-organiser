/*
  FILE OVERVIEW
  Smart Categories: reads an image's provenance metadata on the phone. It walks the file's metadata
  blocks with ProvenanceParser and reads EXIF tags with AndroidX ExifInterface. Pixels are never read.
*/

package com.promptphotos.app.smartcat

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.promptphotos.app.domain.MediaItem
import java.io.BufferedInputStream

/**
 * Reads an image's provenance metadata on the phone: the metadata blocks of the file
 * (XMP, C2PA, PNG text — never the pixels) and its EXIF tags. Nothing is sent anywhere.
 */
object MetadataReader {
    /** Null if the file can't be opened (deleted, no access). */
    fun read(ctx: Context, m: MediaItem): Pair<ProvenanceSignals, ExifFacts>? {
        /** The image's content URI. */
        val uri = Uri.parse(m.uri)
        /** Opens files through Android's content resolver (works with scoped storage). */
        val resolver = ctx.contentResolver
        /** 1) Walk the file's metadata blocks (buffered, at most 2 MB read). */
        val signals = try {
            resolver.openInputStream(uri)?.use { ProvenanceParser.parse(BufferedInputStream(it, 32 * 1024)) } ?: return null
        } catch (_: Exception) {
            return null
        }
        /** 2) EXIF facts (camera make/model, software, comments). */
        var exif = ExifFacts()
        /** Extra signals found through ExifInterface (HEIF XMP, settings in EXIF comments). */
        var extra = ProvenanceSignals()
        try {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val e = ExifInterface(pfd.fileDescriptor)
                fun tag(t: String) = e.getAttribute(t)?.trim()?.takeIf { it.isNotEmpty() }?.take(300)
                exif = ExifFacts(
                    make = tag(ExifInterface.TAG_MAKE), model = tag(ExifInterface.TAG_MODEL), software = tag(ExifInterface.TAG_SOFTWARE),
                    dateTimeOriginal = tag(ExifInterface.TAG_DATETIME_ORIGINAL), description = tag(ExifInterface.TAG_IMAGE_DESCRIPTION),
                    userComment = tag(ExifInterface.TAG_USER_COMMENT), artist = tag(ExifInterface.TAG_ARTIST),
                    lensModel = tag(ExifInterface.TAG_LENS_MODEL),
                )
                // HEIF and other formats the parser doesn't walk: ExifInterface hands over their XMP.
                if (signals.sourceTypes.isEmpty() && signals.creatorTool == null) {
                    e.getAttributeBytes(ExifInterface.TAG_XMP)?.let { extra = ProvenanceParser.parseText(String(it, Charsets.UTF_8)) }
                }
                // Some generators write their settings into the EXIF comment.
                ProvenanceParser.embeddedGenerator(emptyMap(), exif.userComment.orEmpty() + "\n" + exif.description.orEmpty())?.let {
                    extra = extra.copy(embeddedGenerator = it)
                }
            }
        } catch (_: Exception) {
            // No readable EXIF: keep what the file walk found.
        }
        return signals.merge(extra) to exif
    }
}
