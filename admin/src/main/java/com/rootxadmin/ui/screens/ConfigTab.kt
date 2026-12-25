package com.rootxadmin.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootxadmin.data.RemoteAppConfig
import com.rootxadmin.data.RootxFeatureCatalog
import com.rootxadmin.ui.AdminUiState
import com.rootxadmin.ui.components.AdminGlassCard
import com.rootxadmin.ui.components.AdminNeonButton
import com.rootxadmin.ui.theme.AdminAmber
import com.rootxadmin.ui.theme.AdminBg
import com.rootxadmin.ui.theme.AdminBorder
import com.rootxadmin.ui.theme.AdminCyan
import com.rootxadmin.ui.theme.AdminGreen
import com.rootxadmin.ui.theme.AdminMuted
import com.rootxadmin.ui.theme.AdminPurple
import com.rootxadmin.ui.theme.AdminRed
import com.rootxadmin.ui.theme.AdminWhite

@Composable
fun ConfigTab(
    state: AdminUiState,
    onSaveConfig: (RemoteAppConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var maintenanceMode by remember { mutableStateOf(state.config.maintenanceMode) }
    var maintenanceMsg by remember { mutableStateOf(state.config.maintenanceMessage) }
    var latestVersion by remember { mutableStateOf(state.config.latestVersion) }
    val disabledFeatures = remember { mutableStateListOf<String>() }

    LaunchedEffect(state.config) {
        maintenanceMode = state.config.maintenanceMode
        maintenanceMsg = state.config.maintenanceMessage
        latestVersion = state.config.latestVersion
        disabledFeatures.clear()
        disabledFeatures.addAll(state.config.disabledFeatures)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AdminGlassCard(accent = if (maintenanceMode) AdminAmber else AdminGreen, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Maintenance Mode",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = AdminWhite
                        )
                        Text(
                            text = if (maintenanceMode) "ON • Locks all ROOTX BD clients immediately" else "OFF • App open for active licenses",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = if (maintenanceMode) AdminAmber else AdminGreen
                        )
                    }
                    Switch(
                        checked = maintenanceMode,
                        onCheckedChange = { maintenanceMode = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AdminBg,
                            checkedTrackColor = AdminAmber,
                            uncheckedThumbColor = AdminMuted,
                            uncheckedTrackColor = AdminBg
                        )
                    )
                }

                OutlinedTextField(
                    value = maintenanceMsg,
                    onValueChange = { maintenanceMsg = it },
                    label = { Text("Maintenance Banner Message") },
                    placeholder = { Text("Server maintenance in progress...", color = AdminMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AdminAmber,
                        unfocusedBorderColor = AdminBorder,
                        focusedTextColor = AdminWhite,
                        unfocusedTextColor = AdminWhite
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = latestVersion,
                    onValueChange = { latestVersion = it },
                    singleLine = true,
                    label = { Text("Latest ROOTX BD Version") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AdminCyan,
                        unfocusedBorderColor = AdminBorder,
                        focusedTextColor = AdminWhite,
                        unfocusedTextColor = AdminWhite
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        AdminGlassCard(accent = AdminPurple, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Remote Module Controls",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = AdminWhite
                )
                Text(
                    text = "Toggle OFF to temporarily disable any ROOTX BD screen remotely — no client rebuild needed.",
                    fontSize = 11.sp,
                    color = AdminMuted
                )

                RootxFeatureCatalog.ALL.forEach { (key, title) ->
                    val enabled = !disabledFeatures.contains(key)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = AdminWhite)
                            Text(
                                text = if (enabled) "ENABLED ($key)" else "DISABLED ($key)",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                                color = if (enabled) AdminGreen else AdminRed
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { isNowEnabled ->
                                if (isNowEnabled) disabledFeatures.remove(key)
                                else if (!disabledFeatures.contains(key)) disabledFeatures.add(key)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AdminBg,
                                checkedTrackColor = AdminGreen,
                                uncheckedThumbColor = AdminWhite,
                                uncheckedTrackColor = AdminRed
                            )
                        )
                    }
                }
            }
        }

        AdminNeonButton(
            label = if (state.isBusy) "Saving..." else "Save & Publish Remote Config",
            accent = AdminCyan,
            icon = Icons.Filled.Save,
            enabled = !state.isBusy,
            onClick = {
                onSaveConfig(
                    RemoteAppConfig(
                        maintenanceMode = maintenanceMode,
                        maintenanceMessage = maintenanceMsg,
                        latestVersion = latestVersion.ifBlank { "1.0" },
                        disabledFeatures = disabledFeatures.toList(),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
    }
}
