package com.example.hardware

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

enum class ArchiveKind { ZIP, TAR, TGZ, UNKNOWN }
enum class EntryCategory { IMAGE, SCRIPT, PAYLOAD, CONFIG, OTHER }

data class ArchiveEntryInfo(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
    val category: EntryCategory,
    val isDangerousLockScript: Boolean
)

data class ArchiveScanResult(
    val fileName: String,
    val archiveKind: ArchiveKind,
    val entries: List<ArchiveEntryInfo>,
    val truncated: Boolean
)

data class TokenInspection(
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val fastbootKbDisplay: Long,
    val isEmpty: Boolean
)

enum class FlashStepType { FLASH, ERASE, SET_ACTIVE, REBOOT }

data class FlashStep(
    val type: FlashStepType,
    val partition: String = "",
    val imageRef: String = "",
    val rawCommand: String
)

data class ParsedFlashScript(
    val expectedProduct: String?,
    val steps: List<FlashStep>
)

data class BatchExtractResult(
    val savedCount: Int,
    val totalBytes: Long,
    val folderLabel: String
)

private data class TarEntryHeader(
    val path: String,
    val size: Long,
    val typeFlag: Char,
    val isExtendedSparse: Boolean
)

object FirmwareArchiveReader {

    const val DOWNLOAD_SUBFOLDER = "ROOTX_BD"
    private const val MAX_ENTRIES = 2500
    private const val MAX_SCRIPT_PREVIEW_BYTES = 128 * 1024

    fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "firmware"
    }

    suspend fun copyUriToTempFile(context: Context, uri: Uri, targetFile: File): Result<TokenInspection> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fileName = resolveDisplayName(context, uri)
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                context.contentResolver.openInputStream(uri)?.use { input ->
                    targetFile.outputStream().use { out ->
                        val buf = ByteArray(16384)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            digest.update(buf, 0, r)
                            out.write(buf, 0, r)
                            total += r
                        }
                    }
                } ?: error("Cannot open selected file.")

                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                TokenInspection(
                    fileName = fileName,
                    sizeBytes = total,
                    sha256 = sha,
                    fastbootKbDisplay = total / 1024L,
                    isEmpty = total == 0L
                )
            }
        }

    suspend fun scanArchive(context: Context, uri: Uri): Result<ArchiveScanResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val name = resolveDisplayName(context, uri)
                val kind = detectKindWithMagic(context, uri, name)
                require(kind != ArchiveKind.UNKNOWN) { "Choose .zip, .tar, .tar.gz, or .tgz" }
                val entries = mutableListOf<ArchiveEntryInfo>()
                var truncated = false
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    val buffered = BufferedInputStream(raw, 65536)
                    try {
                        when (kind) {
                            ArchiveKind.ZIP -> ZipInputStream(buffered).use { zis ->
                                while (true) {
                                    val entry = zis.nextEntry ?: break
                                    if (!entry.isDirectory) {
                                        entries.add(buildEntryInfo(entry.name, entry.size.coerceAtLeast(0L)))
                                        if (entries.size >= MAX_ENTRIES) {
                                            truncated = true
                                            break
                                        }
                                    }
                                    zis.closeEntry()
                                }
                            }
                            ArchiveKind.TAR -> truncated = scanTarStream(buffered, entries)
                            ArchiveKind.TGZ -> GZIPInputStream(buffered, 65536).use { gzip ->
                                truncated = scanTarStream(gzip, entries)
                            }
                            ArchiveKind.UNKNOWN -> Unit
                        }
                    } catch (e: Exception) {
                        if (entries.isEmpty()) throw e
                        truncated = true
                    }
                } ?: error("Unable to open selected file.")
                ArchiveScanResult(
                    fileName = name,
                    archiveKind = kind,
                    entries = entries.sortedWith(
                        compareBy<ArchiveEntryInfo> { categoryRank(it.category) }
                            .thenBy { bootPriority(it.displayName) }
                            .thenBy { it.displayName.lowercase() }
                    ),
                    truncated = truncated
                )
            }
        }

    suspend fun extractEntryToFile(
        context: Context,
        archiveUri: Uri,
        kind: ArchiveKind,
        entryPath: String,
        targetFile: File
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            var written = 0L
            var found = false
            context.contentResolver.openInputStream(archiveUri)?.use { raw ->
                val buffered = BufferedInputStream(raw, 65536)
                when (kind) {
                    ArchiveKind.ZIP -> ZipInputStream(buffered).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            if (entry.name == entryPath) {
                                found = true
                                targetFile.outputStream().use { out -> written = zis.copyTo(out, 65536) }
                                break
                            }
                            zis.closeEntry()
                        }
                    }
                    ArchiveKind.TAR -> {
                        val res = extractTarEntryToFile(buffered, entryPath, targetFile)
                        found = res.first
                        written = res.second
                    }
                    ArchiveKind.TGZ -> GZIPInputStream(buffered, 65536).use { gzip ->
                        val res = extractTarEntryToFile(gzip, entryPath, targetFile)
                        found = res.first
                        written = res.second
                    }
                    ArchiveKind.UNKNOWN -> error("Unsupported archive.")
                }
            } ?: error("Cannot open archive.")
            if (!found) error("Entry not found: $entryPath")
            written
        }
    }

    suspend fun extractEntry(
        context: Context,
        archiveUri: Uri,
        kind: ArchiveKind,
        entryPath: String,
        destUri: Uri
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            var written = 0L
            var found = false
            context.contentResolver.openInputStream(archiveUri)?.use { raw ->
                val buffered = BufferedInputStream(raw, 65536)
                when (kind) {
                    ArchiveKind.ZIP -> ZipInputStream(buffered).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            if (entry.name == entryPath) {
                                found = true
                                context.contentResolver.openOutputStream(destUri)?.use { out ->
                                    written = zis.copyTo(out, 65536)
                                } ?: error("Could not open destination URI.")
                                break
                            }
                            zis.closeEntry()
                        }
                    }
                    ArchiveKind.TAR -> {
                        context.contentResolver.openOutputStream(destUri)?.use { out ->
                            val res = copyTarEntryToStream(buffered, entryPath, out)
                            found = res.first
                            written = res.second
                        } ?: error("Could not open destination URI.")
                    }
                    ArchiveKind.TGZ -> GZIPInputStream(buffered, 65536).use { gzip ->
                        context.contentResolver.openOutputStream(destUri)?.use { out ->
                            val res = copyTarEntryToStream(gzip, entryPath, out)
                            found = res.first
                            written = res.second
                        } ?: error("Could not open destination URI.")
                    }
                    ArchiveKind.UNKNOWN -> error("Unsupported archive.")
                }
            } ?: error("Cannot open archive.")
            if (!found) error("Entry not found: $entryPath")
            written
        }
    }

    /**
     * Saves a single archive entry straight to Download/ROOTX_BD/ on Android 10+ using MediaStore
     * (zero storage permission required).
     */
    suspend fun extractEntryToDownloads(
        context: Context,
        archiveUri: Uri,
        kind: ArchiveKind,
        entry: ArchiveEntryInfo
    ): Result<Pair<String, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            val res = extractEntriesToDownloads(
                context = context,
                archiveUri = archiveUri,
                kind = kind,
                entries = listOf(entry),
                onProgress = { _, _, _ -> }
            ).getOrThrow()
            if (res.savedCount == 0) error("Entry not found: ${entry.displayName}")
            "${res.folderLabel}/${sanitizeFileName(entry.displayName)}" to res.totalBytes
        }
    }

    /**
     * Extracts multiple entries to Download/ROOTX_BD/ in a single streaming pass over the archive.
     */
    suspend fun extractEntriesToDownloads(
        context: Context,
        archiveUri: Uri,
        kind: ArchiveKind,
        entries: List<ArchiveEntryInfo>,
        onProgress: (done: Int, total: Int, currentName: String) -> Unit
    ): Result<BatchExtractResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                "Direct Download saving needs Android 10+. Use Save As picker."
            }
            val wanted = entries.associateBy { it.path }.toMutableMap()
            val totalTargets = wanted.size
            var savedCount = 0
            var totalBytes = 0L
            val folderLabel = "Download/$DOWNLOAD_SUBFOLDER"

            if (totalTargets == 0) {
                return@runCatching BatchExtractResult(0, 0L, folderLabel)
            }

            context.contentResolver.openInputStream(archiveUri)?.use { raw ->
                val buffered = BufferedInputStream(raw, 65536)
                when (kind) {
                    ArchiveKind.ZIP -> ZipInputStream(buffered).use { zis ->
                        while (wanted.isNotEmpty()) {
                            val zipEntry = zis.nextEntry ?: break
                            val target = wanted.remove(zipEntry.name)
                            if (target != null && !zipEntry.isDirectory) {
                                val bytes = saveStreamToMediaStoreDownloads(context, target.displayName) { out ->
                                    zis.copyTo(out, 65536)
                                }
                                totalBytes += bytes
                                savedCount++
                                onProgress(savedCount, totalTargets, target.displayName)
                            }
                            zis.closeEntry()
                        }
                    }
                    ArchiveKind.TAR -> {
                        val res = extractMultipleFromTarToDownloads(context, buffered, wanted, totalTargets, onProgress)
                        savedCount = res.first
                        totalBytes = res.second
                    }
                    ArchiveKind.TGZ -> GZIPInputStream(buffered, 65536).use { gzip ->
                        val res = extractMultipleFromTarToDownloads(context, gzip, wanted, totalTargets, onProgress)
                        savedCount = res.first
                        totalBytes = res.second
                    }
                    ArchiveKind.UNKNOWN -> error("Unsupported archive.")
                }
            } ?: error("Cannot open archive.")

            BatchExtractResult(savedCount, totalBytes, folderLabel)
        }
    }

    private suspend fun extractMultipleFromTarToDownloads(
        context: Context,
        input: InputStream,
        wanted: MutableMap<String, ArchiveEntryInfo>,
        totalTargets: Int,
        onProgress: (done: Int, total: Int, currentName: String) -> Unit
    ): Pair<Int, Long> {
        var saved = 0
        var totalBytes = 0L
        val state = TarStreamState()
        while (wanted.isNotEmpty()) {
            val entry = readNextTarEntry(input, state) ?: break
            val target = wanted.remove(entry.path)
            if (target != null && (entry.typeFlag == '0' || entry.typeFlag == '\u0000' || entry.typeFlag == 'S')) {
                val bytes = saveStreamToMediaStoreDownloads(context, target.displayName) { out ->
                    copyExactBytes(input, out, entry.size)
                }
                val pad = tarPadding(entry.size)
                if (pad > 0 && !skipFully(input, pad)) break
                totalBytes += bytes
                saved++
                onProgress(saved, totalTargets, target.displayName)
            } else {
                val padded = entry.size + tarPadding(entry.size)
                if (padded > 0 && !skipFully(input, padded)) break
            }
        }
        return saved to totalBytes
    }

    suspend fun saveTextToDownloads(
        context: Context,
        displayName: String,
        text: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = text.toByteArray(Charsets.UTF_8)
            saveStreamToMediaStoreDownloads(context, displayName) { out ->
                out.write(bytes)
                bytes.size.toLong()
            }
            "Download/$DOWNLOAD_SUBFOLDER/${sanitizeFileName(displayName)}"
        }
    }

    suspend fun saveStreamToDownloads(
        context: Context,
        displayName: String,
        writer: suspend (OutputStream) -> Long
    ): Result<Pair<String, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            val written = saveStreamToMediaStoreDownloads(context, displayName, writer)
            "Download/$DOWNLOAD_SUBFOLDER/${sanitizeFileName(displayName)}" to written
        }
    }

    private suspend fun saveStreamToMediaStoreDownloads(
        context: Context,
        displayName: String,
        writer: suspend (OutputStream) -> Long
    ): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            error("MediaStore Downloads requires Android 10+")
        }
        val resolver = context.contentResolver
        val safeName = sanitizeFileName(displayName)
        val mime = guessMimeType(safeName)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOAD_SUBFOLDER")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create file in Download/$DOWNLOAD_SUBFOLDER")
        return try {
            val written = resolver.openOutputStream(uri)?.use { out ->
                writer(out)
            } ?: error("Could not open output stream for $safeName")
            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            written
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    private fun sanitizeFileName(name: String): String {
        val clean = name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
        return clean.ifBlank { "extracted_file" }
    }

    private fun guessMimeType(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".txt") || lower.endsWith(".sh") || lower.endsWith(".bat") || lower.endsWith(".cfg") -> "text/plain"
            lower.endsWith(".xml") -> "application/xml"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".zip") -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    suspend fun readScriptPreview(
        context: Context,
        archiveUri: Uri,
        kind: ArchiveKind,
        entryPath: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(context.cacheDir, "script_tmp.txt")
            try {
                extractEntryToFile(context, archiveUri, kind, entryPath, tmp).getOrThrow()
                val bytes = tmp.readBytes()
                val len = minOf(bytes.size, MAX_SCRIPT_PREVIEW_BYTES)
                String(bytes, 0, len, Charsets.UTF_8)
            } finally {
                tmp.delete()
            }
        }
    }

    fun parseFlashScript(scriptText: String): ParsedFlashScript {
        var product: String? = null
        val steps = mutableListOf<FlashStep>()
        val productRegexes = listOf(
            Regex("""product.*?\^\s*([a-zA-Z0-9_]+)"""),
            Regex("""product["']?\s*!=\s*["']([a-zA-Z0-9_]+)["']"""),
            Regex("""product:\s*\*?([a-zA-Z0-9_]+)""")
        )
        val flashRegex = Regex("""fastboot(?:\.exe)?\s+(?:[^\n]*?\s)?flash\s+([a-zA-Z0-9_]+)\s+("[^"]+"|[^\s|;&]+)""")
        val eraseRegex = Regex("""fastboot(?:\.exe)?\s+(?:[^\n]*?\s)?erase\s+([a-zA-Z0-9_]+)""")
        val slotRegex = Regex("""fastboot(?:\.exe)?\s+(?:[^\n]*?\s)?set_active\s+([a-zA-Z0-9_]+)""")

        scriptText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("::") || line.startsWith("@echo")) return@forEach
            if (product == null) {
                for (rx in productRegexes) {
                    val m = rx.find(line)?.groupValues?.getOrNull(1)
                    if (!m.isNullOrBlank()) {
                        product = m
                        break
                    }
                }
            }
            flashRegex.find(line)?.let { m ->
                val part = m.groupValues[1]
                val rawRef = m.groupValues[2].trim('"', '\'')
                val ref = rawRef.substringAfterLast('/').substringAfterLast('\\')
                steps.add(FlashStep(FlashStepType.FLASH, part, ref, "flash $part $ref"))
                return@forEach
            }
            eraseRegex.find(line)?.let { m ->
                val part = m.groupValues[1]
                steps.add(FlashStep(FlashStepType.ERASE, part, "", "erase $part"))
                return@forEach
            }
            slotRegex.find(line)?.let { m ->
                val slot = m.groupValues[1]
                steps.add(FlashStep(FlashStepType.SET_ACTIVE, slot, "", "set_active $slot"))
                return@forEach
            }
            if (line.contains("fastboot") && line.contains("reboot")) {
                steps.add(FlashStep(FlashStepType.REBOOT, "", "", "reboot"))
            }
        }
        return ParsedFlashScript(expectedProduct = product, steps = steps)
    }

    private class TarStreamState {
        val header = ByteArray(512)
        var longName: String? = null
        var paxPath: String? = null
        var paxSize: Long? = null
        var zeroBlocks = 0
    }

    private fun readNextTarEntry(input: InputStream, state: TarStreamState): TarEntryHeader? {
        while (true) {
            if (!readFully(input, state.header)) return null
            if (isAllZero(state.header)) {
                state.zeroBlocks++
                if (state.zeroBlocks >= 2) return null
                continue
            }
            state.zeroBlocks = 0

            val typeFlag = state.header[156].toInt().toChar()
            val headerSize = parseTarSize(state.header, 124, 12)

            if (typeFlag == 'L') {
                // GNU LongName
                state.longName = readTarTextPayload(input, headerSize)
                val pad = tarPadding(headerSize)
                if (pad > 0 && !skipFully(input, pad)) return null
                continue
            }
            if (typeFlag == 'K') {
                // GNU LongLinkName — skip
                val padded = headerSize + tarPadding(headerSize)
                if (padded > 0 && !skipFully(input, padded)) return null
                continue
            }
            if (typeFlag == 'x' || typeFlag == 'g') {
                // POSIX PAX extended header (per-file 'x' or global 'g')
                val paxText = readTarTextPayload(input, headerSize)
                val pad = tarPadding(headerSize)
                if (pad > 0 && !skipFully(input, pad)) return null
                if (typeFlag == 'x') {
                    val attrs = parsePaxRecords(paxText)
                    attrs["path"]?.let { state.paxPath = it }
                    attrs["size"]?.toLongOrNull()?.let { if (it >= 0L) state.paxSize = it }
                }
                continue
            }

            val rawName = parseTarString(state.header, 0, 100)
            val prefix = parseTarString(state.header, 345, 155)
            val fullPath = state.paxPath
                ?: state.longName
                ?: if (prefix.isNotBlank()) "$prefix/$rawName" else rawName
            val finalSize = (state.paxSize ?: headerSize).coerceAtLeast(0L)
            val isExtendedSparse = typeFlag == 'S' && state.header.size > 482 && state.header[482] != 0.toByte()

            state.longName = null
            state.paxPath = null
            state.paxSize = null

            // Skip GNU sparse extension blocks if present
            if (isExtendedSparse) {
                var more = true
                val ext = ByteArray(512)
                while (more) {
                    if (!readFully(input, ext)) return null
                    more = ext[504] != 0.toByte()
                }
            }

            return TarEntryHeader(
                path = fullPath,
                size = finalSize,
                typeFlag = typeFlag,
                isExtendedSparse = isExtendedSparse
            )
        }
    }

    private fun scanTarStream(input: InputStream, out: MutableList<ArchiveEntryInfo>): Boolean {
        val state = TarStreamState()
        while (true) {
            val entry = readNextTarEntry(input, state) ?: return false
            val isRegular = entry.typeFlag == '0' || entry.typeFlag == '\u0000' || entry.typeFlag == 'S'
            if (isRegular && entry.path.isNotBlank() && !entry.path.endsWith("/")) {
                out.add(buildEntryInfo(entry.path, entry.size))
                if (out.size >= MAX_ENTRIES) return true
            }
            val padded = entry.size + tarPadding(entry.size)
            if (padded > 0L && !skipFully(input, padded)) return false
        }
    }

    private fun extractTarEntryToFile(
        input: InputStream,
        targetPath: String,
        targetFile: File
    ): Pair<Boolean, Long> = targetFile.outputStream().use { out ->
        copyTarEntryToStream(input, targetPath, out)
    }

    private fun copyTarEntryToStream(
        input: InputStream,
        targetPath: String,
        out: OutputStream
    ): Pair<Boolean, Long> {
        val state = TarStreamState()
        while (true) {
            val entry = readNextTarEntry(input, state) ?: return false to 0L
            if (entry.path == targetPath) {
                val written = copyExactBytes(input, out, entry.size)
                return true to written
            }
            val padded = entry.size + tarPadding(entry.size)
            if (padded > 0L && !skipFully(input, padded)) return false to 0L
        }
    }

    private fun copyExactBytes(input: InputStream, out: OutputStream, size: Long): Long {
        var written = 0L
        val buf = ByteArray(65536)
        var remaining = size
        var zeroReads = 0
        while (remaining > 0L) {
            val read = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (read < 0) break
            if (read == 0) {
                zeroReads++
                if (zeroReads > 16) break
                continue
            }
            zeroReads = 0
            out.write(buf, 0, read)
            remaining -= read
            written += read
        }
        return written
    }

    private fun parsePaxRecords(text: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        var i = 0
        val len = text.length
        while (i < len) {
            val spaceIdx = text.indexOf(' ', i)
            if (spaceIdx <= i) break
            val recLen = text.substring(i, spaceIdx).toIntOrNull() ?: break
            val next = (i + recLen).coerceAtMost(len)
            val body = text.substring(spaceIdx + 1, next).trimEnd('\n')
            val eqIdx = body.indexOf('=')
            if (eqIdx > 0) {
                map[body.substring(0, eqIdx)] = body.substring(eqIdx + 1)
            }
            if (next <= i) break
            i = next
        }
        return map
    }

    private fun readTarTextPayload(input: InputStream, size: Long): String {
        val safe = size.coerceIn(0L, 65536L).toInt()
        val buf = ByteArray(safe)
        if (safe > 0) readFully(input, buf)
        if (size > safe) skipFully(input, size - safe)
        return String(buf, Charsets.UTF_8).trimEnd('\u0000')
    }

    private fun tarPadding(size: Long): Long {
        val rem = size % 512L
        return if (rem == 0L) 0L else 512L - rem
    }

    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        var zeroReads = 0
        while (off < buf.size) {
            val r = input.read(buf, off, buf.size - off)
            if (r < 0) return false
            if (r == 0) {
                zeroReads++
                if (zeroReads > 16) return false
                continue
            }
            zeroReads = 0
            off += r
        }
        return true
    }

    private fun skipFully(input: InputStream, bytes: Long): Boolean {
        var rem = bytes
        val scratch = ByteArray(32768)
        var zeroReads = 0
        while (rem > 0L) {
            val s = input.skip(rem)
            if (s > 0L) {
                rem -= s
                zeroReads = 0
            } else {
                val r = input.read(scratch, 0, minOf(scratch.size.toLong(), rem).toInt())
                if (r < 0) return false
                if (r == 0) {
                    zeroReads++
                    if (zeroReads > 16) return false
                    continue
                }
                zeroReads = 0
                rem -= r
            }
        }
        return true
    }

    private fun isAllZero(buf: ByteArray): Boolean {
        for (b in buf) if (b != 0.toByte()) return false
        return true
    }

    private fun parseTarString(buf: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = (offset + length).coerceAtMost(buf.size)
        while (end < limit && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8).trim()
    }

    /**
     * Supports BOTH standard ASCII octal AND GNU base-256 binary tar size encoding
     * (essential for large Xiaomi fastboot .tgz archives where super.img > 4GB/8GB).
     */
    private fun parseTarSize(buf: ByteArray, offset: Int, length: Int): Long {
        if (offset >= buf.size) return 0L
        val first = buf[offset].toInt() and 0xFF
        if ((first and 0x80) != 0) {
            // GNU base-256 positive integer encoding
            var value = (first and 0x7F).toLong()
            val end = (offset + length).coerceAtMost(buf.size)
            for (i in (offset + 1) until end) {
                value = (value shl 8) or (buf[i].toLong() and 0xFFL)
            }
            return value.coerceAtLeast(0L)
        }
        val raw = parseTarString(buf, offset, length).trim()
        if (raw.isEmpty()) return 0L
        return raw.trimStart('0').ifEmpty { "0" }.toLongOrNull(8) ?: 0L
    }

    private fun detectKindWithMagic(context: Context, uri: Uri, name: String): ArchiveKind {
        val byName = detectKind(name)
        if (byName != ArchiveKind.UNKNOWN) return byName
        val header = ByteArray(512)
        val count = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.read(header) } ?: 0
        }.getOrDefault(0)
        if (count >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            (header[2] == 0x03.toByte() || header[2] == 0x05.toByte() || header[2] == 0x07.toByte())
        ) {
            return ArchiveKind.ZIP
        }
        if (count >= 2 && header[0] == 0x1F.toByte() && header[1] == 0x8B.toByte()) {
            return ArchiveKind.TGZ
        }
        if (count >= 262 && String(header, 257, 5, Charsets.US_ASCII) == "ustar") {
            return ArchiveKind.TAR
        }
        return ArchiveKind.UNKNOWN
    }

    private fun detectKind(name: String): ArchiveKind {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".zip") -> ArchiveKind.ZIP
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".gz") -> ArchiveKind.TGZ
            lower.endsWith(".tar") -> ArchiveKind.TAR
            else -> ArchiveKind.UNKNOWN
        }
    }

    private fun buildEntryInfo(path: String, size: Long): ArchiveEntryInfo {
        val fileName = path.substringAfterLast('/')
        val lower = fileName.lowercase()
        val category = when {
            lower == "payload.bin" -> EntryCategory.PAYLOAD
            lower.endsWith(".img") || lower.endsWith(".bin") || lower.endsWith(".elf") || lower.endsWith(".mbn") -> EntryCategory.IMAGE
            lower.endsWith(".sh") || lower.endsWith(".bat") -> EntryCategory.SCRIPT
            lower.endsWith(".txt") || lower.endsWith(".xml") || lower.endsWith(".json") || lower.endsWith(".cfg") -> EntryCategory.CONFIG
            else -> EntryCategory.OTHER
        }
        return ArchiveEntryInfo(
            path = path,
            displayName = fileName,
            sizeBytes = size,
            category = category,
            isDangerousLockScript = lower.contains("flash_all_lock")
        )
    }

    private fun categoryRank(category: EntryCategory): Int = when (category) {
        EntryCategory.IMAGE -> 0
        EntryCategory.PAYLOAD -> 1
        EntryCategory.SCRIPT -> 2
        EntryCategory.CONFIG -> 3
        EntryCategory.OTHER -> 4
    }

    private fun bootPriority(name: String): Int {
        val lower = name.lowercase()
        return when (lower) {
            "init_boot.img" -> 0
            "boot.img" -> 1
            "vendor_boot.img" -> 2
            "recovery.img" -> 3
            "vbmeta.img" -> 4
            "dtbo.img" -> 5
            "super.img" -> 9
            else -> 6
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format("%.2f GB", gb)
            mb >= 1.0 -> String.format("%.1f MB", mb)
            kb >= 1.0 -> String.format("%.1f KB", kb)
            else -> "$bytes B"
        }
    }
}

