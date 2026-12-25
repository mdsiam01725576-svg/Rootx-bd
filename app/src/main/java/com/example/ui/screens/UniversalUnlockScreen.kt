package com.example.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxLogPanel
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxScreenHeader
import com.example.ui.components.UsbStatusBanner
import com.example.ui.components.copyToClipboard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxElectricBlue
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMiOrange
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

private data class BrandUnlockGuide(
    val id: String,
    val name: String,
    val modeHint: String,
    val steps: String,
    val supportsStandardFastboot: Boolean = true,
    val extraCommand: String? = null,
    val extraLabel: String? = null
)

private val UNIVERSAL_BRANDS = listOf(
    BrandUnlockGuide(
        id = "pixel",
        name = "Google Pixel",
        modeHint = "Power + Vol Down -> Fastboot Mode",
        steps = "1. Enable Developer Options > OEM Unlocking.\n2. Boot to Fastboot Mode & plug via USB OTG.\n3. Check unlock ability, then tap 'Unlock Bootloader'.",
        extraCommand = "flashing get_unlock_ability",
        extraLabel = "Check Unlock Ability"
    ),
    BrandUnlockGuide(
        id = "oneplus",
        name = "OnePlus",
        modeHint = "Power + Vol Up + Vol Down -> Fastboot",
        steps = "1. Enable OEM Unlocking & USB Debugging.\n2. Boot to Fastboot Mode.\n3. Tap 'Unlock Bootloader' (runs 'flashing unlock' -> fallback 'oem unlock').",
        extraCommand = "oem device-info",
        extraLabel = "Read Device Info"
    ),
    BrandUnlockGuide(
        id = "motorola",
        name = "Motorola",
        modeHint = "Power + Vol Down -> Fastboot Mode",
        steps = "1. Enable OEM Unlocking.\n2. Tap 'Get Unlock Data' to copy the string for Motorola's official portal.\n3. After obtaining your official unlock key, unlock in Fastboot.",
        extraCommand = "oem get_unlock_data",
        extraLabel = "Get Unlock Data"
    ),
    BrandUnlockGuide(
        id = "nothing",
        name = "Nothing",
        modeHint = "Power + Vol Down -> Fastboot Mode",
        steps = "1. Enable Developer Options > OEM Unlocking.\n2. Boot to Fastboot Mode & connect via OTG.\n3. Tap 'Unlock Bootloader' and confirm on the phone screen.",
        extraCommand = "flashing get_unlock_ability",
        extraLabel = "Check Unlock Ability"
    ),
    BrandUnlockGuide(
        id = "realme_oppo",
        name = "Realme / OPPO",
        modeHint = "In-Depth Test APK -> Fastboot Mode",
        steps = "1. Most Realme/OPPO devices require the official In-Depth Test APK first.\n2. Once phone boots to Fastboot, tap 'Unlock Bootloader' below.",
        extraCommand = "oem device-info",
        extraLabel = "Read Device Info"
    ),
    BrandUnlockGuide(
        id = "asus_sony",
        name = "Asus / Sony",
        modeHint = "Official Unlock App / Key Required",
        steps = "1. Asus uses the official Unlock Tool app; Sony uses an unlock key from Sony Developer portal.\n2. Once ready in Fastboot Mode, inspect status & send unlock command here.",
        extraCommand = "oem device-info",
        extraLabel = "Read Device Info"
    ),
    BrandUnlockGuide(
        id = "samsung",
        name = "Samsung",
        modeHint = "Download Mode (Not Standard Fastboot)",
        steps = "Samsung uses Download Mode (Odin/Heimdall), NOT Fastboot:\n1. Enable Developer Options > OEM Unlocking.\n2. Power off, hold Vol+ & Vol- while plugging USB cable.\n3. Long-press Vol+ to confirm Device Unlock Mode (erases all data).",
        supportsStandardFastboot = false
    ),
    BrandUnlockGuide(
        id = "generic",
        name = "Generic / Other",
        modeHint = "Standard AOSP / Android Fastboot",
        steps = "For Nokia, Fairphone, Lenovo, Tecno/Infinix (some models), and other unlockable Android phones:\n1. Enable OEM Unlocking.\n2. Connect in Fastboot Mode via USB OTG.\n3. Tap 'Unlock Bootloader' (smart 'flashing unlock' -> 'oem unlock').",
        extraCommand = "flashing get_unlock_ability",
        extraLabel = "Check Unlock Ability"
    )
)

