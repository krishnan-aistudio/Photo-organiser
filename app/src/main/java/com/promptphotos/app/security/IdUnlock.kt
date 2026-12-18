/*
  FILE OVERVIEW
  Asks for the fingerprint, face or screen lock before identity numbers are shown, and helpers
  that keep revealed numbers safe: the screen is hidden from screenshots and Recents while they
  show, and copied text is marked sensitive so Android hides it in the clipboard preview.
*/

package com.promptphotos.app.security

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.PersistableBundle
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** The unlock prompt for identity numbers. */
object IdUnlock {
    /** Fingerprint or face, with the screen lock PIN/pattern as the fallback. Android 10 allows only "weak" biometrics with a PIN fallback. */
    private val authenticators: Int
        get() = if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /**
     * Shows Android's unlock prompt. [onResult] gets true once the user is verified, or false and
     * a short message when the phone has no screen lock or verification failed.
     */
    fun unlock(ctx: Context, title: String = "Show ID numbers", onResult: (Boolean, String?) -> Unit) {
        // BiometricPrompt needs a FragmentActivity (MainActivity is one).
        val activity = ctx.findActivity() as? FragmentActivity ?: return onResult(false, "Can't ask for unlock here")
        // No fingerprint, face or screen lock set up: nothing can verify the user, so refuse.
        if (BiometricManager.from(activity).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            return onResult(false, "Set a screen lock (fingerprint, pattern or PIN) first")
        }
        val prompt = BiometricPrompt(
            activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true, null)
                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    // The user backing out is not an error to show: give no message for it.
                    val cancelled = code == BiometricPrompt.ERROR_USER_CANCELED || code == BiometricPrompt.ERROR_CANCELED ||
                        code == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    onResult(false, if (cancelled) null else msg.toString())
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setAllowedAuthenticators(authenticators)
                .build(),
        )
    }

    /** Copies [text]; with [sensitive] Android hides it in the clipboard preview (Android 13+). */
    fun copy(ctx: Context, text: String, sensitive: Boolean) {
        val clip = ClipData.newPlainText("Text in photo", text)
        if (sensitive) {
            // Android 13 named the extra; before that the same string key is honoured by some phones.
            val key = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE"
            clip.description.extras = PersistableBundle().apply { putBoolean(key, true) }
        }
        ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
    }
}

/** While this is on screen, the window can't be captured in screenshots, recordings or Recents. */
@Composable
fun SecureWindow() {
    val window = LocalContext.current.findActivity()?.window
    DisposableEffect(window) {
        // Turned on while shown, and off again when the composable leaves the screen.
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** The Activity behind a Compose context. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
