/*
  FILE OVERVIEW
  Helps a reinstalled app remember the free trial. The day the trial started is also kept in Google
  Play services' Block Store on the phone, which survives an uninstall while Android's Backup is on.
  It stays on the phone (no cloud copy). Without Backup or Google Play services nothing is
  remembered, and a reinstall starts a new trial.
*/

package com.promptphotos.app.pro

import android.content.Context
import android.util.Log
import com.google.android.gms.auth.blockstore.Blockstore
import com.google.android.gms.auth.blockstore.RetrieveBytesRequest
import com.google.android.gms.auth.blockstore.StoreBytesData

object TrialMemory {
    private const val TAG = "TrialMemory"
    private const val KEY = "com.framesort.gallery.trialStart"

    /** Compared once each time the app runs. */
    @Volatile private var done = false

    /** Goes on with the trial of an earlier install, or remembers this one. [then] gets true when the two were compared. */
    fun sync(ctx: Context, then: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        if (done) return
        fun failed(e: Exception) { Log.w(TAG, "Trial start not compared", e); then(false) }
        try {
            val client = Blockstore.getClient(app)
            client.retrieveBytes(RetrieveBytesRequest.Builder().setKeys(listOf(KEY)).build())
                .addOnFailureListener(::failed)
                .addOnSuccessListener { found ->
                    val kept = found.blockstoreDataMap[KEY]?.bytes?.decodeToString()?.toLongOrNull()
                    val start = ProAccess.continueTrial(app, kept)
                    if (start == null || start == kept) { done = true; then(true); return@addOnSuccessListener }
                    client.storeBytes(StoreBytesData.Builder().setKey(KEY).setBytes(start.toString().encodeToByteArray()).build())
                        .addOnFailureListener(::failed)
                        .addOnSuccessListener { done = true; then(true) }
                }
        } catch (e: Exception) {
            failed(e)
        }
    }

    /** For tests: compare again, as a new install would. */
    internal fun forgetRun() { done = false }
}
