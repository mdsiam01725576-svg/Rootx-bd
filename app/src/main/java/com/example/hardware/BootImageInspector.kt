package com.example.hardware

import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

data class BootImageInspection(
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val isValidBootImage: Boolean,
    val isVbmeta: Boolean,
    val headerVersion: Int?,
    val kernelSize: Long,
    val ramdiskSize: Long,
    val suggestedPartition: String,
    val summary: String
)

object BootImageInspector {
    private val BOOT_MAGIC = "ANDROID!".toByteArray(Charsets.US_ASCII)
    private val AVB_MAGIC = "AVB0".toByteArray(Charsets.US_ASCII)

    fun inspect(file: File, displayName: String): BootImageInspection {
        val size = file.length()
        val digest = MessageDigest.getInstance("SHA-256")
        val header = ByteArray(64)
        var headerRead = 0

        FileInputStream(file).use { fis ->
            val buf = ByteArray(65536)
            while (true) {
                val r = fis.read(buf)
                if (r <= 0) break
                if (headerRead < header.size) {
                    val toCopy = minOf(r, header.size - headerRead)
                    System.arraycopy(buf, 0, header, headerRead, toCopy)
                    headerRead += toCopy
                }
                digest.update(buf, 0, r)
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }

        val isVbmeta = headerRead >= 4 && header.copyOfRange(0, 4).contentEquals(AVB_MAGIC)
        if (isVbmeta) {
            return BootImageInspection(
                fileName = displayName,
                sizeBytes = size,
                sha256 = sha,
                isValidBootImage = false,
                isVbmeta = true,
                headerVersion = null,
                kernelSize = 0L,
                ramdiskSize = 0L,
                suggestedPartition = "vbmeta",
                summary = "Valid AVB vbmeta image (${FirmwareArchiveReader.formatBytes(size)})"
            )
        }

        val isBoot = headerRead >= 48 && header.copyOfRange(0, 8).contentEquals(BOOT_MAGIC)
        if (!isBoot) {
            return BootImageInspection(
                fileName = displayName,
                sizeBytes = size,
                sha256 = sha,
                isValidBootImage = false,
                isVbmeta = false,
                headerVersion = null,
                kernelSize = 0L,
                ramdiskSize = 0L,
                suggestedPartition = guessPartitionFromName(displayName),
                summary = "Not an ANDROID! boot header (raw image?)"
            )
        }

        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val kernelSize = bb.getInt(8).toLong() and 0xFFFFFFFFL
        val version = bb.getInt(40)
        val ramdiskSize = if (version >= 3) {
            bb.getInt(12).toLong() and 0xFFFFFFFFL
        } else {
            bb.getInt(16).toLong() and 0xFFFFFFFFL
        }

        val suggested = when {
            displayName.lowercase().contains("init_boot") -> "init_boot"
            displayName.lowercase().contains("recovery") -> "recovery"
            displayName.lowercase().contains("vendor_boot") -> "vendor_boot"
            version >= 4 && kernelSize == 0L && ramdiskSize > 0L -> "init_boot"
            else -> "boot"
        }

        val summary = "ANDROID! Boot Header v$version • kernel=${FirmwareArchiveReader.formatBytes(kernelSize)} • ramdisk=${FirmwareArchiveReader.formatBytes(ramdiskSize)}"
        return BootImageInspection(
            fileName = displayName,
            sizeBytes = size,
            sha256 = sha,
            isValidBootImage = true,
            isVbmeta = false,
            headerVersion = version,
            kernelSize = kernelSize,
            ramdiskSize = ramdiskSize,
            suggestedPartition = suggested,
            summary = summary
        )
    }

    private fun guessPartitionFromName(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.contains("init_boot") -> "init_boot"
            lower.contains("vendor_boot") -> "vendor_boot"
            lower.contains("recovery") -> "recovery"
            lower.contains("vbmeta") -> "vbmeta"
            else -> "boot"
        }
    }
}
