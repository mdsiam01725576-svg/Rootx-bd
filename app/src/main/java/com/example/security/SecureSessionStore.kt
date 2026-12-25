package com.example.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SavedXiaomiAccount(
    val userId: String,
    val serviceToken: String,
    val source: String,
    val savedAtMillis: Long,
    val lastVerifiedMillis: Long = 0L,
    val lastStatusText: String = "Pending verification",
    val passToken: String = "",
    val ssecurity: String = "",
    val unlockServiceToken: String = "",
    val cUserId: String = ""
) {
    val hasUnlockApiSession: Boolean
        get() = (ssecurity.isNotBlank() && unlockServiceToken.isNotBlank()) || passToken.isNotBlank()

    val maskedUserId: String
        get() = if (userId.length > 4) "•••${userId.takeLast(4)}" else userId.ifBlank { "Account" }

    val maskedToken: String
        get() = if (serviceToken.length > 10) "${serviceToken.take(4)}••••${serviceToken.takeLast(4)}" else "••••"
}

data class HistoryEntry(
    val id: String,
    val category: String, // "BACKUP", "OPERATION", "FIRMWARE"
    val title: String,
    val detail: String,
    val timestampMillis: Long,
    val success: Boolean = true
)

/**
 * Stores Xiaomi session tokens encrypted via Android Keystore (AES-256-GCM)
 * so tokens are never saved in plaintext SharedPreferences.
 */
class SecureSessionStore(context: Context) {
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

    fun saveAccount(account: SavedXiaomiAccount) {
        val json = JSONObject().apply {
            put("uid", account.userId.trim())
            put("tok", account.serviceToken.trim())
            put("src", account.source)
            put("saved", account.savedAtMillis)
            put("ver", account.lastVerifiedMillis)
            put("stat", account.lastStatusText)
            put("pass", account.passToken.trim())
            put("ssec", account.ssecurity.trim())
            put("utok", account.unlockServiceToken.trim())
            put("cuid", account.cUserId.trim())
        }.toString()
        val enc = encrypt(json) ?: return
        prefs.edit().putString(KEY_XIAOMI_SESSION, enc).apply()
    }

    fun loadAccount(): SavedXiaomiAccount? {
        val enc = prefs.getString(KEY_XIAOMI_SESSION, null) ?: return null
        val plain = decrypt(enc) ?: return null
        return runCatching {
            val o = JSONObject(plain)
            val tok = o.optString("tok")
            val pass = o.optString("pass")
            val utok = o.optString("utok")
            if (tok.isBlank() && pass.isBlank() && utok.isBlank()) return null
            SavedXiaomiAccount(
                userId = o.optString("uid"),
                serviceToken = tok.ifBlank { utok },
                source = o.optString("src", "webview"),
                savedAtMillis = o.optLong("saved", System.currentTimeMillis()),
                lastVerifiedMillis = o.optLong("ver", 0L),
                lastStatusText = o.optString("stat", "Saved session"),
                passToken = pass,
                ssecurity = o.optString("ssec"),
                unlockServiceToken = utok,
                cUserId = o.optString("cuid")
            )
        }.getOrNull()
    }

    fun updateAccountStatus(statusText: String, verifiedNow: Boolean) {
        val current = loadAccount() ?: return
        saveAccount(
            current.copy(
                lastStatusText = statusText,
                lastVerifiedMillis = if (verifiedNow) System.currentTimeMillis() else current.lastVerifiedMillis
            )
        )
    }

    fun clearAccount() {
        prefs.edit().remove(KEY_XIAOMI_SESSION).apply()
    }

