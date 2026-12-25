package com.example.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val percent: Int?
    ) : UpdateDownloadState
    data class ReadyToInstall(val apkFile: File, val sizeBytes: Long) : UpdateDownloadState
    data class NeedsPermission(val apkFile: File, val sizeBytes: Long) : UpdateDownloadState
    data class NeedsBrowser(val url: String, val reason: String) : UpdateDownloadState
    data class Error(val message: String, val fallbackUrl: String) : UpdateDownloadState
}

object InAppApkUpdater {

    private const val UPDATES_DIR_NAME = "updates"
    private const val APK_FILE_NAME = "rootx-update.apk"
    private const val MAX_APK_BYTES = 250L * 1024L * 1024L // 250 MB safety cap

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    fun updateDir(context: Context): File =
        File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }

    fun targetApkFile(context: Context): File =
        File(updateDir(context), APK_FILE_NAME)

    fun cleanOldUpdates(context: Context) {
        runCatching {
            val dir = File(context.cacheDir, UPDATES_DIR_NAME)
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile) runCatching { file.delete() }
                }
            }
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Launches Android's system Package Installer for the verified downloaded APK via FileProvider.
     * Note: Non-root Android apps cannot silently install APKs; the user taps Install once.
     */
    fun launchApkInstaller(context: Context, apkFile: File): Result<Unit> {
        return runCatching {
            require(apkFile.exists() && apkFile.length() > 0L) {
                "Downloaded APK file not found."
            }
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun openUrlInBrowser(context: Context, url: String): Boolean {
        val safe = sanitizeHttpsUpdateUrl(url)
        if (safe.isEmpty()) return false
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(safe))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }

    suspend fun downloadApk(
        context: Context,
        rawUrl: String,
        expectedSha256: String = "",
        onProgress: (bytesDownloaded: Long, totalBytes: Long, percent: Int?) -> Unit
    ): UpdateDownloadState = withContext(Dispatchers.IO) {
        val safeUrl = sanitizeHttpsUpdateUrl(rawUrl)
        if (safeUrl.isEmpty()) {
            return@withContext UpdateDownloadState.Error(
                message = "সঠিক HTTPS আপডেট লিংক পাওয়া যায়নি। অ্যাডমিনকে ডাইরেক্ট HTTPS .apk লিংক দিতে বলুন।",
                fallbackUrl = ""
            )
        }

        // Common web pages that are NOT direct APK streams
        val lowerUrl = safeUrl.lowercase()
        val isKnownWebPage = lowerUrl.contains("t.me/") ||
            lowerUrl.contains("drive.google.com/file/") ||
            lowerUrl.contains("drive.google.com/drive/") ||
            lowerUrl.contains("mediafire.com/file/") ||
            lowerUrl.contains("mega.nz/") ||
            (lowerUrl.contains("github.com/") && lowerUrl.contains("/releases/tag/"))

        if (isKnownWebPage) {
            return@withContext UpdateDownloadState.NeedsBrowser(
                url = safeUrl,
                reason = "এই লিংকটি একটি ওয়েবপেজ (ডাইরেক্ট .apk ফাইল নয়)। ব্রাউজার থেকে ডাউনলোড করে ইনস্টল করুন।"
            )
        }

        val dir = updateDir(context)
        val tempFile = File(dir, "$APK_FILE_NAME.part")
        val finalFile = File(dir, APK_FILE_NAME)
        runCatching { tempFile.delete() }

        try {
            val request = Request.Builder()
                .url(safeUrl)
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext UpdateDownloadState.Error(
                        message = "সার্ভার থেকে ডাউনলোড ব্যর্থ হয়েছে (HTTP ${response.code})।",
                        fallbackUrl = safeUrl
                    )
                }

                val body = response.body
                    ?: return@withContext UpdateDownloadState.Error(
                        message = "খালি রেসপন্স পাওয়া গেছে।",
                        fallbackUrl = safeUrl
                    )

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("text/html") || contentType.contains("text/plain")) {
                    return@withContext UpdateDownloadState.NeedsBrowser(
                        url = safeUrl,
                        reason = "এই লিংকটি সরাসরি .apk ফাইল দিচ্ছে না (ওয়েবপেজ রিটার্ন করেছে)। ব্রাউজার থেকে ডাউনলোড করুন।"
                    )
                }

                val totalBytes = body.contentLength()
                if (totalBytes > MAX_APK_BYTES) {
                    return@withContext UpdateDownloadState.Error(
                        message = "ফাইলটি অতিরিক্ত বড় (${formatMb(totalBytes)})।",
                        fallbackUrl = safeUrl
                    )
                }

                var downloaded = 0L
                var lastReportMs = 0L
                val digest = if (expectedSha256.isNotBlank()) MessageDigest.getInstance("SHA-256") else null

                body.byteStream().use { input ->
                    tempFile.outputStream().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            downloaded += read
                            if (downloaded > MAX_APK_BYTES) {
                                error("APK file exceeded maximum allowed size.")
                            }
                            digest?.update(buffer, 0, read)
                            output.write(buffer, 0, read)

                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 120L || (totalBytes > 0L && downloaded == totalBytes)) {
                                lastReportMs = now
                                val pct = if (totalBytes > 0L) {
                                    ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                } else null
                                onProgress(downloaded, totalBytes, pct)
                            }
                        }
                    }
                }

                if (downloaded < 4096L) {
                    runCatching { tempFile.delete() }
                    return@withContext UpdateDownloadState.Error(
                        message = "ডাউনলোড করা ফাইলটি সম্পূর্ণ APK নয়।",
                        fallbackUrl = safeUrl
                    )
                }

                // Verify ZIP / APK magic header (PK\x03\x04)
                val isZipApk = FileInputStream(tempFile).use { fis ->
                    val hdr = ByteArray(4)
                    val got = fis.read(hdr)
                    got == 4 && hdr[0] == 0x50.toByte() && hdr[1] == 0x4B.toByte() &&
                        hdr[2] == 0x03.toByte() && hdr[3] == 0x04.toByte()
                }
                if (!isZipApk) {
                    runCatching { tempFile.delete() }
                    return@withContext UpdateDownloadState.NeedsBrowser(
                        url = safeUrl,
                        reason = "ডাউনলোড করা ফাইলটি বৈধ .apk প্যাকেজ নয়। ব্রাউজার দিয়ে লিংকটি খুলুন।"
                    )
                }

                val cleanExpected = expectedSha256.trim().lowercase()
                if (cleanExpected.length == 64 && digest != null) {
                    val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualHex != cleanExpected) {
                        runCatching { tempFile.delete() }
                        return@withContext UpdateDownloadState.Error(
                            message = "APK SHA-256 মিলেনি! নিরাপত্তার জন্য ইনস্টলেশন বাতিল করা হয়েছে।",
                            fallbackUrl = safeUrl
                        )
                    }
                }

                if (finalFile.exists()) runCatching { finalFile.delete() }
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    runCatching { tempFile.delete() }
                }

                if (canInstallPackages(context)) {
                    UpdateDownloadState.ReadyToInstall(finalFile, finalFile.length())
                } else {
                    UpdateDownloadState.NeedsPermission(finalFile, finalFile.length())
                }
            }
        } catch (e: CancellationException) {
            runCatching { tempFile.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            UpdateDownloadState.Error(
                message = "ডাউনলোড ব্যর্থ: ${e.localizedMessage ?: e.javaClass.simpleName}",
                fallbackUrl = safeUrl
            )
        }
    }

    fun formatMb(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
