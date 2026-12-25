package com.example.hardware

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class ChipsetProfile(
    val vendor: String, // Qualcomm, MediaTek, Samsung Exynos, Google Tensor, Unisoc, Other
    val socModel: String,
    val hardware: String,
    val board: String,
    val abis: String,
    val androidVersion: String,
    val securityPatch: String,
    val bootloader: String,
    val buildFingerprint: String
)

data class SystemDiagnosticsSnapshot(
    val storageFreeBytes: Long,
    val storageTotalBytes: Long,
    val ramFreeBytes: Long,
    val ramTotalBytes: Long,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val batteryVoltageMv: Int,
    val batteryStatus: String,
    val batteryHealth: String,
    val usbHostSupported: Boolean,
    val developerOptionsEnabled: Boolean = false,
    val usbDebuggingEnabled: Boolean = false,
    val oemUnlockingEnabled: String = "System restricted",
    val cpuCores: Int = Runtime.getRuntime().availableProcessors(),
    val buildNumber: String = Build.DISPLAY.orEmpty(),
    val chipset: ChipsetProfile,
    val bootloopHints: List<String>
)

data class ApkAnalysisResult(
    val fileName: String,
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val sizeBytes: Long,
    val sha256: String,
    val signatureSha256: String = "Unavailable",
    val abis: List<String> = emptyList(),
    val permissions: List<String>,
    val tempFilePath: String
)

data class ScatterPartitionEntry(
    val partitionName: String,
    val fileName: String,
    val linearStartAddr: String,
    val partitionSize: String,
    val isDownload: Boolean
)

data class InstalledAppSummary(
    val packageName: String,
    val label: String,
    val versionName: String,
    val isSystemApp: Boolean
)

object DeviceDiagnostics {

    fun readChipsetProfile(): ChipsetProfile {
        val socMfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER.orEmpty() else ""
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.orEmpty() else ""
        val hw = Build.HARDWARE.orEmpty()
        val board = Build.BOARD.orEmpty()
        val combined = "$socMfg $socModel $hw $board".lowercase()
        val vendor = when {
            combined.contains("qualcomm") || combined.contains("qcom") || combined.contains("snapdragon") ||
                combined.contains("sm") || combined.contains("sdm") || combined.contains("msm") -> "Qualcomm"
            combined.contains("mediatek") || combined.contains("mtk") || combined.contains("mt6") ||
                combined.contains("dimensity") || combined.contains("helio") -> "MediaTek"
            combined.contains("exynos") || combined.contains("samsung") -> "Samsung Exynos"
            combined.contains("tensor") || combined.contains("gs") -> "Google Tensor"
            combined.contains("unisoc") || combined.contains("spreadtrum") || combined.contains("ums") -> "Unisoc"
            else -> socMfg.ifBlank { "Android SoC" }
        }
        return ChipsetProfile(
            vendor = vendor,
            socModel = socModel.ifBlank { hw.ifBlank { board } },
            hardware = hw,
            board = board,
            abis = Build.SUPPORTED_ABIS.joinToString(", "),
            androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            bootloader = Build.BOOTLOADER.orEmpty(),
            buildFingerprint = Build.FINGERPRINT.orEmpty()
        )
    }

