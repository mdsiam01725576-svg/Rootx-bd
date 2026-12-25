package com.example.ui.screens

import android.content.Context
import android.content.Intent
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
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hardware.HostRootManager
import com.example.hardware.TerminalLevel
import com.example.hardware.TerminalLine
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxLogPanel
import com.example.ui.components.RootxNeonButton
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
import kotlinx.coroutines.launch

/**
 * Clean, legitimate Root Manager & SU Shell for already-rooted devices
 * (Magisk / KernelSU / APatch). Contains no temp-root exploit placeholders.
 */
@Composable
fun RootHubScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onCheckHostRoot: (Boolean) -> Unit,
    onOpenBootLab: () -> Unit,
    onLoadInstalledApps: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableIntStateOf(0) } // 0=Manager, 1=SU Shell
    val kernel = remember { HostRootManager.readHostKernelProfile() }
    val root = state.hostRootStatus
    val shellLogs = remember { mutableStateListOf<TerminalLine>() }
    var shellInput by remember { mutableStateOf("") }
    var shellBusy by remember { mutableStateOf(false) }

    val policyPrefs = remember(context) {
        context.getSharedPreferences("rootx_su_policies", Context.MODE_PRIVATE)
    }
    val grantedPackages = remember {
        mutableStateMapOf<String, Boolean>().apply {
            policyPrefs.all.forEach { (k, v) -> if (v is Boolean) put(k, v) }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 0 && state.installedApps.isEmpty()) {
            onLoadInstalledApps()
        }
    }

    fun runSuCmd(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty() || shellBusy) return
        shellBusy = true
        shellLogs.add(TerminalLine("# $trimmed", TerminalLevel.CYAN))
        scope.launch {
            val res = HostRootManager.executeSuShell(trimmed)
            shellBusy = false
            res.onSuccess { out ->
                out.lineSequence().take(40).forEach { line ->
                    shellLogs.add(TerminalLine(line, TerminalLevel.SUCCESS))
                }
            }.onFailure { err ->
                shellLogs.add(TerminalLine(err.localizedMessage ?: "su error", TerminalLevel.ERROR))
            }
        }
    }

    fun launchInstalledManager() {
        val candidates = listOf(
            "com.topjohnwu.magisk",
            "com.rifsxd.ksunext",
            "me.weishu.kernelsu",
            "me.bmax.apatch"
        )
        val pm = context.packageManager
        val intent = candidates.firstNotNullOfOrNull { pm.getLaunchIntentForPackage(it) }
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } else {
            onShowToast("Install Magisk, KernelSU, or APatch to manage root privileges.")
        }
    }

    val statusColor = when {
        root?.rootGranted == true -> RootxGreen
        root?.suBinaryFound == true -> RootxAmber
        else -> RootxCyan
    }
    val statusBadge = when {
        root?.rootGranted == true -> "REAL SU"
        root?.suBinaryFound == true -> "SU FOUND"
        else -> "NO ROOT"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF17120A), RootxBg, Color(0xFF070605)))
            )
    ) {
        RootxScreenHeader(
            title = "Root Hub & Manager",
            subtitle = "Kernel ${kernel.majorMinor} • Magisk / KernelSU / APatch",
            onBack = onBack
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RootHubTab("Root Manager", Icons.Filled.AdminPanelSettings, activeTab == 0, RootxGreen, Modifier.weight(1f)) { activeTab = 0 }
            RootHubTab("SU Shell", Icons.Filled.Terminal, activeTab == 1, RootxMagenta, Modifier.weight(1f)) { activeTab = 1 }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeTab == 0) {
                item {
                    GlassCard(
                        corner = 14.dp,
                        borderAccent = statusColor,
                        useRgb = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.Security, contentDescription = null, tint = statusColor, modifier = Modifier.size(18.dp))
                                    Text("Built-In Root Manager", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = RootxWhite)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(statusColor.copy(alpha = 0.18f))
                                        .border(1.dp, statusColor.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(statusBadge, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, color = statusColor)
                                }
                            }
                            HubRow("Backend", root?.rootManagerName ?: "Checking...")
                            HubRow("SELinux / Slot", "${root?.selinuxMode ?: "—"} • ${root?.activeSlot ?: "—"}")
                            HubRow("su Path", root?.suPath ?: "Not found")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                RootxNeonButton(
                                    label = if (root?.rootGranted == true) "Refresh SU" else "Request Root",
                                    accent = if (root?.rootGranted == true) RootxGreen else RootxMagenta,
                                    verticalPadding = 8.dp,
                                    onClick = { onCheckHostRoot(true) },
                                    modifier = Modifier.weight(1f).testTag("root_hub_request_su_button")
                                )
                                RootxNeonButton(
                                    label = "Open Manager",
                                    accent = RootxCyan,
                                    verticalPadding = 8.dp,
                                    onClick = { launchInstalledManager() },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Live Kernel Info Card
                item {
                    GlassCard(
                        corner = 14.dp,
                        borderAccent = RootxCyan,
                        useRgb = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Memory, contentDescription = null, tint = RootxCyan, modifier = Modifier.size(18.dp))
                                Text(kernel.familyLabel, fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RootxWhite)
                            }
                            HubRow("Kernel", kernel.release)
                            HubRow("Android / Patch", "Android ${kernel.androidVersion} • ${kernel.securityPatch}")
                            HubRow("Target Partition", "${kernel.targetPartition} • ${kernel.abi}")
                            HubRow("Recommended", kernel.recommendedManagers)
                            Spacer(Modifier.height(2.dp))
                            RootxNeonButton(
                                label = "Open Boot Image Lab",
                                accent = RootxPurple,
                                verticalPadding = 8.dp,
                                onClick = onOpenBootLab,
                                modifier = Modifier.fillMaxWidth().testTag("root_hub_open_boot_lab")
                            )
                        }
                    }
                }

                if (!root?.moduleDetails.isNullOrEmpty()) {
                    item {
                        GlassCard(corner = 12.dp, borderAccent = RootxPurple, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Active Modules (${root!!.moduleDetails.size})", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = RootxCyan)
                                root.moduleDetails.forEach { m ->
                                    Text("• ${m.name} v${m.version}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = RootxWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ROOTX App Policies (${grantedPackages.values.count { it }} allowed)",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = RootxWhite
                        )
                        Text(
                            text = "Refresh",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = RootxCyan,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { onLoadInstalledApps() }
                                .padding(horizontal = 8.dp, vertical = 14.dp)
                        )
                    }
                }

                if (state.installedApps.isEmpty()) {
                    item {
                        GlassCard(corner = 12.dp, borderAccent = RootxBorderSubtle, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Tap Refresh to load installed apps for root policy tracking.",
                                fontSize = 11.sp,
                                color = RootxMuted,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(
                        items = state.installedApps.take(40),
                        key = { "su_app_${it.packageName}" }
                    ) { app ->
                        val allowed = grantedPackages[app.packageName] == true
                        GlassCard(
                            corner = 10.dp,
                            borderAccent = if (allowed) RootxGreen else RootxBorderSubtle,
                            useRgb = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = RootxWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, fontFamily = JetBrainsMonoFontFamily, fontSize = 9.5.sp, color = RootxMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Switch(
                                    checked = allowed,
                                    onCheckedChange = { checked ->
                                        grantedPackages[app.packageName] = checked
                                        policyPrefs.edit().putBoolean(app.packageName, checked).apply()
                                        onShowToast("${app.label}: ${if (checked) "ALLOWED" else "DENIED"}")
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = RootxBg,
                                        checkedTrackColor = RootxGreen,
                                        uncheckedThumbColor = RootxMuted,
                                        uncheckedTrackColor = RootxCardDark
                                    )
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    GlassCard(corner = 14.dp, borderAccent = RootxMagenta, useRgb = false, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Quick Root Commands", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = RootxCyan)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "id" to "id",
                                    "kernel" to "uname -a",
                                    "selinux" to "getenforce",
                                    "slot" to "getprop ro.boot.slot_suffix",
                                    "df -h" to "df -h /data",
                                    "modules" to "ls /data/adb/modules"
                                ).forEach { (label, cmd) ->
                                    RootxNeonButton(
                                        label = label,
                                        accent = RootxCyan,
                                        enabled = !shellBusy,
                                        horizontalPadding = 12.dp,
                                        verticalPadding = 8.dp,
                                        onClick = { runSuCmd(cmd) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = shellInput,
                                onValueChange = { shellInput = it },
                                singleLine = true,
                                placeholder = { Text("Enter su command (e.g. getprop ro.product.device)", fontSize = 11.5.sp, color = RootxMuted) },
                                textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, color = RootxWhite),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = RootxMagenta,
                                    unfocusedBorderColor = RootxBorderSubtle,
                                    focusedTextColor = RootxWhite,
                                    unfocusedTextColor = RootxWhite
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                RootxNeonButton(
                                    label = if (shellBusy) "Running..." else "Run as Root",
                                    accent = RootxGreen,
                                    enabled = !shellBusy && shellInput.isNotBlank(),
                                    verticalPadding = 8.dp,
                                    onClick = { runSuCmd(shellInput) },
                                    modifier = Modifier.weight(1f)
                                )
                                RootxNeonButton(
                                    label = "Clear",
                                    accent = RootxRed,
                                    verticalPadding = 8.dp,
                                    onClick = { shellLogs.clear() }
                                )
                            }
                        }
                    }
                }
                item {
                    RootxLogPanel(lines = shellLogs, minHeightDp = 220, maxHeightDp = 340)
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun RootHubTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else RootxCardDark)
            .border(1.dp, if (selected) accent else RootxBorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) accent else RootxMuted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontFamily = SpaceGroteskFontFamily, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 11.5.sp, color = if (selected) RootxWhite else RootxMuted, maxLines = 1)
    }
}

@Composable
private fun HubRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = RootxMuted)
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            color = RootxWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 10.dp)
        )
    }
}
