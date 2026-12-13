/*
  FILE OVERVIEW
  On-device tests: the scan worker finishes cleanly without access, and the permission set matches
  the Android version.
*/

package com.promptphotos.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.promptphotos.app.permissions.MediaAccess
import com.promptphotos.app.work.ScanWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** ScanWorker and permission tests. */
@RunWith(AndroidJUnit4::class)
class ScanWorkerTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    /** Without photo permission (or with an empty library) the scan finishes cleanly with nothing to do. */
    @Test fun scanCompletesWithoutAccess() = runBlocking {
        val worker = TestListenableWorkerBuilder<ScanWorker>(ctx).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
    }

    // Test: Permissions match android version.
    @Test fun permissionsMatchAndroidVersion() {
        val perms = MediaAccess.mediaPermissions().toList()
        if (android.os.Build.VERSION.SDK_INT >= 34) assertTrue(perms.contains(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
        if (android.os.Build.VERSION.SDK_INT >= 33) assertTrue(perms.contains(android.Manifest.permission.READ_MEDIA_IMAGES))
        else assertEquals(listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), perms)
    }
}
