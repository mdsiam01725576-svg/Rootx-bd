package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MiToolUiState
import com.example.ui.components.RootxLogPanel
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxScreenHeader
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMiOrange
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

@Composable
fun MiAssistantScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onRunService: (String) -> Unit,
    onSideloadZip: (Uri) -> Unit,
    onGrantUsb: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmFormat by remember { mutableStateOf(false) }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onSideloadZip(uri) }

    val adbDevice = state.usbDevices.firstOrNull { it.hasAdbInterface }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Mi Assistant",
            subtitle = "Recovery USB ADB / Sideload",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RootxNeonCard(corner = 14.dp, borderAccent = RootxMiOrange, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = when {
                            adbDevice == null -> "USB: Waiting for Recovery > Connect with MIAssistant"
                            !adbDevice.hasPermission -> "USB: ${adbDevice.vendorLabel} (permission required)"
                            else -> "USB Ready: ${adbDevice.vendorLabel} ${adbDevice.vendorIdHex}:${adbDevice.productIdHex}"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        color = if (adbDevice?.hasPermission == true) RootxGreen else RootxMiOrange
                    )
                    if (adbDevice != null && !adbDevice.hasPermission) {
                        RootxNeonButton(
                            label = "Grant USB Permission",
                            accent = RootxCyan,
                            onClick = onGrantUsb,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RootxNeonButton(
                    label = "Handshake",
                    accent = RootxGreen,
                    enabled = !state.isBusy,
                    onClick = { onRunService("handshake") },
                    modifier = Modifier.weight(1f)
                )
                RootxNeonButton(
                    label = "getinfo:",
                    accent = RootxCyan,
                    enabled = !state.isBusy,
                    onClick = { onRunService("getinfo:") },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RootxNeonButton(
                    label = "Reboot",
                    accent = RootxMagenta,
                    enabled = !state.isBusy,
                    onClick = { onRunService("reboot:") },
                    modifier = Modifier.weight(1f)
                )
                RootxNeonButton(
                    label = "Bootloader",
                    accent = RootxMagenta,
                    enabled = !state.isBusy,
                    onClick = { onRunService("reboot-bootloader:") },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RootxNeonButton(
                    label = "Sideload ROM .zip",
                    accent = RootxCyan,
                    enabled = !state.isBusy,
                    onClick = { zipPicker.launch(arrayOf("application/zip", "*/*")) },
                    modifier = Modifier.weight(1f)
                )
                RootxNeonButton(
                    label = "Format Data",
                    accent = RootxRed,
                    enabled = !state.isBusy,
                    onClick = { confirmFormat = true }
                )
            }

            if (state.progressFraction != null) {
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    color = RootxCyan,
                    trackColor = RootxBorderSubtle,
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
            } else if (state.isBusy) {
                LinearProgressIndicator(
                    color = RootxMagenta,
                    trackColor = RootxBorderSubtle,
                    modifier = Modifier.fillMaxWidth().height(5.dp)
                )
            }

            RootxLogPanel(lines = state.assistantLog, minHeightDp = 210, maxHeightDp = 320)
            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (confirmFormat) {
        AlertDialog(
            containerColor = RootxCardDark,
            onDismissRequest = { confirmFormat = false },
            title = { Text("Format Data", fontFamily = SpaceGroteskFontFamily, color = RootxRed) },
            text = { Text("Send 'format-data:' to Mi Assistant recovery and wipe user data?", color = RootxWhite) },
            confirmButton = {
                TextButton(onClick = { confirmFormat = false; onRunService("format-data:") }) {
                    Text("Wipe", color = RootxRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmFormat = false }) {
                    Text("Cancel", color = RootxMuted)
                }
            }
        )
    }
}
