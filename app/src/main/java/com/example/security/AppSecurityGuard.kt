package com.example.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import java.io.File
import java.security.MessageDigest

data class SecurityCheckReport(
    val signatureSha256: String,
    val debuggerAttached: Boolean,
    val tracerAttached: Boolean,
    val hookDetected: Boolean,
    val hookFrameworkClassDetected: Boolean,
    val isDebuggableBuild: Boolean
) {
    /** True when active hooking, native tracing, or debugger tampering is detected. */
    val isTampered: Boolean
        get() = debuggerAttached || tracerAttached || hookDetected || hookFrameworkClassDetected

    val isIntegrityOk: Boolean
        get() = !isTampered && signatureSha256.isNotBlank()
}

object AppSecurityGuard {
    // Active hooking / cracking frameworks only (avoid blocking legitimate Magisk users of this root tool)
    private val HOOK_MARKERS = listOf(
        "frida",
        "libfrida",
        "frida-agent",
        "frida-gadget",
        "libgadget",
        "xposed",
        "lsposed",
        "edxposed",
        "substrate",
        "sandhook",
        "libwhale",
        "libpine",
        "libxhook",
        "libshadowhook",
        "dobby",
        "cydia",
        "luckypatcher",
        "gameguardian"
    )

    private val HOOK_CLASSES = listOf(
        "de.robv.android.xposed.XposedBridge",
        "de.robv.android.xposed.XposedHelpers",
        "com.saurik.substrate.MS",
        "com.elderdrivers.riru.edxp.core.Main",
        "org.lsposed.lspd.core.Main"
    )

    fun constantTimeSha256Match(candidate: String, expectedHexSha256: String): Boolean {
        val candidateBytes = sha256Bytes(candidate.toByteArray(Charsets.UTF_8))
        val expectedBytes = hexToBytes(expectedHexSha256) ?: return false
        return MessageDigest.isEqual(candidateBytes, expectedBytes)
    }

    fun inspectRuntime(context: Context): SecurityCheckReport {
        val sigHash = readSigningCertSha256(context)
        val debugger = Debug.isDebuggerConnected() || Debug.waitingForDebugger()
        val tracer = detectNativeTracerPid()
        val hooks = detectSuspiciousRuntimeMaps()
        val hookClass = detectHookFrameworkClasses() || detectHookStackTrace()
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return SecurityCheckReport(
            signatureSha256 = sigHash,
            debuggerAttached = debugger,
            tracerAttached = tracer,
            hookDetected = hooks,
            hookFrameworkClassDetected = hookClass,
            isDebuggableBuild = debuggable
        )
    }

    fun readSigningCertSha256(context: Context): String = runCatching {
        val pm = context.packageManager
        val pkgName = context.packageName
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signing = info.signingInfo
            val sig = if (signing != null) {
                if (signing.hasMultipleSigners()) signing.apkContentsSigners.firstOrNull()
                else signing.signingCertificateHistory.firstOrNull()
            } else {
                null
            }
            sig?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        }
        if (certBytes == null) "" else sha256Bytes(certBytes).joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    private fun detectNativeTracerPid(): Boolean = runCatching {
        val statusFile = File("/proc/self/status")
        if (!statusFile.canRead()) return@runCatching false
        statusFile.useLines { lines ->
            val tracerLine = lines.firstOrNull { it.startsWith("TracerPid:") } ?: return@useLines false
            val pid = tracerLine.substringAfter(":").trim().toIntOrNull() ?: 0
            pid > 0
        }
    }.getOrDefault(false)

    private fun detectSuspiciousRuntimeMaps(): Boolean = runCatching {
        val mapsFile = File("/proc/self/maps")
        if (!mapsFile.canRead()) return@runCatching false
        mapsFile.useLines { lines ->
            lines.any { line ->
                val lower = line.lowercase()
                HOOK_MARKERS.any { marker -> lower.contains(marker) }
            }
        }
    }.getOrDefault(false)

    private fun detectHookFrameworkClasses(): Boolean {
        val loader = AppSecurityGuard::class.java.classLoader
        return HOOK_CLASSES.any { className ->
            runCatching {
                Class.forName(className, false, loader)
                true
            }.getOrDefault(false)
        }
    }

    private fun detectHookStackTrace(): Boolean = runCatching {
        val stack = Throwable().stackTrace
        stack.any { frame ->
            val cls = frame.className.lowercase()
            cls.startsWith("de.robv.android.xposed") ||
                cls.startsWith("org.lsposed") ||
                cls.startsWith("com.saurik.substrate") ||
                cls.contains("edxp")
        }
    }.getOrDefault(false)

    private fun sha256Bytes(input: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(input)

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return runCatching {
            ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }
}
