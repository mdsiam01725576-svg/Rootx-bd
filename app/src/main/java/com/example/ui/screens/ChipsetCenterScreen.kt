package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hardware.DeviceDiagnostics
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxScreenHeader
import com.example.ui.components.UsbStatusBanner
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxElectricBlue
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

@Composable
fun ChipsetCenterScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onScanUsb: () -> Unit,
    onGrantUsb: () -> Unit,
    onOpenExtractor: () -> Unit,
    onOpenShell: () -> Unit,
    onParseScatter: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val scatterPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onParseScatter(uri) }
    // 0 = Qualcomm Tools, 1 = MediaTek Tools
    var selectedVendor by remember { mutableIntStateOf(0) }
    val hostChip = remember { DeviceDiagnostics.readChipsetProfile() }

    val edlDevice = state.usbDevices.firstOrNull { it.isQualcommEdl }
    val qcomDevice = state.usbDevices.firstOrNull { it.isQualcommUsb }
    val bromDevice = state.usbDevices.firstOrNull { it.isMediatekBrom }
    val preloaderDevice = state.usbDevices.firstOrNull { it.isMediatekPreloader }
    val mtkDevice = state.usbDevices.firstOrNull { it.isMediatekUsb }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Qualcomm / MediaTek",
            subtitle = "Real USB EDL • BROM • Preloader Detection",
            onBack = onBack
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChipsetTabChip(
                label = "Qualcomm (EDL)",
                selected = selectedVendor == 0,
                accent = RootxElectricBlue,
                modifier = Modifier.weight(1f)
            ) { selectedVendor = 0 }
            ChipsetTabChip(
                label = "MediaTek (BROM)",
                selected = selectedVendor == 1,
                accent = RootxMagenta,
                modifier = Modifier.weight(1f)
            ) { selectedVendor = 1 }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UsbStatusBanner(
                usbDevices = state.usbDevices,
                onGrantUsb = onGrantUsb,
                onScanUsb = onScanUsb
            )

            if (selectedVendor == 0) {
                val edlStatusColor = when {
                    edlDevice != null -> RootxGreen
                    qcomDevice != null -> RootxCyan
                    else -> RootxAmber
                }
                val edlStatusText = when {
                    edlDevice != null -> "EDL 9008 CONNECTED (${edlDevice.vendorIdHex}:${edlDevice.productIdHex})"
                    qcomDevice != null -> "QUALCOMM USB (${qcomDevice.vendorIdHex}:${qcomDevice.productIdHex})"
                    else -> "WAITING FOR 05C6:9008 EDL DEVICE"
                }

                GlassCard(
                    corner = 14.dp,
                    borderAccent = edlStatusColor,
                    useRgb = edlDevice != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.DeveloperBoard, contentDescription = null, tint = edlStatusColor, modifier = Modifier.size(22.dp))
                            Text(
                                text = "Qualcomm EDL Status",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = RootxWhite
                            )
                        }
                        Text(
                            text = "● $edlStatusText",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = edlStatusColor
                        )
                        Text(
                            text = if (edlDevice != null) {
                                "Detected ${edlDevice.productName} • Permission: ${if (edlDevice.hasPermission) "Granted" else "Needed"}. Qualcomm Sahara/Firehose flashing requires device-specific signed programmer (.elf/.mbn) and usually a PC tool (QFIL/MiFlash/EDL)."
                            } else {
                                "No Qualcomm EDL (05C6:9008) phone attached via USB OTG. We never display a fake connection."
                            },
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = RootxWhite.copy(alpha = 0.85f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RootxNeonButton(
                                label = "Scan EDL USB",
                                accent = RootxElectricBlue,
                                onClick = onScanUsb,
                                modifier = Modifier.weight(1f)
                            )
                            RootxNeonButton(
                                label = "ROM Extractor",
                                accent = RootxCyan,
                                onClick = onOpenExtractor,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                RootxNeonCard(corner = 14.dp, borderAccent = RootxAmber, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Qualcomm Firmware & EDL Requirements",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = RootxAmber
                        )
                        Text(
                            text = "• Mode: EDL 9008 (VID 05C6 / PID 9008) via Test Point or 'fastboot oem edl' (older models).\n• Modern Xiaomi/Redmi/POCO Qualcomm devices require authorized Firehose accounts on PC for EDL flashing.\n• Use ROM Extractor to inspect images/, prog_firehose_*.elf & flash_all.sh directly on Android.",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = RootxWhite.copy(alpha = 0.86f)
                        )
                    }
                }
            } else {
                val mtkStatusColor = when {
                    bromDevice != null -> RootxGreen
                    preloaderDevice != null -> RootxCyan
                    mtkDevice != null -> RootxPurple
                    else -> RootxAmber
                }
                val mtkStatusText = when {
                    bromDevice != null -> "BROM CONNECTED (${bromDevice.vendorIdHex}:${bromDevice.productIdHex})"
                    preloaderDevice != null -> "PRELOADER CONNECTED (${preloaderDevice.vendorIdHex}:${preloaderDevice.productIdHex})"
                    mtkDevice != null -> "MEDIATEK USB (${mtkDevice.vendorIdHex}:${mtkDevice.productIdHex})"
                    else -> "WAITING FOR 0E8D:0003 / 2000 DEVICE"
                }

                GlassCard(
                    corner = 14.dp,
                    borderAccent = mtkStatusColor,
                    useRgb = bromDevice != null || preloaderDevice != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Memory, contentDescription = null, tint = mtkStatusColor, modifier = Modifier.size(22.dp))
                            Text(
                                text = "MediaTek BROM / Preloader",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = RootxWhite
                            )
                        }
                        Text(
                            text = "● $mtkStatusText",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = mtkStatusColor
                        )
                        Text(
                            text = if (bromDevice != null || preloaderDevice != null) {
                                "Real MediaTek USB device detected via OTG. Full BROM/DA auth bypass and SP Flash Tool writing require a PC with matching DA/scatter files and cannot be bypassed safely from stock Android."
                            } else {
                                "No MediaTek BROM (0E8D:0003) or Preloader (0E8D:2000) device attached via USB OTG."
                            },
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = RootxWhite.copy(alpha = 0.85f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RootxNeonButton(
                                label = "Scan MTK USB",
                                accent = RootxMagenta,
                                onClick = onScanUsb,
                                modifier = Modifier.weight(1f)
                            )
                            RootxNeonButton(
                                label = "Fastboot CLI",
                                accent = RootxCyan,
                                onClick = onOpenShell,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                RootxNeonCard(corner = 14.dp, borderAccent = RootxAmber, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "MediaTek Hardware & Scatter Info",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = RootxAmber
                        )
                        Text(
                            text = "• BROM Mode: VID 0E8D / PID 0003 (hold Vol+ & Vol- while plugging USB off).\n• Preloader Mode: VID 0E8D / PID 2000 (briefly visible during cold boot).\n• For safe flashing without PC, use unlocked Fastboot ROM flashing or extract scatter/boot images inside ROM Extractor.",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = RootxWhite.copy(alpha = 0.86f)
                        )
                        Spacer(Modifier.height(4.dp))
                        RootxNeonButton(
                            label = "Inspect Scatter File (.txt)",
                            accent = RootxCyan,
                            onClick = { scatterPicker.launch(arrayOf("text/*", "*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (state.scatterEntries.isNotEmpty()) {
                    GlassCard(corner = 14.dp, borderAccent = RootxCyan, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "Scatter: ${state.scatterFileName ?: "Parsed"} (${state.scatterEntries.size} partitions)",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = RootxGreen
                            )
                            state.scatterEntries.take(24).forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${entry.partitionName} (${if (entry.isDownload) "DL" else "NO"})",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (entry.isDownload) RootxWhite else RootxMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${entry.fileName} • ${entry.partitionSize}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        color = RootxCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Real Host Phone SoC Profile Card
            GlassCard(corner = 14.dp, borderAccent = RootxPurple, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Usb, contentDescription = null, tint = RootxCyan, modifier = Modifier.size(18.dp))
                        Text(
                            text = "This Phone Chipset (Host SoC)",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = RootxWhite
                        )
                    }
                    ChipInfoLine("Vendor", hostChip.vendor)
                    ChipInfoLine("SoC Model", hostChip.socModel)
                    ChipInfoLine("Hardware", hostChip.hardware)
                    ChipInfoLine("Board", hostChip.board)
                    ChipInfoLine("ABIs", hostChip.abis)
                    ChipInfoLine("Android", hostChip.androidVersion)
                    ChipInfoLine("Security Patch", hostChip.securityPatch.ifBlank { "Unknown" })
                    ChipInfoLine("Bootloader", hostChip.bootloader.ifBlank { "Unknown" })
                }
            }

            // Honest Bootloop / No-Recovery / No-Fastboot Guide Card
            GlassCard(corner = 14.dp, borderAccent = RootxAmber, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Hard Bootloop Recovery Guide",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = RootxAmber
                    )
                    Text(
                        text = "যদি ফোন Bootloop-এ থাকে এবং Recovery বা Fastboot কোনোটিই ওপেন না হয়, তাহলে সাধারণ Android USB OTG অ্যাপ দিয়ে boot.img ফ্ল্যাশ করা শারীরিকভাবে সম্ভব নয়।\n\n• ধাপ ১: Power + Volume Down (Fastboot) বা Power + Volume Up (Recovery) ১৫–২০ সেকেন্ড ধরে চেপে চেষ্টা করুন।\n• ধাপ ২: তাও না হলে USB OTG লাগিয়ে এই স্ক্রিনে দেখুন EDL 9008 (05C6:9008) বা MTK BROM (0E8D:0003) পাওয়া যায় কিনা।\n• ধাপ ৩: Hard-bricked ফোনে ফ্ল্যাশ করতে পিসিতে অফিসিয়াল MiFlash / QFIL / SP Flash Tool এবং ডিভাইসের signed programmer/DA ফাইল লাগবে।",
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = RootxWhite.copy(alpha = 0.88f)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ChipInfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = RootxMuted
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = RootxWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ChipsetTabChip(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.28f) else RootxCardDark)
            .border(1.dp, if (selected) accent else RootxBorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.sp,
            color = if (selected) RootxWhite else RootxMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
