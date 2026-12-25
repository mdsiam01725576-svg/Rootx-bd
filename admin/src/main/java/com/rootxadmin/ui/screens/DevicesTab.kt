package com.rootxadmin.ui.screens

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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootxadmin.data.BoundDeviceItem
import com.rootxadmin.ui.AdminUiState
import com.rootxadmin.ui.components.AdminGlassCard
import com.rootxadmin.ui.components.AdminInfoRow
import com.rootxadmin.ui.components.AdminNeonButton
import com.rootxadmin.ui.components.AdminStatusPill
import com.rootxadmin.ui.theme.AdminAmber
import com.rootxadmin.ui.theme.AdminBorder
import com.rootxadmin.ui.theme.AdminCyan
import com.rootxadmin.ui.theme.AdminGreen
import com.rootxadmin.ui.theme.AdminMuted
import com.rootxadmin.ui.theme.AdminRed
import com.rootxadmin.ui.theme.AdminSurface
import com.rootxadmin.ui.theme.AdminWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DevicesTab(
    state: AdminUiState,
    onRemoveDevice: (BoundDeviceItem) -> Unit,
    onSetBanned: (BoundDeviceItem, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var filterStatus by remember { mutableStateOf("ALL") }
    var confirmRemove by remember { mutableStateOf<BoundDeviceItem?>(null) }
    var confirmBan by remember { mutableStateOf<BoundDeviceItem?>(null) }
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }

    val filtered = remember(state.devices, query, filterStatus) {
        val q = query.trim().lowercase()
        state.devices.filter { d ->
            val matchFilter = filterStatus == "ALL" || d.status == filterStatus
            val matchQuery = q.isEmpty() ||
                d.shortDeviceId.lowercase().contains(q) ||
                d.deviceModel.lowercase().contains(q) ||
                d.manufacturer.lowercase().contains(q) ||
                d.licenseLabel.lowercase().contains(q)
            matchFilter && matchQuery
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search Device ID, model, or key label", fontSize = 12.sp, color = AdminMuted) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = AdminCyan) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AdminCyan,
                    unfocusedBorderColor = AdminBorder,
                    focusedTextColor = AdminWhite,
                    unfocusedTextColor = AdminWhite
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL", "ACTIVE", "REVOKED", "BANNED").forEach { st ->
                    AdminNeonButton(
                        label = st,
                        accent = if (filterStatus == st) AdminCyan else AdminBorder,
                        onClick = { filterStatus = st },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                AdminGlassCard(accent = AdminBorder, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No matching devices", fontWeight = FontWeight.Bold, color = AdminWhite)
                        Text(
                            "Devices appear here once activated via a license key.",
                            fontSize = 12.sp,
                            color = AdminMuted
                        )
                    }
                }
            }
        }

        items(filtered, key = { it.deviceHash }) { dev ->
            val pillColor = when (dev.status) {
                "ACTIVE" -> AdminGreen
                "BANNED" -> AdminRed
                else -> AdminAmber
            }
            AdminGlassCard(accent = pillColor, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = dev.shortDeviceId,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = AdminWhite
                        )
                        AdminStatusPill(text = dev.status, color = pillColor)
                    }
                    AdminInfoRow("Model", "${dev.manufacturer} ${dev.deviceModel}".trim().ifBlank { "Unknown" })
                    AdminInfoRow("Key Label", dev.licenseLabel.ifBlank { "Unbound" })
                    AdminInfoRow("OS / App", "Android ${dev.androidVersion.ifBlank { "?" }} • v${dev.appVersion.ifBlank { "?" }}")
                    AdminInfoRow("USB / Root", "${dev.lastUsbMode} • ${if (dev.lastRootDetected) "Rooted" else "No Root"}")
                    AdminInfoRow(
                        "Last Seen",
                        if (dev.lastSeenMillis > 0L) fmt.format(Date(dev.lastSeenMillis)) else "Awaiting consent"
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdminNeonButton(
                            label = "Remove",
                            accent = AdminAmber,
                            icon = Icons.Filled.LinkOff,
                            onClick = { confirmRemove = dev },
                            modifier = Modifier.weight(1f)
                        )
                        val isBanned = dev.status == "BANNED"
                        AdminNeonButton(
                            label = if (isBanned) "Unban" else "Ban",
                            accent = if (isBanned) AdminGreen else AdminRed,
                            icon = if (isBanned) Icons.Filled.CheckCircle else Icons.Filled.Block,
                            onClick = { confirmBan = dev },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    confirmRemove?.let { dev ->
        AlertDialog(
            containerColor = AdminSurface,
            titleContentColor = AdminWhite,
            textContentColor = AdminWhite,
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove ${dev.shortDeviceId}?") },
            text = { Text("Unbinds this phone from its license key, frees the device slot, and revokes its active session immediately.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    onRemoveDevice(dev)
                }) {
                    Text("REMOVE", color = AdminAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) {
                    Text("CANCEL", color = AdminMuted)
                }
            }
        )
    }

    confirmBan?.let { dev ->
        val banning = dev.status != "BANNED"
        AlertDialog(
            containerColor = AdminSurface,
            titleContentColor = AdminWhite,
            textContentColor = AdminWhite,
            onDismissRequest = { confirmBan = null },
            title = { Text(if (banning) "Ban ${dev.shortDeviceId}?" else "Unban ${dev.shortDeviceId}?") },
            text = {
                Text(
                    if (banning) "Blocks this device from activating or using any license key and revokes active sessions."
                    else "Restores this device so it can activate a valid license key again."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBan = null
                    onSetBanned(dev, banning)
                }) {
                    Text(if (banning) "BAN DEVICE" else "UNBAN", color = if (banning) AdminRed else AdminGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBan = null }) {
                    Text("CANCEL", color = AdminMuted)
                }
            }
        )
    }
}
