package com.rootxadmin.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootxadmin.data.LicenseKeyItem
import com.rootxadmin.ui.AdminUiState
import com.rootxadmin.ui.components.AdminGlassCard
import com.rootxadmin.ui.components.AdminInfoRow
import com.rootxadmin.ui.components.AdminNeonButton
import com.rootxadmin.ui.components.AdminStatusPill
import com.rootxadmin.ui.theme.AdminAmber
import com.rootxadmin.ui.theme.AdminBorder
import com.rootxadmin.ui.theme.AdminCyan
import com.rootxadmin.ui.theme.AdminGreen
import com.rootxadmin.ui.theme.AdminMagenta
import com.rootxadmin.ui.theme.AdminMuted
import com.rootxadmin.ui.theme.AdminPurple
import com.rootxadmin.ui.theme.AdminRed
import com.rootxadmin.ui.theme.AdminSurface
import com.rootxadmin.ui.theme.AdminWhite
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun generateLicenseKey(): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val rng = SecureRandom()
    fun chunk(n: Int) = buildString { repeat(n) { append(alphabet[rng.nextInt(alphabet.length)]) } }
    return "ROOTX-${chunk(4)}-${chunk(4)}-${chunk(4)}"
}

@Composable
fun KeysTab(
    state: AdminUiState,
    onCreateKey: (rawKey: String, label: String, maxDevices: Int, expiryDays: Int) -> Unit,
    onRotateKey: (keyId: String, newKey: String) -> Unit,
    onToggleActive: (LicenseKeyItem) -> Unit,
    onUpdateMaxDevices: (LicenseKeyItem, Int) -> Unit,
    onDeleteKey: (LicenseKeyItem) -> Unit,
    onClearLastKey: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

    var showCreateDialog by remember { mutableStateOf(false) }
    var rotateTarget by remember { mutableStateOf<LicenseKeyItem?>(null) }
    var deleteTarget by remember { mutableStateOf<LicenseKeyItem?>(null) }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        onToast("Copied: $text")
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            AdminNeonButton(
                label = "Create New License Key (1 Key = 1 Device)",
                accent = AdminCyan,
                icon = Icons.Filled.Add,
                onClick = { showCreateDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_key_button")
            )
        }

        if (!state.lastGeneratedKeyPlain.isNullOrBlank()) {
            item {
                AdminGlassCard(accent = AdminGreen, useRgbBorder = true, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Save / Share This Key Now (stored hashed on server)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = AdminGreen
                        )
                        Text(
                            text = state.lastGeneratedKeyPlain,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = AdminWhite
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AdminNeonButton(
                                label = "Copy Key",
                                accent = AdminCyan,
                                icon = Icons.Filled.ContentCopy,
                                onClick = { copyToClipboard("ROOTX License Key", state.lastGeneratedKeyPlain) },
                                modifier = Modifier.weight(1f)
                            )
                            AdminNeonButton(
                                label = "Dismiss",
                                accent = AdminPurple,
                                onClick = onClearLastKey,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (state.keys.isEmpty()) {
            item {
                AdminGlassCard(accent = AdminBorder, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No license keys yet", fontWeight = FontWeight.Bold, color = AdminWhite)
                        Text(
                            "Tap 'Create New License Key' to issue a 1-device or multi-device key.",
                            fontSize = 12.sp,
                            color = AdminMuted
                        )
                    }
                }
            }
        }

        items(state.keys, key = { it.id }) { item ->
            AdminGlassCard(
                accent = if (item.active) AdminCyan else AdminRed,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.label.ifBlank { "Key ${item.id.take(6)}" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = AdminWhite
                        )
                        AdminStatusPill(
                            text = if (item.active) "ACTIVE • v${item.keyVersion}" else "DISABLED",
                            color = if (item.active) AdminGreen else AdminRed
                        )
                    }
                    AdminInfoRow("Key Hint", item.keyHint)
                    AdminInfoRow("Bound Devices", "${item.boundDevicesCount} / ${item.maxDevices}")
                    AdminInfoRow(
                        "Expires",
                        if (item.expiresAtMillis > 0L) dateFmt.format(Date(item.expiresAtMillis)) else "Lifetime"
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdminNeonButton(
                            label = "Rotate Key",
                            accent = AdminAmber,
                            icon = Icons.Filled.Sync,
                            onClick = { rotateTarget = item },
                            modifier = Modifier.weight(1f)
                        )
                        AdminNeonButton(
                            label = if (item.active) "Disable" else "Enable",
                            accent = if (item.active) AdminRed else AdminGreen,
                            onClick = { onToggleActive(item) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdminNeonButton(
                            label = if (item.maxDevices == 1) "Limit: 1 → 2" else "Set 1 Device",
                            accent = AdminPurple,
                            icon = Icons.Filled.Key,
                            onClick = {
                                val next = if (item.maxDevices == 1) 2 else 1
                                onUpdateMaxDevices(item, next)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        AdminNeonButton(
                            label = "Delete",
                            accent = AdminRed,
                            icon = Icons.Filled.Delete,
                            onClick = { deleteTarget = item },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    if (showCreateDialog) {
        var keyText by remember { mutableStateOf(generateLicenseKey()) }
        var labelText by remember { mutableStateOf("") }
        var maxDevices by remember { mutableIntStateOf(1) }
        var expiryDays by remember { mutableIntStateOf(30) }

        AlertDialog(
            containerColor = AdminSurface,
            titleContentColor = AdminWhite,
            textContentColor = AdminWhite,
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create License Key", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = keyText,
                        onValueChange = { keyText = it },
                        singleLine = true,
                        label = { Text("Key / Password") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AdminCyan,
                            unfocusedBorderColor = AdminBorder,
                            focusedTextColor = AdminWhite,
                            unfocusedTextColor = AdminWhite
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    AdminNeonButton(
                        label = "Generate Random Key",
                        accent = AdminMagenta,
                        icon = Icons.Filled.AutoAwesome,
                        onClick = { keyText = generateLicenseKey() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = labelText,
                        onValueChange = { labelText = it },
                        singleLine = true,
                        label = { Text("Customer / Label") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AdminCyan,
                            unfocusedBorderColor = AdminBorder,
                            focusedTextColor = AdminWhite,
                            unfocusedTextColor = AdminWhite
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 5).forEach { count ->
                            AdminNeonButton(
                                label = "${count}D",
                                accent = if (maxDevices == count) AdminGreen else AdminBorder,
                                onClick = { maxDevices = count },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(7 to "7d", 30 to "30d", 90 to "90d", 0 to "Life").forEach { (days, lbl) ->
                            AdminNeonButton(
                                label = lbl,
                                accent = if (expiryDays == days) AdminCyan else AdminBorder,
                                onClick = { expiryDays = days },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    onCreateKey(keyText, labelText, maxDevices, expiryDays)
                }) {
                    Text("CREATE", color = AdminGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("CANCEL", color = AdminMuted)
                }
            }
        )
    }

    rotateTarget?.let { target ->
        var newKeyText by remember(target.id) { mutableStateOf(generateLicenseKey()) }
        AlertDialog(
            containerColor = AdminSurface,
            titleContentColor = AdminWhite,
            textContentColor = AdminWhite,
            onDismissRequest = { rotateTarget = null },
            title = { Text("Rotate Key: ${target.label.ifBlank { target.id.take(6) }}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Rotating increments key version. Existing device sessions will be forced back to the lock screen on next check with KEY_CHANGED.",
                        fontSize = 12.sp,
                        color = AdminMuted
                    )
                    OutlinedTextField(
                        value = newKeyText,
                        onValueChange = { newKeyText = it },
                        singleLine = true,
                        label = { Text("New Key / Password") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AdminAmber,
                            unfocusedBorderColor = AdminBorder,
                            focusedTextColor = AdminWhite,
                            unfocusedTextColor = AdminWhite
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    AdminNeonButton(
                        label = "Generate Random",
                        accent = AdminMagenta,
                        onClick = { newKeyText = generateLicenseKey() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    rotateTarget = null
                    onRotateKey(id, newKeyText)
                }) {
                    Text("ROTATE NOW", color = AdminAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { rotateTarget = null }) {
                    Text("CANCEL", color = AdminMuted)
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            containerColor = AdminSurface,
            titleContentColor = AdminWhite,
            textContentColor = AdminWhite,
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete License Key?") },
            text = { Text("All sessions using '${target.label.ifBlank { target.keyHint }}' will be revoked immediately.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    onDeleteKey(target)
                }) {
                    Text("DELETE", color = AdminRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("CANCEL", color = AdminMuted)
                }
            }
        )
    }
}
