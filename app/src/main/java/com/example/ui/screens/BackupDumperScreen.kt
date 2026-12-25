package com.example.ui.screens

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hardware.FirmwareArchiveReader
import com.example.hardware.HostPartitionInfo
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxLogPanel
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
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMiOrange
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupDumperScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    // Host (This Phone) Root callbacks
    onCheckHostRoot: (Boolean) -> Unit,
    onScanHostPartitions: () -> Unit,
    onDumpHostPartition: (HostPartitionInfo) -> Unit,
    onPrepareHostSaveAs: (HostPartitionInfo) -> Unit,
    onCancelHostSaveAs: () -> Unit,
    onFinishHostSaveAs: (Uri) -> Unit,
    onCancelHostDump: () -> Unit,
    // Target (Other Phone via USB OTG) callbacks
    onScanDevice: () -> Unit,
    onDumpPartition: (String) -> Unit,
    onFetchFastbootPartition: (String) -> Unit,
    onDumpInfoReport: () -> Unit,
    onRebootFastboot: () -> Unit,
    onOpenExtractor: () -> Unit,
    onGrantUsb: () -> Unit,
    onScanUsb: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 0 = This Phone (Root), 1 = Other Phone (USB OTG)
    var activeTab by remember { mutableIntStateOf(0) }
    var showAllPartitions by remember { androidx.compose.runtime.mutableStateOf(false) }
    val fbDevice = state.usbDevices.firstOrNull { it.hasFastbootInterface }
    val adbDevice = state.usbDevices.firstOrNull { it.hasAdbInterface }
    val isAdbConnected = adbDevice != null && fbDevice == null
    val backupHistory = state.historyEntries.filter { it.category == "BACKUP" }
    val timeFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }
    val visibleHostPartitions = remember(state.hostPartitions, showAllPartitions) {
        if (showAllPartitions) state.hostPartitions
        else state.hostPartitions.filter {
            com.example.hardware.HostRootManager.isBootImageOnlyPartition(it.name)
        }
    }
    val visibleOtgPartitions = remember(state.dumperPartitions, showAllPartitions) {
        if (showAllPartitions) state.dumperPartitions
        else state.dumperPartitions.filter {
            com.example.hardware.HostRootManager.isBootImageOnlyPartition(it.name)
        }
    }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) onFinishHostSaveAs(uri) else onCancelHostSaveAs()
    }

    LaunchedEffect(state.pendingHostSavePartition) {
        val pending = state.pendingHostSavePartition
        if (pending != null) {
            val devicePrefix = Build.DEVICE.ifBlank { "host" }
            saveAsLauncher.launch("${devicePrefix}_${pending.name}.img")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Boot Image Lab",
            subtitle = "Root Extraction • OTG Dump • Backup History",
            onBack = onBack
        )

        // Two-mode segmented tab switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BootLabTabChip(
                label = "This Phone (Root)",
                icon = Icons.Filled.Security,
                selected = activeTab == 0,
                modifier = Modifier.weight(1f).testTag("bootlab_tab_host")
            ) { activeTab = 0 }
            BootLabTabChip(
                label = "Other Phone (OTG)",
                icon = Icons.Filled.Usb,
                selected = activeTab == 1,
                modifier = Modifier.weight(1f).testTag("bootlab_tab_otg")
            ) { activeTab = 1 }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (activeTab == 0) {
                // ---- THIS PHONE (ROOT) TAB ----
                item {
                    val root = state.hostRootStatus
                    val statusColor = when {
                        root?.rootGranted == true -> RootxGreen
                        root?.suBinaryFound == true -> RootxAmber
                        else -> RootxRed
                    }
                    val statusBadge = when {
                        root?.rootGranted == true -> "ROOT GRANTED"
                        root?.suBinaryFound == true -> "SU FOUND"
                        else -> "NO ROOT"
                    }

                    GlassCard(
                        corner = 14.dp,
                        borderAccent = statusColor,
                        useRgb = root?.rootGranted == true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${Build.MANUFACTURER} ${Build.MODEL}",
                                        fontFamily = SpaceGroteskFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = RootxWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Manager: ${root?.rootManagerName ?: "Checking..."} • Slot: ${root?.activeSlot ?: "—"}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.5.sp,
                                        color = RootxCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(statusColor.copy(alpha = 0.16f))
                                        .border(1.dp, statusColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = statusBadge,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.5.sp,
                                        color = statusColor
                                    )
                                }
                            }

                            Text(
                                text = root?.detail ?: "Tap 'Request Root' to verify su permission on this phone.",
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 11.5.sp,
                                color = RootxWhite.copy(alpha = 0.85f)
                            )

                            if (!root?.moduleDetails.isNullOrEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Modules (${root!!.moduleDetails.size}):",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = RootxCyan
                                    )
                                    root.moduleDetails.take(6).forEach { m ->
                                        Text(
                                            text = "• ${m.name} v${m.version} (${m.author})",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 9.5.sp,
                                            color = RootxMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            } else if (!root?.modules.isNullOrEmpty()) {
                                Text(
                                    text = "Modules (${root!!.modules.size}): ${root.modules.take(5).joinToString(", ")}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = RootxMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RootxNeonButton(
                                    label = if (root?.rootGranted == true) "Re-Check Root" else "Request Root",
                                    accent = if (root?.rootGranted == true) RootxGreen else RootxMagenta,
                                    enabled = !state.isBusy,
                                    onClick = { onCheckHostRoot(true) },
                                    modifier = Modifier.weight(1f).testTag("host_request_root_button")
                                )
                                RootxNeonButton(
                                    label = "Scan Partitions",
                                    accent = RootxCyan,
                                    enabled = !state.isBusy,
                                    onClick = onScanHostPartitions,
                                    modifier = Modifier.weight(1f).testTag("host_scan_partitions_button")
                                )
                            }

                            Text(
                                text = "Direct dump saves to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/ • or use 'Save As' to pick any folder.",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = RootxCyan
                            )
                        }
                    }
                }

                if (state.isBusy) {
                    item {
                        RootxNeonCard(
                            corner = 12.dp,
                            borderAccent = RootxMagenta,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = state.progressLabel.ifBlank { "Working..." },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = RootxCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (state.progressFraction != null) {
                                    LinearProgressIndicator(
                                        progress = { state.progressFraction },
                                        color = RootxMagenta,
                                        trackColor = RootxBorderSubtle,
                                        modifier = Modifier.fillMaxWidth().height(6.dp)
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = RootxMagenta,
                                        trackColor = RootxBorderSubtle,
                                        modifier = Modifier.fillMaxWidth().height(5.dp)
                                    )
                                }
                                RootxNeonButton(
                                    label = "Cancel Backup",
                                    accent = RootxRed,
                                    horizontalPadding = 12.dp,
                                    verticalPadding = 8.dp,
                                    onClick = onCancelHostDump,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                if (state.hostPartitions.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (showAllPartitions) {
                                    "All Partitions (${visibleHostPartitions.size})"
                                } else {
                                    "Boot Images Only (${visibleHostPartitions.size})"
                                },
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = RootxGreen
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background((if (showAllPartitions) RootxAmber else RootxGreen).copy(alpha = 0.16f))
                                    .border(1.dp, if (showAllPartitions) RootxAmber else RootxGreen, RoundedCornerShape(10.dp))
                                    .clickable { showAllPartitions = !showAllPartitions }
                                    .padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = if (showAllPartitions) "Boot Only" else "Show All",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = if (showAllPartitions) RootxAmber else RootxGreen
                                )
                            }
                        }
                    }
                    items(
                        items = visibleHostPartitions,
                        key = { "host_${it.name}_${it.blockPath}" }
                    ) { part ->
                        HostPartitionRow(
                            part = part,
                            enabled = !state.isBusy,
                            onSaveDownloads = { onDumpHostPartition(part) },
                            onSaveAs = { onPrepareHostSaveAs(part) }
                        )
                    }
                } else if (state.hostRootStatus?.rootGranted != true) {
                    item {
                        RootxNeonCard(
                            corner = 12.dp,
                            borderAccent = RootxAmber,
                            useRgb = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Root Needed for Direct Phone Dump",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = RootxAmber
                                )
                                Text(
                                    text = "Android blocks apps from reading raw boot/init_boot blocks without Magisk, KernelSU, or APatch root permission. If this phone is unrooted, extract your exact stock boot.img using the ROM Extractor tool instead.",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = RootxWhite.copy(alpha = 0.85f)
                                )
                                Spacer(Modifier.height(4.dp))
                                RootxNeonButton(
                                    label = "Open ROM Extractor",
                                    accent = RootxCyan,
                                    onClick = onOpenExtractor,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            } else {
                // ---- OTHER PHONE (USB OTG) TAB ----
                item {
                    UsbStatusBanner(
                        usbDevices = state.usbDevices,
                        onGrantUsb = onGrantUsb,
                        onScanUsb = onScanUsb
                    )
                }

                item {
                    GlassCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = state.dumperCodename?.let { "Target: $it" } ?: "Target Device via OTG",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = RootxWhite
                                )
                                val rootLabel = when (state.dumperRootDetected) {
                                    true -> "TARGET ROOT"
                                    false -> "NO ROOT"
                                    null -> "UNSCANNED"
                                }
                                val rootColor = when (state.dumperRootDetected) {
                                    true -> RootxGreen
                                    false -> RootxAmber
                                    null -> RootxMuted
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(rootColor.copy(alpha = 0.16f))
                                        .border(1.dp, rootColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = rootLabel,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.5.sp,
                                        color = rootColor
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RootxNeonButton(
                                    label = "Scan Device",
                                    accent = RootxCyan,
                                    enabled = !state.isBusy,
                                    onClick = onScanDevice,
                                    modifier = Modifier.weight(1f).testTag("dumper_scan_button")
                                )
                                RootxNeonButton(
                                    label = "Dump Info",
                                    accent = RootxGreen,
                                    enabled = !state.isBusy,
                                    onClick = onDumpInfoReport,
                                    modifier = Modifier.weight(1f).testTag("dumper_info_button")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RootxNeonButton(
                                    label = "Reboot Fastboot",
                                    accent = RootxMiOrange,
                                    enabled = !state.isBusy && adbDevice != null,
                                    onClick = onRebootFastboot,
                                    modifier = Modifier.weight(1f)
                                )
                                RootxNeonButton(
                                    label = "Stock ROM Tool",
                                    accent = RootxMagenta,
                                    enabled = !state.isBusy,
                                    onClick = onOpenExtractor,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                item {
                    RootxNeonCard(
                        corner = 12.dp,
                        borderAccent = RootxAmber,
                        useRgb = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Honest Hardware Limitation",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = RootxAmber
                            )
                            Text(
                                text = "• Root permission on THIS phone alone cannot bypass another phone's bootloader security.\n• Dumping another phone's boot.img requires ADB + root (su) enabled on the TARGET phone.\n• Stock Fastboot bootloaders do NOT allow raw readback — use 'Stock ROM Tool' to extract the exact matching boot.img.\n• 'Dump Info' (partition map, props, packages) works with NO root.",
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = RootxWhite.copy(alpha = 0.88f)
                            )
                        }
                    }
                }

                if (state.isBusy) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (state.progressLabel.isNotBlank()) {
                                Text(
                                    text = state.progressLabel,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = RootxCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            LinearProgressIndicator(
                                color = RootxMagenta,
                                trackColor = RootxBorderSubtle,
                                modifier = Modifier.fillMaxWidth().height(5.dp)
                            )
                        }
                    }
                }

                if (state.dumperPartitions.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (showAllPartitions) {
                                    "Target Partitions (${visibleOtgPartitions.size})"
                                } else {
                                    "Boot Images Only (${visibleOtgPartitions.size})"
                                },
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = RootxGreen
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background((if (showAllPartitions) RootxAmber else RootxGreen).copy(alpha = 0.16f))
                                    .border(1.dp, if (showAllPartitions) RootxAmber else RootxGreen, RoundedCornerShape(10.dp))
                                    .clickable { showAllPartitions = !showAllPartitions }
                                    .padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = if (showAllPartitions) "Boot Only" else "Show All",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = if (showAllPartitions) RootxAmber else RootxGreen
                                )
                            }
                        }
                    }

                    items(
                        items = visibleOtgPartitions,
                        key = { "otg_${it.name}_${it.blockPath}" }
                    ) { part ->
                        RootxNeonCard(
                            corner = 10.dp,
                            borderAccent = if (part.isBootCritical) RootxGreen else RootxBorderSubtle,
                            useRgb = part.name == "boot" || part.name == "init_boot",
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(46.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background((if (part.isBootCritical) RootxGreen else RootxPurple).copy(alpha = 0.2f))
                                        .border(
                                            1.dp,
                                            (if (part.isBootCritical) RootxGreen else RootxPurple).copy(alpha = 0.7f),
                                            RoundedCornerShape(8.dp)
                                        )
                                ) {
                                    Text(
                                        text = if (part.isBootCritical) "BOOT" else "PART",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (part.isBootCritical) RootxGreen else RootxCyan
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = part.name,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = RootxWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = part.sizeLabel,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.5.sp,
                                        color = RootxMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (isAdbConnected) {
                                    RootxNeonButton(
                                        label = "Dump",
                                        accent = if (part.isBootCritical) RootxGreen else RootxCyan,
                                        enabled = !state.isBusy,
                                        horizontalPadding = 12.dp,
                                        verticalPadding = 10.dp,
                                        onClick = { onDumpPartition(part.name) }
                                    )
                                } else if (fbDevice != null) {
                                    RootxNeonButton(
                                        label = "Fetch",
                                        accent = if (part.isBootCritical) RootxGreen else RootxCyan,
                                        enabled = !state.isBusy,
                                        horizontalPadding = 12.dp,
                                        verticalPadding = 10.dp,
                                        onClick = { onFetchFastbootPartition(part.name) }
                                    )
                                } else {
                                    Text(
                                        text = "READ-ONLY",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        color = RootxAmber
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (backupHistory.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = RootxCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Recent Backup History (${backupHistory.size})",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = RootxWhite
                        )
                    }
                }
                items(
                    items = backupHistory.take(5),
                    key = { "hist_${it.id}" }
                ) { entry ->
                    RootxNeonCard(
                        corner = 10.dp,
                        borderAccent = if (entry.success) RootxGreen else RootxRed,
                        useRgb = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (entry.success) Icons.Filled.Storage else Icons.Filled.Cancel,
                                contentDescription = null,
                                tint = if (entry.success) RootxGreen else RootxRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = RootxWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.detail,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = RootxMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = timeFmt.format(Date(entry.timestampMillis)),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                color = RootxCyan
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(2.dp))
                RootxLogPanel(lines = state.dumperLog, minHeightDp = 115, maxHeightDp = 210)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun HostPartitionRow(
    part: HostPartitionInfo,
    enabled: Boolean,
    onSaveDownloads: () -> Unit,
    onSaveAs: () -> Unit
) {
    RootxNeonCard(
        corner = 10.dp,
        borderAccent = if (part.isBootCritical) RootxGreen else RootxBorderSubtle,
        useRgb = part.name == "boot" || part.name == "init_boot" || part.name == "boot_a" || part.name == "boot_b",
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(46.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background((if (part.isBootCritical) RootxGreen else RootxPurple).copy(alpha = 0.2f))
                        .border(
                            1.dp,
                            (if (part.isBootCritical) RootxGreen else RootxPurple).copy(alpha = 0.7f),
                            RoundedCornerShape(8.dp)
                        )
                ) {
                    Text(
                        text = if (part.isBootCritical) "BOOT" else "PART",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (part.isBootCritical) RootxGreen else RootxCyan
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = part.name,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = RootxWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (part.sizeBytes > 0L) FirmwareArchiveReader.formatBytes(part.sizeBytes) else part.blockPath,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = RootxMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RootxNeonButton(
                    label = "Save to Downloads",
                    accent = if (part.isBootCritical) RootxGreen else RootxCyan,
                    enabled = enabled,
                    horizontalPadding = 10.dp,
                    verticalPadding = 8.dp,
                    onClick = onSaveDownloads,
                    modifier = Modifier.weight(1f)
                )
                RootxNeonButton(
                    label = "Save As",
                    accent = RootxPurple,
                    enabled = enabled,
                    horizontalPadding = 10.dp,
                    verticalPadding = 8.dp,
                    onClick = onSaveAs
                )
            }
        }
    }
}

@Composable
private fun BootLabTabChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) RootxPurple.copy(alpha = 0.34f) else RootxCardDark)
            .border(1.dp, if (selected) RootxMagenta else RootxBorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) RootxCyan else RootxMuted,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.5.sp,
            color = if (selected) RootxWhite else RootxMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
