package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MiRegions
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxLogPanel
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxScreenHeader
import com.example.ui.components.UsbStatusBanner
import com.example.hardware.ParsedImportSession
import com.example.ui.components.XiaomiLoginDialog
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMiOrange
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

@Composable
fun UnlockScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onSelectLogin: (Int) -> Unit,
    onSelectRegion: (String) -> Unit,
    onScanFastboot: () -> Unit,
    onXiaomiTokenCaptured: (String, String?, String) -> Unit,
    onXiaomiUnlockSessionCaptured: (ParsedImportSession, String) -> Unit,
    onCheckUnlockStatus: () -> Unit,
    onSmartUnlock: () -> Unit,
    onRebootFastboot: () -> Unit,
    onOpenAccountCenter: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showLoginDialog by remember { mutableStateOf(false) }
    var loginQrMode by remember { mutableStateOf(false) }

    val fbDevice = state.usbDevices.firstOrNull { it.hasFastbootInterface }
    val activeZone = remember(state.selectedRegionCode) { MiRegions.byCode(state.selectedRegionCode) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF17120A), RootxBg, Color(0xFF070605)))
            )
    ) {
        RootxScreenHeader(
            title = "Xiaomi BL Unlock",
            subtitle = "Auto Region • Real USB Fastboot",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UsbStatusBanner(
                usbDevices = state.usbDevices,
                onGrantUsb = onScanFastboot,
                onScanUsb = onScanFastboot
            )

            // Compact Account & Auto-Region Card
            GlassCard(corner = 14.dp, borderAccent = RootxMagenta, useRgb = true, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Mi Account",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = RootxWhite
                        )
                        // Auto-detected region badge (replaces manual 6-button grid)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(RootxGreen.copy(alpha = 0.22f), RootxCyan.copy(alpha = 0.22f))
                                    )
                                )
                                .border(1.dp, RootxGreen.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(Icons.Filled.Public, contentDescription = null, tint = RootxGreen, modifier = Modifier.size(13.dp))
                            Text(
                                text = "AUTO: ${activeZone.code} • ${activeZone.dataCenterZone}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                color = RootxGreen
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RootxNeonButton(
                            label = "Mi Login",
                            accent = if (state.loginChoice == 1) RootxMagenta else RootxPurple,
                            horizontalPadding = 8.dp,
                            verticalPadding = 8.dp,
                            onClick = {
                                onSelectLogin(1)
                                loginQrMode = false
                                showLoginDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                        RootxNeonButton(
                            label = "QR Login",
                            accent = if (state.loginChoice == 2) RootxCyan else RootxPurple,
                            horizontalPadding = 8.dp,
                            verticalPadding = 8.dp,
                            onClick = {
                                onSelectLogin(2)
                                loginQrMode = true
                                showLoginDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = when {
                                state.savedXiaomiAccount?.hasUnlockApiSession == true -> "● MiUnlock API (${state.savedXiaomiAccount.maskedUserId})"
                                state.xiaomiLoggedIn -> "● Community Only (${state.savedXiaomiAccount?.maskedUserId ?: "OK"})"
                                else -> "● Login required"
                            },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = when {
                                state.savedXiaomiAccount?.hasUnlockApiSession == true -> RootxGreen
                                state.xiaomiLoggedIn -> RootxAmber
                                else -> RootxMiOrange
                            }
                        )
                        if (state.xiaomiLoggedIn) {
                            RootxNeonButton(
                                label = "Account",
                                accent = RootxGreen,
                                horizontalPadding = 12.dp,
                                verticalPadding = 6.dp,
                                onClick = onOpenAccountCenter
                            )
                        }
                    }
                    state.unlockServerStatus?.let { status ->
                        Text(
                            text = "Server: $status",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.5.sp,
                            color = if (status.contains("Ready", true) || status.contains("APPROVED", true) || status.contains("UNLOCKED", true)) RootxGreen else RootxCyan
                        )
                    }
                }
            }

            // Compact Target & Unlock Controls
            GlassCard(corner = 14.dp, borderAccent = RootxCyan, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Target: ${state.unlockCodename ?: "Waiting USB"}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (state.unlockCodename != null) RootxGreen else RootxAmber
                        )
                        if (state.unlockState != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(RootxCyan.copy(alpha = 0.16f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "unlocked: ${state.unlockState}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.5.sp,
                                    color = if (state.unlockState.equals("yes", true)) RootxGreen else RootxCyan
                                )
                            }
                        }
                    }

                    state.tokenFileInfo?.let { info ->
                        Text(
                            text = "Token: ${info.fileName} (${info.fastbootKbDisplay} KB)",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = if (info.isEmpty) RootxRed else RootxGreen
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RootxNeonButton(
                            label = if (fbDevice == null) "Read Fastboot" else if (!fbDevice.hasPermission) "Grant USB" else "Read Device",
                            accent = RootxCyan,
                            enabled = !state.isBusy,
                            verticalPadding = 8.dp,
                            onClick = onScanFastboot,
                            modifier = Modifier.weight(1f)
                        )
                        RootxNeonButton(
                            label = "Reboot Bootloader",
                            accent = RootxAmber,
                            enabled = !state.isBusy,
                            verticalPadding = 8.dp,
                            onClick = onRebootFastboot,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (state.unlockToken != null) {
                        RootxNeonButton(
                            label = "Copy Unlock Token",
                            accent = RootxGreen,
                            verticalPadding = 6.dp,
                            onClick = {
                                copyToClipboard(context, "token", state.unlockToken)
                                onShowToast("Unlock token copied")
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (state.progressFraction != null) {
                        LinearProgressIndicator(
                            progress = { state.progressFraction },
                            color = RootxMagenta,
                            trackColor = RootxBorderSubtle,
                            modifier = Modifier.fillMaxWidth().height(5.dp)
                        )
                    } else if (state.isBusy) {
                        LinearProgressIndicator(
                            color = RootxCyan,
                            trackColor = RootxBorderSubtle,
                            modifier = Modifier.fillMaxWidth().height(4.dp)
                        )
                    }

                    val remainingMs = (state.unlockCountdownTargetMillis - state.nowMillis).coerceAtLeast(0L)
                    if (remainingMs > 0L) {
                        val totalSec = remainingMs / 1000L
                        val days = totalSec / 86_400L
                        val hrs = (totalSec % 86_400L) / 3_600L
                        val mins = (totalSec % 3_600L) / 60L
                        val secs = totalSec % 60L
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(RootxMagenta.copy(alpha = 0.14f))
                                .border(1.dp, RootxMagenta.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "MIUNLOCK WAITING TIMER",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = RootxMagenta
                                )
                                Text(
                                    text = String.format("%dd %02dh %02dm %02ds", days, hrs, mins, secs),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp,
                                    color = RootxAmber
                                )
                            }
                        }
                    }

                    if (!state.unlockTimerHint.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(RootxAmber.copy(alpha = 0.14f))
                                .border(1.dp, RootxAmber.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = state.unlockTimerHint,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp,
                                color = RootxAmber
                            )
                        }
                    }

                    RootxNeonButton(
                        label = "Check Wait Timer / Status (No Wipe)",
                        accent = RootxCyan,
                        enabled = !state.isBusy,
                        verticalPadding = 8.dp,
                        onClick = onCheckUnlockStatus,
                        modifier = Modifier.fillMaxWidth()
                    )

                    RootxNeonButton(
                        label = "Unlock Bootloader (Wipes Data)",
                        accent = RootxMagenta,
                        enabled = !state.isBusy,
                        onClick = onSmartUnlock,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            RootxLogPanel(lines = state.unlockLog, minHeightDp = 135, maxHeightDp = 220)
            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    if (showLoginDialog) {
        XiaomiLoginDialog(
            initialQrMode = loginQrMode,
            onDismiss = { showLoginDialog = false },
            onTokenCaptured = onXiaomiTokenCaptured,
            onUnlockSessionCaptured = onXiaomiUnlockSessionCaptured,
            onMessage = onShowToast
        )
    }
}
