/*
  FILE OVERVIEW
  Pro access: a 7-day free trial of the Pro features, then Pro only after paying. ProPlan is the
  plain rule (easy to unit test); ProAccess stores the trial start and paid flag on the phone.
  PlayBilling.kt sets the paid flag from Google Play; the copy kept here works offline.
  TrialMemory.kt helps a reinstalled app find the old trial start.
*/

package com.promptphotos.app.pro

import android.content.Context
import com.promptphotos.app.BuildConfig

/** Where the user is: in the free trial, trial over and not paid, or paid. */
enum class ProState { TRIAL, EXPIRED, PAID }

/** The user's Pro access right now. [daysLeft] counts whole or part days left in the trial. */
data class ProStatus(val state: ProState, val daysLeft: Int = 0) {
    /** Pro features can be used (trial running, or paid). */
    val unlocked: Boolean get() = state != ProState.EXPIRED
}

/** The trial rule. */
object ProPlan {
    /** Length of the free trial. */
    const val TRIAL_DAYS = 7
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Status for a trial that started at [trialStart] (ms, 0 = not started yet: a fresh trial). */
    fun status(trialStart: Long, paid: Boolean, now: Long): ProStatus {
        if (paid) return ProStatus(ProState.PAID)
        if (trialStart <= 0L) return ProStatus(ProState.TRIAL, TRIAL_DAYS)
        // A clock set back before the start still counts as day one.
        val used = (now - trialStart).coerceAtLeast(0L)
        val leftMs = TRIAL_DAYS * DAY_MS - used
        if (leftMs <= 0L) return ProStatus(ProState.EXPIRED)
        return ProStatus(ProState.TRIAL, ((leftMs + DAY_MS - 1) / DAY_MS).toInt())
    }

    /** The trial to go on with: the earlier of this install's start and the one [kept] from before, if any. */
    fun earlierStart(here: Long, kept: Long?): Long = if (kept != null && kept in 1 until here) kept else here

    /** A trial start that makes the trial already over (for the test switches). */
    fun expiredStart(now: Long): Long = now - (TRIAL_DAYS + 1) * DAY_MS
}

/**
 * The trial start time and paid flag, kept in their own private preferences file so that
 * "Clear scan data" does not reset the trial. The trial starts the first time the app asks.
 */
object ProAccess {
    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences("pro", Context.MODE_PRIVATE)

    /** When the trial started (ms); starts it now on first use. */
    fun trialStart(ctx: Context): Long {
        val prefs = p(ctx)
        val start = prefs.getLong("trialStart", 0L)
        if (start > 0L) return start
        val now = System.currentTimeMillis()
        prefs.edit().putLong("trialStart", now).apply()
        return now
    }

    /** Goes on with the trial [kept] from an earlier install, if there is one. Returns the start now in use, or null if it is a test trial. */
    fun continueTrial(ctx: Context, kept: Long?): Long? {
        val here = trialStart(ctx)
        if (BuildConfig.PRO_TEST_MENU && p(ctx).getBoolean("testTrial", false)) return null
        val start = ProPlan.earlierStart(here, kept)
        if (start != here) p(ctx).edit().putLong("trialStart", start).apply()
        return start
    }

    /** True when Google Play last said Pro is bought. */
    fun bought(ctx: Context): Boolean = p(ctx).getBoolean("paid", false)

    /** True when Pro is bought, or switched on by the test menu (builds that have one). */
    fun paid(ctx: Context): Boolean = bought(ctx) || (BuildConfig.PRO_TEST_MENU && p(ctx).getBoolean("testPaid", false))

    /** Current status. */
    fun status(ctx: Context): ProStatus = ProPlan.status(trialStart(ctx), paid(ctx), System.currentTimeMillis())

    /** Pro features can be used now. Workers check this before Pro-only background work. */
    fun unlocked(ctx: Context): Boolean = status(ctx).unlocked

    /** Records what Google Play says (called by PlayBilling). */
    fun setPaid(ctx: Context, paid: Boolean) { p(ctx).edit().putBoolean("paid", paid).apply() }

    /** Test switches: restart the trial from now. */
    fun startTrialNow(ctx: Context) { p(ctx).edit().putLong("trialStart", System.currentTimeMillis()).putBoolean("testTrial", true).putBoolean("testPaid", false).apply() }

    /** Test switches: act as paid. */
    fun pretendPaid(ctx: Context) { p(ctx).edit().putBoolean("testPaid", true).apply() }

    /** Test switches: jump past the end of the trial, not paid. */
    fun expireTrial(ctx: Context) { p(ctx).edit().putLong("trialStart", ProPlan.expiredStart(System.currentTimeMillis())).putBoolean("testTrial", true).putBoolean("testPaid", false).apply() }
}
