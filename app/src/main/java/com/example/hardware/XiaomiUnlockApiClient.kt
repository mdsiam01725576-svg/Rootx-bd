package com.example.hardware

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.TreeMap
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class XiaomiUnlockSession(
    val userId: String,
    val cUserId: String,
    val ssecurity: String,
    val serviceToken: String,
    val passToken: String = ""
)

sealed interface XiaomiServerUnlockOutcome {
    data class Authorized(
        val encryptDataHex: String,
        val encryptDataBytes: ByteArray,
        val description: String,
        val hostUsed: String
    ) : XiaomiServerUnlockOutcome

    data class WaitingPeriod(
        val hoursRemaining: Int,
        val targetMillis: Long,
        val code: Int,
        val message: String,
        val hostUsed: String
    ) : XiaomiServerUnlockOutcome

    data class SessionExpired(val message: String, val code: Int = 10013) : XiaomiServerUnlockOutcome

    data class Failed(
        val code: Int,
        val message: String,
        val fixHint: String,
        val hostUsed: String = ""
    ) : XiaomiServerUnlockOutcome
}

/**
 * Real Xiaomi MiUnlock `unlockApi` protocol client (matches official Mi Unlock Tool & miunlock-webtool):
 *  1) Exchange `passToken + userId` via `account.xiaomi.com/pass/serviceLogin?sid=unlockApi&_json=true`
 *     to acquire `ssecurity`, `nonce`, `cUserId`, and `serviceToken`.
 *  2) Request server nonce via `POST /api/v2/nonce`.
 *  3) Request signed unlock ticket via `POST /api/v3/ahaUnlock` (HMAC-SHA1 + AES-128-CBC + SHA1).
 *  4) Return either official `encryptData` bytes (for USB Fastboot `download` + `oem unlock`)
 *     or exact Xiaomi waiting period / error code.
 */
object XiaomiUnlockApiClient {
    private const val PASSPORT_LOGIN_URL =
        "https://account.xiaomi.com/pass/serviceLogin?sid=unlockApi&_json=true"
    private const val UNLOCK_SID = "miui_unlocktool_client"
    private const val CLIENT_ID = "2"
    private const val CLIENT_VERSION = "7.6.727.43"
    private const val USER_AGENT = "XiaomiPCSuite"
    private const val JSON_PREFIX = "&&&START&&&"

    // Public protocol framing constants defined by Xiaomi's MiUnlock client protocol
    private const val PROTOCOL_IV = "0102030405060708"
    private const val PROTOCOL_HMAC_KEY =
        "2tBeoEyJTunmWUGq7bQH2Abn0k2NhhurOaqBfyxCuLVgn4AVj7swcawe53uDUno"

    private val random = SecureRandom()

    /**
     * Exchanges a Xiaomi Passport `passToken` + `userId` into an official `unlockApi`
     * session (`ssecurity`, `cUserId`, `serviceToken`).
     */
    suspend fun exchangePassTokenForUnlockSession(
        passToken: String,
        userId: String,
        deviceId: String
    ): Result<XiaomiUnlockSession> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanPass = passToken.trim()
            val cleanUid = userId.trim()
            require(cleanPass.isNotBlank()) { "passToken is required for MiUnlock session." }
            val cookie = buildString {
                append("passToken=").append(cleanPass)
                if (cleanUid.isNotBlank()) append("; userId=").append(cleanUid)
                if (deviceId.isNotBlank()) append("; deviceId=").append(deviceId)
            }

