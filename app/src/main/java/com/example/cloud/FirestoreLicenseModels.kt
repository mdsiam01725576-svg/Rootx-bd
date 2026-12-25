package com.example.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudAppConfig(
    @DocumentId val id: String = "",
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val latestVersion: String = "1.0",
    val updateUrl: String = "",
    val updateMessage: String = "",
    val forceUpdate: Boolean = false,
    val apkSha256: String = "",
    val disabledFeatures: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudLicenseKey(
    @DocumentId val id: String = "",
    val keyHash: String = "",
    val keyHint: String = "",
    val label: String = "",
    val maxDevices: Long = 1L,
    val active: Boolean = true,
    val keyVersion: Long = 1L,
    val expiresAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBoundDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val shortDeviceId: String = "",
    val licenseKeyId: String = "",
    val keyHash: String = "",
    val keyVersion: Long = 1L,
    val deviceModel: String = "",
    val manufacturer: String = "",
    val androidVersion: String = "",
    val appVersion: String = "",
    val status: String = "ACTIVE",
    val lastUsbMode: String = "NONE",
    val lastRootDetected: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudAuditLog(
    @DocumentId val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val action: String = "",
    val target: String = "",
    val detail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class CloudLicenseCheckResult(
    val ok: Boolean,
    val status: String,
    val message: String,
    val keyHash: String = "",
    val keyVersion: Long = 1L,
    val expiresAtMillis: Long = 0L,
    val maintenanceMode: Boolean = false,
    val latestVersion: String = "1.0",
    val disabledFeatures: List<String> = emptyList(),
    val shouldForceLock: Boolean = false
)

object CloudFeatureCatalog {
    val ALL = listOf(
        "unlock" to "Xiaomi BL Unlock",
        "universal_unlock" to "Universal BL Unlock",
        "flash" to "Flash ROM",
        "mi_assistant" to "Mi Assistant",
        "extractor" to "Firmware Extractor",
        "dumper" to "Boot Image Lab / Dumper",
        "chipset" to "Chipset Lab (EDL / MTK)",
        "repair" to "Repair & APK Lab",
        "device_info" to "Device Info",
        "apply" to "Apply Permission / Shell"
    )
}

/**
 * Compares numeric version segments (e.g. "1.0" vs "1.1", "1.2" vs "1.10").
 * Returns true strictly when remote latestVersion is newer than currentVersion.
 */
fun isAppUpdateAvailable(currentVersion: String, latestVersion: String): Boolean {
    val curParts = parseVersionParts(currentVersion)
    val latParts = parseVersionParts(latestVersion)
    if (latParts.isEmpty()) return false
    val maxLen = maxOf(curParts.size, latParts.size)
    for (i in 0 until maxLen) {
        val c = curParts.getOrElse(i) { 0 }
        val l = latParts.getOrElse(i) { 0 }
        if (l > c) return true
        if (l < c) return false
    }
    return false
}

private fun parseVersionParts(raw: String): List<Int> {
    val cleaned = raw.trim().removePrefix("v").removePrefix("V")
    if (cleaned.isBlank()) return emptyList()
    return cleaned.split('.', '-', '_')
        .mapNotNull { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() }
}

/** Accepts only valid https:// URLs (empty string allowed). */
fun sanitizeHttpsUpdateUrl(raw: String): String {
    val trimmed = raw.trim().take(300)
    return if (trimmed.startsWith("https://", ignoreCase = true) && trimmed.length > 8) trimmed else ""
}
