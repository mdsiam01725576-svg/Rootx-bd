package com.example.data

import android.content.Context
import android.content.SharedPreferences

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("mitool_prefs", Context.MODE_PRIVATE)

    var selectedRegionCode: String
        get() = prefs.getString(KEY_REGION, "BD") ?: "BD"
        set(value) = prefs.edit().putString(KEY_REGION, value).apply()

    fun getOrCreateXiaomiDeviceId(generator: () -> String): String {
        val existing = prefs.getString(KEY_MI_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = generator()
        prefs.edit().putString(KEY_MI_DEVICE_ID, created).apply()
        return created
    }

    var unlockCountdownTargetMillis: Long
        get() = prefs.getLong(KEY_UNLOCK_WAIT_TARGET, 0L)
        set(value) = prefs.edit().putLong(KEY_UNLOCK_WAIT_TARGET, value).apply()

    var unlockCountdownMessage: String
        get() = prefs.getString(KEY_UNLOCK_WAIT_MSG, "") ?: ""
        set(value) = prefs.edit().putString(KEY_UNLOCK_WAIT_MSG, value).apply()

    companion object {
        private const val KEY_REGION = "region_code"
        private const val KEY_MI_DEVICE_ID = "xiaomi_device_id"
        private const val KEY_UNLOCK_WAIT_TARGET = "xiaomi_unlock_wait_target_ms"
        private const val KEY_UNLOCK_WAIT_MSG = "xiaomi_unlock_wait_msg"
    }
}
