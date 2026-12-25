package com.example.ui.screens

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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.hardware.DeviceDiagnostics
import com.example.hardware.FirmwareArchiveReader
import kotlinx.coroutines.launch
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxScreenHeader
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ErrorGuideItem(val code: String, val title: String, val fix: String)

private val XIAOMI_ERROR_GUIDES = listOf(
    ErrorGuideItem(
        ":10025",
        "Xiaomi Account Parameter Error",
        "Happens when opening global.account.xiaomi.com directly without signed qs/callback parameters. Use the Web tab starting at new.c.mi.com/global/ OR sign in via Chrome and paste cookies in the Import tab."
    ),
    ErrorGuideItem(
        "100004",
        "Xiaomi Community Session Expired",
        "Your serviceToken expired or was revoked. Open Account Center and sign in again (or re-import fresh cookies from Chrome)."
    ),
    ErrorGuideItem(
        "20091 / 20041",
        "MIUI / HyperOS Bind Wait Error",
        "Ensure SIM mobile data is ON, Wi-Fi is OFF, and Mi Account is bound under Developer Options > Mi Unlock Status."
    ),
    ErrorGuideItem(
        "disallowed_useragent",
        "Google Sign-In Blocked in WebView",
        "Google blocks OAuth inside embedded Android WebViews. Sign in with Google on Chrome at new.c.mi.com/global/, then import your cookie in the Import tab."
    ),
    ErrorGuideItem(
        "FAILED (remote: unknown command)",
        "Unsupported Fastboot Command",
        "Older/newer bootloaders differ between 'flashing unlock' and 'oem unlock'. Our unified 'Unlock Bootloader' button falls back automatically."
    ),
    ErrorGuideItem(
        "FAILED (remote: partition doesn't exist)",
        "Wrong Boot/Slot Partition",
        "Check your active A/B slot first (Check Slot in Boot / Root Flash) and match boot vs init_boot for Android 13+ GKI devices."
    ),
    ErrorGuideItem(
        "BOOTLOOP",
        "Bootloop & Root Recovery",
        "If stuck after flashing a module or patched boot.img: boot to Fastboot and flash the original stock boot/init_boot.img, or boot into Safe Mode to disable Magisk/KernelSU/KernelSU Next modules."
    ),
    ErrorGuideItem(
        "USB_OTG",
        "USB OTG Not Detecting Target Phone",
        "Enable OTG in phone Settings (some OPPO/Realme/Vivo phones auto-disable it after 10 minutes), use a data-capable cable, and approve the Android USB permission prompt."
    ),
    ErrorGuideItem(
        "KSU_NEXT",
        "KernelSU / KernelSU Next Setup",
        "Always patch the exact matching init_boot.img (Android 13+) or boot.img from your installed firmware build version. Keep a verified SHA-256 stock backup before flashing."
    )
)

