/*
  FILE OVERVIEW
  Sign in with Google for the Drive backup, using Google Play services' AuthorizationClient.
  The app asks only for the "drive.file" permission: it can see and change only the files it
  creates in the user's Drive, never anything else there. Access tokens are short-lived, kept by
  Google Play services and never saved by the app.
*/

package com.promptphotos.app.backup

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

/** Thrown when the user must sign in again (access removed in their Google account, or never given). */
class DriveAuthException(message: String) : Exception(message)

/** Google sign-in and Drive access tokens. */
object DriveAuth {
    /** Only files this app creates or opens. Not a restricted scope, so no security assessment is needed. */
    const val DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"

    /** The request for Drive access, for [email]'s account when known. */
    private fun request(email: String?): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE)))
            .apply { if (!email.isNullOrEmpty()) setAccount(Account(email, "com.google")) }
            .build()

    /**
     * Asks for Drive access. If the result has a resolution, the screen must show Google's
     * account and consent dialog (its pending intent); otherwise it already carries a token.
     */
    suspend fun authorize(ctx: Context, email: String? = null): AuthorizationResult =
        Identity.getAuthorizationClient(ctx).authorize(request(email)).await()

    /** Reads the result of Google's dialog. */
    fun resultFromIntent(ctx: Context, data: Intent?): AuthorizationResult =
        Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data)

    /** A token without any dialog, for the background backup. Throws [DriveAuthException] if the user must sign in again. */
    suspend fun silentToken(ctx: Context, email: String): String {
        val r = try { authorize(ctx, email) } catch (e: Exception) {
            throw java.io.IOException("Google sign-in unavailable: ${e.message}", e)
        }
        if (r.hasResolution()) throw DriveAuthException("Sign in again")
        return r.accessToken ?: throw DriveAuthException("Sign in again")
    }

    /** Drops a rejected token from Google Play services' cache so the next call gets a fresh one. */
    suspend fun clearToken(ctx: Context, token: String) {
        try { Identity.getAuthorizationClient(ctx).clearToken(ClearTokenRequest.builder().setToken(token).build()).await() } catch (_: Exception) { }
    }

    /** Signs out: removes the app's Drive access from the user's Google account. Files already in Drive stay. */
    suspend fun revoke(ctx: Context, email: String) {
        if (email.isEmpty()) return
        try {
            Identity.getAuthorizationClient(ctx).revokeAccess(
                RevokeAccessRequest.builder().setAccount(Account(email, "com.google")).setScopes(listOf(Scope(DRIVE_FILE))).build(),
            ).await()
        } catch (_: Exception) { }
    }
}
