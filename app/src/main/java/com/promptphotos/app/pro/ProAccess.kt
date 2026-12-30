/*
  FILE OVERVIEW
  Whether this phone has Pro. Google Play decides (PlayBilling.kt): Pro is on while a subscription
  runs, its free trial included. The answer is kept here so it also works offline. The app counts no
  trial of its own: Google remembers who had one, so a reinstall can't start another.
*/

package com.promptphotos.app.pro

import android.content.Context
import com.promptphotos.app.BuildConfig

/** The last answer from Google Play, in its own private preferences file that "Clear scan data" leaves alone. */
object ProAccess {
    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences("pro", Context.MODE_PRIVATE)

    /** True when Google Play last said a subscription (or its free trial) is running. */
    fun subscribed(ctx: Context): Boolean = p(ctx).getBoolean("paid", false)

    /** Pro features can be used now: subscribed, or switched on by the test menu (builds that have one). Workers check this too. */
    fun unlocked(ctx: Context): Boolean = subscribed(ctx) || (BuildConfig.PRO_TEST_MENU && p(ctx).getBoolean("testPaid", false))

    /** Records what Google Play says (called by PlayBilling). */
    fun setSubscribed(ctx: Context, on: Boolean) { p(ctx).edit().putBoolean("paid", on).apply() }

    /** Test switch: act as subscribed, or not. */
    fun pretend(ctx: Context, on: Boolean) { p(ctx).edit().putBoolean("testPaid", on).apply() }
}
