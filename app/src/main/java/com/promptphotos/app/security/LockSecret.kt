/*
  FILE OVERVIEW
  The app's own pattern or password for locked categories. Only a salted PBKDF2 hash is kept
  (never the pattern or password itself), plus the rules for what counts as a usable one and
  how long to wait after repeated wrong tries. Pure Kotlin/JVM, so it is unit-tested.
*/

package com.promptphotos.app.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** How locked categories are opened. Values are saved in settings; never renumber. */
enum class LockMethod(val id: Int, val title: String) {
    /** Android's prompt: fingerprint or face, falling back to the phone's own screen lock. */
    FINGERPRINT(0, "Fingerprint"),
    /** A pattern drawn on a 3 x 3 grid, set in this app. */
    PATTERN(1, "Pattern"),
    /** A password or PIN, set in this app. */
    PASSWORD(2, "Password");

    companion object {
        /** The method saved as [id]; unknown values fall back to fingerprint. */
        fun of(id: Int): LockMethod = entries.firstOrNull { it.id == id } ?: FINGERPRINT
    }
}

/** Hashing, checking and retry limits for the app's own pattern or password. */
object LockSecret {
    /** Fewest dots in a pattern. */
    const val MIN_PATTERN_DOTS = 4
    /** Fewest characters in a password. */
    const val MIN_PASSWORD_LENGTH = 4
    /** Wrong tries allowed before a wait. */
    const val FREE_TRIES = 5
    /** First wait after [FREE_TRIES] wrong tries; doubles with each further wrong try, up to [MAX_WAIT_MS]. */
    const val FIRST_WAIT_MS = 30_000L
    /** Longest wait. */
    const val MAX_WAIT_MS = 15 * 60_000L

    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    /** A pattern (dot numbers 0..8, row by row) as the text that is hashed. */
    fun patternText(dots: List<Int>): String = dots.joinToString("-")

    /** Why [dots] can't be used as a pattern, or null when it is fine. */
    fun patternProblem(dots: List<Int>): String? = when {
        dots.size < MIN_PATTERN_DOTS -> "Connect at least $MIN_PATTERN_DOTS dots"
        dots.any { it !in 0..8 } || dots.toSet().size != dots.size -> "Try again"
        else -> null
    }

    /** Why [password] can't be used, or null when it is fine. */
    fun passwordProblem(password: String): String? = when {
        password.length < MIN_PASSWORD_LENGTH -> "Use at least $MIN_PASSWORD_LENGTH characters"
        password.isBlank() -> "Use at least $MIN_PASSWORD_LENGTH characters"
        else -> null
    }

    /** "salt:hash" (Base64) for [secret], with a fresh random salt. */
    fun hash(secret: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return b64(salt) + ":" + b64(derive(secret, salt))
    }

    /** True if [secret] matches [stored] (made by [hash]). Compares in constant time. */
    fun matches(secret: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 2) return false
        return try {
            val salt = Base64.getDecoder().decode(parts[0])
            val want = Base64.getDecoder().decode(parts[1])
            MessageDigest.isEqual(derive(secret, salt), want)
        } catch (_: IllegalArgumentException) { false }
    }

    /** How long to wait after [fails] wrong tries in a row (0 = no wait). */
    fun waitAfter(fails: Int): Long {
        if (fails < FREE_TRIES) return 0L
        val doublings = (fails - FREE_TRIES).coerceAtMost(10)
        return (FIRST_WAIT_MS shl doublings).coerceAtMost(MAX_WAIT_MS)
    }

    private fun derive(secret: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
}