            val loginConn = (URL(PASSPORT_LOGIN_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Cookie", cookie)
                setRequestProperty("Accept", "application/json")
            }
            val loginBody = readResponseBody(loginConn)
            val loginHeaders = loginConn.headerFields
            loginConn.disconnect()

            val jsonText = loginBody.removePrefix(JSON_PREFIX).trim()
            val obj = JSONObject(jsonText)
            val code = obj.optInt("code", -1)
            if (code != 0) {
                val desc = obj.optString("desc").ifBlank { "Xiaomi Passport rejected passToken (code $code)." }
                error("$desc — Sign in again via Mi Login or import a fresh passToken.")
            }

            val ssecurity = obj.optString("ssecurity")
            val nonce = obj.opt("nonce")?.toString().orEmpty()
            val location = obj.optString("location")
            val resolvedUid = obj.opt("userId")?.toString()?.ifBlank { cleanUid } ?: cleanUid
            val cUserId = obj.optString("cUserId").ifBlank { resolvedUid }

            if (ssecurity.isBlank() || location.isBlank() || nonce.isBlank()) {
                error("Incomplete Xiaomi unlockApi login response (missing ssecurity/location). Re-login with Mi Account.")
            }

            val clientSign = sha1Base64("nonce=$nonce&$ssecurity")
            val sep = if (location.contains("?")) "&" else "?"
            val verifyUrl = "$location${sep}clientSign=${urlEncode(clientSign)}"

            val locConn = (URL(verifyUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Cookie", cookie)
            }
            val locHeaders = locConn.headerFields
            locConn.disconnect()

            val serviceToken = extractCookie(locHeaders, "serviceToken")
                ?: extractCookie(loginHeaders, "serviceToken")
                ?: error("Xiaomi did not return an unlockApi serviceToken cookie. Try signing in again.")

            XiaomiUnlockSession(
                userId = resolvedUid,
                cUserId = cUserId,
                ssecurity = ssecurity,
                serviceToken = serviceToken,
                passToken = cleanPass
            )
        }
    }

    /**
     * Full MiUnlock server handshake: `/api/v2/nonce` -> `/api/v3/ahaUnlock`.
     * Never wipes the phone; returns signed `encryptData` bytes or exact waiting hours/error.
     */
    suspend fun requestUnlockData(
        session: XiaomiUnlockSession,
        primaryHost: String,
        productCodename: String,
        fastbootToken: String,
        deviceId: String,
        regionCode: String
    ): XiaomiServerUnlockOutcome = withContext(Dispatchers.IO) {
        val cleanProduct = productCodename.trim()
        val cleanToken = fastbootToken.trim()
        if (cleanProduct.isBlank()) {
            return@withContext XiaomiServerUnlockOutcome.Failed(
                code = -1,
                message = "Device codename (product) missing.",
                fixHint = "Connect phone in Fastboot mode via USB OTG and tap Read Fastboot first."
            )
        }
        if (cleanToken.isBlank()) {
            return@withContext XiaomiServerUnlockOutcome.Failed(
                code = -2,
                message = "Fastboot unlock token (getvar:token) missing.",
                fixHint = "Ensure phone is in Fastboot mode and supports 'getvar token'."
            )
        }
        if (session.ssecurity.isBlank() || session.serviceToken.isBlank()) {
            return@withContext XiaomiServerUnlockOutcome.SessionExpired(
                "Missing unlockApi ssecurity/serviceToken. Sign in via Mi Login (or import #session)."
            )
        }

        val normalizedPrimary = normalizeHost(primaryHost)
        val hostsToTry = buildList {
            add(normalizedPrimary)
            val globalFallback = "unlock.update.intl.miui.com"
            if (normalizedPrimary != globalFallback) add(globalFallback)
        }

        var lastOutcome: XiaomiServerUnlockOutcome? = null
        for (host in hostsToTry) {
            val outcome = runCatching {
                callUnlockHost(
                    host = host,
                    session = session,
                    productCodename = cleanProduct,
                    fastbootToken = cleanToken,
                    deviceId = deviceId,
                    regionCode = regionCode
                )
            }.getOrElse { err ->
                XiaomiServerUnlockOutcome.Failed(
                    code = -10,
                    message = err.message ?: "Network error contacting $host",
                    fixHint = "Check internet connection or try again in a moment.",
                    hostUsed = host
                )
            }

            lastOutcome = outcome
            // Stop immediately on decisive outcomes (authorized, waiting, auth expired, or Xiaomi business error)
            when (outcome) {
                is XiaomiServerUnlockOutcome.Authorized,
                is XiaomiServerUnlockOutcome.WaitingPeriod,
                is XiaomiServerUnlockOutcome.SessionExpired -> return@withContext outcome
                is XiaomiServerUnlockOutcome.Failed -> {
                    if (outcome.code > 0 && outcome.code != 10000) return@withContext outcome
                }
            }
        }
        lastOutcome ?: XiaomiServerUnlockOutcome.Failed(-99, "No response from Xiaomi unlock server.", "Try again.")
    }