@Composable
fun UniversalUnlockScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onScanUsb: () -> Unit,
    onReadDevice: () -> Unit,
    onSmartUnlock: () -> Unit,
    onUnlockCritical: () -> Unit,
    onRunCustomCommand: (String) -> Unit,
    onRebootFastboot: () -> Unit,
    onRebootSystem: () -> Unit,
    onOpenXiaomiUnlock: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedBrand by remember { mutableStateOf(UNIVERSAL_BRANDS.first()) }
    var confirmUnlock by remember { mutableStateOf(false) }

    val fbDevice = state.usbDevices.firstOrNull { it.hasFastbootInterface }
    val adbDevice = state.usbDevices.firstOrNull { it.hasAdbInterface }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Universal BL Unlock",
            subtitle = "All Rootable Android Brands (Non-Xiaomi Hub)",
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
                onGrantUsb = onScanUsb,
                onScanUsb = onScanUsb
            )

            // Quick switch card to keep Xiaomi/Redmi/POCO clearly separate
            RootxNeonCard(
                corner = 12.dp,
                borderAccent = RootxMiOrange,
                useRgb = false,
                onClick = onOpenXiaomiUnlock,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Using Xiaomi / Redmi / POCO?",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = RootxMiOrange
                        )
                        Text(
                            text = "Xiaomi unlock stays separate with Mi Account + encryptData.",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 10.5.sp,
                            color = RootxWhite.copy(alpha = 0.85f)
                        )
                    }
                    RootxNeonButton(
                        label = "Mi Unlock",
                        accent = RootxMiOrange,
                        horizontalPadding = 10.dp,
                        verticalPadding = 8.dp,
                        onClick = onOpenXiaomiUnlock
                    )
                }
            }

            // Brand Selector Pills
            Text(
                text = "Select Device Brand",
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
                UNIVERSAL_BRANDS.forEach { brand ->
                    val active = brand.id == selectedBrand.id
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) RootxElectricBlue.copy(alpha = 0.28f) else RootxCardDark)
                            .border(1.dp, if (active) RootxCyan else RootxBorderSubtle, RoundedCornerShape(12.dp))
                            .clickable { selectedBrand = brand }
                            .padding(horizontal = 14.dp)
                    ) {
                        Text(
                            text = brand.name,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp,
                            color = if (active) RootxWhite else RootxMuted,
                            maxLines = 1
                        )
                    }
                }
            }

            // Brand Instructions Card
            GlassCard(corner = 14.dp, borderAccent = RootxCyan, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${selectedBrand.name} — ${selectedBrand.modeHint}",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = RootxCyan
                    )
                    Text(
                        text = selectedBrand.steps,
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.5.sp,
                        color = RootxWhite.copy(alpha = 0.88f)
                    )
                }
            }

            // Target Status & Action Card
            GlassCard(corner = 14.dp, borderAccent = RootxMagenta, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.LockOpen, contentDescription = null, tint = RootxMagenta, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Device Status & Fastboot Actions",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = RootxWhite
                        )
                    }
                    Text(
                        text = "Product: ${state.universalProduct ?: "—"}  •  Unlocked: ${state.universalUnlocked ?: "—"}  •  Slot: ${state.universalSlot ?: "—"}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = if (state.universalUnlocked.equals("yes", ignoreCase = true)) RootxGreen else RootxCyan,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!state.universalUnlockData.isNullOrBlank()) {
                        RootxNeonButton(
                            label = "Copy Unlock Data",
                            accent = RootxGreen,
                            onClick = {
                                copyToClipboard(context, "unlock_data", state.universalUnlockData)
                                onShowToast("Unlock data copied to clipboard")
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RootxNeonButton(
                            label = "Read Status",
                            accent = RootxCyan,
                            enabled = !state.isBusy && selectedBrand.supportsStandardFastboot,
                            onClick = onReadDevice,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedBrand.extraCommand != null && selectedBrand.extraLabel != null) {
                            RootxNeonButton(
                                label = selectedBrand.extraLabel!!,
                                accent = RootxElectricBlue,
                                enabled = !state.isBusy && selectedBrand.supportsStandardFastboot,
                                onClick = { onRunCustomCommand(selectedBrand.extraCommand!!) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (state.isBusy) {
                        LinearProgressIndicator(
                            color = RootxMagenta,
                            trackColor = RootxBorderSubtle,
                            modifier = Modifier.fillMaxWidth().height(5.dp)
                        )
                    }

                    if (selectedBrand.supportsStandardFastboot) {
                        RootxNeonButton(
                            label = "Unlock Bootloader",
                            accent = RootxMagenta,
                            enabled = !state.isBusy,
                            onClick = { confirmUnlock = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RootxNeonButton(
                                label = "Unlock Critical",
                                accent = RootxPurple,
                                enabled = !state.isBusy,
                                verticalPadding = 8.dp,
                                onClick = onUnlockCritical,
                                modifier = Modifier.weight(1f)
                            )
                            RootxNeonButton(
                                label = "Reboot System",
                                accent = RootxGreen,
                                enabled = !state.isBusy,
                                verticalPadding = 8.dp,
                                onClick = onRebootSystem,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        RootxNeonButton(
                            label = "Reboot Bootloader",
                            accent = RootxAmber,
                            enabled = !state.isBusy,
                            verticalPadding = 8.dp,
                            onClick = onRebootFastboot,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        RootxNeonCard(corner = 10.dp, borderAccent = RootxAmber, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = RootxAmber, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Samsung devices do not expose standard Fastboot. Follow the hardware Download Mode steps above.",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 11.sp,
                                    color = RootxWhite.copy(alpha = 0.88f)
                                )
                            }
                        }
                    }
                }
            }

            RootxLogPanel(lines = state.universalUnlockLog, minHeightDp = 150, maxHeightDp = 240)
            Spacer(Modifier.height(14.dp))
        }
    }

    if (confirmUnlock) {
        AlertDialog(
            containerColor = RootxCardDark,
            onDismissRequest = { confirmUnlock = false },
            title = {
                Text(
                    "Unlock ${selectedBrand.name} Bootloader?",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = RootxRed
                )
            },
            text = {
                Text(
                    "Unlocking the bootloader will FACTORY RESET (wipe all user data) on the connected device. Confirm on the target phone screen using Volume/Power buttons.\n\nApp sends 'flashing unlock' and falls back to 'oem unlock' automatically if needed.",
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 12.5.sp,
                    color = RootxWhite
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmUnlock = false; onSmartUnlock() }) {
                    Text("Unlock Now", color = RootxMagenta, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnlock = false }) {
                    Text("Cancel", color = RootxMuted)
                }
            }
        )
    }
}
