package com.example.hardware

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object XiaomiClockClient {
    /**
     * Fetches real server timestamp offset from Xiaomi's public HTTPS Date header.
     */
    suspend fun fetchServerOffsetMillis(): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("https://global.account.xiaomi.com/").openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 6000
                readTimeout = 6000
                instanceFollowRedirects = false
            }
            try {
                conn.connect()
                val serverDate = conn.date
                require(serverDate > 0L) { "Server did not return Date header." }
                serverDate - System.currentTimeMillis()
            } finally {
                conn.disconnect()
            }
        }
    }
}
