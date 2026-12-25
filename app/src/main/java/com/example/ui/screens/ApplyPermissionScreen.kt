package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hardware.FirmwareArchiveReader
import com.example.ui.MiToolUiState
import com.example.ui.components.RootxLogPanel
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxRegionChips
import com.example.ui.components.RootxScreenHeader
import com.example.ui.components.UsbStatusBanner
import com.example.ui.components.XiaomiLoginDialog
import com.example.ui.components.copyToClipboard
import android.webkit.CookieManager
import com.example.ui.theme.JetBrainsMonoFontFamily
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
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val FASTBOOT_PRESETS = listOf(
    "getvar:product",
    "getvar:current-slot",
    "getvar:unlocked",
    "getvar:token",
    "getvar:all",
    "oem device-info",
    "reboot",
    "reboot-bootloader",
    "reboot-recovery"
)

private val ADB_PRESETS = listOf(
    "getprop ro.product.device",
    "getprop ro.product.model",
    "getprop ro.boot.flash.locked",
    "ls /sdcard",
    "pm list packages -3",
    "df -h",
    "uptime",
    "id",
    "reboot bootloader",
    "reboot recovery",
    "reboot"
)

private val BOOT_PARTITIONS = listOf(
    "boot",
    "init_boot",
    "boot_a",
    "boot_b",
    "init_boot_a",
    "init_boot_b",
    "recovery",
    "vbmeta"
)

