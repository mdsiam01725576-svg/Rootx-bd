package com.example.hardware

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

sealed class XiaomiApplyOutcome {
    data class Approved(val message: String) : XiaomiApplyOutcome()
    data class Eligible(val message: String, val buttonState: Int) : XiaomiApplyOutcome()
    data class QuotaReached(val message: String, val deadline: String?) : XiaomiApplyOutcome()
    data class Blocked(val message: String, val deadline: String?) : XiaomiApplyOutcome()
    data class AuthExpired(val message: String) : XiaomiApplyOutcome()
    data class Failed(val message: String) : XiaomiApplyOutcome()
}

object XiaomiUnlockApplyClient {
    private const val BASE_URL = "https://sgp-api.buy.mi.com/bbs/api/global"
    private const val STATE_ENDPOINT = "$BASE_URL/user/bl-switch/state"
    private const val APPLY_ENDPOINT = "$BASE_URL/apply/bl-auth"

    private const val APP_VERSION_CODE = "500411"
    private const val APP_VERSION_NAME = "5.4.11"

    fun generateDeviceId(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02X".format(it) }
    }

    suspend fun checkEligibility(
        serviceToken: String,
        deviceId: String
    ): XiaomiApplyOutcome = withContext(Dispatchers.IO) {
        if (serviceToken.isBlank()) {
            return@withContext XiaomiApplyOutcome.AuthExpired("Login required")
        }
        runCatching {
            val conn = openConnection(STATE_ENDPOINT, "GET", serviceToken, deviceId)
            try {
                val code = conn.responseCode
                val body = readBody(conn, code)
                if (code == 401 || code == 403) {
                    return@runCatching XiaomiApplyOutcome.AuthExpired("Session expired — login again")
                }
                parseStateResponse(body, code)
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            XiaomiApplyOutcome.Failed(err.message ?: "Network error")
        }
    }

    suspend fun applyOnce(
        serviceToken: String,
        deviceId: String
    ): XiaomiApplyOutcome = withContext(Dispatchers.IO) {
        if (serviceToken.isBlank()) {
            return@withContext XiaomiApplyOutcome.AuthExpired("Login required")
        }
        runCatching {
            val conn = openConnection(APPLY_ENDPOINT, "POST", serviceToken, deviceId).apply {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            try {
                conn.outputStream.use { out ->
                    out.write("""{"is_retry":true}""".toByteArray(Charsets.UTF_8))
                }
                val code = conn.responseCode
                val body = readBody(conn, code)
                if (code == 401 || code == 403) {
                    return@runCatching XiaomiApplyOutcome.AuthExpired("Session expired — login again")
                }
                parseApplyResponse(body, code)
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            XiaomiApplyOutcome.Failed(err.message ?: "Network error")
        }
    }

    private fun openConnection(
        endpoint: String,
        method: String,
        serviceToken: String,
        deviceId: String
    ): HttpURLConnection {
        return (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 12_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "okhttp/4.12.0")
            setRequestProperty(
                "Cookie",
                "new_bbs_serviceToken=$serviceToken;versionCode=$APP_VERSION_CODE;versionName=$APP_VERSION_NAME;deviceId=$deviceId"
            )
        }
    }

    private fun readBody(conn: HttpURLConnection, httpCode: Int): String {
        val stream = if (httpCode in 200..299) conn.inputStream else conn.errorStream
        return stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
    }

    private fun parseStateResponse(body: String, httpCode: Int): XiaomiApplyOutcome {
        if (body.isBlank()) return XiaomiApplyOutcome.Failed("Empty reply (HTTP $httpCode)")
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return XiaomiApplyOutcome.Failed("Bad reply (HTTP $httpCode)")
        val code = json.optInt("code", -1)
        val msg = json.optString("msg").ifBlank { json.optString("message") }
        if (code == 100004 || code == 401) {
            return XiaomiApplyOutcome.AuthExpired("Session expired — login again")
        }
        val data = json.optJSONObject("data")
        if (code != 0 || data == null) {
            return XiaomiApplyOutcome.Failed(msg.ifBlank { "Error code $code" })
        }
        val isPass = data.optInt("is_pass", 0)
        val buttonState = data.optInt("button_state", 0)
        val deadline = data.optString("deadline_format").ifBlank { null }

        return when {
            isPass == 1 -> XiaomiApplyOutcome.Approved("Already Approved${deadline?.let { " (until $it)" }.orEmpty()}")
            buttonState == 1 -> XiaomiApplyOutcome.Eligible("Ready to apply", buttonState)
            buttonState == 2 -> XiaomiApplyOutcome.Blocked("Blocked${deadline?.let { " until $it" }.orEmpty()}", deadline)
            buttonState == 3 -> XiaomiApplyOutcome.Blocked("Account < 30 days", deadline)
            else -> XiaomiApplyOutcome.Eligible("Status: pass=$isPass, btn=$buttonState", buttonState)
        }
    }

    private fun parseApplyResponse(body: String, httpCode: Int): XiaomiApplyOutcome {
        if (body.isBlank()) return XiaomiApplyOutcome.Failed("Empty reply (HTTP $httpCode)")
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return XiaomiApplyOutcome.Failed("Bad reply (HTTP $httpCode)")
        val code = json.optInt("code", -1)
        val msg = json.optString("msg").ifBlank { json.optString("message") }
        if (code == 100004 || code == 401) {
            return XiaomiApplyOutcome.AuthExpired("Session expired — login again")
        }
        val data = json.optJSONObject("data")
        if (code != 0 || data == null) {
            return XiaomiApplyOutcome.Failed(msg.ifBlank { "Error code $code" })
        }
        val applyResult = data.optInt("apply_result", -1)
        val deadline = data.optString("deadline_format").ifBlank { null }
        val desc = data.optString("description").ifBlank { msg }

        return when (applyResult) {
            1 -> XiaomiApplyOutcome.Approved("APPROVED${deadline?.let { " (until $it)" }.orEmpty()}")
            3 -> XiaomiApplyOutcome.QuotaReached(
                "Quota full${deadline?.let { " • retry $it" }.orEmpty()}",
                deadline
            )
            4 -> XiaomiApplyOutcome.Blocked(
                "Blocked${deadline?.let { " until $it" }.orEmpty()}",
                deadline
            )
            else -> XiaomiApplyOutcome.Failed(desc.ifBlank { "Result: $applyResult" })
        }
    }
}
