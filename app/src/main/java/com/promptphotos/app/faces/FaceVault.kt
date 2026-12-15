/*
  FILE OVERVIEW
  Faces: encrypts face embeddings before they are written to faces.db. A random AES-256 data key
  encrypts each embedding (AES-GCM); the data key itself is stored only encrypted by a key held in
  the Android Keystore, which never leaves the phone's secure hardware. A copy of the app's files
  therefore holds no readable face data. Deleting face data also deletes both keys.
*/

package com.promptphotos.app.faces

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Seals and opens face embeddings. */
class FaceVault private constructor(private val dataKey: SecretKey) {

    /** Encrypted [plain]: 12-byte IV followed by the ciphertext and tag. */
    fun seal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, dataKey)
        return c.iv + c.doFinal(plain)
    }

    /** The plain bytes of a sealed value, or null if it can't be decrypted (e.g. the key was deleted). */
    fun open(sealed: ByteArray): ByteArray? = try {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, dataKey, GCMParameterSpec(TAG_BITS, sealed, 0, IV))
        c.doFinal(sealed, IV, sealed.size - IV)
    } catch (_: Exception) {
        null
    }

    /** Key handling. */
    companion object {
        private const val ALIAS = "gallery_organiser_faces_v1"
        private const val PREFS = "faces_vault"
        private const val WRAPPED = "dataKey"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val IV = 12
        @Volatile private var cached: FaceVault? = null

        /** The vault, making the keys on first use. Throws if the Keystore is unavailable. */
        @Synchronized
        fun get(ctx: Context): FaceVault {
            cached?.let { return it }
            val prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val master = masterKey()
            val wrapped = prefs.getString(WRAPPED, null)
            val raw: ByteArray = if (wrapped != null) {
                val body = Base64.decode(wrapped, Base64.NO_WRAP)
                val c = Cipher.getInstance(TRANSFORM)
                c.init(Cipher.DECRYPT_MODE, master, GCMParameterSpec(TAG_BITS, body, 0, IV))
                c.doFinal(body, IV, body.size - IV)
            } else {
                val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
                val c = Cipher.getInstance(TRANSFORM)
                c.init(Cipher.ENCRYPT_MODE, master)
                prefs.edit().putString(WRAPPED, Base64.encodeToString(c.iv + c.doFinal(fresh), Base64.NO_WRAP)).commit()
                fresh
            }
            return FaceVault(SecretKeySpec(raw, "AES")).also { cached = it }
        }

        /** Deletes both keys, so any leftover sealed data can never be opened again. */
        @Synchronized
        fun destroy(ctx: Context) {
            cached = null
            ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
            try {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS)
            } catch (_: Exception) { /* nothing to delete */ }
        }

        /** The Keystore key that protects the data key, made on first use. */
        private fun masterKey(): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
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
}
