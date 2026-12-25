package com.rootxadmin.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootxadmin.ui.AdminTab
import com.rootxadmin.ui.AdminUiState
import com.rootxadmin.ui.components.AdminGlassCard
import com.rootxadmin.ui.components.AdminInfoRow
import com.rootxadmin.ui.components.AdminNeonButton
import com.rootxadmin.ui.components.AdminStatusPill
import com.rootxadmin.ui.theme.AdminAmber
import com.rootxadmin.ui.theme.AdminCyan
import com.rootxadmin.ui.theme.AdminGreen
import com.rootxadmin.ui.theme.AdminMagenta
import com.rootxadmin.ui.theme.AdminMuted
import com.rootxadmin.ui.theme.AdminPurple
import com.rootxadmin.ui.theme.AdminRed
import com.rootxadmin.ui.theme.AdminWhite

@Composable
fun DashboardTab(
    state: AdminUiState,
    onRefresh: () -> Unit,
    onNavigate: (AdminTab) -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = state.summary
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AdminGlassCard(useRgbBorder = true, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "ROOTX BD Control Plane",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                            color = AdminWhite
                        )
                        Text(
                            text = "Admin: ${state.session?.username ?: "—"}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = AdminCyan
                        )
                    }
                    AdminStatusPill(
                        text = if (summary?.maintenanceMode == true) "MAINTENANCE" else "LIVE",
                        color = if (summary?.maintenanceMode == true) AdminAmber else AdminGreen
                    )
                }
                AdminInfoRow("Server", state.session?.serverUrl.orEmpty())
                AdminInfoRow("Latest App Ver", summary?.latestVersion ?: state.config.latestVersion)
                AdminInfoRow("Disabled Modules", "${summary?.disabledFeaturesCount ?: state.config.disabledFeatures.size}")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Active Keys",
                value = "${summary?.activeKeys ?: state.keys.count { it.active }} / ${summary?.totalKeys ?: state.keys.size}",
                icon = Icons.Filled.Key,
                accent = AdminCyan,
                modifier = Modifier.weight(1f)
            )
            KpiCard(
                title = "Active Devices",
                value = "${summary?.activeDevices ?: state.devices.count { it.status == "ACTIVE" }}",
                icon = Icons.Filled.Devices,
                accent = AdminGreen,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Banned Devices",
                value = "${summary?.bannedDevices ?: state.devices.count { it.status == "BANNED" }}",
                icon = Icons.Filled.Shield,
                accent = AdminRed,
                modifier = Modifier.weight(1f)
            )
            KpiCard(
                title = "Revoked Devices",
                value = "${summary?.revokedDevices ?: state.devices.count { it.status == "REVOKED" }}",
                icon = Icons.Filled.Build,
                accent = AdminAmber,
                modifier = Modifier.weight(1f)
            )
        }

        AdminGlassCard(accent = AdminPurple, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Quick Controls",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = AdminWhite
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminNeonButton(
                        label = "Manage Keys",
                        accent = AdminCyan,
                        icon = Icons.Filled.Key,
                        onClick = { onNavigate(AdminTab.KEYS) },
                        modifier = Modifier.weight(1f)
                    )
                    AdminNeonButton(
                        label = "Devices",
                        accent = AdminMagenta,
                        icon = Icons.Filled.Devices,
                        onClick = { onNavigate(AdminTab.DEVICES) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminNeonButton(
                        label = "Remote Config",
                        accent = AdminPurple,
                        icon = Icons.Filled.Tune,
                        onClick = { onNavigate(AdminTab.CONFIG) },
                        modifier = Modifier.weight(1f)
                    )
                    AdminNeonButton(
                        label = if (state.isBusy) "Syncing..." else "Sync All",
                        accent = AdminGreen,
                        icon = Icons.Filled.Refresh,
                        enabled = !state.isBusy,
                        onClick = onRefresh,
                        modifier = Modifier.weight(1f)
                    )
                }
                AdminNeonButton(
                    label = "Sign Out",
                    accent = AdminRed,
                    icon = Icons.Filled.Logout,
                    onClick = onLogout,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    AdminGlassCard(accent = accent, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Text(
                text = value,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp,
                color = AdminWhite
            )
            Text(
                text = title,
                fontSize = 11.sp,
                color = AdminMuted
            )
        }
    }
}
