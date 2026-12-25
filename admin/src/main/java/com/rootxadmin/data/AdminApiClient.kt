package com.rootxadmin.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * HTTPS-only OkHttp client for all ROOTX BD Admin API endpoints defined in docs/ADMIN_API_CONTRACT.md.
 */
object AdminApiClient {

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Validates and normalizes an HTTPS base URL (rejects HTTP, credentials in URL, and empty hosts). */
    fun normalizeHttpsUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        if (uri.host.isNullOrBlank()) return null
        if (uri.userInfo != null) return null
        return trimmed
    }

    suspend fun checkBootstrapStatus(serverUrl: String): ApiResult<BootstrapStatus> =
        requestJson(
            serverUrl = serverUrl,
            method = "GET",
            path = "/api/admin/bootstrap-status",
            token = null,
            body = null
        ) { json ->
            BootstrapStatus(
                setupRequired = json.optBoolean("setupRequired", false),
                envManaged = json.optBoolean("envManaged", false),
                adminUsernameHint = json.optString("usernameHint", "admin")
            )
        }

    suspend fun setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String
    ): ApiResult<AdminAuthSession> =
        requestJson(
            serverUrl = serverUrl,
            method = "POST",
            path = "/api/admin/setup",
            token = null,
            body = JSONObject().apply {
                put("username", username.trim())
                put("password", password)
            }
        ) { json ->
            AdminAuthSession(
                serverUrl = serverUrl.trim().trimEnd('/'),
                token = json.optString("token"),
                username = json.optString("username", username.trim()),
                expiresAtMillis = json.optLong("expiresAtMillis", 0L)
            )
        }

    suspend fun login(
        serverUrl: String,
        username: String,
        password: String
    ): ApiResult<AdminAuthSession> =
        requestJson(
            serverUrl = serverUrl,
            method = "POST",
            path = "/api/admin/login",
            token = null,
            body = JSONObject().apply {
                put("username", username.trim())
                put("password", password)
            }
        ) { json ->
            AdminAuthSession(
                serverUrl = serverUrl.trim().trimEnd('/'),
                token = json.optString("token"),
                username = json.optString("username", username.trim()),
                expiresAtMillis = json.optLong("expiresAtMillis", 0L)
            )
        }

    suspend fun logout(session: AdminAuthSession): ApiResult<Unit> =
        requestJson(
            serverUrl = session.serverUrl,
            method = "POST",
            path = "/api/admin/logout",
            token = session.token,
            body = JSONObject()
        ) { Unit }

    suspend fun fetchSummary(session: AdminAuthSession): ApiResult<AdminSummary> =
        requestJson(session.serverUrl, "GET", "/api/admin/summary", session.token, null) { json ->
            AdminSummary(
                totalKeys = json.optInt("totalKeys", 0),
                activeKeys = json.optInt("activeKeys", 0),
                totalDevices = json.optInt("totalDevices", 0),
                activeDevices = json.optInt("activeDevices", 0),
                bannedDevices = json.optInt("bannedDevices", 0),
                revokedDevices = json.optInt("revokedDevices", 0),
                maintenanceMode = json.optBoolean("maintenanceMode", false),
                latestVersion = json.optString("latestVersion", "1.0"),
                disabledFeaturesCount = json.optInt("disabledFeaturesCount", 0)
            )
        }

    suspend fun fetchKeys(session: AdminAuthSession): ApiResult<List<LicenseKeyItem>> =
        requestJson(session.serverUrl, "GET", "/api/admin/keys", session.token, null) { json ->
            val arr = json.optJSONArray("keys") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        LicenseKeyItem(
                            id = o.optString("id"),
                            label = o.optString("label"),
                            maxDevices = o.optInt("maxDevices", 1),
                            boundDevicesCount = o.optInt("boundDevicesCount", 0),
                            active = o.optBoolean("active", true),
                            keyVersion = o.optInt("keyVersion", 1),
                            expiresAtMillis = o.optLong("expiresAtMillis", 0L),
                            createdAtMillis = o.optLong("createdAtMillis", 0L),
                            keyHint = o.optString("keyHint", "••••")
                        )
                    )
                }
            }
        }

    suspend fun createKey(
        session: AdminAuthSession,
        rawKey: String,
        label: String,
        maxDevices: Int,
        expiresAtMillis: Long
    ): ApiResult<LicenseKeyItem> =
        requestJson(
            serverUrl = session.serverUrl,
            method = "POST",
            path = "/api/admin/keys",
            token = session.token,
            body = JSONObject().apply {
                put("key", rawKey.trim())
                put("label", label.trim())
                put("maxDevices", maxDevices.coerceIn(1, 500))
                put("expiresAtMillis", expiresAtMillis)
            }
        ) { json ->
            val o = json.optJSONObject("key") ?: json
            LicenseKeyItem(
                id = o.optString("id"),
                label = o.optString("label"),
                maxDevices = o.optInt("maxDevices", maxDevices),
                boundDevicesCount = o.optInt("boundDevicesCount", 0),
                active = o.optBoolean("active", true),
                keyVersion = o.optInt("keyVersion", 1),
                expiresAtMillis = o.optLong("expiresAtMillis", expiresAtMillis),
                createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis()),
                keyHint = o.optString("keyHint", "••••")
            )
        }

    suspend fun updateKey(
        session: AdminAuthSession,
        keyId: String,
        newKey: String? = null,
        label: String? = null,
        maxDevices: Int? = null,
        active: Boolean? = null,
        expiresAtMillis: Long? = null
    ): ApiResult<Unit> =
        requestJson(
            serverUrl = session.serverUrl,
            method = "PATCH",
            path = "/api/admin/keys/${java.net.URLEncoder.encode(keyId, "UTF-8")}",
            token = session.token,
            body = JSONObject().apply {
                if (!newKey.isNullOrBlank()) put("newKey", newKey.trim())
                if (label != null) put("label", label.trim())
                if (maxDevices != null) put("maxDevices", maxDevices.coerceIn(1, 500))
                if (active != null) put("active", active)
                if (expiresAtMillis != null) put("expiresAtMillis", expiresAtMillis)
            }
        ) { Unit }

    suspend fun deleteKey(session: AdminAuthSession, keyId: String): ApiResult<Unit> =
        requestJson(
            serverUrl = session.serverUrl,
            method = "DELETE",
            path = "/api/admin/keys/${java.net.URLEncoder.encode(keyId, "UTF-8")}",
            token = session.token,
            body = null
        ) { Unit }

    suspend fun fetchDevices(session: AdminAuthSession): ApiResult<List<BoundDeviceItem>> =
        requestJson(session.serverUrl, "GET", "/api/admin/devices", session.token, null) { json ->
            val arr = json.optJSONArray("devices") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        BoundDeviceItem(
                            deviceHash = o.optString("deviceHash"),
                            shortDeviceId = o.optString("shortDeviceId"),
                            licenseKeyId = o.optString("licenseKeyId").takeIf { it.isNotBlank() },
                            licenseLabel = o.optString("licenseLabel"),
                            deviceModel = o.optString("deviceModel"),
                            manufacturer = o.optString("manufacturer"),
                            androidVersion = o.optString("androidVersion"),
                            appVersion = o.optString("appVersion"),
                            status = o.optString("status", "ACTIVE").uppercase(),
                            lastUsbMode = o.optString("lastUsbMode", "NONE"),
                            lastRootDetected = o.optBoolean("lastRootDetected", false),
                            lastSeenMillis = o.optLong("lastSeenMillis", 0L),
                            boundAtMillis = o.optLong("boundAtMillis", 0L)
                        )
                    )
                }
            }
        }

    suspend fun removeDevice(session: AdminAuthSession, deviceHash: String): ApiResult<Unit> =
        requestJson(
            serverUrl = session.serverUrl,
            method = "POST",
            path = "/api/admin/devices/${java.net.URLEncoder.encode(deviceHash, "UTF-8")}/remove",
            token = session.token,
            body = JSONObject()
        ) { Unit }

    suspend fun setDeviceBanned(
        session: AdminAuthSession,
        deviceHash: String,
        banned: Boolean
    ): ApiResult<Unit> =
        requestJson(
            serverUrl = session.serverUrl,
            method = "POST",
            path = "/api/admin/devices/${java.net.URLEncoder.encode(deviceHash, "UTF-8")}/ban",
            token = session.token,
            body = JSONObject().apply { put("banned", banned) }
        ) { Unit }

    suspend fun fetchConfig(session: AdminAuthSession): ApiResult<RemoteAppConfig> =
        requestJson(session.serverUrl, "GET", "/api/admin/config", session.token, null) { json ->
            val arr = json.optJSONArray("disabledFeatures") ?: JSONArray()
            val disabled = buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim().lowercase()
                    if (v.isNotEmpty()) add(v)
                }
            }
            RemoteAppConfig(
                maintenanceMode = json.optBoolean("maintenanceMode", false),
                maintenanceMessage = json.optString("maintenanceMessage", ""),
                latestVersion = json.optString("latestVersion", "1.0"),
                disabledFeatures = disabled,
                updatedAtMillis = json.optLong("updatedAtMillis", 0L)
            )
        }

    suspend fun updateConfig(
        session: AdminAuthSession,
        config: RemoteAppConfig
    ): ApiResult<RemoteAppConfig> =
        requestJson(
            serverUrl = session.serverUrl,
            method = "PUT",
            path = "/api/admin/config",
            token = session.token,
            body = JSONObject().apply {
                put("maintenanceMode", config.maintenanceMode)
                put("maintenanceMessage", config.maintenanceMessage.trim())
                put("latestVersion", config.latestVersion.trim())
                put("disabledFeatures", JSONArray(config.disabledFeatures))
            }
        ) { json ->
            val arr = json.optJSONArray("disabledFeatures") ?: JSONArray()
            val disabled = buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim().lowercase()
                    if (v.isNotEmpty()) add(v)
                }
            }
            RemoteAppConfig(
                maintenanceMode = json.optBoolean("maintenanceMode", config.maintenanceMode),
                maintenanceMessage = json.optString("maintenanceMessage", config.maintenanceMessage),
                latestVersion = json.optString("latestVersion", config.latestVersion),
                disabledFeatures = disabled,
                updatedAtMillis = json.optLong("updatedAtMillis", System.currentTimeMillis())
            )
        }

    suspend fun fetchAuditLogs(session: AdminAuthSession): ApiResult<List<AuditLogItem>> =
        requestJson(session.serverUrl, "GET", "/api/admin/audit-logs", session.token, null) { json ->
            val arr = json.optJSONArray("logs") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        AuditLogItem(
                            id = o.optString("id"),
                            adminUsername = o.optString("adminUsername", "admin"),
                            action = o.optString("action"),
                            target = o.optString("target"),
                            detail = o.optString("detail"),
                            createdAtMillis = o.optLong("createdAtMillis", 0L)
                        )
                    )
                }
            }
        }

    private suspend fun <T> requestJson(
        serverUrl: String,
        method: String,
        path: String,
        token: String?,
        body: JSONObject?,
        parser: (JSONObject) -> T
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        val base = normalizeHttpsUrl(serverUrl)
            ?: return@withContext ApiResult(ok = false, message = "Enter a valid https:// server URL.")

        val reqBuilder = Request.Builder()
            .url("$base$path")
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        val reqBody = body?.toString()?.toRequestBody(JSON_MEDIA)
        when (method.uppercase()) {
            "GET" -> reqBuilder.get()
            "POST" -> reqBuilder.post(reqBody ?: "".toRequestBody(JSON_MEDIA))
            "PUT" -> reqBuilder.put(reqBody ?: "".toRequestBody(JSON_MEDIA))
            "PATCH" -> reqBuilder.patch(reqBody ?: "".toRequestBody(JSON_MEDIA))
            "DELETE" -> if (reqBody != null) reqBuilder.delete(reqBody) else reqBuilder.delete()
            else -> return@withContext ApiResult(ok = false, message = "Unsupported method")
        }

        try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
                val msg = json.optString("message")

                if (resp.code == 401 && !token.isNullOrBlank()) {
                    return@withContext ApiResult(
                        ok = false,
                        message = msg.ifBlank { "Admin session expired. Please sign in again." },
                        unauthorized = true
                    )
                }

                if (!resp.isSuccessful || !json.optBoolean("ok", true)) {
                    return@withContext ApiResult(
                        ok = false,
                        message = msg.ifBlank { "Server error (${resp.code})" }
                    )
                }

                ApiResult(
                    ok = true,
                    data = parser(json),
                    message = msg
                )
            }
        } catch (e: Exception) {
            ApiResult(
                ok = false,
                message = "Connection failed: ${e.message?.take(80) ?: "Server unreachable"}"
            )
        }
    }
}
