package com.example.hardware

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.system.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

data class KernelRootProfile(
    val release: String,
    val majorMinor: String,
    val familyLabel: String,
    val targetPartition: String,
    val recommendedMethod: String,
    val recommendedManagers: String,
    val securityPatch: String,
    val androidVersion: String,
    val abi: String
)

data class RootModuleInfo(
    val id: String,
    val name: String,
    val version: String,
    val author: String
)

data class HostRootStatus(
    val suBinaryFound: Boolean,
    val suPath: String?,
    val rootGranted: Boolean,
    val rootManagerName: String,
    val selinuxMode: String,
    val activeSlot: String,
    val modules: List<String>,
    val moduleDetails: List<RootModuleInfo> = emptyList(),
    val detail: String
)

data class HostPartitionInfo(
    val name: String,
    val blockPath: String,
    val sizeBytes: Long,
    val isBootCritical: Boolean
)

/**
 * Real root checker and boot/partition extractor for THIS phone (Host) using Magisk, KernelSU, or APatch.
 * Never fakes root access or silently modifies any partition.
 */
object HostRootManager {
    private val safePartitionRegex = Regex("""^[a-zA-Z0-9_-]{1,40}$""")
    private val suCandidates = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/debug_ramdisk/su",
        "/vendor/bin/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su"
    )
    private val bootCriticalNames = setOf(
        "boot", "boot_a", "boot_b",
        "init_boot", "init_boot_a", "init_boot_b",
        "vendor_boot", "vendor_boot_a", "vendor_boot_b",
        "recovery", "recovery_a", "recovery_b",
        "vbmeta", "vbmeta_a", "vbmeta_b",
        "dtbo", "dtbo_a", "dtbo_b"
    )

    private val strictBootImageNames = setOf(
        "boot", "boot_a", "boot_b",
        "init_boot", "init_boot_a", "init_boot_b",
        "vendor_boot", "vendor_boot_a", "vendor_boot_b"
    )

    fun isBootImageOnlyPartition(name: String): Boolean {
        return name.trim().lowercase() in strictBootImageNames
    }

    /**
     * Reads real host kernel release & maps Kernel 4.x -> 6.x+ to accurate boot partition & root strategy.
     */
    fun readHostKernelProfile(): KernelRootProfile {
        val rawRelease = runCatching { Os.uname().release }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: runCatching { File("/proc/version").readText().split(" ").getOrNull(2) }.getOrNull()
            ?: "Unknown"

        val verMatch = Regex("""(\d+)\.(\d+)""").find(rawRelease)
        val major = verMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val minor = verMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        val majorMinor = if (verMatch != null) "$major.$minor" else "Unknown"

        val (family, targetPart, method, managers) = when {
            major == 4 -> Quad(
                "Kernel 4.x (Non-GKI)",
                "boot.img",
                "Patch stock boot.img with Magisk or APatch on an unlocked bootloader.",
                "Magisk / APatch (arm64)"
            )
            major == 5 && minor <= 4 -> Quad(
                "Kernel 5.4 (Early GKI)",
                "boot.img",
                "Patch stock boot.img with Magisk, APatch, or KernelSU.",
                "Magisk / APatch / KernelSU"
            )
            major == 5 && minor <= 10 -> Quad(
                "Kernel 5.10 (GKI 2.0)",
                "boot.img",
                "GKI 2.0 supported — patch boot.img or load an official LKM module.",
                "KernelSU / Magisk / APatch"
            )
            major == 5 -> Quad(
                "Kernel 5.15+ (GKI)",
                if (Build.VERSION.SDK_INT >= 33) "init_boot.img" else "boot.img",
                "Android 13+ uses init_boot.img for ramdisk patching.",
                "KernelSU Next / Magisk / APatch"
            )
            major >= 6 -> Quad(
                "Kernel 6.x+ (Modern GKI)",
                "init_boot.img",
                "Use patched init_boot.img on an unlocked bootloader.",
                "KernelSU Next / Magisk / APatch"
            )
            else -> Quad(
                "Kernel $majorMinor",
                "boot.img / init_boot.img",
                "Check Android 13+ (init_boot) vs older (boot) before patching.",
                "Magisk / KernelSU / APatch"
            )
        }

        return KernelRootProfile(
            release = rawRelease,
            majorMinor = majorMinor,
            familyLabel = family,
            targetPartition = targetPart,
            recommendedMethod = method,
            recommendedManagers = managers,
            securityPatch = Build.VERSION.SECURITY_PATCH.ifBlank { "Unknown" },
            androidVersion = Build.VERSION.RELEASE.ifBlank { "Unknown" },
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64-v8a" }
        )
    }

    private data class Quad(val a: String, val b: String, val c: String, val d: String)

    fun detectManagerName(context: Context): String {
        val pm = context.packageManager
        val checks = listOf(
            "com.topjohnwu.magisk" to "Magisk",
            "com.rifsxd.ksunext" to "KernelSU Next",
            "me.weishu.kernelsu" to "KernelSU",
            "me.bmax.apatch" to "APatch"
        )
        val installed = checks.filter { (pkg, _) ->
            runCatching {
                pm.getPackageInfo(pkg, PackageManager.GET_META_DATA)
                true
            }.getOrDefault(false)
        }.map { it.second }
        return if (installed.isEmpty()) "None detected" else installed.joinToString(" + ")
    }

    fun findSuBinary(): String? = suCandidates.firstOrNull { path ->
        runCatching { File(path).exists() }.getOrDefault(false)
    }

    suspend fun checkRootStatus(
        context: Context,
        requestPermission: Boolean
    ): HostRootStatus = withContext(Dispatchers.IO) {
        val manager = detectManagerName(context)
        val suPath = findSuBinary()
        var granted = false
        var selinux = "Unknown"
        var slot = "Unknown"
        val modules = mutableListOf<String>()
        val moduleDetails = mutableListOf<RootModuleInfo>()
        val detail: String

        if (requestPermission || suPath != null) {
            val idOut = runSuCommand("id", timeoutMs = 15_000L)
            if (idOut != null && idOut.contains("uid=0")) {
                granted = true
                selinux = runSuCommand("getenforce 2>/dev/null || echo Unknown")?.trim().orEmpty().ifBlank { "Unknown" }
                slot = runSuCommand("getprop ro.boot.slot_suffix 2>/dev/null || echo non-A/B")
                    ?.trim()?.trimStart('_').orEmpty().ifBlank { "non-A/B" }
                val modScript = "for d in /data/adb/modules/*; do " +
                    "[ -d \"\$d\" ] || continue; " +
                    "id=\$(basename \"\$d\"); " +
                    "nm=\$(grep -m1 '^name=' \"\$d/module.prop\" 2>/dev/null | cut -d= -f2-); " +
                    "vr=\$(grep -m1 '^version=' \"\$d/module.prop\" 2>/dev/null | cut -d= -f2-); " +
                    "au=\$(grep -m1 '^author=' \"\$d/module.prop\" 2>/dev/null | cut -d= -f2-); " +
                    "echo \"\$id|\$nm|\$vr|\$au\"; done"
                val modOut = runSuCommand(modScript, timeoutMs = 10_000L)
                modOut?.lineSequence()?.forEach { raw ->
                    val line = raw.trim()
                    if (line.isBlank()) return@forEach
                    val parts = line.split('|', limit = 4)
                    val id = parts.getOrNull(0)?.trim().orEmpty()
                    if (id.isNotBlank()) {
                        val name = parts.getOrNull(1)?.trim().orEmpty().ifBlank { id }
                        val version = parts.getOrNull(2)?.trim().orEmpty().ifBlank { "-" }
                        val author = parts.getOrNull(3)?.trim().orEmpty().ifBlank { "-" }
                        modules.add(name)
                        moduleDetails.add(RootModuleInfo(id, name, version, author))
                    }
                }
                detail = "Root access granted (uid=0) • SELinux: $selinux • Slot: $slot"
            } else {
                detail = if (requestPermission) {
                    "Root permission denied or no su manager installed."
                } else {
                    "su binary found at $suPath — tap 'Request Root' to grant access."
                }
            }
        } else {
            detail = "No root binary detected on this phone ($manager)."
        }

        HostRootStatus(
            suBinaryFound = suPath != null || granted,
            suPath = suPath,
            rootGranted = granted,
            rootManagerName = manager,
            selinuxMode = selinux,
            activeSlot = slot,
            modules = modules,
            moduleDetails = moduleDetails,
            detail = detail
        )
    }

    suspend fun listHostPartitions(): Result<List<HostPartitionInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val cmd = "for d in /dev/block/by-name /dev/block/bootdevice/by-name; do " +
                "if [ -d \"\$d\" ]; then " +
                "for p in \"\$d\"/*; do " +
                "n=\$(basename \"\$p\"); " +
                "s=\$(blockdev --getsize64 \"\$p\" 2>/dev/null || echo 0); " +
                "echo \"\$n|\$p|\$s\"; " +
                "done; break; fi; done"
            val output = runSuCommand(cmd, timeoutMs = 15_000L)
                ?: error("Root permission required to list device partitions.")
            val result = mutableListOf<HostPartitionInfo>()
            output.lineSequence().forEach { raw ->
                val parts = raw.trim().split('|')
                if (parts.size == 3) {
                    val name = parts[0].trim()
                    val path = parts[1].trim()
                    val size = parts[2].trim().toLongOrNull() ?: 0L
                    if (name.matches(safePartitionRegex) && result.none { it.name == name }) {
                        result.add(
                            HostPartitionInfo(
                                name = name,
                                blockPath = path,
                                sizeBytes = size,
                                isBootCritical = name.lowercase() in bootCriticalNames
                            )
                        )
                    }
                }
            }
            if (result.isEmpty()) error("No partitions found (root permission may be denied).")
            result.sortedWith(compareByDescending<HostPartitionInfo> { it.isBootCritical }.thenBy { it.name })
        }
    }

    /**
     * Streams a real partition from THIS phone (Host) using root (su) into any OutputStream.
     * Supports live byte progress and cancellation.
     */
    suspend fun dumpHostPartitionToStream(
        partition: HostPartitionInfo,
        out: OutputStream,
        isCancelled: () -> Boolean,
        onProgress: (Long) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            require(partition.name.matches(safePartitionRegex)) { "Invalid partition name." }
            val safeName = partition.name
            val proc = ProcessBuilder(
                "su",
                "-c",
                "if [ -e /dev/block/by-name/$safeName ]; then cat /dev/block/by-name/$safeName; else cat /dev/block/bootdevice/by-name/$safeName; fi"
            ).start()

            var total = 0L
            try {
                proc.inputStream.use { input ->
                    val buf = ByteArray(65536)
                    var lastReport = 0L
                    while (true) {
                        if (isCancelled()) {
                            proc.destroy()
                            error("Backup cancelled by user.")
                        }
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        total += read
                        if (total - lastReport >= 1024L * 1024L) {
                            lastReport = total
                            onProgress(total)
                        }
                    }
                }
                val exit = proc.waitFor()
                if (total == 0L || exit != 0) {
                    val errText = runCatching { proc.errorStream.bufferedReader().readText().trim() }.getOrDefault("")
                    error(errText.ifBlank { "Root read failed (exit $exit)." })
                }
                onProgress(total)
                total
            } finally {
                runCatching { proc.destroy() }
            }
        }
    }

    suspend fun executeSuShell(command: String, timeoutMs: Long = 12_000L): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = command.trim()
            require(clean.isNotEmpty()) { "Command is empty." }
            val proc = ProcessBuilder("su", "-c", clean)
                .redirectErrorStream(true)
                .start()
            val start = System.currentTimeMillis()
            val out = StringBuilder()
            proc.inputStream.bufferedReader().use { reader ->
                val buf = CharArray(4096)
                while (true) {
                    if (System.currentTimeMillis() - start > timeoutMs) {
                        proc.destroy()
                        error("Command timed out after ${timeoutMs / 1000}s.")
                    }
                    if (reader.ready()) {
                        val n = reader.read(buf)
                        if (n > 0) {
                            if (out.length < 32_768) out.append(buf, 0, n)
                        } else break
                    } else {
                        if (!proc.isAlive) {
                            while (reader.ready()) {
                                val n = reader.read(buf)
                                if (n > 0 && out.length < 32_768) out.append(buf, 0, n) else break
                            }
                            break
                        }
                        Thread.sleep(25L)
                    }
                }
            }
            val code = runCatching { proc.waitFor() }.getOrDefault(-1)
            val text = out.toString().trim()
            if (code != 0) {
                error(text.ifBlank { "Root command failed (exit $code). Grant su first." })
            }
            text.ifBlank { "(OK • no output)" }
        }
    }

    private fun runSuCommand(command: String, timeoutMs: Long = 10_000L): String? = runCatching {
        val proc = ProcessBuilder("su", "-c", command)
            .redirectErrorStream(true)
            .start()
        val start = System.currentTimeMillis()
        val out = StringBuilder()
        proc.inputStream.bufferedReader().use { reader ->
            val buf = CharArray(4096)
            while (true) {
                if (System.currentTimeMillis() - start > timeoutMs) {
                    proc.destroy()
                    return null
                }
                if (reader.ready()) {
                    val n = reader.read(buf)
                    if (n > 0) out.append(buf, 0, n) else break
                } else {
                    if (!proc.isAlive) {
                        while (reader.ready()) {
                            val n = reader.read(buf)
                            if (n > 0) out.append(buf, 0, n) else break
                        }
                        break
                    }
                    Thread.sleep(25L)
                }
            }
        }
        val code = runCatching { proc.waitFor() }.getOrDefault(-1)
        if (code == 0) out.toString() else null
    }.getOrNull()
}
