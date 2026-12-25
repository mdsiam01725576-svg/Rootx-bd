package com.example.security

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class LicenseStatus {
    ACTIVE,
    INVALID_KEY,
    DEVICE_LIMIT,
    REVOKED,
    BANNED,
    KEY_CHANGED,
    EXPIRED,
    MAINTENANCE,
    NETWORK_ERROR,
    NOT_CONFIGURED
}

data class LicenseCheckResult(
    val ok: Boolean,
    val status: LicenseStatus,
    val message: String,
    val token: String = "",
    val expiresAtMillis: Long = 0L,
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val latestVersion: String = "",
    val disabledFeatures: List<String> = emptyList(),
    val shouldForceLock: Boolean = false
)

/**
 * HTTPS-only client connecting ROOTX BD to the future Admin/License backend.
 *
 * Zero rework contract:
 * - When BuildConfig.REMOTE_API_BASE_URL is blank (or non-HTTPS), isConfigured() is false
 *   and the app cleanly stays in Local Mode using the existing SHA-256 lock screen.
 * - When BuildConfig.REMOTE_API_BASE_URL is set to an HTTPS URL (via .env / Secrets panel),
 *   the app switches seamlessly to online 1-Key-1-Device verification, remote revocation,
 *   maintenance mode, feature flags, and consent-gated support heartbeats.
 * - No admin secrets, passwords, or private tokens are ever embedded in this APK.
 */
object RemoteLicenseClient {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Returns normalized HTTPS base URL without trailing slash, or null if unset/insecure. */
    fun configuredBaseUrl(): String? {
        val raw = runCatching { BuildConfig.REMOTE_API_BASE_URL.trim() }.getOrDefault("")
        if (raw.isEmpty()) return null
        val cleaned = raw.trimEnd('/')
        if (!cleaned.startsWith("https://", ignoreCase = true)) return null
        // Reject placeholder examples just in case
        if (cleaned.contains("example.com", ignoreCase = true)) return null
        return cleaned
    }

    fun isConfigured(): Boolean = configuredBaseUrl() != null

    /**
     * Privacy-safe SHA-256 device identifier derived from packageName + ANDROID_ID.
     * Requires zero runtime permissions and never reads IMEI or phone state.
     */
    fun deviceHash(context: Context): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().ifBlank { "unknown" }
        val raw = "${context.packageName}:$androidId"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Human-friendly short ID (e.g. ABCD-EF12-3456) to share with admin for 1-device binding. */
    fun shortDeviceId(context: Context): String {
        val h = deviceHash(context).take(12).uppercase()
        return h.chunked(4).joinToString("-")
    }

    suspend fun activateKey(context: Context, key: String): LicenseCheckResult =
        withContext(Dispatchers.IO) {
            val baseUrl = configuredBaseUrl()
                ?: return@withContext LicenseCheckResult(
                    ok = false,
                    status = LicenseStatus.NOT_CONFIGURED,
                    message = "Remote server not configured."
                )

            val trimmedKey = key.trim()
            if (trimmedKey.isEmpty()) {
                return@withContext LicenseCheckResult(
                    ok = false,
                    status = LicenseStatus.INVALID_KEY,
                    message = "Please enter your license key."
                )
            }

            val payload = JSONObject().apply {
                put("key", trimmedKey)
                put("deviceHash", deviceHash(context))
                put("shortDeviceId", shortDeviceId(context))
                put("deviceModel", Build.MODEL.orEmpty())
                put("manufacturer", Build.MANUFACTURER.orEmpty())
                put("androidVersion", Build.VERSION.RELEASE.orEmpty())
                put("appVersion", BuildConfig.VERSION_NAME)
            }

            executeJsonPost(
                url = "$baseUrl/api/license/activate",
                bodyJson = payload,
                bearerToken = null,
                isVerifyCall = false
            )
        }

    suspend fun verifySession(context: Context, token: String): LicenseCheckResult =
        withContext(Dispatchers.IO) {
            val baseUrl = configuredBaseUrl()
                ?: return@withContext LicenseCheckResult(
                    ok = false,
                    status = LicenseStatus.NOT_CONFIGURED,
                    message = "Remote server not configured."
                )

            if (token.isBlank()) {
                return@withContext LicenseCheckResult(
                    ok = false,
                    status = LicenseStatus.REVOKED,
                    message = "Session missing. Please sign in again.",
                    shouldForceLock = true
                )
            }

            val payload = JSONObject().apply {
                put("deviceHash", deviceHash(context))
                put("shortDeviceId", shortDeviceId(context))
                put("appVersion", BuildConfig.VERSION_NAME)
            }

            executeJsonPost(
                url = "$baseUrl/api/license/verify",
                bodyJson = payload,
                bearerToken = token,
                isVerifyCall = true
            )
        }

