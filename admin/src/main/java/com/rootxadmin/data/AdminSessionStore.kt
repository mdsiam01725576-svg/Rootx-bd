package com.rootxadmin.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the admin bearer session token and server URL using Android Keystore AES-256-GCM.
 * Admin passwords are NEVER saved on disk.
 */
class AdminSessionStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(1 + iv.size + ct.size)
        packed[0] = iv.size.toByte()
        System.arraycopy(iv, 0, packed, 1, iv.size)
        System.arraycopy(ct, 0, packed, 1 + iv.size, ct.size)
        Base64.encodeToString(packed, Base64.NO_WRAP)
    }.getOrNull()

    private fun decrypt(encoded: String): String? = runCatching {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = packed[0].toInt() and 0xFF
        if (ivLen < 12 || packed.size <= 1 + ivLen) return null
        val iv = packed.copyOfRange(1, 1 + ivLen)
        val ct = packed.copyOfRange(1 + ivLen, packed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    fun saveLastServerUrl(url: String) {
        prefs.edit().putString(KEY_SERVER_URL, url.trim().trimEnd('/')).apply()
    }

    fun loadLastServerUrl(): String = prefs.getString(KEY_SERVER_URL, "").orEmpty()

    fun saveSession(session: AdminAuthSession) {
        saveLastServerUrl(session.serverUrl)
        val json = JSONObject().apply {
            put("url", session.serverUrl)
            put("tok", session.token)
            put("user", session.username)
            put("exp", session.expiresAtMillis)
        }.toString()
        val enc = encrypt(json) ?: return
        prefs.edit().putString(KEY_ADMIN_SESSION, enc).apply()
    }

    fun loadSession(): AdminAuthSession? {
        val enc = prefs.getString(KEY_ADMIN_SESSION, null) ?: return null
        val plain = decrypt(enc) ?: return null
        return runCatching {
            val o = JSONObject(plain)
            val tok = o.optString("tok")
            val url = o.optString("url")
            if (tok.isBlank() || url.isBlank()) return null
            AdminAuthSession(
                serverUrl = url,
                token = tok,
                username = o.optString("user", "admin"),
                expiresAtMillis = o.optLong("exp", 0L)
            )
        }.getOrNull()
    }

    fun clearSession() {
        prefs.edit().remove(KEY_ADMIN_SESSION).apply()
    }

    companion object {
        private const val PREFS_NAME = "rootx_admin_secure_store"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "rootx_admin_session_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_ADMIN_SESSION = "admin_session_gcm"
        private const val KEY_SERVER_URL = "last_server_url"
    }
}
