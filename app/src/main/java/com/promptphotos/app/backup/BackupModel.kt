/*
  FILE OVERVIEW
  What the Settings screen and the "Back up to Drive" picker show about the Google Drive backup,
  and the actions behind their buttons (sign in, choose, back up now, sign out).
*/

package com.promptphotos.app.backup

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.google.android.gms.auth.api.identity.AuthorizationResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screen state and actions of the Drive backup. Created by AppViewModel. */
class BackupModel(private val app: Application, private val scope: CoroutineScope) {
    private val store = BackupStore(app)

    /** Signed-in Google account email, empty when signed out. */
    var account by mutableStateOf(store.account)
        private set
    /** Chosen category / album target ids. */
    var targets by mutableStateOf(store.targets)
        private set
    var wifiOnly by mutableStateOf(store.wifiOnly)
        private set
    var chargingOnly by mutableStateOf(store.chargingOnly)
        private set
    /** True while signing in. */
    var signingIn by mutableStateOf(false)
        private set
    /** Sign-in problem to show, or null. */
    var error by mutableStateOf<String?>(null)
    /** True while "Back up now" runs or waits for Wi-Fi / charging. */
    var running by mutableStateOf(false)
        private set
    /** True when it waits for its network or charging rule. */
    var waiting by mutableStateOf(false)
        private set
    /** Progress of a running backup. */
    var done by mutableStateOf(0)
        private set
    var total by mutableStateOf(0)
        private set
    /** Result of the last run and when it ended. */
    var lastResult by mutableStateOf(store.lastResult)
        private set
    var lastRunAt by mutableStateOf(store.lastRunAt)
        private set

    init {
        scope.launch {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(BackupScheduler.NOW).collect { infos ->
                val w = infos.firstOrNull { !it.state.isFinished }
                running = w != null
                waiting = w?.state == WorkInfo.State.ENQUEUED || w?.state == WorkInfo.State.BLOCKED
                done = w?.progress?.getInt(BackupWorker.DONE, 0) ?: 0
                total = w?.progress?.getInt(BackupWorker.TOTAL, 0) ?: 0
                refreshResult()
            }
        }
    }

    /** Re-reads the last result (written by the worker). */
    fun refreshResult() {
        lastResult = store.lastResult
        lastRunAt = store.lastRunAt
    }

    /**
     * Starts "Sign in with Google". If Google needs to show its account and consent dialog,
     * [launch] is called with it; its result comes back through [onDialogResult].
     */
    fun signIn(activity: Activity, launch: (PendingIntent) -> Unit) {
        if (signingIn) return
        signingIn = true
        error = null
        scope.launch {
            try {
                val r = DriveAuth.authorize(activity)
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) launch(pi) else finishSignIn(r)
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** Result of Google's sign-in dialog. */
    fun onDialogResult(resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) { signingIn = false; return }
        scope.launch {
            try { finishSignIn(DriveAuth.resultFromIntent(app, data)) } catch (e: Exception) { fail(e) }
        }
    }

    /** Reads the account's email with the new token and saves it. */
    private suspend fun finishSignIn(r: AuthorizationResult) {
        val token = r.accessToken ?: return fail(null)
        val email = withContext(Dispatchers.IO) {
            DriveClient(token) { old -> DriveAuth.clearToken(app, old); DriveAuth.authorize(app).accessToken ?: throw DriveAuthException("Sign in again") }
                .userEmail()
        }
        if (store.account.isNotEmpty() && store.account != email) store.forgetDrive() // another account: its own folders
        store.account = email
        account = email
        store.lastResult = ""
        refreshResult()
        signingIn = false
        BackupScheduler.reschedule(app)
    }

    /** Shows a short sign-in error. */
    private fun fail(e: Exception?) {
        signingIn = false
        error = if (e is java.io.IOException) "No connection. Try again." else "Couldn't sign in. Try again."
    }

    /** Turns one category or album on or off for backup. */
    fun toggle(targetId: String) {
        val next = if (targetId in targets) targets - targetId else targets + targetId
        targets = next
        store.targets = next
        BackupScheduler.reschedule(app)
    }

    fun changeWifiOnly(v: Boolean) { wifiOnly = v; store.wifiOnly = v; BackupScheduler.reschedule(app) }

    fun changeChargingOnly(v: Boolean) { chargingOnly = v; store.chargingOnly = v; BackupScheduler.reschedule(app) }

    /** Backs up now (as soon as Wi-Fi / charging allow). */
    fun backUpNow() = BackupScheduler.runNow(app)

    /** Stops "Back up now". */
    fun stop() = BackupScheduler.stop(app)

    /** Signs out: stops backups, removes the app's Drive access and forgets the choices. Files in Drive stay. */
    fun signOut() {
        val email = account
        BackupScheduler.cancelAll(app)
        store.clear()
        account = ""; targets = emptySet(); wifiOnly = true; chargingOnly = false
        refreshResult()
        scope.launch { DriveAuth.revoke(app, email) }
    }
}