    fun loadHistory(categoryFilter: String? = null): List<HistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<HistoryEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val cat = o.optString("cat")
                if (categoryFilter == null || cat == categoryFilter) {
                    out.add(
                        HistoryEntry(
                            id = o.optString("id"),
                            category = cat,
                            title = o.optString("t"),
                            detail = o.optString("d"),
                            timestampMillis = o.optLong("ts"),
                            success = o.optBoolean("ok", true)
                        )
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    fun appendHistory(category: String, title: String, detail: String, success: Boolean = true) {
        val current = loadHistory().toMutableList()
        val entry = HistoryEntry(
            id = "${System.currentTimeMillis()}_${current.size}",
            category = category,
            title = title.take(120),
            detail = detail.take(240),
            timestampMillis = System.currentTimeMillis(),
            success = success
        )
        val merged = (listOf(entry) + current).take(MAX_HISTORY)
        val arr = JSONArray()
        merged.forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("cat", it.category)
                    put("t", it.title)
                    put("d", it.detail)
                    put("ts", it.timestampMillis)
                    put("ok", it.success)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun clearHistory(categoryFilter: String? = null) {
        if (categoryFilter == null) {
            prefs.edit().remove(KEY_HISTORY).apply()
            return
        }
        val remaining = loadHistory().filterNot { it.category == categoryFilter }
        val arr = JSONArray()
        remaining.forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("cat", it.category)
                    put("t", it.title)
                    put("d", it.detail)
                    put("ts", it.timestampMillis)
                    put("ok", it.success)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun saveRemoteSession(session: RemoteLicenseSession) {
        val disabledArr = JSONArray()
        session.disabledFeatures.forEach { disabledArr.put(it) }
        val json = JSONObject().apply {
            put("tok", session.token)
            put("dh", session.deviceHash)
            put("exp", session.expiresAtMillis)
            put("ver", session.lastVerifiedMillis)
            put("stat", session.status)
            put("msg", session.lastMessage)
            put("maint", session.maintenanceMode)
            put("latest", session.latestVersion)
            put("disabled", disabledArr)
        }.toString()
        val enc = encrypt(json) ?: return
        prefs.edit().putString(KEY_REMOTE_SESSION, enc).apply()
    }

    fun loadRemoteSession(): RemoteLicenseSession? {
        val enc = prefs.getString(KEY_REMOTE_SESSION, null) ?: return null
        val plain = decrypt(enc) ?: return null
        return runCatching {
            val o = JSONObject(plain)
            val tok = o.optString("tok")
            if (tok.isBlank()) return null
            val arr = o.optJSONArray("disabled")
            val disabled = mutableListOf<String>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim().lowercase()
                    if (v.isNotEmpty()) disabled.add(v)
                }
            }
            RemoteLicenseSession(
                token = tok,
                deviceHash = o.optString("dh"),
                expiresAtMillis = o.optLong("exp", 0L),
                lastVerifiedMillis = o.optLong("ver", 0L),
                status = o.optString("stat", "ACTIVE"),
                lastMessage = o.optString("msg", ""),
                maintenanceMode = o.optBoolean("maint", false),
                latestVersion = o.optString("latest", ""),
                disabledFeatures = disabled
            )
        }.getOrNull()
    }

    fun clearRemoteSession() {
        prefs.edit().remove(KEY_REMOTE_SESSION).apply()
    }

    /** Explicit opt-in consent for sending minimal device status heartbeat to support server (default OFF). */
    fun isRemoteSupportConsentGranted(): Boolean =
        prefs.getBoolean(KEY_REMOTE_SUPPORT_CONSENT, false)

    fun setRemoteSupportConsentGranted(granted: Boolean) {
        prefs.edit().putBoolean(KEY_REMOTE_SUPPORT_CONSENT, granted).apply()
    }

    companion object {
        private const val PREFS_NAME = "rootx_secure_store"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "rootx_bd_session_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_XIAOMI_SESSION = "xiaomi_session_gcm"
        private const val KEY_REMOTE_SESSION = "remote_license_session_gcm"
        private const val KEY_REMOTE_SUPPORT_CONSENT = "remote_support_consent_opt_in"
        private const val KEY_HISTORY = "rootx_history_json"
        private const val MAX_HISTORY = 60
    }
}

data class RemoteLicenseSession(
    val token: String,
    val deviceHash: String,
    val expiresAtMillis: Long = 0L,
    val lastVerifiedMillis: Long = 0L,
    val status: String = "ACTIVE",
    val lastMessage: String = "",
    val maintenanceMode: Boolean = false,
    val latestVersion: String = "",
    val disabledFeatures: List<String> = emptyList()
)
