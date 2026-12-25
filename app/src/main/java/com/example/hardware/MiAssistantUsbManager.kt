package com.example.hardware

import android.content.Context
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

private const val A_CNXN = 0x4E584E43 // "CNXN"
private const val A_AUTH = 0x48545541 // "AUTH"
private const val A_OPEN = 0x4E45504F // "OPEN"
private const val A_OKAY = 0x59414B4F // "OKAY"
private const val A_CLSE = 0x45534C43 // "CLSE"
private const val A_WRTE = 0x45545257 // "WRTE"

private const val ADB_AUTH_TOKEN = 1
private const val ADB_AUTH_SIGNATURE = 2
private const val ADB_AUTH_RSAPUBLICKEY = 3

private const val ADB_VERSION = 0x01000000
private const val ADB_MAX_DATA = 4096

data class AdbPacket(
    val command: Int,
    val arg0: Int,
    val arg1: Int,
    val payload: ByteArray
)

sealed interface MiAssistantResult {
    data class Success(val output: String, val usedAdbAuth: Boolean = false) : MiAssistantResult
    data class Failure(val message: String) : MiAssistantResult
}

private data class HandshakeInfo(
    val banner: String,
    val usedAuth: Boolean
)

/**
 * Real USB Host ADB & Mi Assistant protocol client (class 0xFF, subclass 0x42, protocol 0x01).
 * Supports both unauthenticated Xiaomi Recovery/Mi Assistant AND full RSA-authenticated Android ADB.
 */
