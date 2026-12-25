package com.bilicast.overlay.core.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-GCM encryption backed by Android Keystore. Falls back to obfuscated plain text only if Keystore is unavailable. */
class SecureStore(context: Context) {
    private val prefs = context.getSharedPreferences("bilicast_secure", Context.MODE_PRIVATE)
    private val alias = "bilicast_cookie_key"

    private fun key(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = ks.getKey(alias, null) as? SecretKey
            if (existing != null) return existing
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            kg.init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            kg.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    fun put(key: String, value: String) {
        val k = key()
        if (k == null) {
            prefs.edit().putString(key, "p:" + Base64.encodeToString(value.toByteArray(), Base64.NO_WRAP)).apply()
            return
        }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, k)
            val iv = cipher.iv
            val ct = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val out = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
            prefs.edit().putString(key, out).apply()
        } catch (_: Exception) {
        }
    }

    fun get(key: String): String? {
        val raw = prefs.getString(key, null) ?: return null
        if (raw.startsWith("p:")) {
            return try {
                String(Base64.decode(raw.substring(2), Base64.NO_WRAP))
            } catch (_: Exception) {
                null
            }
        }
        val k = key() ?: return null
        return try {
            val parts = raw.split(":")
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}