    private fun callUnlockHost(
        host: String,
        session: XiaomiUnlockSession,
        productCodename: String,
        fastbootToken: String,
        deviceId: String,
        regionCode: String
    ): XiaomiServerUnlockOutcome {
        val ssecBytes = Base64.decode(session.ssecurity.trim(), Base64.DEFAULT)
        require(ssecBytes.size == 16) { "Invalid ssecurity length (${ssecBytes.size} bytes; expected 16)." }

        // Step 1: Request nonce from /api/v2/nonce
        val nonceParams = linkedMapOf(
            "r" to randomLowerLetters(16),
            "sid" to UNLOCK_SID
        )
        val nonceJson = signedPost(
            host = host,
            path = "/api/v2/nonce",
            params = nonceParams,
            session = session,
            ssecBytes = ssecBytes
        )
        val nonceCode = nonceJson.optInt("code", -1)
        val serverNonce = nonceJson.optString("nonce")
        if (nonceCode != 0 || serverNonce.isBlank()) {
            return mapServerError(
                code = nonceCode,
                rawDesc = nonceJson.optString("descEN").ifBlank { nonceJson.optString("description") },
                host = host
            )
        }

        // Step 2: Request signed unlock ticket from /api/v3/ahaUnlock
        val pcId = md5Hex(deviceId.ifBlank { "rootx-bd-android" })
        val deviceInfo = JSONObject().apply {
            put("boardVersion", "")
            put("deviceName", "")
            put("product", productCodename)
            put("socId", "")
        }
        val payloadData = JSONObject().apply {
            put("clientId", CLIENT_ID)
            put("clientVersion", CLIENT_VERSION)
            put("language", "en")
            put("operate", "unlock")
            put("pcId", pcId)
            put("region", if (regionCode.equals("CN", true)) "CN" else "")
            put("deviceInfo", deviceInfo)
            put("deviceToken", fastbootToken)
        }.toString()

        val unlockParams = linkedMapOf(
            "appId" to "1",
            "data" to payloadData,
            "nonce" to serverNonce,
            "sid" to UNLOCK_SID
        )
        val unlockJson = signedPost(
            host = host,
            path = "/api/v3/ahaUnlock",
            params = unlockParams,
            session = session,
            ssecBytes = ssecBytes
        )
        val code = unlockJson.optInt("code", -1)
        val desc = unlockJson.optString("descEN")
            .ifBlank { unlockJson.optString("description") }
            .ifBlank { unlockJson.optString("descCN") }
            .ifBlank { "Xiaomi server code $code" }

        if (code == 0) {
            val encHex = unlockJson.optString("encryptData").trim()
            val bytes = hexToBytes(encHex)
            if (bytes != null && bytes.isNotEmpty()) {
                return XiaomiServerUnlockOutcome.Authorized(
                    encryptDataHex = encHex,
                    encryptDataBytes = bytes,
                    description = desc.ifBlank { "Authorized by Xiaomi" },
                    hostUsed = host
                )
            }
            return XiaomiServerUnlockOutcome.Failed(
                code = 0,
                message = "Server returned code 0 but empty encryptData.",
                fixHint = "Reconnect Fastboot and try again.",
                hostUsed = host
            )
        }

        // Check waiting period response (typically code 20036 with hours in descEN)
        val waitHours = extractWaitHours(unlockJson, desc)
        if (code == 20036 || waitHours != null) {
            val hours = (waitHours ?: 168).coerceAtLeast(1)
            val targetMs = System.currentTimeMillis() + hours * 3_600_000L
            return XiaomiServerUnlockOutcome.WaitingPeriod(
                hoursRemaining = hours,
                targetMillis = targetMs,
                code = code,
                message = desc.ifBlank { "Please unlock $hours hours later." },
                hostUsed = host
            )
        }

        return mapServerError(code, desc, host)
    }