class MiAssistantUsbClient(
    private val context: Context,
    private val fastbootManager: FastbootUsbManager
) {
    private val keyManager = AdbKeyManager(context)

    suspend fun connectAndRun(
        summary: UsbDeviceSummary,
        service: String,
        onStatus: (String) -> Unit = {}
    ): MiAssistantResult = withContext(Dispatchers.IO) {
        if (!fastbootManager.hasPermission(summary.device)) {
            return@withContext MiAssistantResult.Failure("USB permission not granted.")
        }
        val target = fastbootManager.findInterfaceByProtocol(summary.device, FastbootUsbManager.ADB_PROTOCOL)
            ?: return@withContext MiAssistantResult.Failure("No ADB / Mi Assistant interface (0xFF/0x42/0x01) found.")
        val (iface, epOut, epIn) = target
        val conn = fastbootManager.openConnection(summary.device)
            ?: return@withContext MiAssistantResult.Failure("Failed to open USB device.")

        try {
            if (!conn.claimInterface(iface, true)) {
                return@withContext MiAssistantResult.Failure("Could not claim ADB / Mi Assistant interface.")
            }

            val hs = performHandshake(conn, epOut, epIn, onStatus)
                ?: return@withContext MiAssistantResult.Failure(
                    "Handshake timed out. If phone shows 'Allow USB debugging', tap Allow and retry."
                )

            if (service == "handshake") {
                val mode = if (hs.usedAuth) "ADB" else "Mi Assistant / Authorized"
                return@withContext MiAssistantResult.Success("Connected ($mode): ${hs.banner}", hs.usedAuth)
            }

            // Normalize reboot service syntax between normal Android adbd vs Mi Assistant recovery
            val resolvedService = resolveServiceForMode(service, hs.usedAuth, hs.banner)
            val isReboot = resolvedService.startsWith("reboot")

            val localId = 1
            val openPayload = (resolvedService + "\u0000").toByteArray(StandardCharsets.UTF_8)
            sendPacket(conn, epOut, A_OPEN, localId, 0, openPayload)

            val output = StringBuilder()
            var remoteId = 0
            var packets = 0
            while (packets < 160) {
                packets++
                val pkt = readPacket(conn, epIn, if (isReboot) 2500 else 8000)
                if (pkt == null) {
                    if (isReboot) {
                        return@withContext MiAssistantResult.Success(
                            "Reboot command sent ($resolvedService) [${hs.banner}]",
                            hs.usedAuth
                        )
                    }
                    break
                }
                when (pkt.command) {
                    A_OKAY -> {
                        remoteId = pkt.arg0
                        if (isReboot) {
                            return@withContext MiAssistantResult.Success(
                                "OK: $resolvedService [${hs.banner}]",
                                hs.usedAuth
                            )
                        }
                    }
                    A_WRTE -> {
                        remoteId = pkt.arg0
                        output.append(String(pkt.payload, StandardCharsets.UTF_8))
                        sendPacket(conn, epOut, A_OKAY, localId, remoteId, ByteArray(0))
                    }
                    A_CLSE -> {
                        if (remoteId != 0) {
                            runCatching { sendPacket(conn, epOut, A_CLSE, localId, remoteId, ByteArray(0)) }
                        }
                        return@withContext MiAssistantResult.Success(
                            output.toString().trim().ifBlank { "OK [$resolvedService]" },
                            hs.usedAuth
                        )
                    }
                }
            }
            MiAssistantResult.Success(
                output.toString().trim().ifBlank { "Sent '$resolvedService' [${hs.banner}]" },
                hs.usedAuth
            )
        } catch (e: Exception) {
            MiAssistantResult.Failure(e.message ?: "ADB / Mi Assistant USB error")
        } finally {
            runCatching { conn.releaseInterface(iface) }
            conn.close()
        }
    }

    /**
     * Streams binary output of an ADB exec:/shell: command (e.g. rooted `exec:su -c 'cat /dev/block/by-name/boot'`)
     * straight into an OutputStream with live byte progress.
     */
    suspend fun pullCommandToStream(
        summary: UsbDeviceSummary,
        service: String,
        out: java.io.OutputStream,
        onStatus: (String) -> Unit = {},
        onProgress: (Long) -> Unit = {}
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            require(fastbootManager.hasPermission(summary.device)) { "USB permission not granted." }
            val target = fastbootManager.findInterfaceByProtocol(summary.device, FastbootUsbManager.ADB_PROTOCOL)
                ?: error("No ADB interface (0xFF/0x42/0x01) found.")
            val (iface, epOut, epIn) = target
            val conn = fastbootManager.openConnection(summary.device)
                ?: error("Failed to open USB device.")

            try {
                require(conn.claimInterface(iface, true)) { "Could not claim ADB interface." }
                val hs = performHandshake(conn, epOut, epIn, onStatus)
                    ?: error("ADB handshake timed out. Tap Allow on target phone.")

                val resolved = resolveServiceForMode(service, hs.usedAuth, hs.banner)
                val localId = 2
                val openPayload = (resolved + "\u0000").toByteArray(StandardCharsets.UTF_8)
                sendPacket(conn, epOut, A_OPEN, localId, 0, openPayload)

                var remoteId = 0
                var totalBytes = 0L
                while (true) {
                    val pkt = readPacket(conn, epIn, 15_000) ?: break
                    when (pkt.command) {
                        A_OKAY -> remoteId = pkt.arg0
                        A_WRTE -> {
                            remoteId = pkt.arg0
                            if (pkt.payload.isNotEmpty()) {
                                out.write(pkt.payload)
                                totalBytes += pkt.payload.size
                                onProgress(totalBytes)
                            }
                            sendPacket(conn, epOut, A_OKAY, localId, remoteId, ByteArray(0))
                        }
                        A_CLSE -> {
                            if (remoteId != 0) {
                                runCatching { sendPacket(conn, epOut, A_CLSE, localId, remoteId, ByteArray(0)) }
                            }
                            break
                        }
                    }
                }
                totalBytes
            } finally {
                runCatching { conn.releaseInterface(iface) }
                conn.close()
            }
        }
    }

    /**
     * Real Recovery ROM .zip sideload-host protocol over USB Host ADB/Mi Assistant.
     */
    suspend fun sideloadZip(
        context: Context,
        summary: UsbDeviceSummary,
        zipUri: Uri,
        onStatus: (String) -> Unit,
        onProgress: (Long, Long) -> Unit
    ): MiAssistantResult = withContext(Dispatchers.IO) {
        if (!fastbootManager.hasPermission(summary.device)) {
            return@withContext MiAssistantResult.Failure("USB permission not granted.")
        }
        val target = fastbootManager.findInterfaceByProtocol(summary.device, FastbootUsbManager.ADB_PROTOCOL)
            ?: return@withContext MiAssistantResult.Failure("No Mi Assistant / ADB interface found.")

        val tempZip = File(context.cacheDir, "sideload_tmp.zip")
        try {
            onStatus("Caching ZIP for random-access sideload blocks...")
            context.contentResolver.openInputStream(zipUri)?.use { input ->
                tempZip.outputStream().use { out -> input.copyTo(out, 65536) }
            } ?: return@withContext MiAssistantResult.Failure("Could not open selected ZIP.")

            val fileSize = tempZip.length()
            val blockSize = 65536
            val (iface, epOut, epIn) = target
            val conn = fastbootManager.openConnection(summary.device)
                ?: return@withContext MiAssistantResult.Failure("Failed to open USB device.")

            try {
                if (!conn.claimInterface(iface, true)) {
                    return@withContext MiAssistantResult.Failure("Could not claim Mi Assistant interface.")
                }

                val hs = performHandshake(conn, epOut, epIn, onStatus)
                    ?: return@withContext MiAssistantResult.Failure("Handshake failed or timed out.")

                val localId = 1
                val openCmd = "sideload-host:$fileSize:$blockSize\u0000".toByteArray(StandardCharsets.US_ASCII)
                sendPacket(conn, epOut, A_OPEN, localId, 0, openCmd)

                var remoteId = 0
                var totalSent = 0L
                RandomAccessFile(tempZip, "r").use { raf ->
                    val blockBuf = ByteArray(blockSize)
                    while (true) {
                        val pkt = readPacket(conn, epIn, 30000)
                            ?: return@withContext MiAssistantResult.Failure("Timeout during sideload transfer.")
                        when (pkt.command) {
                            A_OKAY -> remoteId = pkt.arg0
                            A_WRTE -> {
                                remoteId = pkt.arg0
                                val req = String(pkt.payload, StandardCharsets.US_ASCII).trim()
                                sendPacket(conn, epOut, A_OKAY, localId, remoteId, ByteArray(0))
                                if (req.startsWith("DONEDONE")) {
                                    return@withContext MiAssistantResult.Success("Sideload complete (DONEDONE).", hs.usedAuth)
                                }
                                if (req.startsWith("FAIL")) {
                                    return@withContext MiAssistantResult.Failure("Recovery reported FAIL: $req")
                                }
                                val blockIdx = req.toLongOrNull() ?: continue
                                val offset = blockIdx * blockSize
                                if (offset >= fileSize) continue
                                raf.seek(offset)
                                val toRead = minOf(blockSize.toLong(), fileSize - offset).toInt()
                                raf.readFully(blockBuf, 0, toRead)
                                var pos = 0
                                while (pos < toRead) {
                                    val chunkLen = minOf(ADB_MAX_DATA, toRead - pos)
                                    val slice = blockBuf.copyOfRange(pos, pos + chunkLen)
                                    sendPacket(conn, epOut, A_WRTE, localId, remoteId, slice)
                                    val ack = readPacket(conn, epIn, 15000)
                                    if (ack == null || ack.command == A_CLSE) {
                                        return@withContext MiAssistantResult.Failure("Connection closed mid-sideload.")
                                    }
                                    pos += chunkLen
                                    totalSent += chunkLen
                                }
                                onProgress(totalSent.coerceAtMost(fileSize), fileSize)
                            }
                            A_CLSE -> {
                                return@withContext MiAssistantResult.Success("Channel closed after sideload.", hs.usedAuth)
                            }
                        }
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                MiAssistantResult.Failure("Unexpected end of sideload loop.")
            } finally {
                runCatching { conn.releaseInterface(iface) }
                conn.close()
            }
        } catch (e: Exception) {
            return@withContext MiAssistantResult.Failure(e.message ?: "Sideload failed")
        } finally {
            tempZip.delete()
        }
    }

    /**
     * Performs ADB CNXN handshake with automatic RSA signature + public-key AUTH fallback.
     */
    private fun performHandshake(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        onStatus: (String) -> Unit
    ): HandshakeInfo? {
        val banner = "host::features=shell_v2,cmd\u0000".toByteArray(StandardCharsets.US_ASCII)
        sendPacket(conn, epOut, A_CNXN, ADB_VERSION, ADB_MAX_DATA, banner)

        var usedAuth = false
        var sentSignature = false
        var sentPubKey = false

        var attempts = 0
        while (attempts < 6) {
            attempts++
            val timeout = if (sentPubKey) 45_000 else 6_000
            val pkt = readPacket(conn, epIn, timeout) ?: return null
            when (pkt.command) {
                A_CNXN -> {
                    val devBanner = String(pkt.payload, StandardCharsets.UTF_8).trimEnd('\u0000')
                    return HandshakeInfo(devBanner, usedAuth)
                }
                A_AUTH -> {
                    usedAuth = true
                    if (pkt.arg0 == ADB_AUTH_TOKEN) {
                        if (!sentSignature) {
                            sentSignature = true
                            val sig = keyManager.signToken(pkt.payload)
                            sendPacket(conn, epOut, A_AUTH, ADB_AUTH_SIGNATURE, 0, sig)
                        } else if (!sentPubKey) {
                            sentPubKey = true
                            onStatus("Tap 'Allow USB debugging' on the target phone...")
                            val pub = keyManager.getAdbPublicKeyPayload()
                            sendPacket(conn, epOut, A_AUTH, ADB_AUTH_RSAPUBLICKEY, 0, pub)
                        } else {
                            return null
                        }
                    } else {
                        return null
                    }
                }
                else -> return null
            }
        }
        return null
    }

    private fun resolveServiceForMode(service: String, usedAuth: Boolean, banner: String): String {
        val isNormalDevice = usedAuth || banner.startsWith("device::")
        if (!isNormalDevice) return service
        return when (service.trim()) {
            "reboot-bootloader:" -> "reboot:bootloader"
            "reboot-recovery:" -> "reboot:recovery"
            "reboot-fastboot:" -> "reboot:fastboot"
            "getinfo:" -> "shell:getprop ro.product.device; getprop ro.product.model; getprop ro.build.version.release; getprop ro.boot.flash.locked"
            else -> service
        }
    }

    private fun sendPacket(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        command: Int,
        arg0: Int,
        arg1: Int,
        payload: ByteArray
    ) {
        var checksum = 0
        for (b in payload) checksum += (b.toInt() and 0xFF)
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(command)
            putInt(arg0)
            putInt(arg1)
            putInt(payload.size)
            putInt(checksum)
            putInt(command xor -1)
        }.array()
        val headerSent = conn.bulkTransfer(epOut, header, header.size, 5000)
        if (headerSent < header.size) {
            throw java.io.IOException("ADB header write failed ($headerSent/${header.size})")
        }
        if (payload.isNotEmpty()) {
            val bodySent = conn.bulkTransfer(epOut, payload, payload.size, 5000)
            if (bodySent < payload.size) {
                throw java.io.IOException("ADB payload write failed ($bodySent/${payload.size})")
            }
        }
    }

    private fun readPacket(conn: UsbDeviceConnection, epIn: UsbEndpoint, timeoutMs: Int): AdbPacket? {
        val header = ByteArray(24)
        var r = 0
        var zeroCount = 0
        while (zeroCount < 4) {
            r = conn.bulkTransfer(epIn, header, header.size, timeoutMs)
            if (r == 0) {
                zeroCount++
                continue
            }
            break
        }
        if (r < 24) return null
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val dataLen = bb.int
        if (dataLen < 0 || dataLen > 1024 * 1024) return null
        val payload = if (dataLen > 0) {
            val out = ByteArray(dataLen)
            var off = 0
            while (off < dataLen) {
                val chunk = ByteArray(minOf(16384, dataLen - off))
                val read = conn.bulkTransfer(epIn, chunk, chunk.size, timeoutMs)
                if (read == 0) continue
                if (read < 0) return null
                System.arraycopy(chunk, 0, out, off, read)
                off += read
            }
            out
        } else {
            ByteArray(0)
        }
        return AdbPacket(cmd, arg0, arg1, payload)
    }
}
