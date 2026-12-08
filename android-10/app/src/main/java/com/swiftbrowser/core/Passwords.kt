package com.swiftbrowser.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.swiftbrowser.SwiftApp
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The keystore lock (2.6) and the passwords an older Swift saved. 3.2.5: Google Password Manager
 * saves and fills passwords (GooglePasswords); Swift no longer saves, fills or lists its own. Those
 * already saved stay, locked as before, until the user moves them to Google and deletes them here
 * (Settings → Privacy & security → Move my passwords to Google). The same key locks the saved
 * addresses, the backup password's key and sign-ins waiting after a restore.
 */
object Passwords {
    private const val KEY_ALIAS = "swift_logins"

    class Login(val origin: String, val username: String, val password: String)

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /**
     * 3.0: the key things were locked with, or null when Android's keystore no longer has it (a reset
     * of its secure storage). The keystore itself failing throws instead: a new key must never take
     * a working one's place.
     */
    private fun existingKey(ks: KeyStore = keyStore()): SecretKey? {
        if (!ks.containsAlias(KEY_ALIAS)) return null
        return try {
            ks.getKey(KEY_ALIAS, null) as? SecretKey
        } catch (_: java.security.UnrecoverableKeyException) {
            null
        }
    }

    private fun key(): SecretKey {
        val ks = keyStore()
        existingKey(ks)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(text: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.doFinal(text.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(out, Base64.NO_WRAP)
    }

    /** [key]: the keystore's (null when it lost it: then nothing can be read). */
    private fun decrypt(stored: String, key: SecretKey?): String? {
        if (key == null) return null
        return try {
            val (iv, data) = stored.split(':', limit = 2)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(data, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    /** 3.0.4: a secret locked with the keystore key. Blocking. */
    fun lock(text: String): String = encrypt(text)

    /** 3.0.4: what [lock] gave back, unlocked; null when the keystore lost its key or doesn't answer. Blocking. */
    fun unlock(stored: String): String? = try {
        decrypt(stored, existingKey())
    } catch (e: Exception) {
        L.w("The keystore can't be read (${e.javaClass.simpleName})")
        null
    }

    /**
     * 3.0.11: what [lock] gave for each of [stored] (saved addresses), unlocked; null for one that
     * can't be any more. Throws when the keystore doesn't answer (they may be fine). Blocking.
     */
    fun unlockAll(stored: List<String>): List<String?> {
        if (stored.isEmpty()) return emptyList()
        val key = existingKey()
        return stored.map { decrypt(it, key) }
    }

    /** 3.2.5: how many passwords an older Swift saved for [profileId] (readable or not). Blocking. */
    fun count(profileId: Long): Int = SwiftApp.db.countLogins(profileId)

    /**
     * Blocking (3.0): this profile's saved passwords that can be read, and how many can't any more.
     * Throws when the keystore doesn't answer (they may be fine: nothing is said).
     */
    fun read(profileId: Long): Pair<List<Login>, Int> {
        val key = existingKey()
        val good = ArrayList<Login>()
        var bad = 0
        for (r in SwiftApp.db.logins(profileId)) {
            val password = decrypt(r.password, key)
            if (password != null) good += Login(r.origin, r.username, password) else bad++
        }
        return good to bad
    }

    /** 3.2.5: deletes every password saved in Swift for [profileId], once the user moved them. Blocking. */
    fun deleteAll(profileId: Long) = SwiftApp.db.deleteLogins(profileId)
}