    fun collectDiagnostics(context: Context): SystemDiagnosticsSnapshot {
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeStorage = stat?.availableBytes ?: 0L
        val totalStorage = stat?.totalBytes ?: 0L

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val tempC = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val statusText = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }
        val healthText = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Normal"
        }

        val usbHost = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        val devEnabled = runCatching {
            android.provider.Settings.Global.getInt(
                context.contentResolver,
                android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                0
            ) == 1
        }.getOrDefault(false)
        val adbEnabled = runCatching {
            android.provider.Settings.Global.getInt(
                context.contentResolver,
                android.provider.Settings.Global.ADB_ENABLED,
                0
            ) == 1
        }.getOrDefault(false)
        val oemEnabled = runCatching {
            when (android.provider.Settings.Global.getInt(context.contentResolver, "oem_unlock_enabled", -1)) {
                1 -> "Enabled"
                0 -> "Disabled"
                else -> "Check Developer Options"
            }
        }.getOrDefault("Check Developer Options")

        val hints = mutableListOf<String>()
        if (totalStorage > 0 && freeStorage < 2L * 1024L * 1024L * 1024L) {
            hints.add("Low internal storage (<2 GB) — may cause OTA/ROM extract failures or bootloops.")
        }
        if (pct in 0..19) {
            hints.add("Battery below 20% — charge above 40% before flashing boot or ROM images.")
        }
        if (tempC >= 45f) {
            hints.add("High battery temperature (${tempC}°C) — let device cool before flashing.")
        }
        if (!usbHost) {
            hints.add("USB Host (OTG) feature not reported — target-phone ADB/Fastboot requires OTG hardware.")
        }
        if (!devEnabled) {
            hints.add("Developer Options is OFF on this device (needed for USB Debugging / OEM Unlock).")
        }
        if (hints.isEmpty()) {
            hints.add("Storage, battery, and USB host checks look healthy for servicing.")
        }

        return SystemDiagnosticsSnapshot(
            storageFreeBytes = freeStorage,
            storageTotalBytes = totalStorage,
            ramFreeBytes = mi.availMem,
            ramTotalBytes = mi.totalMem,
            batteryPercent = pct,
            batteryTempC = tempC,
            batteryVoltageMv = voltageMv,
            batteryStatus = statusText,
            batteryHealth = healthText,
            usbHostSupported = usbHost,
            developerOptionsEnabled = devEnabled,
            usbDebuggingEnabled = adbEnabled,
            oemUnlockingEnabled = oemEnabled,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            buildNumber = Build.DISPLAY.orEmpty().ifBlank { Build.ID.orEmpty() },
            chipset = readChipsetProfile(),
            bootloopHints = hints
        )
    }

    suspend fun analyzeApkUri(context: Context, uri: Uri): Result<ApkAnalysisResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val apkDir = File(context.cacheDir, "apk_lab").apply { mkdirs() }
                val tmp = File(apkDir, "inspected.apk")
                val fileName = FirmwareArchiveReader.resolveDisplayName(context, uri)
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(32768)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            digest.update(buf, 0, r)
                            out.write(buf, 0, r)
                            total += r
                        }
                    }
                } ?: error("Cannot open selected APK file.")

                val pm = context.packageManager
                val pkgFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    @Suppress("DEPRECATION")
                    PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
                }
                @Suppress("DEPRECATION")
                val info = pm.getPackageArchiveInfo(tmp.absolutePath, pkgFlags)
                    ?: error("Not a valid Android APK package.")
                val appInfo = info.applicationInfo
                appInfo?.sourceDir = tmp.absolutePath
                appInfo?.publicSourceDir = tmp.absolutePath
                val label = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
                    ?: fileName
                val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
                val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo?.minSdkVersion ?: 0 else 0
                val targetSdk = appInfo?.targetSdkVersion ?: 0
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                } else {
                    @Suppress("DEPRECATION")
                    info.signatures?.firstOrNull()?.toByteArray()
                }
                val sigSha = sigBytes?.let { raw ->
                    MessageDigest.getInstance("SHA-256").digest(raw)
                        .joinToString(":") { "%02X".format(it) }
                } ?: "Unsigned / Unavailable"

                val abis = runCatching {
                    java.util.zip.ZipFile(tmp).use { zf ->
                        val found = mutableSetOf<String>()
                        val en = zf.entries()
                        while (en.hasMoreElements()) {
                            val name = en.nextElement().name
                            if (name.startsWith("lib/") && name.endsWith(".so")) {
                                val abi = name.removePrefix("lib/").substringBefore('/')
                                if (abi.isNotBlank()) found.add(abi)
                            }
                        }
                        found.sorted()
                    }
                }.getOrDefault(emptyList())
                val perms = info.requestedPermissions?.toList().orEmpty()

                ApkAnalysisResult(
                    fileName = fileName,
                    packageName = info.packageName.orEmpty(),
                    appLabel = label,
                    versionName = info.versionName.orEmpty().ifBlank { "unknown" },
                    versionCode = versionCode,
                    minSdk = minSdk,
                    targetSdk = targetSdk,
                    sizeBytes = total,
                    sha256 = sha,
                    signatureSha256 = sigSha,
                    abis = abis,
                    permissions = perms,
                    tempFilePath = tmp.absolutePath
                )
            }
        }

    suspend fun parseScatterFile(context: Context, uri: Uri): Result<List<ScatterPartitionEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Cannot open scatter file.")
                val entries = mutableListOf<ScatterPartitionEntry>()
                var partName = ""
                var fileName = ""
                var startAddr = ""
                var partSize = ""
                var isDownload = false

                fun flushCurrent() {
                    if (partName.isNotBlank()) {
                        entries.add(
                            ScatterPartitionEntry(
                                partitionName = partName,
                                fileName = fileName.ifBlank { "NONE" },
                                linearStartAddr = startAddr.ifBlank { "0x0" },
                                partitionSize = partSize.ifBlank { "0x0" },
                                isDownload = isDownload
                            )
                        )
                    }
                    partName = ""
                    fileName = ""
                    startAddr = ""
                    partSize = ""
                    isDownload = false
                }

                text.lineSequence().forEach { raw ->
                    val line = raw.trim()
                    when {
                        line.startsWith("- partition_index:") -> flushCurrent()
                        line.startsWith("partition_name:") -> partName = line.substringAfter(':').trim()
                        line.startsWith("file_name:") -> fileName = line.substringAfter(':').trim()
                        line.startsWith("linear_start_addr:") -> startAddr = line.substringAfter(':').trim()
                        line.startsWith("partition_size:") -> partSize = line.substringAfter(':').trim()
                        line.startsWith("is_download:") -> isDownload = line.substringAfter(':').trim().equals("true", ignoreCase = true)
                    }
                }
                flushCurrent()
                if (entries.isEmpty()) error("No partitions parsed — ensure this is a MediaTek *_Android_scatter.txt file.")
                entries
            }
        }

    suspend fun exportInstalledApkToCache(context: Context, packageName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val info = context.packageManager.getApplicationInfo(packageName, 0)
                val src = File(info.sourceDir)
                if (!src.exists() || !src.canRead()) error("APK path is protected on this Android version.")
                val outDir = File(context.cacheDir, "apk_lab").apply { mkdirs() }
                val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val dest = File(outDir, "$safePkg.apk")
                src.inputStream().use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                dest
            }
        }

    suspend fun loadInstalledApps(context: Context): List<InstalledAppSummary> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val apps = runCatching { pm.getInstalledApplications(PackageManager.GET_META_DATA) }
                .getOrDefault(emptyList())
            apps.mapNotNull { info ->
                runCatching {
                    val label = pm.getApplicationLabel(info).toString()
                    val pkgInfo = pm.getPackageInfo(info.packageName, 0)
                    val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    InstalledAppSummary(
                        packageName = info.packageName,
                        label = label,
                        versionName = pkgInfo.versionName.orEmpty().ifBlank { "-" },
                        isSystemApp = isSystem
                    )
                }.getOrNull()
            }.sortedBy { it.label.lowercase() }
        }
}