@Composable
fun ApplyPermissionScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onSelectRegion: (String) -> Unit,
    onSyncClock: () -> Unit,
    onRunCommand: (String) -> Unit,
    onClearLog: () -> Unit,
    onPickBootImage: (Uri) -> Unit,
    onSelectPartition: (String) -> Unit,
    onCheckSlot: () -> Unit,
    onFlashBootImage: () -> Unit,
    onRebootFastboot: () -> Unit,
    onRebootSystem: () -> Unit,
    onOpenExtractor: () -> Unit,
    onGrantUsb: () -> Unit,
    onShowToast: (String) -> Unit,
    onXiaomiTokenCaptured: (String, String?, String) -> Unit,
    onLogoutXiaomi: () -> Unit,
    onSetApplyAutoMidnight: (Boolean) -> Unit,
    onCheckApplyStatus: () -> Unit,
    onStartAutoApply: () -> Unit,
    onStopAutoApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fbDevice = state.usbDevices.firstOrNull { it.hasFastbootInterface }
    val adbDevice = state.usbDevices.firstOrNull { it.hasAdbInterface }
    val activeDevice = fbDevice ?: adbDevice ?: state.usbDevices.firstOrNull()
    val isAdbMode = fbDevice == null && adbDevice != null
    val presets = if (isAdbMode) ADB_PRESETS else FASTBOOT_PRESETS

    var commandInput by remember { mutableStateOf(presets.first()) }
    var confirmFlashBoot by remember { mutableStateOf(false) }

    val bootImgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickBootImage(uri) }

    LaunchedEffect(isAdbMode) {
        if (isAdbMode && commandInput.startsWith("getvar:")) {
            commandInput = ADB_PRESETS.first()
        } else if (!isAdbMode && commandInput.startsWith("getprop ")) {
            commandInput = FASTBOOT_PRESETS.first()
        }
    }

    val headerTitle = when (state.adbTab) {
        0 -> "ADB & Fastboot Shell"
        1 -> "Boot & Root Flash"
        else -> "Apply Permission"
    }
    val headerSub = when (state.adbTab) {
        0 -> if (isAdbMode) "Interactive ADB Shell (RSA Ready)" else "USB Fastboot Command Terminal"
        1 -> "Inspect, Patch & Flash boot/init_boot"
        else -> "Live Xiaomi GMT+8 Quota Clock"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = headerTitle,
            subtitle = headerSub,
            onBack = onBack
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ModeTabChip(
                label = "Shell",
                selected = state.adbTab == 0,
                modifier = Modifier.weight(1f).testTag("tab_fastboot_console")
            ) { onSelectTab(0) }
            ModeTabChip(
                label = "Boot / Root",
                selected = state.adbTab == 1,
                modifier = Modifier.weight(1f).testTag("tab_boot_root")
            ) { onSelectTab(1) }
            ModeTabChip(
                label = "Apply",
                selected = state.adbTab == 2,
                modifier = Modifier.weight(1f).testTag("tab_apply_permission")
            ) { onSelectTab(2) }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.adbTab != 2) {
                UsbStatusBanner(
                    usbDevices = state.usbDevices,
                    onGrantUsb = onGrantUsb
                )
            }
            when (state.adbTab) {
                0 -> ShellTerminalTab(
                    context = context,
                    state = state,
                    fbConnected = fbDevice != null,
                    adbConnected = adbDevice != null,
                    activeHasPermission = activeDevice?.hasPermission == true,
                    activeLabel = activeDevice?.let { "${it.vendorLabel} ${it.productName}" },
                    isAdbMode = isAdbMode,
                    commandInput = commandInput,
                    presets = presets,
                    onCommandChange = { commandInput = it },
                    onRunCommand = onRunCommand,
                    onClearLog = onClearLog,
                    onGrantUsb = onGrantUsb,
                    onShowToast = onShowToast
                )
                1 -> BootRootTab(
                    context = context,
                    state = state,
                    fbConnected = fbDevice != null,
                    adbConnected = adbDevice != null,
                    activeHasPermission = activeDevice?.hasPermission == true,
                    onPickBootImage = { bootImgPicker.launch(arrayOf("*/*")) },
                    onOpenExtractor = onOpenExtractor,
                    onSelectPartition = onSelectPartition,
                    onCheckSlot = onCheckSlot,
                    onRebootFastboot = onRebootFastboot,
                    onRebootSystem = onRebootSystem,
                    onRequestFlashConfirm = { confirmFlashBoot = true },
                    onGrantUsb = onGrantUsb,
                    onShowToast = onShowToast
                )
                else -> ApplyPermissionContent(
                    state = state,
                    onSelectRegion = onSelectRegion,
                    onSyncClock = onSyncClock,
                    onXiaomiTokenCaptured = onXiaomiTokenCaptured,
                    onLogoutXiaomi = onLogoutXiaomi,
                    onSetApplyAutoMidnight = onSetApplyAutoMidnight,
                    onCheckApplyStatus = onCheckApplyStatus,
                    onStartAutoApply = onStartAutoApply,
                    onStopAutoApply = onStopAutoApply,
                    onShowToast = onShowToast
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (confirmFlashBoot) {
        val info = state.bootInspection
        AlertDialog(
            containerColor = RootxCardDark,
            onDismissRequest = { confirmFlashBoot = false },
            title = {
                Text(
                    text = "Flash '${state.selectedBootPartition}'?",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = RootxMagenta
                )
            },
            text = {
                Text(
                    text = "Flash ${info?.fileName ?: "selected image"} (${FirmwareArchiveReader.formatBytes(info?.sizeBytes ?: 0L)}) to partition '${state.selectedBootPartition}' via Fastboot?\n\nMake sure the image matches this exact phone & slot.",
                    color = RootxWhite,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmFlashBoot = false; onFlashBootImage() }) {
                    Text("Flash Now", color = RootxMagenta, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmFlashBoot = false }) {
                    Text("Cancel", color = RootxMuted)
                }
            }
        )
    }
}

