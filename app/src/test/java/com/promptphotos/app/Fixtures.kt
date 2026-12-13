/*
  FILE OVERVIEW
  Test helpers that build MediaItem and Photo objects for the JVM unit tests (no Android needed).
*/

package com.promptphotos.app

import com.promptphotos.app.domain.IndexInfo
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Photo

/** Small builders for test media. Nothing here touches Android. */
object Fx {
    fun media(
        id: Long, size: Long = 1000, date: Long = 1_700_000_000_000L + id * 1000,
        w: Int = 4000, h: Int = 3000, mime: String = "image/jpeg", path: String = "DCIM/Camera/", name: String = "IMG_$id.jpg",
        duration: Long = 0,
    ) = MediaItem(id, "content://media/external/images/media/$id", name, path, "Camera", date, mime, w, h, size, date / 1000, duration)

    fun photo(m: MediaItem, dhash: Long? = null, sharp: Double? = null, labels: List<String> = emptyList(), text: String = "") =
        Photo(m, if (dhash == null && sharp == null && labels.isEmpty() && text.isEmpty()) null
        else IndexInfo(labels.map { it to 0.9f }, text, 1L, dhash, sharp))
}