    private fun signedPost(
        host: String,
        path: String,
        params: Map<String, String>,
        session: XiaomiUnlockSession,
        ssecBytes: ByteArray
    ): JSONObject {
        val sortedPlain = TreeMap<String, String>(params)
        val plainQuery = sortedPlain.entries.joinToString("&") { "${it.key}=${it.value}" }
        val signData = "POST\n$path\n$plainQuery"
        val hmacHex = hmacSha1Hex(PROTOCOL_HMAC_KEY, signData)

        val withSign = TreeMap<String, String>(sortedPlain)
        withSign["sign"] = hmacHex

        val encrypted = TreeMap<String, String>()
        for ((k, v) in withSign) {
            encrypted[k] = aesCbcEncryptBase64(v, ssecBytes)
        }
        val encQuery = encrypted.entries.joinToString("&") { "${it.key}=${it.value}" }
        val shaSig = sha1Base64("POST&$path&$encQuery&${session.ssecurity.trim()}")
        encrypted["signature"] = shaSig

        val formBody = encrypted.entries.joinToString("&") {
            "${urlEncode(it.key)}=${urlEncode(it.value)}"
        }.toByteArray(Charsets.UTF_8)

        val cookie = buildString {
            append("serviceToken=").append(session.serviceToken.trim())
            if (session.userId.isNotBlank()) append("; userId=").append(session.userId.trim())
            if (session.cUserId.isNotBlank()) append("; cUserId=").append(session.cUserId.trim())
        }

        val conn = (URL("https://$host$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 18_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("Cookie", cookie)
        }
        conn.outputStream.use { it.write(formBody) }

        val rawResp = readResponseBody(conn).trim()
        conn.disconnect()

        if (rawResp.isBlank()) error("Empty response from $host$path")
        if (rawResp.startsWith("{")) return JSONObject(rawResp)
        if (rawResp.startsWith(JSON_PREFIX)) return JSONObject(rawResp.removePrefix(JSON_PREFIX).trim())

        val decrypted = aesCbcDecryptBase64(rawResp, ssecBytes).trim()
        return JSONObject(decrypted)
    }

    private fun mapServerError(code: Int, rawDesc: String, host: String): XiaomiServerUnlockOutcome {
        if (code == 10013 || code == 10008 || code == 20032 || rawDesc.contains("re-login", true) || rawDesc.contains("token expired", true)) {
            return XiaomiServerUnlockOutcome.SessionExpired(
                message = "Xiaomi session expired ($code): $rawDesc",
                code = code
            )
        }
        val hint = when (code) {
            20030 -> "Check your Xiaomi account: it must be active for 30+ days / wait before unlocking another device."
            20031, 20041 -> "Device not bound! Turn ON Mobile Data (OFF Wi-Fi), open Developer Options > Mi Unlock Status > 'Add account and device'."
            20033 -> "Account verification required or region mismatch. Verify phone/email on account.xiaomi.com."
            20034 -> "Current Mi Account cannot unlock this device. Use the account bound in Mi Unlock Status."
            20035 -> "Official client version check failed — update Unlock Tool."
            20036 -> "Waiting period still active. Do NOT sign out of Mi Account on the phone."
            20045 -> "This Mi Account is not authorized for HyperOS unlock. Apply permission in Mi Community first (Apply Permission tab)."
            20091 -> "Bind Error (20091): Bind this device in Developer Options > Mi Unlock Status using SIM Mobile Data."
            10000 -> "Invalid request signature or session mismatch. Re-login to Xiaomi Account."
            else -> "Follow the Xiaomi message above and verify Mi Unlock Status binding on the phone."
        }
        return XiaomiServerUnlockOutcome.Failed(
            code = code,
            message = rawDesc.ifBlank { "Xiaomi error code $code" },
            fixHint = hint,
            hostUsed = host
        )
    }

    private fun extractWaitHours(json: JSONObject, desc: String): Int? {
        val dataObj = json.optJSONObject("data")
        val waitHourField = dataObj?.optInt("waitHour", 0) ?: 0
        if (waitHourField > 0) return waitHourField
        val hourMatch = Regex("""(\d+)\s*(?:hour|hr|hrs|h)\b""", RegexOption.IGNORE_CASE).find(desc)
        if (hourMatch != null) return hourMatch.groupValues[1].toIntOrNull()
        val dayMatch = Regex("""(\d+)\s*(?:day|days)\b""", RegexOption.IGNORE_CASE).find(desc)
        if (dayMatch != null) return dayMatch.groupValues[1].toIntOrNull()?.times(24)
        return null
    }

    private fun normalizeHost(host: String): String {
        val clean = host.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore("/")
        return when {
            clean.isBlank() || clean.startsWith("sgp-unlock") -> "unlock.update.intl.miui.com"
            clean.startsWith("eur-unlock") -> "eu-unlock.update.intl.miui.com"
            clean.startsWith("rus-unlock") -> "ru-unlock.update.intl.miui.com"
            clean.startsWith("in-unlock") -> "in-unlock.update.intl.miui.com"
            else -> clean
        }
    }

    /**
     * Parses a pasted session string (either JSON from miunlock-webtool `#session` or Cookie key=value pairs).
     */
    fun parseImportedSession(raw: String): ParsedImportSession {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val o = runCatching { JSONObject(trimmed) }.getOrNull()
            if (o != null) {
                return ParsedImportSession(
                    bbsServiceToken = o.optString("new_bbs_serviceToken").ifBlank { null },
                    unlockServiceToken = o.optString("serviceToken").ifBlank { null },
                    ssecurity = o.optString("ssecurity").ifBlank { null },
                    passToken = o.optString("passToken").ifBlank { null },
                    userId = o.optString("userId").ifBlank { o.optString("uid") }.ifBlank { null },
                    cUserId = o.optString("cUserId").ifBlank { null }
                )
            }
        }
        var bbs: String? = null
        var svc: String? = null
        var ssec: String? = null
        var pass: String? = null
        var uid: String? = null
        var cuid: String? = null
        if (trimmed.contains("=")) {
            trimmed.split(';', '\n', '&').forEach { part ->
                val p = part.trim()
                val eq = p.indexOf('=')
                if (eq > 0) {
                    val k = p.substring(0, eq).trim()
                    val v = p.substring(eq + 1).trim().trim('"')
                    if (v.isNotBlank()) {
                        when (k) {
                            "new_bbs_serviceToken" -> bbs = v
                            "serviceToken" -> if (svc == null) svc = v
                            "ssecurity" -> ssec = v
                            "passToken" -> pass = v
                            "userId" -> uid = v
                            "cUserId" -> cuid = v
                        }
                    }
                }
            }
        } else if (trimmed.length >= 20) {
            // Raw token fallback (usually new_bbs_serviceToken)
            bbs = trimmed
        }
        return ParsedImportSession(bbs, svc, ssec, pass, uid, cuid)
    }