@Composable
private fun ShellTerminalTab(
    context: Context,
    state: MiToolUiState,
    fbConnected: Boolean,
    adbConnected: Boolean,
    activeHasPermission: Boolean,
    activeLabel: String?,
    isAdbMode: Boolean,
    commandInput: String,
    presets: List<String>,
    onCommandChange: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    onClearLog: () -> Unit,
    onGrantUsb: () -> Unit,
    onShowToast: (String) -> Unit
) {
    RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val modeLabel = when {
                fbConnected -> "Fastboot"
                adbConnected -> "ADB Shell"
                else -> "USB"
            }
            Text(
                text = when {
                    activeLabel == null -> "USB: Waiting for phone via OTG (ADB or Fastboot)"
                    !activeHasPermission -> "USB: $activeLabel [$modeLabel] (permission required)"
                    else -> "Ready [$modeLabel]: $activeLabel"
                },
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.5.sp,
                color = if (activeHasPermission) RootxGreen else RootxMiOrange,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isAdbMode) {
                Text(
                    text = "Type any Linux/ADB shell command (e.g. getprop, ls /sdcard, pm list packages -3).",
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 11.sp,
                    color = RootxCyan
                )
            }
            if (activeLabel != null && !activeHasPermission) {
                RootxNeonButton(
                    label = "Grant USB Permission",
                    accent = RootxCyan,
                    onClick = onGrantUsb,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = onCommandChange,
                    singleLine = true,
                    placeholder = {
                        Text(
                            if (isAdbMode) "ls /sdcard  or  getprop" else "getvar:product or oem device-info",
                            fontSize = 11.5.sp,
                            color = RootxMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingIcon = {
                        if (commandInput.isNotEmpty()) {
                            IconButton(onClick = { onCommandChange("") }) {
                                Icon(
                                    imageVector = androidx.compose.material.icons.Icons.Filled.Close,
                                    contentDescription = "Clear command",
                                    tint = RootxMuted
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (!state.isBusy) onRunCommand(commandInput) }),
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        color = RootxWhite
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = RootxCyan,
                        unfocusedBorderColor = RootxBorderSubtle,
                        focusedTextColor = RootxWhite,
                        unfocusedTextColor = RootxWhite,
                        cursorColor = RootxCyan,
                        focusedContainerColor = RootxCardDark,
                        unfocusedContainerColor = RootxCardDark
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("fastboot_cmd_input")
                )
                RootxNeonButton(
                    label = "Run",
                    accent = RootxMagenta,
                    enabled = !state.isBusy,
                    horizontalPadding = 16.dp,
                    verticalPadding = 14.dp,
                    onClick = { onRunCommand(commandInput) },
                    modifier = Modifier.testTag("fastboot_cmd_run")
                )
            }

            Text(
                text = if (isAdbMode) "Quick ADB Shell Commands" else "Quick Fastboot Commands",
                fontFamily = SpaceGroteskFontFamily,
                fontSize = 11.sp,
                color = RootxMuted
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    SmallCommandChip(
                        label = preset,
                        enabled = !state.isBusy,
                        accent = RootxCyan
                    ) {
                        onCommandChange(preset)
                        onRunCommand(preset)
                    }
                }
            }

            if (state.commandHistory.isNotEmpty()) {
                Text(
                    text = "Recent History",
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 11.sp,
                    color = RootxMuted
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.commandHistory.forEach { cmd ->
                        SmallCommandChip(
                            label = cmd,
                            enabled = !state.isBusy,
                            accent = RootxPurple
                        ) {
                            onCommandChange(cmd)
                            onRunCommand(cmd)
                        }
                    }
                }
            }
        }
    }

    if (state.isBusy) {
        LinearProgressIndicator(
            color = RootxMagenta,
            trackColor = RootxBorderSubtle,
            modifier = Modifier.fillMaxWidth().height(5.dp)
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RootxNeonButton(
            label = "Copy Log",
            accent = RootxCyan,
            onClick = {
                val text = state.adbFastbootLog.joinToString("\n") { it.text }
                if (text.isBlank()) {
                    onShowToast("Log is empty")
                } else {
                    copyToClipboard(context, "rootx_shell_log", text)
                    onShowToast("Copied shell output")
                }
            },
            modifier = Modifier.weight(1f)
        )
        RootxNeonButton(
            label = "Clear",
            accent = RootxPurple,
            onClick = onClearLog,
            modifier = Modifier.weight(1f)
        )
    }

    RootxLogPanel(lines = state.adbFastbootLog, minHeightDp = 210, maxHeightDp = 360)
}

@Composable
private fun BootRootTab(
    context: Context,
    state: MiToolUiState,
    fbConnected: Boolean,
    adbConnected: Boolean,
    activeHasPermission: Boolean,
    onPickBootImage: () -> Unit,
    onOpenExtractor: () -> Unit,
    onSelectPartition: (String) -> Unit,
    onCheckSlot: () -> Unit,
    onRebootFastboot: () -> Unit,
    onRebootSystem: () -> Unit,
    onRequestFlashConfirm: () -> Unit,
    onGrantUsb: () -> Unit,
    onShowToast: (String) -> Unit
) {
    RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "1. Select / Extract Boot Image",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = RootxWhite
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RootxNeonButton(
                    label = "Pick .img File",
                    accent = RootxMagenta,
                    enabled = !state.isBusy,
                    onClick = onPickBootImage,
                    modifier = Modifier.weight(1f).testTag("pick_boot_img_button")
                )
                RootxNeonButton(
                    label = "Extract ROM",
                    accent = RootxCyan,
                    enabled = !state.isBusy,
                    onClick = onOpenExtractor,
                    modifier = Modifier.weight(1f)
                )
            }
            state.bootInspection?.let { info ->
                Text(
                    text = "${info.fileName} (${FirmwareArchiveReader.formatBytes(info.sizeBytes)})",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = if (info.isValidBootImage || info.isVbmeta) RootxGreen else RootxMiOrange
                )
                Text(
                    text = info.summary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = RootxCyan
                )
                Text(
                    text = "SHA-256: ${info.sha256.take(28)}...",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.5.sp,
                    color = RootxMuted
                )
            }
        }
    }

    RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "2. Patch for Root (Real Patcher App)",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = RootxWhite
            )
            Text(
                text = "Patch stock boot.img or init_boot.img with Magisk / KernelSU / APatch, then select the patched .img above.",
                fontFamily = SpaceGroteskFontFamily,
                fontSize = 11.5.sp,
                color = RootxMuted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RootxNeonButton(
                    label = "Magisk",
                    accent = RootxGreen,
                    onClick = { openAppOrUrl(context, "com.topjohnwu.magisk", "https://github.com/topjohnwu/Magisk/releases", onShowToast) },
                    modifier = Modifier.weight(1f)
                )
                RootxNeonButton(
                    label = "KernelSU",
                    accent = RootxCyan,
                    onClick = { openAppOrUrl(context, "me.weishu.kernelsu", "https://github.com/tiann/KernelSU/releases", onShowToast) },
                    modifier = Modifier.weight(1f)
                )
                RootxNeonButton(
                    label = "APatch",
                    accent = RootxPurple,
                    onClick = { openAppOrUrl(context, "me.bmax.apatch", "https://github.com/bmax121/APatch/releases", onShowToast) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "3. Partition & Flash in Fastboot",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = RootxWhite
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BOOT_PARTITIONS.forEach { part ->
                    val selected = state.selectedBootPartition == part
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) RootxMagenta.copy(alpha = 0.28f) else RootxCardDark)
                            .border(1.dp, if (selected) RootxMagenta else RootxBorderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onSelectPartition(part) }
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = part,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 11.5.sp,
                            color = if (selected) RootxWhite else RootxMuted
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RootxNeonButton(
                    label = state.activeSlot?.let { "Slot: $it" } ?: "Check Slot",
                    accent = RootxCyan,
                    enabled = !state.isBusy,
                    onClick = onCheckSlot,
                    modifier = Modifier.weight(1f)
                )
                if (!fbConnected && adbConnected) {
                    RootxNeonButton(
                        label = "Reboot Fastboot",
                        accent = RootxMiOrange,
                        enabled = !state.isBusy,
                        onClick = onRebootFastboot,
                        modifier = Modifier.weight(1f)
                    )
                } else if ((fbConnected || adbConnected) && !activeHasPermission) {
                    RootxNeonButton(
                        label = "Grant USB",
                        accent = RootxMiOrange,
                        onClick = onGrantUsb,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    RootxNeonButton(
                        label = "Reboot System",
                        accent = RootxGreen,
                        enabled = !state.isBusy,
                        onClick = onRebootSystem,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text(
                text = when {
                    fbConnected -> "USB: Fastboot Ready — safe to flash '${state.selectedBootPartition}'."
                    adbConnected -> "USB: Phone is in ADB mode. Tap 'Reboot Fastboot' first!"
                    else -> "USB: Connect phone in Fastboot mode via OTG to flash."
                },
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = if (fbConnected) RootxGreen else RootxMiOrange
            )

            if (state.progressFraction != null) {
                Text(
                    text = "${state.progressLabel} ${(state.progressFraction * 100).toInt()}%",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    color = RootxMagenta
                )
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    color = RootxMagenta,
                    trackColor = RootxBorderSubtle,
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
            } else if (state.isBusy) {
                LinearProgressIndicator(
                    color = RootxCyan,
                    trackColor = RootxBorderSubtle,
                    modifier = Modifier.fillMaxWidth().height(5.dp)
                )
            }

            RootxNeonButton(
                label = "Flash '${state.selectedBootPartition}' via Fastboot",
                accent = RootxMagenta,
                enabled = !state.isBusy && state.bootInspection != null,
                onClick = onRequestFlashConfirm,
                modifier = Modifier.fillMaxWidth().testTag("flash_boot_root_button")
            )
        }
    }

    RootxLogPanel(lines = state.adbFastbootLog, minHeightDp = 140, maxHeightDp = 240)
}

@Composable
private fun ApplyPermissionContent(
    state: MiToolUiState,
    onSelectRegion: (String) -> Unit,
    onSyncClock: () -> Unit,
    onXiaomiTokenCaptured: (String, String?, String) -> Unit,
    onLogoutXiaomi: () -> Unit,
    onSetApplyAutoMidnight: (Boolean) -> Unit,
    onCheckApplyStatus: () -> Unit,
    onStartAutoApply: () -> Unit,
    onStopAutoApply: () -> Unit,
    onShowToast: (String) -> Unit
) {
    var showLoginDialog by remember { mutableStateOf(false) }
    var loginQrMode by remember { mutableStateOf(false) }

    val syncedNow = state.nowMillis + (state.serverOffsetMillis ?: 0L)
    val bjTz = TimeZone.getTimeZone("GMT+08:00")
    val bjFmt = SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = bjTz }
    val cal = Calendar.getInstance(bjTz).apply {
        timeInMillis = syncedNow
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val remSec = ((cal.timeInMillis - syncedNow).coerceAtLeast(0L)) / 1000L

    // Compact Clock + Account + Auto Start Card
    RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = bjFmt.format(Date(syncedNow)),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = if (state.serverOffsetMillis != null) RootxGreen else RootxMiOrange
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "GMT+8 • Reset %02d:%02d:%02d",
                            remSec / 3600L,
                            (remSec % 3600L) / 60L,
                            remSec % 60L
                        ),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.5.sp,
                        color = RootxCyan
                    )
                }
                RootxNeonButton(
                    label = "Sync",
                    accent = RootxCyan,
                    horizontalPadding = 12.dp,
                    verticalPadding = 10.dp,
                    onClick = onSyncClock
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(RootxCardDark)
                        .border(
                            1.dp,
                            if (state.xiaomiLoggedIn) RootxGreen.copy(alpha = 0.7f) else RootxBorderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = if (state.xiaomiLoggedIn) "● ${state.xiaomiAccountLabel ?: "Logged In"}" else "● Not Logged In",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = if (state.xiaomiLoggedIn) RootxGreen else RootxMiOrange,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.xiaomiLoggedIn) {
                    RootxNeonButton(
                        label = "Logout",
                        accent = RootxRed,
                        horizontalPadding = 12.dp,
                        verticalPadding = 10.dp,
                        onClick = {
                            CookieManager.getInstance().removeAllCookies(null)
                            CookieManager.getInstance().flush()
                            onLogoutXiaomi()
                        }
                    )
                } else {
                    RootxNeonButton(
                        label = "Login",
                        accent = RootxMagenta,
                        horizontalPadding = 12.dp,
                        verticalPadding = 10.dp,
                        onClick = {
                            loginQrMode = false
                            showLoginDialog = true
                        },
                        modifier = Modifier.testTag("xiaomi_login_button")
                    )
                    RootxNeonButton(
                        label = "QR",
                        accent = RootxCyan,
                        horizontalPadding = 12.dp,
                        verticalPadding = 10.dp,
                        onClick = {
                            loginQrMode = true
                            showLoginDialog = true
                        },
                        modifier = Modifier.testTag("xiaomi_qr_login_button")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ModeTabChip(
                    label = "Auto 00:00",
                    selected = state.applyAutoMidnight,
                    modifier = Modifier.weight(1f)
                ) { onSetApplyAutoMidnight(true) }
                ModeTabChip(
                    label = "Now",
                    selected = !state.applyAutoMidnight,
                    modifier = Modifier.weight(1f)
                ) { onSetApplyAutoMidnight(false) }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RootxNeonButton(
                    label = "Check",
                    accent = RootxCyan,
                    enabled = state.xiaomiLoggedIn && !state.applyRunning,
                    onClick = onCheckApplyStatus,
                    modifier = Modifier.weight(0.75f).testTag("apply_check_button")
                )
                if (state.applyRunning) {
                    RootxNeonButton(
                        label = "STOP",
                        accent = RootxRed,
                        onClick = onStopAutoApply,
                        modifier = Modifier.weight(1.25f).testTag("apply_stop_button")
                    )
                } else {
                    RootxNeonButton(
                        label = "START",
                        accent = RootxGreen,
                        enabled = state.xiaomiLoggedIn,
                        onClick = onStartAutoApply,
                        modifier = Modifier.weight(1.25f).testTag("apply_start_button")
                    )
                }
            }

            Text(
                text = state.applyStatusText,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = when {
                    state.applyStatusText.contains("APPROVED", ignoreCase = true) -> RootxGreen
                    state.applyStatusText.contains("Blocked", ignoreCase = true) ||
                        state.applyStatusText.contains("expired", ignoreCase = true) -> RootxRed
                    state.applyRunning -> RootxMagenta
                    else -> RootxMuted
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp)) {
            RootxRegionChips(
                selectedCode = state.selectedRegionCode,
                onSelectRegion = onSelectRegion
            )
        }
    }

    RootxLogPanel(lines = state.applyLog, minHeightDp = 120, maxHeightDp = 210)

    if (showLoginDialog) {
        XiaomiLoginDialog(
            initialQrMode = loginQrMode,
            onDismiss = { showLoginDialog = false },
            onTokenCaptured = onXiaomiTokenCaptured,
            onMessage = onShowToast
        )
    }
}

@Composable
private fun SmallCommandChip(
    label: String,
    enabled: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(RootxCardDark)
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = accent,
            maxLines = 1
        )
    }
}

@Composable
private fun ModeTabChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) RootxPurple.copy(alpha = 0.35f) else RootxCardDark)
            .border(1.dp, if (selected) RootxMagenta else RootxBorderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.sp,
            color = if (selected) RootxWhite else RootxMuted,
            maxLines = 1
        )
    }
}

private fun openAppOrUrl(
    context: Context,
    packageName: String,
    fallbackUrl: String,
    onShowToast: (String) -> Unit
) {
    val launch = context.packageManager.getLaunchIntentForPackage(packageName)
    if (launch != null) {
        launchSafe(context, launch, onShowToast)
    } else {
        onShowToast("App not installed — opening official releases page")
        launchSafe(context, Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)), onShowToast)
    }
}

private fun launchSafe(context: Context, intent: Intent, onShowToast: (String) -> Unit) {
    runCatching { context.startActivity(intent) }
        .onFailure { onShowToast("Could not open link/app on this device") }
}
