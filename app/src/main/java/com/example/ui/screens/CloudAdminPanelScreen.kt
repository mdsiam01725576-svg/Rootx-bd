package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cloud.CloudAppConfig
import com.example.cloud.CloudAuditLog
import com.example.cloud.CloudBoundDevice
import com.example.cloud.CloudFeatureCatalog
import com.example.cloud.CloudLicenseKey
import com.example.cloud.FirestoreLicenseRepository
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxScreenHeader
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun genCloudKey(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val rng = SecureRandom()
    fun part() = buildString { repeat(4) { append(chars[rng.nextInt(chars.length)]) } }
    return "ROOTX-${part()}-${part()}-${part()}"
}

@Composable
fun CloudAdminPanelScreen(
    repo: FirestoreLicenseRepository,
    onBack: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableIntStateOf(0) } // 0=Keys, 1=Devices, 2=Config, 3=Logs
    var isBusy by remember { mutableStateOf(false) }
    var lastPlainKey by remember { mutableStateOf<String?>(null) }

    val keys by remember(repo) {
        repo.observeKeys().catch { e ->
            if (e is CancellationException) throw e
            emit(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val devices by remember(repo) {
        repo.observeDevices().catch { e ->
            if (e is CancellationException) throw e
            emit(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val liveConfig by remember(repo) {
        repo.observeConfig().catch { e ->
            if (e is CancellationException) throw e
            emit(CloudAppConfig())
        }
    }.collectAsStateWithLifecycle(initialValue = CloudAppConfig())

    val logs by remember(repo) {
        repo.observeAuditLogs().catch { e ->
            if (e is CancellationException) throw e
            emit(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    fun copyKey(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("ROOTX BD License Key", text))
        onShowToast("Copied: $text")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Owner Admin Console",
            subtitle = "Keys: ${keys.size} • Devices: ${devices.size} • Live Cloud Sync",
            onBack = onBack
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Keys", "Devices", "Config", "Logs").forEachIndexed { idx, label ->
                RootxNeonButton(
                    label = label,
                    accent = if (activeTab == idx) RootxCyan else RootxBorderSubtle,
                    onClick = { activeTab = idx },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (activeTab) {
            0 -> AdminKeysSection(
                keys = keys,
                devices = devices,
                isBusy = isBusy,
                lastPlainKey = lastPlainKey,
                onCopy = ::copyKey,
                onDismissPlainKey = { lastPlainKey = null },
                onCreate = { raw, label, maxD, days ->
                    scope.launch {
                        isBusy = true
                        val res = repo.createLicenseKey(raw, label, maxD, days)
                        isBusy = false
                        if (res.isSuccess) {
                            lastPlainKey = raw.trim()
                            onShowToast("License key created!")
                        } else onShowToast(res.exceptionOrNull()?.localizedMessage ?: "Create failed")
                    }
                },
                onRotate = { item, newRaw ->
                    scope.launch {
                        isBusy = true
                        val res = repo.rotateLicenseKey(item, newRaw)
                        isBusy = false
                        if (res.isSuccess) {
                            lastPlainKey = newRaw.trim()
                            onShowToast("Key rotated! Old phone will lock on resume.")
                        } else onShowToast(res.exceptionOrNull()?.localizedMessage ?: "Rotate failed")
                    }
                },
                onToggleActive = { item ->
                    scope.launch {
                        isBusy = true
                        val res = repo.toggleKeyActive(item)
                        isBusy = false
                        onShowToast(if (res.isSuccess) "Key updated." else res.exceptionOrNull()?.localizedMessage ?: "Failed")
                    }
                },
                onDelete = { item ->
                    scope.launch {
                        isBusy = true
                        val res = repo.deleteLicenseKey(item)
                        isBusy = false
                        onShowToast(if (res.isSuccess) "Key deleted." else res.exceptionOrNull()?.localizedMessage ?: "Failed")
                    }
                }
            )
            1 -> AdminDevicesSection(
                devices = devices,
                onRemove = { dev ->
                    scope.launch {
                        isBusy = true
                        val res = repo.removeDevice(dev)
                        isBusy = false
                        onShowToast(if (res.isSuccess) "Device ${dev.shortDeviceId} removed." else res.exceptionOrNull()?.localizedMessage ?: "Failed")
                    }
                },
                onSetBanned = { dev, banned ->
                    scope.launch {
                        isBusy = true
                        val res = repo.setDeviceBanned(dev, banned)
                        isBusy = false
                        onShowToast(
                            if (res.isSuccess) {
                                if (banned) "Device banned." else "Device unbanned."
                            } else res.exceptionOrNull()?.localizedMessage ?: "Failed"
                        )
                    }
                }
            )
            2 -> AdminConfigSection(
                liveConfig = liveConfig,
                isBusy = isBusy,
                onSave = { maint, msg, ver, updUrl, updMsg, forceUpd, sha256, disabled ->
                    val trimmedUrl = updUrl.trim()
                    if (trimmedUrl.isNotEmpty() && !trimmedUrl.startsWith("https://", ignoreCase = true)) {
                        onShowToast("Use an https:// direct .apk link for online auto-update.")
                        return@AdminConfigSection
                    }
                    scope.launch {
                        isBusy = true
                        val res = repo.saveAppConfig(
                            maintenanceMode = maint,
                            maintenanceMessage = msg,
                            latestVersion = ver,
                            disabledFeatures = disabled,
                            updateUrl = trimmedUrl,
                            updateMessage = updMsg,
                            forceUpdate = forceUpd,
                            apkSha256 = sha256
                        )
                        isBusy = false
                        onShowToast(if (res.isSuccess) "Update & config published live!" else res.exceptionOrNull()?.localizedMessage ?: "Save failed")
                    }
                }
            )
            else -> AdminLogsSection(logs = logs)
        }
    }
}

@Composable
private fun AdminKeysSection(
    keys: List<CloudLicenseKey>,
    devices: List<CloudBoundDevice>,
    isBusy: Boolean,
    lastPlainKey: String?,
    onCopy: (String) -> Unit,
    onDismissPlainKey: () -> Unit,
    onCreate: (String, String, Int, Int) -> Unit,
    onRotate: (CloudLicenseKey, String) -> Unit,
    onToggleActive: (CloudLicenseKey) -> Unit,
    onDelete: (CloudLicenseKey) -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }
    var rotateItem by remember { mutableStateOf<CloudLicenseKey?>(null) }
    var deleteItem by remember { mutableStateOf<CloudLicenseKey?>(null) }
    val fmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US) }
    val boundCountByKey = remember(devices) {
        devices.filter { it.status == "ACTIVE" }.groupingBy { it.licenseKeyId }.eachCount()
    }
    val nowMs = System.currentTimeMillis()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            RootxNeonButton(
                label = "Create Key (1d / Multi-User / Unlimited)",
                accent = RootxGreen,
                enabled = !isBusy,
                onClick = { showCreate = true },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (!lastPlainKey.isNullOrBlank()) {
            item {
                GlassCard(corner = 12.dp, borderAccent = RootxGreen, useRgb = true, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Copy & Share Key (stored hashed in cloud)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RootxGreen)
                        Text(lastPlainKey, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = RootxWhite)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RootxNeonButton(label = "Copy Key", accent = RootxCyan, onClick = { onCopy(lastPlainKey) }, modifier = Modifier.weight(1f))
                            RootxNeonButton(label = "Done", accent = RootxPurple, onClick = onDismissPlainKey, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (keys.isEmpty()) {
            item {
                GlassCard(corner = 12.dp, borderAccent = RootxBorderSubtle, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No keys yet. Tap 'Create License Key' to issue your first key.",
                        fontSize = 12.sp,
                        color = RootxMuted,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        }
        items(keys, key = { it.id }) { item ->
            val isExpired = item.expiresAtMillis in 1L..nowMs
            val statusText = when {
                !item.active -> "DISABLED"
                isExpired -> "EXPIRED"
                else -> "ACTIVE • v${item.keyVersion}"
            }
            val statusColor = when {
                !item.active -> RootxRed
                isExpired -> RootxAmber
                else -> RootxGreen
            }
            val used = boundCountByKey[item.id] ?: 0
            val limitLabel = if (item.maxDevices >= 500L) "$used / Unlimited" else "$used / ${item.maxDevices} device(s)"
            GlassCard(
                corner = 12.dp,
                borderAccent = if (item.active && !isExpired) RootxCyan else statusColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(item.label.ifBlank { item.keyHint }, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RootxWhite)
                        CloudPill(statusText, statusColor)
                    }
                    CloudRow("Hint", item.keyHint)
                    CloudRow("Users", limitLabel)
                    CloudRow("Expiry", if (item.expiresAtMillis > 0L) fmt.format(Date(item.expiresAtMillis)) else "Lifetime")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RootxNeonButton(label = "Rotate", accent = RootxAmber, onClick = { rotateItem = item }, modifier = Modifier.weight(1f))
                        RootxNeonButton(label = if (item.active) "Disable" else "Enable", accent = if (item.active) RootxRed else RootxGreen, onClick = { onToggleActive(item) }, modifier = Modifier.weight(1f))
                        RootxNeonButton(label = "Delete", accent = RootxRed, onClick = { deleteItem = item }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    if (showCreate) {
        var keyText by remember { mutableStateOf(genCloudKey()) }
        var label by remember { mutableStateOf("") }
        var days by remember { mutableIntStateOf(1) }
        var maxUsers by remember { mutableIntStateOf(1) }
        var customLimit by remember { mutableStateOf("1") }
        AlertDialog(
            containerColor = RootxCardDark,
            titleContentColor = RootxWhite,
            textContentColor = RootxWhite,
            onDismissRequest = { showCreate = false },
            title = { Text("New License Key", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = keyText, onValueChange = { keyText = it }, singleLine = true,
                        label = { Text("Key / Password (manual or random)") },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxCyan, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                        modifier = Modifier.fillMaxWidth()
                    )
                    RootxNeonButton(label = "Random Key", accent = RootxMagenta, verticalPadding = 7.dp, onClick = { keyText = genCloudKey() }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = label, onValueChange = { label = it }, singleLine = true,
                        label = { Text("Buyer / Label") },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxCyan, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Expiry Duration", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RootxCyan)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1 to "1d", 7 to "7d", 30 to "30d", 90 to "90d", 0 to "Life").forEach { (d, lbl) ->
                            RootxNeonButton(
                                label = lbl,
                                accent = if (days == d) RootxGreen else RootxBorderSubtle,
                                horizontalPadding = 4.dp,
                                verticalPadding = 7.dp,
                                onClick = { days = d },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text(
                        text = if (days > 0) "Expires: ${fmt.format(Date(System.currentTimeMillis() + days * 86_400_000L))}" else "Expires: Never (Lifetime)",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = RootxGreen
                    )
                    Text("User / Device Limit", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RootxMagenta)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1 to "1", 2 to "2", 3 to "3", 5 to "5", 500 to "Unlim").forEach { (lim, lbl) ->
                            RootxNeonButton(
                                label = lbl,
                                accent = if (maxUsers == lim) RootxMagenta else RootxBorderSubtle,
                                horizontalPadding = 4.dp,
                                verticalPadding = 7.dp,
                                onClick = { maxUsers = lim; customLimit = lim.toString() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customLimit,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(3)
                            customLimit = digits
                            maxUsers = digits.toIntOrNull()?.coerceIn(1, 500) ?: 1
                        },
                        singleLine = true,
                        label = { Text("Custom Limit (1–500; 500 = Unlimited)") },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxMagenta, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showCreate = false; onCreate(keyText, label, maxUsers.coerceIn(1, 500), days) }) {
                    Text("CREATE", color = RootxGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("CANCEL", color = RootxMuted) }
            }
        )
    }

    rotateItem?.let { target ->
        var newKey by remember(target.id) { mutableStateOf(genCloudKey()) }
        AlertDialog(
            containerColor = RootxCardDark,
            titleContentColor = RootxWhite,
            textContentColor = RootxWhite,
            onDismissRequest = { rotateItem = null },
            title = { Text("Rotate Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Old phone will be locked out immediately on next check.", fontSize = 12.sp, color = RootxMuted)
                    OutlinedTextField(
                        value = newKey, onValueChange = { newKey = it }, singleLine = true,
                        label = { Text("New Key") },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxAmber, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                        modifier = Modifier.fillMaxWidth()
                    )
                    RootxNeonButton(label = "Random", accent = RootxMagenta, onClick = { newKey = genCloudKey() }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = { rotateItem = null; onRotate(target, newKey) }) {
                    Text("ROTATE", color = RootxAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { rotateItem = null }) { Text("CANCEL", color = RootxMuted) } }
        )
    }

    deleteItem?.let { target ->
        AlertDialog(
            containerColor = RootxCardDark,
            titleContentColor = RootxWhite,
            textContentColor = RootxWhite,
            onDismissRequest = { deleteItem = null },
            title = { Text("Delete Key?") },
            text = { Text("Users bound to '${target.label.ifBlank { target.keyHint }}' will lose access immediately.") },
            confirmButton = {
                TextButton(onClick = { deleteItem = null; onDelete(target) }) {
                    Text("DELETE", color = RootxRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { deleteItem = null }) { Text("CANCEL", color = RootxMuted) } }
        )
    }
}

@Composable
private fun AdminDevicesSection(
    devices: List<CloudBoundDevice>,
    onRemove: (CloudBoundDevice) -> Unit,
    onSetBanned: (CloudBoundDevice, Boolean) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<CloudBoundDevice?>(null) }
    var confirmBan by remember { mutableStateOf<CloudBoundDevice?>(null) }
    val filtered = remember(devices, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) devices
        else devices.filter {
            it.shortDeviceId.lowercase().contains(q) ||
                it.deviceModel.lowercase().contains(q) ||
                it.userEmail.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Search Device ID, model, email", fontSize = 12.sp, color = RootxMuted) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxCyan, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (filtered.isEmpty()) {
            item {
                GlassCard(corner = 12.dp, borderAccent = RootxBorderSubtle, modifier = Modifier.fillMaxWidth()) {
                    Text("No devices registered yet.", fontSize = 12.sp, color = RootxMuted, modifier = Modifier.padding(18.dp))
                }
            }
        }
        items(filtered, key = { it.id }) { dev ->
            val pillColor = when (dev.status) {
                "ACTIVE" -> RootxGreen
                "BANNED" -> RootxRed
                else -> RootxAmber
            }
            GlassCard(corner = 12.dp, borderAccent = pillColor, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(dev.shortDeviceId, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RootxWhite)
                        CloudPill(dev.status, pillColor)
                    }
                    CloudRow("Model", "${dev.manufacturer} ${dev.deviceModel}".trim().ifBlank { "Unknown" })
                    CloudRow("Email", dev.userEmail.ifBlank { "—" })
                    CloudRow("USB / Root", "${dev.lastUsbMode} • ${if (dev.lastRootDetected) "Rooted" else "No Root"}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RootxNeonButton(label = "Remove", accent = RootxAmber, onClick = { confirmRemove = dev }, modifier = Modifier.weight(1f))
                        val isBanned = dev.status == "BANNED"
                        RootxNeonButton(label = if (isBanned) "Unban" else "Ban", accent = if (isBanned) RootxGreen else RootxRed, onClick = { confirmBan = dev }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    confirmRemove?.let { dev ->
        AlertDialog(
            containerColor = RootxCardDark,
            titleContentColor = RootxWhite,
            textContentColor = RootxWhite,
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove ${dev.shortDeviceId}?") },
            text = { Text("Frees the 1-device key slot and immediately revokes this device.") },
            confirmButton = {
                TextButton(onClick = { confirmRemove = null; onRemove(dev) }) {
                    Text("REMOVE", color = RootxAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("CANCEL", color = RootxMuted) } }
        )
    }

    confirmBan?.let { dev ->
        val banning = dev.status != "BANNED"
        AlertDialog(
            containerColor = RootxCardDark,
            titleContentColor = RootxWhite,
            textContentColor = RootxWhite,
            onDismissRequest = { confirmBan = null },
            title = { Text(if (banning) "Ban ${dev.shortDeviceId}?" else "Unban ${dev.shortDeviceId}?") },
            text = { Text(if (banning) "Blocks this device from activating any key." else "Allows this device to activate a valid key again.") },
            confirmButton = {
                TextButton(onClick = { confirmBan = null; onSetBanned(dev, banning) }) {
                    Text(if (banning) "BAN" else "UNBAN", color = if (banning) RootxRed else RootxGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmBan = null }) { Text("CANCEL", color = RootxMuted) } }
        )
    }
}

@Composable
private fun AdminConfigSection(
    liveConfig: CloudAppConfig,
    isBusy: Boolean,
    onSave: (Boolean, String, String, String, String, Boolean, String, List<String>) -> Unit
) {
    var maint by remember { mutableStateOf(liveConfig.maintenanceMode) }
    var maintMsg by remember { mutableStateOf(liveConfig.maintenanceMessage) }
    var latestVer by remember { mutableStateOf(liveConfig.latestVersion) }
    var updateUrl by remember { mutableStateOf(liveConfig.updateUrl) }
    var updateMsg by remember { mutableStateOf(liveConfig.updateMessage) }
    var forceUpdate by remember { mutableStateOf(liveConfig.forceUpdate) }
    var apkSha256 by remember { mutableStateOf(liveConfig.apkSha256) }
    val disabled = remember { mutableStateListOf<String>() }

    LaunchedEffect(liveConfig) {
        maint = liveConfig.maintenanceMode
        maintMsg = liveConfig.maintenanceMessage
        latestVer = liveConfig.latestVersion
        updateUrl = liveConfig.updateUrl
        updateMsg = liveConfig.updateMessage
        forceUpdate = liveConfig.forceUpdate
        apkSha256 = liveConfig.apkSha256
        disabled.clear()
        disabled.addAll(liveConfig.disabledFeatures)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // App Update Publisher Card
        GlassCard(corner = 12.dp, borderAccent = RootxCyan, useRgb = true, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("App Update Notice", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RootxCyan)
                    CloudPill("NOW v${com.example.BuildConfig.VERSION_NAME}", RootxGreen)
                }
                Text(
                    "Paste a direct HTTPS .apk link (e.g. GitHub Releases asset) so users auto-download & install inside the app. Webpage links open in browser.",
                    fontSize = 10.5.sp,
                    color = RootxMuted
                )
                OutlinedTextField(
                    value = latestVer, onValueChange = { latestVer = it }, singleLine = true,
                    label = { Text("Latest Version (e.g. 1.1)") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxCyan, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = updateMsg, onValueChange = { updateMsg = it },
                    label = { Text("Update Message (What's New)") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxCyan, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = updateUrl, onValueChange = { updateUrl = it }, singleLine = true,
                    label = { Text("Direct APK Download Link (https://...apk)") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxGreen, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apkSha256, onValueChange = { apkSha256 = it }, singleLine = true,
                    label = { Text("Optional APK SHA-256 (64 hex chars)") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxAmber, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Force Update (বাধ্যতামূলক)", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = RootxWhite)
                        Text(
                            if (forceUpdate) "ON • Blocks users until updated" else "OFF • Optional (Later button shown)",
                            fontSize = 10.sp,
                            color = if (forceUpdate) RootxRed else RootxGreen
                        )
                    }
                    Switch(checked = forceUpdate, onCheckedChange = { forceUpdate = it })
                }
            }
        }

        GlassCard(corner = 12.dp, borderAccent = if (maint) RootxAmber else RootxGreen, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Maintenance Mode", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RootxWhite)
                        Text(if (maint) "ON • Locks all non-owner devices" else "OFF • Normal access", fontSize = 10.sp, color = if (maint) RootxAmber else RootxGreen)
                    }
                    Switch(checked = maint, onCheckedChange = { maint = it })
                }
                OutlinedTextField(
                    value = maintMsg, onValueChange = { maintMsg = it },
                    label = { Text("Maintenance Message") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RootxAmber, unfocusedBorderColor = RootxBorderSubtle, focusedTextColor = RootxWhite, unfocusedTextColor = RootxWhite),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        GlassCard(corner = 12.dp, borderAccent = RootxPurple, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Remote Module Toggles", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RootxWhite)
                CloudFeatureCatalog.ALL.forEach { (key, title) ->
                    val on = !disabled.contains(key)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = RootxWhite)
                            Text(if (on) "ENABLED" else "DISABLED", fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = if (on) RootxGreen else RootxRed)
                        }
                        Switch(checked = on, onCheckedChange = { if (it) disabled.remove(key) else if (!disabled.contains(key)) disabled.add(key) })
                    }
                }
            }
        }
        RootxNeonButton(
            label = if (isBusy) "Saving..." else "Save & Publish Live Config",
            accent = RootxCyan,
            enabled = !isBusy,
            onClick = { onSave(maint, maintMsg, latestVer, updateUrl, updateMsg, forceUpdate, apkSha256, disabled.toList()) },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun AdminLogsSection(logs: List<CloudAuditLog>) {
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.US) }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (logs.isEmpty()) {
            item {
                GlassCard(corner = 12.dp, borderAccent = RootxBorderSubtle, modifier = Modifier.fillMaxWidth()) {
                    Text("No audit entries yet.", fontSize = 12.sp, color = RootxMuted, modifier = Modifier.padding(18.dp))
                }
            }
        }
        items(logs, key = { it.id }) { log ->
            GlassCard(corner = 10.dp, borderAccent = RootxCyan, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        CloudPill(log.action, RootxCyan)
                        Text(log.createdAt?.toDate()?.let { fmt.format(it) }.orEmpty(), fontFamily = JetBrainsMonoFontFamily, fontSize = 9.5.sp, color = RootxMuted)
                    }
                    Text("${log.target} • ${log.detail}", fontSize = 11.sp, color = RootxWhite)
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun CloudRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.5.sp, color = RootxMuted)
        Text(value, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, color = RootxWhite)
    }
}

@Composable
private fun CloudPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, color = color)
    }
}
