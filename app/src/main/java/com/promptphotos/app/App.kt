/*
  FILE OVERVIEW
  The Application class: created by Android once per app process, before any screen.
  It settles whether Smart sorting is on, arms the "new photo" watcher and configures Coil, the image loader used for every thumbnail.
*/

package com.promptphotos.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.work.ScanScheduler
import com.promptphotos.app.work.VisualSorter
import kotlin.concurrent.thread

/**
 * App-wide setup. Android creates this object first because AndroidManifest.xml names it (android:name=".App").
 * It also implements ImageLoaderFactory, so Coil asks it how thumbnails should be loaded and cached.
 */
class App : Application(), ImageLoaderFactory {
    /** Runs once when the process starts. */
    override fun onCreate() {
        super.onCreate()
        val prefs = Prefs(this)
        prefs.settleSmartSorting()
        thread { VisualSorter.removeDownloaded(this) }
        // Notice new photos even when the app is closed (only acts after the first scan).
        ScanScheduler.watchNewMedia(this, prefs.autoOrganise)
    }

    /** Thumbnails are small (sized per tile) and cached in a bounded memory and disk cache. */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("thumbs")).maxSizeBytes(150L * 1024 * 1024).build() }
            .crossfade(true)
            .build()
}
