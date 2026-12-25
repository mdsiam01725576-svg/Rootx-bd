package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.hardware.FirmwareArchiveReader
import com.example.hardware.HostRootManager
import com.example.hardware.PayloadInspectionResult
import com.example.hardware.PayloadInspector
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxLogPanel
import com.example.ui.components.RootxNeonButton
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
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class AdvFileItem(val name: String, val sizeBytes: Long, val file: File)

@Composable
fun AdvancedToolsScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onQuickReboot: (String) -> Unit,
    onCheckSlot: () -> Unit,
    onSetActiveSlot: (String) -> Unit,
    onFlashPartitionImage: (String, Uri) -> Unit,
    onFlashGsiImage: (Uri) -> Unit,
    onReadEfsVars: () -> Unit,
    onBackupEfsPartition: (String) -> Unit,
    onLoadInstalledApps: () -> Unit,
    onOpenExtractor: () -> Unit,
    onOpenBootLab: () -> Unit,
    onScanUsb: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 0=Reboot/Slot, 1=GSI/Kernel, 2=Payload, 3=IMEI/EFS, 4=Apps/Files
    var activeTab by remember { mutableIntStateOf(0) }
    var selectedKernelPart by remember { mutableStateOf("boot") }
    var payloadInfo by remember { mutableStateOf<PayloadInspectionResult?>(null) }
    var payloadBusy by remember { mutableStateOf(false) }
    var confirmGsiUri by remember { mutableStateOf<Uri?>(null) }
    var confirmDebloatPkg by remember { mutableStateOf<Pair<String, String>?>(null) }
    val savedFiles = remember { mutableStateListOf<AdvFileItem>() }

    suspend fun reloadFiles() {
        val loaded = withContext(Dispatchers.IO) {
            val dirs = listOfNotNull(
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "ROOTX_BD"),
                context.getExternalFilesDir(null)
            )
            dirs.flatMap { d ->
                if (d.exists() && d.isDirectory) {
                    d.listFiles()?.filter { it.isFile }?.map { AdvFileItem(it.name, it.length(), it) }.orEmpty()
                } else emptyList()
            }.sortedByDescending { it.file.lastModified() }.take(60)
        }
        savedFiles.clear()
        savedFiles.addAll(loaded)
    }

    val pickKernelImg = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onFlashPartitionImage(selectedKernelPart, uri)
    }
    val pickGsiImg = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmGsiUri = uri
    }
    val pickPayload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            payloadBusy = true
            scope.launch {
                val res = PayloadInspector.inspect(context, uri)
                payloadBusy = false
                res.onSuccess {
                    payloadInfo = it
                    onShowToast("Payload OK: ${it.partitionNames.size} partitions found")
                }.onFailure {
                    onShowToast(it.localizedMessage ?: "Invalid payload.bin")
                }
            }
        }
    }
    val pickApkInstall = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val tmp = withContext(Dispatchers.IO) {
                    val apkDir = File(context.cacheDir, "apk_lab").apply { mkdirs() }
                    val out = File(apkDir, "install_picked.apk")
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        out.outputStream().use { inp.copyTo(it) }
                    }
                    out
                }
                if (tmp.exists() && tmp.length() > 0L) {
                    if (!com.example.cloud.InAppApkUpdater.canInstallPackages(context)) {
                        onShowToast("Allow 'Install Unknown Apps' for Unlock Tool, then tap Install again.")
                        com.example.cloud.InAppApkUpdater.openInstallUnknownAppsSettings(context)
                        return@launch
                    }
                    com.example.cloud.InAppApkUpdater.launchApkInstaller(context, tmp)
                        .onFailure {
                            onShowToast("Install failed: ${it.localizedMessage ?: "Allow Install Unknown Apps"}")
                        }
                } else {
                    onShowToast("Could not read selected APK.")
                }
            }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 4) {
            if (state.installedApps.isEmpty()) onLoadInstalledApps()
            reloadFiles()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF17120A), RootxBg, Color(0xFF070605))))
    ) {
        RootxScreenHeader(
            title = "Advanced Lab",
            subtitle = "Slot • GSI • Kernel • Payload • EFS • Apps",
            onBack = onBack
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AdvTab("Reboot/Slot", Icons.Filled.PowerSettingsNew, activeTab == 0, RootxCyan) { activeTab = 0 }
            AdvTab("GSI/Kernel", Icons.Filled.Bolt, activeTab == 1, RootxMagenta) { activeTab = 1 }
            AdvTab("Payload", Icons.Filled.ViewInAr, activeTab == 2, RootxGreen) { activeTab = 2 }
            AdvTab("IMEI/EFS", Icons.Filled.SimCard, activeTab == 3, RootxAmber) { activeTab = 3 }
            AdvTab("Apps/Files", Icons.Filled.Android, activeTab == 4, RootxPurple) { activeTab = 4 }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeTab in 0..3) {
                item {
                    UsbStatusBanner(
                        usbDevices = state.usbDevices,
                        onGrantUsb = onScanUsb,
                        onScanUsb = onScanUsb
                    )
                }
            }

            when (activeTab) {
                0 -> {
                    item {
                        GlassCard(corner = 14.dp, borderAccent = RootxCyan, useRgb = true, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Reboot Modes (ADB / Fastboot USB)", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxWhite)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RootxNeonButton(label = "System", accent = RootxGreen, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { onQuickReboot("reboot") }, modifier = Modifier.weight(1f))
                                    RootxNeonButton(label = "Fastboot", accent = RootxAmber, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { onQuickReboot("fastboot") }, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RootxNeonButton(label = "Recovery", accent = RootxCyan, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { onQuickReboot("recovery") }, modifier = Modifier.weight(1f))
                                    RootxNeonButton(label = "FastbootD", accent = RootxMagenta, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { onQuickReboot("fastbootd") }, modifier = Modifier.weight(1f).testTag("adv_reboot_fastbootd"))
                                }
                            }
                        }
                    }
                    item {
                        GlassCard(corner = 14.dp, borderAccent = RootxGreen, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("A/B Slot Manager", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxWhite)
                                    Text(
                                        text = "Active: ${state.activeSlot?.uppercase() ?: "UNKNOWN"}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp,
                                        color = RootxGreen
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RootxNeonButton(label = "Read Slot", accent = RootxCyan, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = onCheckSlot, modifier = Modifier.weight(1f))
                                    RootxNeonButton(label = "Set Slot A", accent = RootxGreen, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { onSetActiveSlot("a") }, modifier = Modifier.weight(1f))
                                    RootxNeonButton(label = "Set Slot B", accent = RootxMagenta, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { onSetActiveSlot("b") }, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        GlassCard(corner = 14.dp, borderAccent = RootxMagenta, useRgb = true, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Kernel / Boot / Partition Flasher", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxWhite)
                                Text(
                                    "Verifies ANDROID! / AVB0 header & SHA-256 before flashing to help prevent incompatible image bricks.",
                                    fontSize = 10.5.sp,
                                    color = RootxMuted
                                )
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("boot", "init_boot", "vendor_boot", "dtbo", "recovery", "vbmeta").forEach { part ->
                                        val selected = selectedKernelPart == part
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (selected) RootxMagenta.copy(alpha = 0.22f) else RootxCardDark)
                                                .border(1.dp, if (selected) RootxMagenta else RootxBorderSubtle, RoundedCornerShape(10.dp))
                                                .clickable { selectedKernelPart = part }
                                                .padding(horizontal = 12.dp)
                                        ) {
                                            Text(part, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 10.5.sp, color = if (selected) RootxMagenta else RootxMuted)
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    RootxNeonButton(label = "Backup First", accent = RootxCyan, verticalPadding = 8.dp, onClick = onOpenBootLab, modifier = Modifier.weight(1f))
                                    RootxNeonButton(label = "Flash $selectedKernelPart.img", accent = RootxMagenta, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { pickKernelImg.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    item {
                        GlassCard(corner = 14.dp, borderAccent = RootxAmber, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("GSI System Flasher (FastbootD)", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxWhite)
                                Text(
                                    "1. Reboot phone into FastbootD first. 2. Pick Treble GSI system.img. 3. App flashes 'system' with live USB progress.",
                                    fontSize = 10.5.sp,
                                    color = RootxMuted
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    RootxNeonButton(label = "Go FastbootD", accent = RootxAmber, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { onQuickReboot("fastbootd") }, modifier = Modifier.weight(1f))
                                    RootxNeonButton(label = "Pick GSI .img", accent = RootxGreen, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { pickGsiImg.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    item {
                        GlassCard(corner = 12.dp, borderAccent = RootxRed, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Uninstall Root (Restore Stock Image)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = RootxRed)
                                Text("Pick your unpatched stock boot.img or init_boot.img above to restore stock & safely remove root.", fontSize = 10.5.sp, color = RootxMuted)
                                RootxNeonButton(label = "Pick Stock boot/init_boot.img", accent = RootxRed, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = { selectedKernelPart = if (android.os.Build.VERSION.SDK_INT >= 33) "init_boot" else "boot"; pickKernelImg.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        GlassCard(corner = 14.dp, borderAccent = RootxGreen, useRgb = true, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Payload Dumper (CrAU Inspector)", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxWhite)
                                Text("Inspects real Android OTA payload.bin or ROM .zip files (reads CrAU version, manifest size, and partition list).", fontSize = 10.5.sp, color = RootxMuted)
                                if (payloadBusy) LinearProgressIndicator(color = RootxGreen, modifier = Modifier.fillMaxWidth().height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    RootxNeonButton(label = "Pick payload.bin / ZIP", accent = RootxGreen, enabled = !payloadBusy, verticalPadding = 8.dp, onClick = { pickPayload.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f))
                                    RootxNeonButton(label = "ROM Extractor", accent = RootxCyan, verticalPadding = 8.dp, onClick = onOpenExtractor, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    payloadInfo?.let { info ->
                        item {
                            GlassCard(corner = 12.dp, borderAccent = RootxCyan, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(info.sourceName, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = RootxWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(info.summary, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = RootxGreen)
                                    if (info.partitionNames.isNotEmpty()) {
                                        Text(
                                            text = info.partitionNames.joinToString(" • "),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            color = RootxCyan
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    item {
                        GlassCard(corner = 14.dp, borderAccent = RootxAmber, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("IMEI & EFS Backup Toolkit (Safe / Legal)", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxWhite)
                                Text("Reads real Fastboot serial/device vars and backs up critical radio/EFS partitions via root (su). Read-only & backup only.", fontSize = 10.5.sp, color = RootxMuted)
                                RootxNeonButton(label = "Read Fastboot Serial / Device Info", accent = RootxCyan, enabled = !state.isBusy, verticalPadding = 8.dp, onClick = onReadEfsVars, modifier = Modifier.fillMaxWidth())
                                Text("Backup EFS / NV Partitions (Requires Root)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RootxAmber)
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("efs", "modemst1", "modemst2", "fsg", "nvram", "nvdata", "persist").forEach { part ->
                                        RootxNeonButton(
                                            label = part,
                                            accent = RootxAmber,
                                            enabled = !state.isBusy,
                                            horizontalPadding = 12.dp,
                                            verticalPadding = 8.dp,
                                            onClick = { onBackupEfsPartition(part) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    item {
                        GlassCard(corner = 14.dp, borderAccent = RootxPurple, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("APK Installer & File Manager", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxWhite)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    RootxNeonButton(label = "Install .APK", accent = RootxGreen, verticalPadding = 8.dp, onClick = { pickApkInstall.launch(arrayOf("application/vnd.android.package-archive", "*/*")) }, modifier = Modifier.weight(1f))
                                    RootxNeonButton(label = "Refresh Files", accent = RootxCyan, verticalPadding = 8.dp, onClick = { scope.launch { reloadFiles() } }, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (savedFiles.isNotEmpty()) {
                        item {
                            Text("Saved Files (${savedFiles.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = RootxCyan)
                        }
                        items(savedFiles, key = { it.file.absolutePath }) { item ->
                            GlassCard(corner = 10.dp, borderAccent = RootxBorderSubtle, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = RootxCyan, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = RootxWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(FirmwareArchiveReader.formatBytes(item.sizeBytes), fontFamily = JetBrainsMonoFontFamily, fontSize = 9.5.sp, color = RootxMuted)
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clickable {
                                                if (item.file.delete()) {
                                                    savedFiles.remove(item)
                                                    onShowToast("Deleted ${item.name}")
                                                } else onShowToast("Delete failed")
                                            }
                                    ) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete file", tint = RootxRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("App Debloater (${state.installedApps.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = RootxMagenta)
                    }
                    items(state.installedApps.take(30), key = { "deb_${it.packageName}" }) { app ->
                        GlassCard(corner = 10.dp, borderAccent = RootxBorderSubtle, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = RootxWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = RootxMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                RootxNeonButton(
                                    label = "Remove",
                                    accent = RootxRed,
                                    horizontalPadding = 10.dp,
                                    verticalPadding = 6.dp,
                                    onClick = { confirmDebloatPkg = app.packageName to app.label }
                                )
                            }
                        }
                    }
                }
            }

            if (activeTab in 0..3 && state.adbFastbootLog.isNotEmpty()) {
                item {
                    RootxLogPanel(lines = state.adbFastbootLog, minHeightDp = 120, maxHeightDp = 210)
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    confirmGsiUri?.let { uri ->
        AlertDialog(
            containerColor = RootxCardDark,
            titleContentColor = RootxAmber,
            textContentColor = RootxWhite,
            onDismissRequest = { confirmGsiUri = null },
            title = { Text("Flash GSI System Image?", fontWeight = FontWeight.Bold) },
            text = { Text("Ensure the phone is in FastbootD mode and bootloader is unlocked. Wrong GSI image may cause bootloop.") },
            confirmButton = {
                TextButton(onClick = { confirmGsiUri = null; onFlashGsiImage(uri) }) {
                    Text("FLASH SYSTEM", color = RootxAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmGsiUri = null }) { Text("CANCEL", color = RootxMuted) }
            }
        )
    }

    confirmDebloatPkg?.let { (pkg, lbl) ->
        AlertDialog(
            containerColor = RootxCardDark,
            titleContentColor = RootxRed,
            textContentColor = RootxWhite,
            onDismissRequest = { confirmDebloatPkg = null },
            title = { Text("Remove $lbl?") },
            text = { Text("Uses real root (pm uninstall --user 0) when rooted, or opens standard Android Uninstall prompt.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDebloatPkg = null
                    scope.launch {
                        if (state.hostRootStatus?.rootGranted == true) {
                            val res = HostRootManager.executeSuShell("pm uninstall --user 0 $pkg")
                            onShowToast(res.getOrElse { it.localizedMessage ?: "Uninstall failed" })
                        } else {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure { onShowToast("Cannot uninstall $pkg") }
                        }
                    }
                }) {
                    Text("UNINSTALL", color = RootxRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDebloatPkg = null }) { Text("CANCEL", color = RootxMuted) }
            }
        )
    }
}

@Composable
private fun AdvTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else RootxCardDark)
            .border(1.dp, if (selected) accent else RootxBorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) accent else RootxMuted, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontFamily = SpaceGroteskFontFamily, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 11.sp, color = if (selected) RootxWhite else RootxMuted, maxLines = 1)
    }
}
