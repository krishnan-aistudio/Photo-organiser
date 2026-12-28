/*
  FILE OVERVIEW
  Shortcuts on the app icon (press and hold it on the home screen): Search, Smart Categories,
  Duplicates and Clean up open straight away. They only open screens; none starts any work.
*/

package com.promptphotos.app

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

object Shortcuts {
    /** Intent extra naming the shortcut that was tapped. */
    const val EXTRA = "shortcut"
    const val SEARCH = "search"
    const val CATEGORIES = "categories"
    const val DUPLICATES = "duplicates"
    const val CLEANUP = "cleanup"

    /** Id, label and icon, in the order shown. */
    private val ALL = listOf(
        Triple(SEARCH, "Search", R.drawable.ic_shortcut_search),
        Triple(CATEGORIES, "Smart Categories", R.drawable.ic_shortcut_categories),
        Triple(DUPLICATES, "Duplicates", R.drawable.ic_shortcut_duplicates),
        Triple(CLEANUP, "Clean up", R.drawable.ic_shortcut_cleanup),
    )

    /** Tells the launcher about the shortcuts (safe to repeat; some launchers show none). */
    fun publish(ctx: Context) {
        val list = ALL.mapIndexed { i, (id, label, icon) ->
            ShortcutInfoCompat.Builder(ctx, id).setShortLabel(label).setRank(i)
                .setIcon(IconCompat.createWithResource(ctx, icon))
                // Reuses the open app, so it opens at once instead of starting again.
                .setIntent(
                    Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(EXTRA, id)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                ).build()
        }
        try { ShortcutManagerCompat.setDynamicShortcuts(ctx, list) } catch (_: Exception) {}
    }
}