    /**
     * Explicit user-consent heartbeat for remote support status.
     * Strictly NO-OP unless consentGranted == true, server is HTTPS-configured, and token is valid.
     */
    suspend fun sendHeartbeatIfConsented(
        context: Context,
        token: String,
        consentGranted: Boolean,
        usbMode: String,
        rootDetected: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (!consentGranted) return@withContext false
        val baseUrl = configuredBaseUrl() ?: return@withContext false
        if (token.isBlank()) return@withContext false

        val payload = JSONObject().apply {
            put("deviceHash", deviceHash(context))
            put("shortDeviceId", shortDeviceId(context))
            put("deviceModel", Build.MODEL.orEmpty())
            put("manufacturer", Build.MANUFACTURER.orEmpty())
            put("appVersion", BuildConfig.VERSION_NAME)
            put("usbMode", usbMode.take(40))
            put("rootDetected", rootDetected)
            put("timestampMillis", System.currentTimeMillis())
        }

        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/api/device/heartbeat")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { resp -> resp.isSuccessful }
        }.getOrDefault(false)
    }

    private fun executeJsonPost(
        url: String,
        bodyJson: JSONObject,
        bearerToken: String?,
        isVerifyCall: Boolean
    ): LicenseCheckResult {
        return try {
            val builder = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (!bearerToken.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $bearerToken")
            }

            httpClient.newCall(builder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()

                val statusCodeStr = json?.optString("status").orEmpty().uppercase()
                val serverMessage = json?.optString("message").orEmpty()
                val maintenanceMode = json?.optBoolean("maintenanceMode", false) ?: false
                val maintenanceMsg = json?.optString("maintenanceMessage").orEmpty()
                val latestVersion = json?.optString("latestVersion").orEmpty()
                val disabledList = parseStringList(json?.optJSONArray("disabledFeatures"))

                if (maintenanceMode) {
                    return LicenseCheckResult(
                        ok = false,
                        status = LicenseStatus.MAINTENANCE,
                        message = maintenanceMsg.ifBlank {
                            serverMessage.ifBlank { "Server is under maintenance. Try again later." }
                        },
                        maintenanceMode = true,
                        maintenanceMessage = maintenanceMsg,
                        latestVersion = latestVersion,
                        disabledFeatures = disabledList,
                        shouldForceLock = true
                    )
                }

                if (response.isSuccessful && (json?.optBoolean("ok", true) == true)) {
                    val token = json.optString("token").orEmpty().ifBlank { bearerToken.orEmpty() }
                    val expiresAt = json.optLong("expiresAtMillis", 0L)
                    return LicenseCheckResult(
                        ok = true,
                        status = LicenseStatus.ACTIVE,
                        message = serverMessage.ifBlank { "License active" },
                        token = token,
                        expiresAtMillis = expiresAt,
                        maintenanceMode = false,
                        latestVersion = latestVersion,
                        disabledFeatures = disabledList,
                        shouldForceLock = false
                    )
                }

                val mappedStatus = mapServerStatus(statusCodeStr, response.code, isVerifyCall)
                val forceLock = mappedStatus in setOf(
                    LicenseStatus.REVOKED,
                    LicenseStatus.BANNED,
                    LicenseStatus.KEY_CHANGED,
                    LicenseStatus.EXPIRED,
                    LicenseStatus.DEVICE_LIMIT,
                    LicenseStatus.MAINTENANCE
                )
                val fallbackMsg = when (mappedStatus) {
                    LicenseStatus.INVALID_KEY -> "Invalid license key."
                    LicenseStatus.DEVICE_LIMIT -> "This key is already bound to another device."
                    LicenseStatus.REVOKED -> "This device access was removed by admin."
                    LicenseStatus.BANNED -> "This device has been banned by admin."
                    LicenseStatus.KEY_CHANGED -> "Password/key was changed by admin. Enter the new key."
                    LicenseStatus.EXPIRED -> "License expired. Contact admin for renewal."
                    LicenseStatus.MAINTENANCE -> "Server is under maintenance."
                    else -> "Server rejected request (${response.code})."
                }

                LicenseCheckResult(
                    ok = false,
                    status = mappedStatus,
                    message = serverMessage.ifBlank { fallbackMsg },
                    maintenanceMode = false,
                    latestVersion = latestVersion,
                    disabledFeatures = disabledList,
                    shouldForceLock = forceLock
                )
            }
        } catch (e: Exception) {
            LicenseCheckResult(
                ok = false,
                status = LicenseStatus.NETWORK_ERROR,
                message = "Network error: ${e.message?.take(80) ?: "Cannot reach server"}",
                // Never lock out an active user solely because of a transient connection drop during verify
                shouldForceLock = false
            )
        }
    }

    private fun mapServerStatus(
        statusText: String,
        httpCode: Int,
        isVerifyCall: Boolean
    ): LicenseStatus = when (statusText) {
        "ACTIVE", "OK" -> LicenseStatus.ACTIVE
        "INVALID_KEY", "WRONG_KEY" -> LicenseStatus.INVALID_KEY
        "DEVICE_LIMIT", "ALREADY_BOUND", "MAX_DEVICES" -> LicenseStatus.DEVICE_LIMIT
        "REVOKED", "REMOVED", "UNAUTHORIZED" -> LicenseStatus.REVOKED
        "BANNED", "BLOCKED" -> LicenseStatus.BANNED
        "KEY_CHANGED", "PASSWORD_CHANGED" -> LicenseStatus.KEY_CHANGED
        "EXPIRED" -> LicenseStatus.EXPIRED
        "MAINTENANCE" -> LicenseStatus.MAINTENANCE
        else -> when (httpCode) {
            401 -> if (isVerifyCall) LicenseStatus.REVOKED else LicenseStatus.INVALID_KEY
            403 -> LicenseStatus.BANNED
            409 -> LicenseStatus.DEVICE_LIMIT
            503 -> LicenseStatus.MAINTENANCE
            else -> LicenseStatus.NETWORK_ERROR
        }
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim().lowercase()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }
}
