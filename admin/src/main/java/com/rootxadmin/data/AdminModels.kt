package com.rootxadmin.data

data class ApiResult<T>(
    val ok: Boolean,
    val data: T? = null,
    val message: String = "",
    val unauthorized: Boolean = false
)

data class BootstrapStatus(
    val setupRequired: Boolean,
    val envManaged: Boolean,
    val adminUsernameHint: String
)

data class AdminAuthSession(
    val serverUrl: String,
    val token: String,
    val username: String,
    val expiresAtMillis: Long
)

data class AdminSummary(
    val totalKeys: Int,
    val activeKeys: Int,
    val totalDevices: Int,
    val activeDevices: Int,
    val bannedDevices: Int,
    val revokedDevices: Int,
    val maintenanceMode: Boolean,
    val latestVersion: String,
    val disabledFeaturesCount: Int
)

data class LicenseKeyItem(
    val id: String,
    val label: String,
    val maxDevices: Int,
    val boundDevicesCount: Int,
    val active: Boolean,
    val keyVersion: Int,
    val expiresAtMillis: Long,
    val createdAtMillis: Long,
    val keyHint: String
)

data class BoundDeviceItem(
    val deviceHash: String,
    val shortDeviceId: String,
    val licenseKeyId: String?,
    val licenseLabel: String,
    val deviceModel: String,
    val manufacturer: String,
    val androidVersion: String,
    val appVersion: String,
    val status: String, // ACTIVE | REVOKED | BANNED
    val lastUsbMode: String,
    val lastRootDetected: Boolean,
    val lastSeenMillis: Long,
    val boundAtMillis: Long
)

data class RemoteAppConfig(
    val maintenanceMode: Boolean,
    val maintenanceMessage: String,
    val latestVersion: String,
    val disabledFeatures: List<String>,
    val updatedAtMillis: Long
)

data class AuditLogItem(
    val id: String,
    val adminUsername: String,
    val action: String,
    val target: String,
    val detail: String,
    val createdAtMillis: Long
)

object RootxFeatureCatalog {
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
