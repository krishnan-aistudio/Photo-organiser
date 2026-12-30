package com.promptphotos.app

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.auth.blockstore.Blockstore
import com.google.android.gms.auth.blockstore.DeleteBytesRequest
import com.google.android.gms.tasks.Tasks
import com.promptphotos.app.pro.ProAccess
import com.promptphotos.app.pro.ProPlan
import com.promptphotos.app.pro.ProState
import com.promptphotos.app.pro.TrialMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The trial of an earlier install is found again. Erasing the app's own trial data stands in for the reinstall. */
class TrialMemoryTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = ctx.getSharedPreferences("pro", Context.MODE_PRIVATE)

    private fun wipeKept(): Boolean = runCatching {
        Tasks.await(Blockstore.getClient(ctx).deleteBytes(DeleteBytesRequest.Builder().setDeleteAll(true).build()), 20, TimeUnit.SECONDS)
    }.isSuccess

    /** Skipped, not failed, where the emulator's Google Play services has no Block Store. */
    @Before fun setUp() = assumeTrue("Block Store is missing", wipeKept())

    @After fun tearDown() {
        wipeKept()
        ProAccess.startTrialNow(ctx)
    }

    private fun sync(): Boolean {
        TrialMemory.forgetRun()
        val answered = CountDownLatch(1)
        var ok = false
        TrialMemory.sync(ctx) { ok = it; answered.countDown() }
        answered.await(30, TimeUnit.SECONDS)
        return ok
    }

    @Test fun reinstallKeepsTheEndedTrial() {
        prefs.edit().clear().putLong("trialStart", ProPlan.expiredStart(System.currentTimeMillis())).commit()
        assertEquals("remembered", true, sync())
        prefs.edit().clear().commit()
        assertEquals("a new install starts fresh", ProState.TRIAL, ProAccess.status(ctx).state)
        assertEquals("found again", true, sync())
        assertEquals(ProState.EXPIRED, ProAccess.status(ctx).state)
    }
}
