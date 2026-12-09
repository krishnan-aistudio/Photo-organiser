package com.promptphotos.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.work.ScanScheduler

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        // Notice new photos even when the app is closed (only acts after the first scan).
        ScanScheduler.watchNewMedia(this, Prefs(this).autoOrganise)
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
