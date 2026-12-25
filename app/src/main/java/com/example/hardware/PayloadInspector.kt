package com.example.hardware

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

data class PayloadInspectionResult(
    val sourceName: String,
    val formatVersion: Long,
    val manifestSizeBytes: Long,
    val metadataSigSizeBytes: Long,
    val partitionNames: List<String>,
    val isCrAuValid: Boolean,
    val summary: String
)

/**
 * Real Android OTA payload.bin ('CrAU') header & partition manifest inspector.
 * Supports both standalone payload.bin files and OTA .zip archives containing payload.bin.
 */
object PayloadInspector {
    private val CRAU_MAGIC = "CrAU".toByteArray(Charsets.US_ASCII)
    private const val MAX_MANIFEST_READ = 2 * 1024 * 1024 // 2 MB cap keeps RAM safe on low-end phones

    private val KNOWN_PARTITIONS = setOf(
        "boot", "init_boot", "vendor_boot", "recovery", "dtbo", "vbmeta", "vbmeta_system",
        "vbmeta_vendor", "system", "system_ext", "product", "vendor", "vendor_dlkm",
        "system_dlkm", "odm", "modem", "abl", "xbl", "xbl_config", "tz", "hyp", "devcfg",
        "dsp", "featenabler", "imagefv", "keymaster", "qupfw", "uefisecapp", "aop", "bluetooth",
        "cpucp", "shrm", "multiimgoem", "pvmfw", "mi_ext", "cust", "preload"
    )

    suspend fun inspect(context: Context, uri: Uri): Result<PayloadInspectionResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val name = FirmwareArchiveReader.resolveDisplayName(context, uri)
                val isZip = name.lowercase().endsWith(".zip")
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    val buffered = BufferedInputStream(raw, 65536)
                    if (isZip) {
                        ZipInputStream(buffered).use { zis ->
                            while (true) {
                                val entry = zis.nextEntry ?: break
                                if (entry.name.endsWith("payload.bin", ignoreCase = true)) {
                                    return@runCatching parseCrAuStream(zis, "$name :: ${entry.name}")
                                }
                                zis.closeEntry()
                            }
                            error("No payload.bin found inside $name.")
                        }
                    } else {
                        parseCrAuStream(buffered, name)
                    }
                } ?: error("Cannot open selected file.")
            }
        }

    private fun parseCrAuStream(input: InputStream, sourceName: String): PayloadInspectionResult {
        val header = ByteArray(24)
        val read = readFully(input, header)
        if (read < 20 || !header.copyOfRange(0, 4).contentEquals(CRAU_MAGIC)) {
            error("Not a valid Android OTA payload.bin (missing CrAU header).")
        }
        val bb = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val version = bb.getLong(4)
        val manifestSize = bb.getLong(12)
        val metaSigSize = if (version >= 2L && read >= 24) bb.getInt(20).toLong() and 0xFFFFFFFFL else 0L

        if (manifestSize <= 0L || manifestSize > 64L * 1024L * 1024L) {
            return PayloadInspectionResult(
                sourceName = sourceName,
                formatVersion = version,
                manifestSizeBytes = manifestSize,
                metadataSigSizeBytes = metaSigSize,
                partitionNames = emptyList(),
                isCrAuValid = true,
                summary = "CrAU v$version header valid (manifest ${FirmwareArchiveReader.formatBytes(manifestSize)})"
            )
        }

        val toRead = manifestSize.coerceAtMost(MAX_MANIFEST_READ.toLong()).toInt()
        val manifestBytes = ByteArray(toRead)
        val actual = readFully(input, manifestBytes)
        val extracted = extractPartitionNamesFromManifest(manifestBytes, actual)

        return PayloadInspectionResult(
            sourceName = sourceName,
            formatVersion = version,
            manifestSizeBytes = manifestSize,
            metadataSigSizeBytes = metaSigSize,
            partitionNames = extracted,
            isCrAuValid = true,
            summary = "CrAU v$version • ${extracted.size} partitions • manifest ${FirmwareArchiveReader.formatBytes(manifestSize)}"
        )
    }

    private fun extractPartitionNamesFromManifest(bytes: ByteArray, length: Int): List<String> {
        // DeltaArchiveManifest encodes PartitionUpdate.partition_name as protobuf field 1 (wire tag 0x0A)
        val found = LinkedHashSet<String>()
        val ascii = String(bytes, 0, length, Charsets.ISO_8859_1)
        val regex = Regex("""\x0A([\x02-\x1A])([a-z][a-z0-9_]{1,25})""")
        regex.findAll(ascii).forEach { m ->
            val expectedLen = m.groupValues[1][0].code
            val candidate = m.groupValues[2]
            if (candidate.length == expectedLen && (candidate in KNOWN_PARTITIONS || candidate.endsWith("_boot") || candidate.endsWith("_dlkm") || candidate.startsWith("vbmeta"))) {
                found.add(candidate)
            }
        }
        return found.toList().sorted()
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val r = input.read(buf, total, buf.size - total)
            if (r <= 0) break
            total += r
        }
        return total
    }
}