    private fun aesCbcEncryptBase64(plainText: String, key: ByteArray): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(PROTOCOL_IV.toByteArray(Charsets.UTF_8)))
        return Base64.encodeToString(cipher.doFinal(plainText.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun aesCbcDecryptBase64(encoded: String, key: ByteArray): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(PROTOCOL_IV.toByteArray(Charsets.UTF_8)))
        val ct = Base64.decode(encoded, Base64.DEFAULT)
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun hmacSha1Hex(key: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun sha1Base64(data: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(data.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    private fun md5Hex(data: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(data.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun randomLowerLetters(length: Int): String =
        buildString(length) {
            repeat(length) { append(('a'..'z').random()) }
        }

    private fun hexToBytes(hex: String): ByteArray? {
        val clean = hex.trim().removePrefix("0x").removePrefix("0X")
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        return runCatching {
            ByteArray(clean.length / 2) { i ->
                clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun extractCookie(headers: Map<String, List<String>>, name: String): String? {
        val prefix = "$name="
        headers.entries
            .filter { it.key != null && it.key.equals("Set-Cookie", ignoreCase = true) }
            .flatMap { it.value }
            .forEach { raw ->
                val first = raw.substringBefore(";").trim()
                if (first.startsWith(prefix)) {
                    val value = first.substring(prefix.length).trim()
                    if (value.isNotEmpty() && !value.equals("EXPIRED", ignoreCase = true)) {
                        return value
                    }
                }
            }
        return null
    }

    private fun readResponseBody(conn: HttpURLConnection): String {
        val stream = runCatching {
            if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        }.getOrNull() ?: return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }
}

data class ParsedImportSession(
    val bbsServiceToken: String? = null,
    val unlockServiceToken: String? = null,
    val ssecurity: String? = null,
    val passToken: String? = null,
    val userId: String? = null,
    val cUserId: String? = null
)
