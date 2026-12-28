/*
  FILE OVERVIEW
  Buying Pro. Only a stub for now: there is no Google Play Console account yet. When there is,
  replace NoBilling with a Play Billing version (a subscription with a 7-day free trial) and call
  ProAccess.setPaid when Play confirms the purchase. Nothing else in the app needs to change.
*/

package com.promptphotos.app.pro

import android.app.Activity

/** How the app sells Pro. */
interface Billing {
    /** True when purchases can be made on this phone. */
    val available: Boolean

    /** Starts the purchase; [onDone] gets true once Pro is bought. */
    fun buyPro(activity: Activity, onDone: (Boolean) -> Unit)
}

/** No payments yet: the Upgrade button explains that instead. */
object NoBilling : Billing {
    override val available = false
    override fun buyPro(activity: Activity, onDone: (Boolean) -> Unit) = onDone(false)
}

/** The billing in use. Swap for Play Billing later. */
val billing: Billing = NoBilling
