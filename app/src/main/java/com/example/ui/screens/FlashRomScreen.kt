package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hardware.ArchiveEntryInfo
import com.example.hardware.FirmwareArchiveReader
import com.example.ui.MiToolUiState
import com.example.ui.components.RootxLogPanel
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxScreenHeader
import com.example.ui.components.UsbStatusBanner
import com.example.ui.theme.JetBrainsMonoFontFamily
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

@Composable
fun FlashRomScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onPickRomArchive: (Uri) -> Unit,
    onSelectScript: (ArchiveEntryInfo) -> Unit,
    onStartRomFlash: () -> Unit,
    onPickSingleImg: (Uri) -> Unit,
    onPartitionChange: (String) -> Unit,
    onFlashSingle: () -> Unit,
    onGrantUsb: () -> Unit,
    onRebootFastboot: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmFlashAll by remember { mutableStateOf(false) }

    val romPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickRomArchive(uri) }

    val imgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickSingleImg(uri) }

    val scripts = state.romScan?.entries?.filter {
        val lower = it.displayName.lowercase()
        lower.startsWith("flash_all") && (lower.endsWith(".sh") || lower.endsWith(".bat"))
    }.orEmpty()
    val fbDevice = state.usbDevices.firstOrNull { it.hasFastbootInterface }
    val adbDevice = state.usbDevices.firstOrNull { it.hasAdbInterface }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Flash Fastboot ROM",
            subtitle = "Real .tgz/.tar & .img USB Flasher",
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
                onGrantUsb = onGrantUsb
            )

            RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RootxNeonButton(
                            label = "Select ROM .tgz",
                            accent = RootxMagenta,
                            enabled = !state.isBusy,
                            onClick = { romPicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        )
                        if (fbDevice != null && !fbDevice.hasPermission) {
                            RootxNeonButton(
                                label = "Grant USB",
                                accent = RootxCyan,
                                onClick = onGrantUsb
                            )
                        } else if (fbDevice == null && adbDevice != null) {
                            RootxNeonButton(
                                label = "Reboot Fastboot",
                                accent = RootxCyan,
                                enabled = !state.isBusy,
                                onClick = onRebootFastboot
                            )
                        }
                    }

                    if (scripts.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            scripts.forEach { entry ->
                                val active = state.selectedScriptEntry?.path == entry.path
                                val color = if (entry.isDangerousLockScript) RootxRed else RootxGreen
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) color.copy(alpha = 0.2f) else RootxCardDark)
                                        .border(1.dp, if (active) color else RootxBorderSubtle, RoundedCornerShape(10.dp))
                                        .clickable { onSelectScript(entry) }
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = entry.displayName,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.5.sp,
                                        color = if (active) color else RootxMuted
                                    )
                                }
                            }
                        }
                    }

                    state.parsedScript?.let { parsed ->
                        Text(
                            text = "Steps: ${parsed.steps.size}  •  Product: ${parsed.expectedProduct ?: "any"}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            color = RootxCyan
                        )
                        RootxNeonButton(
                            label = if (state.selectedScriptEntry?.isDangerousLockScript == true) {
                                "Flash & RELOCK (Danger)"
                            } else {
                                "Start Fastboot Flash"
                            },
                            accent = if (state.selectedScriptEntry?.isDangerousLockScript == true) RootxRed else RootxPurple,
                            enabled = !state.isBusy && parsed.steps.isNotEmpty(),
                            onClick = { confirmFlashAll = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Flash Single Partition (.img)",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = RootxWhite
                    )
                    OutlinedTextField(
                        value = state.singlePartitionName,
                        onValueChange = onPartitionChange,
                        singleLine = true,
                        label = { Text("partition (boot, init_boot, recovery)", fontSize = 11.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            color = RootxWhite
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RootxMagenta,
                            unfocusedBorderColor = RootxBorderSubtle,
                            focusedTextColor = RootxWhite,
                            unfocusedTextColor = RootxWhite,
                            cursorColor = RootxMagenta
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RootxNeonButton(
                            label = state.singleImgInfo?.let {
                                "${it.fileName} (${FirmwareArchiveReader.formatBytes(it.sizeBytes)})"
                            } ?: "Pick .img",
                            accent = RootxCyan,
                            enabled = !state.isBusy,
                            onClick = { imgPicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        )
                        RootxNeonButton(
                            label = "Flash",
                            accent = RootxMagenta,
                            enabled = !state.isBusy,
                            onClick = onFlashSingle
                        )
                    }
                }
            }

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

            RootxLogPanel(lines = state.flashLog, minHeightDp = 160, maxHeightDp = 250)
            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (confirmFlashAll) {
        val lockScript = state.selectedScriptEntry?.isDangerousLockScript == true
        AlertDialog(
            containerColor = RootxCardDark,
            onDismissRequest = { confirmFlashAll = false },
            title = {
                Text(
                    if (lockScript) "RELOCK WARNING" else "Confirm Flash",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = if (lockScript) RootxRed else RootxMagenta
                )
            },
            text = {
                Text(
                    "Execute ${state.selectedScriptEntry?.displayName} (${state.parsedScript?.steps?.size ?: 0} commands) over USB Fastboot?",
                    color = RootxWhite
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmFlashAll = false; onStartRomFlash() }) {
                    Text("Flash", color = if (lockScript) RootxRed else RootxMagenta, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmFlashAll = false }) {
                    Text("Cancel", color = RootxMuted)
                }
            }
        )
    }
}
