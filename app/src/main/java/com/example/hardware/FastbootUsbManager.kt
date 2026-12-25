package com.example.hardware

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets

data class UsbDeviceSummary(
    val deviceName: String,
    val vendorIdHex: String,
    val productIdHex: String,
    val productName: String,
    val hasFastbootInterface: Boolean,
    val hasAdbInterface: Boolean,
    val hasPermission: Boolean,
    val vendorLabel: String,
    val isQualcommEdl: Boolean = false,
    val isQualcommUsb: Boolean = false,
    val isMediatekBrom: Boolean = false,
    val isMediatekPreloader: Boolean = false,
    val isMediatekUsb: Boolean = false,
    internal val device: UsbDevice
)

sealed interface FastbootResult {
    data class Success(val infoLines: List<String>, val response: String) : FastbootResult
    data class Failure(val infoLines: List<String>, val message: String) : FastbootResult
}

enum class TerminalLevel { DEFAULT, AMBER, CYAN, SUCCESS, WARNING, ERROR }

data class TerminalLine(
    val text: String,
    val level: TerminalLevel = TerminalLevel.DEFAULT
)

class FastbootUsbManager(
    private val context: Context,
    private val onDevicesChanged: () -> Unit,
    private val onEvent: (String, TerminalLevel) -> Unit,
    private val onPermissionGranted: () -> Unit = {}
) {
    private val usbManager: UsbManager? =
        context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val permissionAction = "${context.packageName}.USB_PERMISSION_MITOOL"
    private var receiverRegistered = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                permissionAction -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val device = getParcelableDevice(intent)
                    if (granted && device != null) {
                        onEvent("USB permission granted: ${device.productName ?: device.deviceName}", TerminalLevel.SUCCESS)
                        onDevicesChanged()
                        onPermissionGranted()
                    } else {
                        onEvent("USB permission denied.", TerminalLevel.ERROR)
                        onDevicesChanged()
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    val device = getParcelableDevice(intent)
                    onEvent("USB attached: ${device?.productName ?: device?.deviceName ?: "device"}", TerminalLevel.CYAN)
                    onDevicesChanged()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val device = getParcelableDevice(intent)
                    onEvent("USB detached: ${device?.productName ?: device?.deviceName ?: "device"}", TerminalLevel.WARNING)
                    onDevicesChanged()
                }
            }
        }
    }

    fun register() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(permissionAction)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    fun unregister() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(usbReceiver) }
        receiverRegistered = false
    }

    fun listDevices(): List<UsbDeviceSummary> {
        val manager = usbManager ?: return emptyList()
        return manager.deviceList.values.map { device ->
            val vid = device.vendorId
            val pid = device.productId
            val isQc = vid == 0x05C6
            val isMtk = vid == 0x0E8D
            UsbDeviceSummary(
                deviceName = device.deviceName,
                vendorIdHex = String.format("0x%04X", vid),
                productIdHex = String.format("0x%04X", pid),
                productName = device.productName ?: "USB Device",
                hasFastbootInterface = findInterfaceByProtocol(device, FASTBOOT_PROTOCOL) != null,
                hasAdbInterface = findInterfaceByProtocol(device, ADB_PROTOCOL) != null,
                hasPermission = manager.hasPermission(device),
                vendorLabel = vendorLabelFor(vid),
                isQualcommEdl = isQc && pid == 0x9008,
                isQualcommUsb = isQc,
                isMediatekBrom = isMtk && pid == 0x0003,
                isMediatekPreloader = isMtk && (pid == 0x2000 || pid == 0x2001 || pid == 0x20FF),
                isMediatekUsb = isMtk,
                device = device
            )
        }.sortedWith(compareByDescending<UsbDeviceSummary> { it.hasFastbootInterface }.thenByDescending { it.hasAdbInterface })
    }

    fun requestPermission(summary: UsbDeviceSummary) {
        val manager = usbManager ?: return
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = Intent(permissionAction).apply { setPackage(context.packageName) }
        val pendingIntent = PendingIntent.getBroadcast(context, 0, intent, flags)
        manager.requestPermission(summary.device, pendingIntent)
    }

    fun openConnection(device: UsbDevice): UsbDeviceConnection? = usbManager?.openDevice(device)

    fun hasPermission(device: UsbDevice): Boolean = usbManager?.hasPermission(device) == true

    suspend fun sendCommand(summary: UsbDeviceSummary, command: String): FastbootResult =
        withContext(Dispatchers.IO) {
            val manager = usbManager
                ?: return@withContext FastbootResult.Failure(emptyList(), "USB Host service unavailable.")
            if (!manager.hasPermission(summary.device)) {
                return@withContext FastbootResult.Failure(emptyList(), "USB permission not granted.")
            }
            val target = findInterfaceByProtocol(summary.device, FASTBOOT_PROTOCOL)
                ?: return@withContext FastbootResult.Failure(emptyList(), "No Fastboot interface (0xFF/0x42/0x03) found.")

            val (iface, epOut, epIn) = target
            val connection = manager.openDevice(summary.device)
                ?: return@withContext FastbootResult.Failure(emptyList(), "Could not open USB connection.")
            val infoLines = mutableListOf<String>()
            try {
                if (!connection.claimInterface(iface, true)) {
                    return@withContext FastbootResult.Failure(infoLines, "Failed to claim Fastboot interface (busy?).")
                }
                val payload = command.toByteArray(StandardCharsets.US_ASCII)
                val written = writeBulkReliable(connection, epOut, payload, payload.size)
                if (written < payload.size) {
                    return@withContext FastbootResult.Failure(
                        infoLines,
                        "Write to device failed in SendBuffer() (wrote $written/${payload.size})"
                    )
                }
                readFastbootResponse(connection, epIn, infoLines, allowRebootSilent = command.startsWith("reboot"))
            } catch (e: Exception) {
                FastbootResult.Failure(infoLines, e.message ?: "USB transfer exception")
            } finally {
                runCatching { connection.releaseInterface(iface) }
                connection.close()
            }
        }

    /**
     * Real Fastboot protocol download:<8-hex> + chunked bulk OUT + final command (e.g. "oem unlock" or "flash:boot").
     */
    suspend fun downloadAndRun(
        summary: UsbDeviceSummary,
        dataFile: File,
        finalCommand: String?,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): FastbootResult = withContext(Dispatchers.IO) {
        val manager = usbManager
            ?: return@withContext FastbootResult.Failure(emptyList(), "USB Host service unavailable.")
        if (!manager.hasPermission(summary.device)) {
            return@withContext FastbootResult.Failure(emptyList(), "USB permission not granted.")
        }
        val size = dataFile.length()
        if (size <= 0L) {
            return@withContext FastbootResult.Failure(emptyList(), "Cannot send 0-byte file (empty buffer).")
        }
        val target = findInterfaceByProtocol(summary.device, FASTBOOT_PROTOCOL)
            ?: return@withContext FastbootResult.Failure(emptyList(), "No Fastboot interface found.")

        val (iface, epOut, epIn) = target
        val connection = manager.openDevice(summary.device)
            ?: return@withContext FastbootResult.Failure(emptyList(), "Could not open USB connection.")

        val infoLines = mutableListOf<String>()
        try {
            if (!connection.claimInterface(iface, true)) {
                return@withContext FastbootResult.Failure(infoLines, "Could not claim Fastboot interface.")
            }

            // 1. Send download:<hex_size>
            val dlCmd = String.format("download:%08x", size)
            val dlBytes = dlCmd.toByteArray(StandardCharsets.US_ASCII)
            if (writeBulkReliable(connection, epOut, dlBytes, dlBytes.size) < dlBytes.size) {
                return@withContext FastbootResult.Failure(infoLines, "Write to device failed in SendBuffer() during download header.")
            }

            // 2. Expect DATA<hex_size>
            val buf = ByteArray(256)
            var gotData = false
            var zeroCount = 0
            var packets = 0
            while (packets < 60 && !gotData) {
                val read = connection.bulkTransfer(epIn, buf, buf.size, 5000)
                if (read == 0) {
                    zeroCount++
                    if (zeroCount > 5) {
                        return@withContext FastbootResult.Failure(infoLines, "Empty response waiting for DATA header.")
                    }
                    continue
                }
                if (read < 0) {
                    return@withContext FastbootResult.Failure(infoLines, "Timeout waiting for DATA header (read=$read).")
                }
                zeroCount = 0
                packets++
                val reply = String(buf, 0, read, StandardCharsets.UTF_8)
                val tag = reply.take(4)
                val body = reply.drop(4).trim()
                when (tag) {
                    "INFO" -> infoLines.add(body)
                    "DATA" -> gotData = true
                    "FAIL" -> return@withContext FastbootResult.Failure(infoLines, body)
                    else -> return@withContext FastbootResult.Failure(infoLines, "Unexpected reply: $reply")
                }
            }
            if (!gotData) {
                return@withContext FastbootResult.Failure(infoLines, "Device never replied DATA header.")
            }

            // 3. Stream raw payload in safe 16KB USB chunks
            val chunk = ByteArray(16 * 1024)
            var sent = 0L
            FileInputStream(dataFile).use { fis ->
                while (true) {
                    val read = fis.read(chunk)
                    if (read <= 0) break
                    val wrote = writeBulkReliable(connection, epOut, chunk, read)
                    if (wrote < read) {
                        return@withContext FastbootResult.Failure(
                            infoLines,
                            "Write to device failed in SendBuffer() at $sent/$size bytes."
                        )
                    }
                    sent += wrote
                    onProgress(sent, size)
                }
            }

            // 4. Read download OKAY
            when (val dlAck = readFastbootResponse(connection, epIn, infoLines, allowRebootSilent = false)) {
                is FastbootResult.Failure -> return@withContext dlAck
                is FastbootResult.Success -> Unit
            }

            // 5. Execute final command if requested (e.g. "oem unlock" or "flash:boot")
            if (finalCommand.isNullOrBlank()) {
                return@withContext FastbootResult.Success(infoLines, "Downloaded $size bytes")
            }
            val cmdBytes = finalCommand.toByteArray(StandardCharsets.US_ASCII)
            if (writeBulkReliable(connection, epOut, cmdBytes, cmdBytes.size) < cmdBytes.size) {
                return@withContext FastbootResult.Failure(infoLines, "Write failed sending '$finalCommand'.")
            }
            readFastbootResponse(connection, epIn, infoLines, allowRebootSilent = finalCommand.startsWith("reboot"))
        } catch (e: Exception) {
            FastbootResult.Failure(infoLines, e.message ?: "Fastboot download exception")
        } finally {
            runCatching { connection.releaseInterface(iface) }
            connection.close()
        }
    }

    /**
     * Real Fastboot 'fetch:<partition>' support (Android 13+ / modern unlocked or engineering bootloaders).
     * Streams raw partition bytes directly into [out] and returns (bytesWritten, sha256Hex).
     */
    suspend fun fetchPartition(
        summary: UsbDeviceSummary,
        partition: String,
        out: java.io.OutputStream,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): Result<Pair<Long, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val manager = usbManager ?: error("USB Host service unavailable.")
            if (!manager.hasPermission(summary.device)) error("USB permission not granted.")
            val target = findInterfaceByProtocol(summary.device, FASTBOOT_PROTOCOL)
                ?: error("No Fastboot interface found.")
            val (iface, epOut, epIn) = target
            val connection = manager.openDevice(summary.device) ?: error("Could not open USB connection.")
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            try {
                if (!connection.claimInterface(iface, true)) error("Failed to claim Fastboot interface.")
                val cmdBytes = "fetch:$partition".toByteArray(StandardCharsets.US_ASCII)
                if (writeBulkReliable(connection, epOut, cmdBytes, cmdBytes.size) < cmdBytes.size) {
                    error("Failed sending fetch:$partition.")
                }

                // Read INFO / DATA<hex_size> / FAIL
                val hdrBuf = ByteArray(256)
                var expectedSize = -1L
                var attempts = 0
                while (attempts < 40 && expectedSize < 0L) {
                    val read = connection.bulkTransfer(epIn, hdrBuf, hdrBuf.size, 8000)
                    if (read <= 0) {
                        attempts++
                        continue
                    }
                    val packet = String(hdrBuf, 0, read, StandardCharsets.UTF_8)
                    val tag = packet.take(4)
                    val body = packet.drop(4).trim()
                    when (tag) {
                        "INFO" -> attempts++
                        "DATA" -> {
                            expectedSize = body.toLongOrNull(16) ?: error("Invalid DATA size: $body")
                        }
                        "FAIL" -> error("Bootloader rejected fetch: $body (use ADB+Root or ROM Extractor)")
                        else -> error("Unexpected bootloader reply: $packet")
                    }
                }
                if (expectedSize <= 0L) error("Bootloader does not support 'fastboot fetch'.")

                val chunk = ByteArray(16 * 1024)
                var received = 0L
                while (received < expectedSize) {
                    val toRead = minOf(chunk.size.toLong(), expectedSize - received).toInt()
                    val r = connection.bulkTransfer(epIn, chunk, toRead, 15000)
                    if (r < 0) error("USB transfer interrupted at $received/$expectedSize bytes.")
                    if (r == 0) continue
                    out.write(chunk, 0, r)
                    digest.update(chunk, 0, r)
                    received += r
                    if (received % (256L * 1024L) < chunk.size || received == expectedSize) {
                        onProgress(received, expectedSize)
                    }
                }
                val infoLines = mutableListOf<String>()
                when (val ack = readFastbootResponse(connection, epIn, infoLines, allowRebootSilent = false)) {
                    is FastbootResult.Failure -> error("fetch failed: ${ack.message}")
                    is FastbootResult.Success -> Unit
                }
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                received to sha
            } finally {
                runCatching { connection.releaseInterface(iface) }
                connection.close()
            }
        }
    }

    private fun writeBulkReliable(
        connection: UsbDeviceConnection,
        epOut: UsbEndpoint,
        data: ByteArray,
        length: Int
    ): Int {
        var offset = 0
        var retries = 0
        while (offset < length && retries < 4) {
            val slice = if (offset == 0) data else data.copyOfRange(offset, length)
            val toSend = length - offset
            val wrote = connection.bulkTransfer(epOut, slice, toSend, 5000)
            if (wrote > 0) {
                offset += wrote
                retries = 0
            } else {
                retries++
                Thread.sleep(60L * retries)
            }
        }
        return offset
    }

    private fun readFastbootResponse(
        connection: UsbDeviceConnection,
        epIn: UsbEndpoint,
        infoLines: MutableList<String>,
        allowRebootSilent: Boolean
    ): FastbootResult {
        val buf = ByteArray(256)
        var zeroCount = 0
        repeat(240) {
            val read = connection.bulkTransfer(epIn, buf, buf.size, 15000)
            if (read == 0) {
                zeroCount++
                if (zeroCount <= 5) return@repeat
            }
            if (read <= 0) {
                return if (allowRebootSilent) {
                    FastbootResult.Success(infoLines, "Command dispatched.")
                } else {
                    FastbootResult.Failure(infoLines, "Timeout reading Fastboot response.")
                }
            }
            zeroCount = 0
            val packet = String(buf, 0, read, StandardCharsets.UTF_8)
            val tag = packet.take(4)
            val body = packet.drop(4).trim()
            when (tag) {
                "INFO" -> infoLines.add(body)
                "OKAY" -> return FastbootResult.Success(infoLines, body)
                "FAIL" -> return FastbootResult.Failure(infoLines, body)
                else -> return FastbootResult.Failure(infoLines, "Unexpected reply: $packet")
            }
        }
        return FastbootResult.Failure(infoLines, "Exceeded max INFO packets.")
    }

    internal fun findInterfaceByProtocol(
        device: UsbDevice,
        protocol: Int
    ): Triple<UsbInterface, UsbEndpoint, UsbEndpoint>? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC &&
                iface.interfaceSubclass == 0x42 &&
                iface.interfaceProtocol == protocol
            ) {
                var epOut: UsbEndpoint? = null
                var epIn: UsbEndpoint? = null
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
                        if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                    }
                }
                if (epOut != null && epIn != null) return Triple(iface, epOut, epIn)
            }
        }
        return null
    }

    private fun vendorLabelFor(vendorId: Int): String = when (vendorId) {
        0x18D1 -> "Google"
        0x2717 -> "Xiaomi"
        0x04E8 -> "Samsung"
        0x2A70 -> "OnePlus"
        0x22B8 -> "Motorola"
        0x22D9 -> "OPPO/Realme"
        0x2D95 -> "Vivo"
        0x0FCE -> "Sony"
        0x0B05 -> "Asus"
        0x12D1 -> "Huawei"
        0x17EF -> "Lenovo"
        0x0489 -> "Nothing/Nokia"
        0x0E8D -> "MediaTek"
        0x05C6 -> "Qualcomm"
        0x1782 -> "Unisoc"
        else -> "Android USB"
    }

    private fun getParcelableDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    companion object {
        const val ADB_PROTOCOL = 0x01
        const val FASTBOOT_PROTOCOL = 0x03
    }
}
