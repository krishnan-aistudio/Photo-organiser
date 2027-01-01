/*
  FILE OVERVIEW
  Keeps the scan from using battery for nothing: what an automatic scan may work on, and whether the
  app is on the screen (progress and screens are refreshed less, or not at all, while nobody looks).
*/

package com.promptphotos.app.work

import com.promptphotos.app.data.Library
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.domain.IndexPolicy
import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.Scope
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the app is on the screen: true or false, or null while no screen was opened in this process. */
object AppOnScreen {
    val state = MutableStateFlow<Boolean?>(null)
}

/** Rules for scans the user didn't ask for (a new photo, or opening the app). */
object ScanSaver {
    /** More unreadable files than this means something else is wrong, so they aren't remembered. */
    const val MAX_UNREADABLE = 500

    /** Up to this many photos one worker does the job: opening the models a second time costs more than it saves. */
    const val SMALL_SCAN = 12

    /** How a file that couldn't be read is remembered; a changed file is tried again. */
    fun key(m: MediaItem) = m.uri + "|" + m.contentStamp

    /** The items a new-photo scan may work on: not ones left when the user pressed Stop, nor files that can't be read. */
    fun automatic(items: List<MediaItem>, prefs: Prefs): List<MediaItem> {
        val stoppedAt = prefs.scanStoppedAt
        val unreadable = prefs.unreadable
        return items.filter { IndexPolicy.sinceStop(it, stoppedAt) && key(it) !in unreadable }
    }

    /** True if an automatic scan has a new or changed item to look at, in the chosen folders. */
    fun hasNew(all: List<MediaItem>, lib: Library, prefs: Prefs): Boolean =
        automatic(Scope.filter(all, prefs.allFolders, prefs.folders, prefs.includeVideos), prefs).any { lib.needsIndex(it) }

    /** Remembers the files this scan couldn't read; a full scan tried them all, so it replaces the list. */
    fun remember(prefs: Prefs, failed: Set<String>, fullScan: Boolean) {
        val all = if (fullScan) failed else prefs.unreadable + failed
        val kept = if (all.size > MAX_UNREADABLE) emptySet() else all
        if (kept != prefs.unreadable) prefs.unreadable = kept
    }
}
