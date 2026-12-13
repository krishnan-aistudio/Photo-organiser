/*
  FILE OVERVIEW
  Everything about photo permissions: which Android permissions to request on each Android version,
  and whether the user granted full access, limited ("selected photos only") access or none.
*/

package com.promptphotos.app.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** What access to photos the user has given. Re-checked every time the app comes back. */
enum class Access { NONE, LIMITED, FULL }

/** Permission helper used by the screens, the view model and the background workers. */
object MediaAccess {

    /** Permissions to ask for, by Android version. Only what the features need. */
    fun mediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** Asked together with media access; only used to show scan progress. Not required. */
    fun optionalPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()

    /** Works out the current access level by checking the granted permissions. */
    fun access(ctx: Context): Access {
        /** Small local helper: true if one permission is granted. */
        fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
        return when {
            // Android 13+: either media permission means full access to photos/videos.
            Build.VERSION.SDK_INT >= 33 && (has(Manifest.permission.READ_MEDIA_IMAGES) || has(Manifest.permission.READ_MEDIA_VIDEO)) -> Access.FULL
            // Android 14+: only "selected photos" was granted.
            Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.LIMITED
            // Android 10-12: the old storage permission gives full access.
            Build.VERSION.SDK_INT < 33 && has(Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.FULL
            else -> Access.NONE
        }
    }

    /** True when the user allowed only some photos; used to avoid "forgetting" photos the app simply can't see. */
    fun isLimited(ctx: Context) = access(ctx) == Access.LIMITED
}
