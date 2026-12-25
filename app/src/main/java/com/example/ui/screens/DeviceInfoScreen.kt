package com.example.ui.screens

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MiToolUiState
import com.example.ui.components.RootxLogPanel
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxScreenHeader
import com.example.ui.components.UsbStatusBanner
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMiOrange
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

@Composable
fun DeviceInfoScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onReadUsbVars: () -> Unit,
    onGrantUsb: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context: Context = LocalContext.current
    val usbHost = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    val usbDevice = state.usbDevices.firstOrNull { it.hasFastbootInterface || it.hasAdbInterface }
        ?: state.usbDevices.firstOrNull()

    val copyPayload = buildString {
        appendLine("Brand: ${Build.BRAND}")
        appendLine("Manufacturer: ${Build.MANUFACTURER}")
        appendLine("Model: ${Build.MODEL}")
        appendLine("Codename: ${Build.DEVICE}")
        appendLine("Board/HW: ${Build.BOARD} / ${Build.HARDWARE}")
        appendLine("Bootloader: ${Build.BOOTLOADER}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Security Patch: ${Build.VERSION.SECURITY_PATCH}")
        appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        appendLine("USB Host OTG: $usbHost")
        if (usbDevice != null) {
            appendLine("USB Target: ${usbDevice.vendorLabel} ${usbDevice.vendorIdHex}:${usbDevice.productIdHex}")
        }
        if (state.deviceInfoLog.isNotEmpty()) {
            appendLine("--- Fastboot getvar ---")
            state.deviceInfoLog.forEach { appendLine(it.text) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Device Information",
            subtitle = "Hardware & Fastboot getvar",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UsbStatusBanner(
                usbDevices = state.usbDevices,
                onGrantUsb = onGrantUsb,
                onScanUsb = onReadUsbVars
            )

            RootxNeonCard(
                corner = 14.dp,
                borderAccent = if (usbDevice?.hasPermission == true) RootxGreen else RootxMiOrange,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Connected USB OTG Target",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = RootxWhite
                    )
                    if (usbDevice == null) {
                        Text(
                            text = "No USB device attached. Plug in target phone via OTG.",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.5.sp,
                            color = RootxMiOrange
                        )
                    } else {
                        SpecRow("Vendor", usbDevice.vendorLabel)
                        SpecRow("VID:PID", "${usbDevice.vendorIdHex}:${usbDevice.productIdHex}")
                        SpecRow(
                            "Interface",
                            when {
                                usbDevice.hasFastbootInterface -> "Fastboot (0xFF/42/03)"
                                usbDevice.hasAdbInterface -> "Mi Assistant / ADB (0xFF/42/01)"
                                else -> "Other USB"
                            }
                        )
                        SpecRow("Permission", if (usbDevice.hasPermission) "Granted" else "Required")
                        if (!usbDevice.hasPermission) {
                            Spacer(Modifier.height(2.dp))
                            RootxNeonButton(
                                label = "Grant USB Permission",
                                accent = RootxCyan,
                                onClick = onGrantUsb,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = "This Phone (Host)",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = RootxWhite
                    )
                    SpecRow("Brand", Build.BRAND.orEmpty())
                    SpecRow("Manufacturer", Build.MANUFACTURER.orEmpty())
                    SpecRow("Model", Build.MODEL.orEmpty())
                    SpecRow("Codename", Build.DEVICE.orEmpty())
                    SpecRow("Board / HW", "${Build.BOARD} / ${Build.HARDWARE}")
                    SpecRow("Bootloader", Build.BOOTLOADER.orEmpty())
                    SpecRow("Android / API", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    SpecRow("Security Patch", Build.VERSION.SECURITY_PATCH.orEmpty())
                    SpecRow("ABIs", Build.SUPPORTED_ABIS.joinToString(", "))
                    SpecRow("USB Host OTG", if (usbHost) "Supported" else "Unavailable")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val readLabel = when {
                    state.isBusy -> "Querying..."
                    usbDevice?.hasFastbootInterface == true -> "Read getvar:all"
                    usbDevice?.hasAdbInterface == true -> "Read ADB Info"
                    else -> "Read Target Info"
                }
                RootxNeonButton(
                    label = readLabel,
                    onClick = onReadUsbVars,
                    accent = RootxCyan,
                    enabled = !state.isBusy,
                    modifier = Modifier.weight(1f)
                )
                RootxNeonButton(
                    label = "Copy Info",
                    onClick = {
                        copyToClipboard(context, "device_info", copyPayload)
                        onShowToast("Device info copied to clipboard")
                    },
                    accent = RootxMagenta
                )
            }

            if (state.isBusy) {
                LinearProgressIndicator(
                    color = RootxCyan,
                    trackColor = RootxBorderSubtle,
                    modifier = Modifier.fillMaxWidth().height(5.dp)
                )
            }

            RootxLogPanel(lines = state.deviceInfoLog, minHeightDp = 160, maxHeightDp = 280)
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontSize = 12.5.sp,
            color = RootxMuted
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.5.sp,
            color = RootxWhite
        )
    }
}