@Composable
fun RepairCenterScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onExportReport: () -> Unit,
    onAnalyzeApk: (Uri) -> Unit,
    onLoadInstalledApps: () -> Unit,
    onClearHistory: (String?) -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 0=Diagnostics, 1=APK Lab, 2=Apps, 3=Guides, 4=History
    var tab by remember { mutableIntStateOf(0) }
    var appSearch by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }
    var historyFilter by remember { mutableStateOf<String?>(null) }
    val timeFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onAnalyzeApk(uri)
    }

    LaunchedEffect(tab) {
        if (tab == 2 && state.installedApps.isEmpty()) onLoadInstalledApps()
        if (tab == 0 && state.diagnostics == null) onRefreshDiagnostics()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Repair & APK Lab",
            subtitle = "Diagnostics • APK Analyzer • Apps • Guides • History",
            onBack = onBack
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Diagnostics", "APK Lab", "Apps", "Guides", "History").forEachIndexed { idx, label ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (tab == idx) RootxPurple.copy(alpha = 0.34f) else RootxCardDark)
                        .border(1.dp, if (tab == idx) RootxMagenta else RootxBorderSubtle, RoundedCornerShape(12.dp))
                        .clickable { tab = idx }
                        .padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = label,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = if (tab == idx) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (tab == idx) RootxWhite else RootxMuted,
                        maxLines = 1
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (tab) {
                0 -> {
                    val diag = state.diagnostics
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RootxNeonButton(
                                label = "Refresh Diagnostics",
                                accent = RootxCyan,
                                onClick = onRefreshDiagnostics,
                                modifier = Modifier.weight(1f)
                            )
                            RootxNeonButton(
                                label = "Export Report",
                                accent = RootxGreen,
                                onClick = onExportReport
                            )
                        }
                    }
                    if (diag != null) {
                        item {
                            GlassCard(corner = 14.dp, borderAccent = RootxCyan, modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Storage, CPU & Memory", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RootxWhite)
                                    val usedStorage = (diag.storageTotalBytes - diag.storageFreeBytes).coerceAtLeast(0L)
                                    val sRatio = if (diag.storageTotalBytes > 0L) (usedStorage.toFloat() / diag.storageTotalBytes).coerceIn(0f, 1f) else 0f
                                    DiagLine("Internal Free", "${FirmwareArchiveReader.formatBytes(diag.storageFreeBytes)} / ${FirmwareArchiveReader.formatBytes(diag.storageTotalBytes)}")
                                    LinearProgressIndicator(progress = { sRatio }, color = RootxCyan, trackColor = RootxBorderSubtle, modifier = Modifier.fillMaxWidth().height(5.dp))

                                    val usedRam = (diag.ramTotalBytes - diag.ramFreeBytes).coerceAtLeast(0L)
                                    val rRatio = if (diag.ramTotalBytes > 0L) (usedRam.toFloat() / diag.ramTotalBytes).coerceIn(0f, 1f) else 0f
                                    Spacer(Modifier.height(4.dp))
                                    DiagLine("RAM Free", "${FirmwareArchiveReader.formatBytes(diag.ramFreeBytes)} / ${FirmwareArchiveReader.formatBytes(diag.ramTotalBytes)}")
                                    LinearProgressIndicator(progress = { rRatio }, color = RootxMagenta, trackColor = RootxBorderSubtle, modifier = Modifier.fillMaxWidth().height(5.dp))
                                    DiagLine("CPU Cores", "${diag.cpuCores} cores (${diag.chipset.abis})")
                                    DiagLine("Build Number", diag.buildNumber)
                                }
                            }
                        }
                        item {
                            GlassCard(corner = 14.dp, borderAccent = RootxGreen, modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text("Battery, USB & Developer Status", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RootxWhite)
                                    DiagLine("Battery Level", if (diag.batteryPercent >= 0) "${diag.batteryPercent}%" else "Unknown")
                                    DiagLine("Status / Health", "${diag.batteryStatus} • ${diag.batteryHealth}")
                                    DiagLine("Temp / Voltage", "${diag.batteryTempC}°C • ${diag.batteryVoltageMv} mV")
                                    DiagLine("USB Host (OTG)", if (diag.usbHostSupported) "Supported" else "Not reported")
                                    DiagLine("Developer Options", if (diag.developerOptionsEnabled) "Enabled" else "OFF")
                                    DiagLine("USB Debugging", if (diag.usbDebuggingEnabled) "Enabled" else "OFF")
                                    DiagLine("OEM Unlocking", diag.oemUnlockingEnabled)
                                    DiagLine("Root Environment", state.hostRootStatus?.let { "${it.rootManagerName} (${if (it.rootGranted) "Granted" else "Locked"})" } ?: "Checking")
                                    DiagLine("SELinux / Slot", state.hostRootStatus?.let { "${it.selinuxMode} • ${it.activeSlot}" } ?: "Unknown")
                                }
                            }
                        }
                        item {
                            RootxNeonCard(corner = 14.dp, borderAccent = RootxAmber, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Filled.Warning, contentDescription = null, tint = RootxAmber, modifier = Modifier.size(18.dp))
                                        Text("Health & Bootloop Hints", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxAmber)
                                    }
                                    diag.bootloopHints.forEach { hint ->
                                        Text("• $hint", fontFamily = SpaceGroteskFontFamily, fontSize = 11.5.sp, color = RootxWhite.copy(alpha = 0.88f))
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    item {
                        RootxNeonButton(
                            label = "Pick .apk File to Analyze",
                            accent = RootxMagenta,
                            enabled = !state.isBusy,
                            onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (state.isBusy) {
                        item { LinearProgressIndicator(color = RootxCyan, trackColor = RootxBorderSubtle, modifier = Modifier.fillMaxWidth().height(5.dp)) }
                    }
                    val apk = state.apkAnalysis
                    if (apk != null) {
                        item {
                            GlassCard(corner = 14.dp, borderAccent = RootxGreen, modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Filled.Android, contentDescription = null, tint = RootxGreen, modifier = Modifier.size(22.dp))
                                        Text(apk.appLabel, fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = RootxWhite)
                                    }
                                    DiagLine("Package", apk.packageName)
                                    DiagLine("Version", "${apk.versionName} (${apk.versionCode})")
                                    DiagLine("SDK", "min ${apk.minSdk} / target ${apk.targetSdk}")
                                    DiagLine("Size", FirmwareArchiveReader.formatBytes(apk.sizeBytes))
                                    DiagLine("ABIs", if (apk.abis.isEmpty()) "Universal / Java" else apk.abis.joinToString(", "))
                                    Text(
                                        text = "Integrity SHA-256: ${apk.sha256.take(36)}...",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = RootxCyan
                                    )
                                    Text(
                                        text = "Signature SHA-256: ${apk.signatureSha256.take(38)}...",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = RootxGreen
                                    )
                                    Text(
                                        text = "Permissions (${apk.permissions.size}): ${if (apk.permissions.isEmpty()) "None" else apk.permissions.take(12).joinToString(", ") { it.substringAfterLast('.') }}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = RootxMuted,
                                        lineHeight = 14.sp
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    RootxNeonButton(
                                        label = "Install APK",
                                        accent = RootxGreen,
                                        onClick = {
                                            if (!com.example.cloud.InAppApkUpdater.canInstallPackages(context)) {
                                                onShowToast("Allow 'Install Unknown Apps' for Unlock Tool, then tap Install again.")
                                                com.example.cloud.InAppApkUpdater.openInstallUnknownAppsSettings(context)
                                                return@RootxNeonButton
                                            }
                                            com.example.cloud.InAppApkUpdater.launchApkInstaller(context, File(apk.tempFilePath))
                                                .onFailure {
                                                    onShowToast("Install failed: ${it.message}")
                                                }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    } else {
                        item {
                            RootxNeonCard(corner = 12.dp, borderAccent = RootxPurple, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Select any .apk file via Android Storage Picker to inspect package name, version, min/target SDK, requested permissions, SHA-256 checksum, and launch the system installer.",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 11.5.sp,
                                    color = RootxMuted,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }
                2 -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = appSearch,
                                onValueChange = { appSearch = it },
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = RootxCyan) },
                                placeholder = { Text("Search installed apps...", fontSize = 12.sp, color = RootxMuted) },
                                textStyle = TextStyle(fontFamily = SpaceGroteskFontFamily, fontSize = 13.sp, color = RootxWhite),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = RootxCyan,
                                    unfocusedBorderColor = RootxBorderSubtle,
                                    focusedContainerColor = RootxCardDark,
                                    unfocusedContainerColor = RootxCardDark
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                RootxNeonButton(
                                    label = if (showSystemApps) "Showing All Apps" else "User Apps Only",
                                    accent = if (showSystemApps) RootxAmber else RootxCyan,
                                    onClick = { showSystemApps = !showSystemApps },
                                    modifier = Modifier.weight(1f)
                                )
                                RootxNeonButton(
                                    label = "Refresh",
                                    accent = RootxPurple,
                                    onClick = onLoadInstalledApps
                                )
                            }
                        }
                    }
                    val filtered = state.installedApps.filter { app ->
                        (showSystemApps || !app.isSystemApp) &&
                            (appSearch.isBlank() ||
                                app.label.contains(appSearch, ignoreCase = true) ||
                                app.packageName.contains(appSearch, ignoreCase = true))
                    }
                    items(filtered, key = { it.packageName }) { app ->
                        RootxNeonCard(
                            corner = 10.dp,
                            borderAccent = if (app.isSystemApp) RootxBorderSubtle else RootxCyan,
                            useRgb = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.Android, contentDescription = null, tint = if (app.isSystemApp) RootxMuted else RootxGreen, modifier = Modifier.size(20.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(app.label, fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = RootxWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${app.packageName} • v${app.versionName}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = RootxMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(if (app.isSystemApp) "SYS" else "APP", fontFamily = JetBrainsMonoFontFamily, fontSize = 9.5.sp, color = if (app.isSystemApp) RootxAmber else RootxCyan)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RootxNeonButton(
                                        label = "Info",
                                        accent = RootxCyan,
                                        horizontalPadding = 8.dp,
                                        verticalPadding = 6.dp,
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", app.packageName, null)
                                            }
                                            runCatching { context.startActivity(intent) }
                                                .onFailure { onShowToast("Cannot open app settings") }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    RootxNeonButton(
                                        label = "Export APK",
                                        accent = RootxGreen,
                                        horizontalPadding = 8.dp,
                                        verticalPadding = 6.dp,
                                        onClick = {
                                            scope.launch {
                                                DeviceDiagnostics.exportInstalledApkToCache(context, app.packageName)
                                                    .onSuccess { file ->
                                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                                        val share = Intent(Intent.ACTION_SEND).apply {
                                                            type = "application/vnd.android.package-archive"
                                                            putExtra(Intent.EXTRA_STREAM, uri)
                                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        }
                                                        runCatching { context.startActivity(Intent.createChooser(share, "Export ${app.label} APK")) }
                                                            .onFailure { onShowToast("Share failed: ${it.message}") }
                                                    }
                                                    .onFailure { onShowToast(it.message ?: "APK export blocked") }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!app.isSystemApp) {
                                        RootxNeonButton(
                                            label = "Remove",
                                            accent = RootxRed,
                                            horizontalPadding = 8.dp,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                val intent = Intent(Intent.ACTION_DELETE).apply {
                                                    data = Uri.fromParts("package", app.packageName, null)
                                                }
                                                runCatching { context.startActivity(intent) }
                                                    .onFailure { onShowToast("Cannot uninstall app") }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                3 -> {
                    item {
                        Text(
                            text = "Error Code & Troubleshooting Guide",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = RootxWhite
                        )
                    }
                    items(XIAOMI_ERROR_GUIDES, key = { it.code }) { guide ->
                        GlassCard(corner = 12.dp, borderAccent = RootxCyan, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RootxMagenta, modifier = Modifier.size(16.dp))
                                    Text(guide.code, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = RootxMagenta)
                                }
                                Text(guide.title, fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = RootxWhite)
                                Text(guide.fix, fontFamily = SpaceGroteskFontFamily, fontSize = 11.sp, lineHeight = 16.sp, color = RootxWhite.copy(alpha = 0.84f))
                            }
                        }
                    }
                }
                else -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(null to "All", "OPERATION" to "Ops", "BACKUP" to "Backups", "FIRMWARE" to "Firmware").forEach { (cat, label) ->
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (historyFilter == cat) RootxCyan.copy(alpha = 0.25f) else RootxCardDark)
                                        .border(1.dp, if (historyFilter == cat) RootxCyan else RootxBorderSubtle, RoundedCornerShape(10.dp))
                                        .clickable { historyFilter = cat }
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Text(label, fontFamily = SpaceGroteskFontFamily, fontSize = 11.5.sp, color = if (historyFilter == cat) RootxWhite else RootxMuted)
                                }
                            }
                        }
                    }
                    item {
                        RootxNeonButton(
                            label = "Clear Visible History",
                            accent = RootxRed,
                            enabled = state.historyEntries.isNotEmpty(),
                            onClick = { onClearHistory(historyFilter) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val shown = state.historyEntries.filter { historyFilter == null || it.category == historyFilter }
                    if (shown.isEmpty()) {
                        item {
                            Text(
                                text = "No history entries yet. Real operations, root checks, logins, and backups appear here automatically.",
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 12.sp,
                                color = RootxMuted,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        items(shown, key = { it.id }) { entry ->
                            RootxNeonCard(
                                corner = 10.dp,
                                borderAccent = if (entry.success) RootxGreen else RootxRed,
                                useRgb = false,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (entry.success) Icons.Filled.CheckCircle else Icons.Filled.DeleteOutline,
                                        contentDescription = null,
                                        tint = if (entry.success) RootxGreen else RootxRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${entry.title}  [${entry.category}]", fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = RootxWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(entry.detail, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = RootxMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(timeFmt.format(Date(entry.timestampMillis)), fontFamily = JetBrainsMonoFontFamily, fontSize = 9.5.sp, color = RootxCyan)
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = RootxMuted)
        Text(value, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = RootxWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
