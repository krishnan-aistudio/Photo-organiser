/*
  FILE OVERVIEW
  Encrypts text that holds identity numbers before it is written to the database, with an
  AES-256-GCM key kept in the Android Keystore. The key never leaves the phone's secure hardware,
  so a copy of the database (a phone-to-phone transfer, a rooted backup) holds only ciphertext.
*/

package com.promptphotos.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Seals and opens text with a Keystore key. */
object TextVault {
    /** Marks a sealed value in the database. */
    private const val PREFIX = "vault1:"
    /** Keystore name of the key. Changing it would make old sealed text unreadable. */
    private const val ALIAS = "gallery_organiser_id_text_v1"
    /** AES in GCM mode: encrypts and detects any change to the stored bytes. */
    private const val TRANSFORM = "AES/GCM/NoPadding"
    /** GCM authentication tag length. */
    private const val TAG_BITS = 128

    /** True if [s] was written by [seal]. */
    fun isSealed(s: String): Boolean = s.startsWith(PREFIX)

    /** Encrypted form of [plain], or null if the Keystore is unavailable. */
    fun seal(plain: String): String? = try {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        // Stored as "vault1:" + Base64(12-byte IV + ciphertext with tag). The Keystore picks a fresh IV each time.
        val body = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        PREFIX + Base64.getEncoder().encodeToString(body)
    } catch (_: Exception) {
        null
    }

    /** The plain text of a sealed value (unsealed values come back as they are); null if it can't be decrypted. */
    fun open(s: String): String? {
        if (!isSealed(s)) return s
        return try {
            val body = Base64.getDecoder().decode(s.substring(PREFIX.length))
            val c = Cipher.getInstance(TRANSFORM)
            // The first 12 bytes are the IV; the rest is ciphertext + tag.
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, body, 0, 12))
            String(c.doFinal(body, 12, body.size - 12), Charsets.UTF_8)
        } catch (_: Exception) {
            // Wrong key (e.g. data restored to another phone) or damaged data.
            null
        }
    }

    /** The app's key, made on first use. */
    @Synchronized
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        // First use: make a 256-bit AES key inside the Keystore; the app never sees its bytes.
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }
}
