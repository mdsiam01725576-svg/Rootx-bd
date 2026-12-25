package com.rootxadmin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rootxadmin.ui.AdminTab
import com.rootxadmin.ui.AdminViewModel
import com.rootxadmin.ui.screens.AdminLoginScreen
import com.rootxadmin.ui.screens.ConfigTab
import com.rootxadmin.ui.screens.DashboardTab
import com.rootxadmin.ui.screens.DevicesTab
import com.rootxadmin.ui.screens.KeysTab
import com.rootxadmin.ui.screens.LogsTab
import com.rootxadmin.ui.theme.AdminBg
import com.rootxadmin.ui.theme.AdminCyan
import com.rootxadmin.ui.theme.AdminMuted
import com.rootxadmin.ui.theme.AdminSurface
import com.rootxadmin.ui.theme.AdminWhite
import com.rootxadmin.ui.theme.RootxAdminTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: AdminViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(state.message) {
                val msg = state.message
                if (msg != null) {
                    snackbarHostState.showSnackbar(msg)
                    viewModel.consumeMessage()
                }
            }

            RootxAdminTheme {
                if (state.session == null) {
                    Scaffold(
                        containerColor = AdminBg,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { innerPadding ->
                        AdminLoginScreen(
                            state = state,
                            onCheckServer = viewModel::checkServerStatus,
                            onSubmit = viewModel::submitAuth,
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                } else {
                    Scaffold(
                        containerColor = AdminBg,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(AdminSurface)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "ROOTX ADMIN • ${state.activeTab.label.uppercase()}",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp,
                                    color = AdminCyan
                                )
                                IconButton(
                                    onClick = viewModel::refreshAll,
                                    enabled = !state.isBusy
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Refresh",
                                        tint = if (state.isBusy) AdminMuted else AdminWhite,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        },
                        bottomBar = {
                            NavigationBar(containerColor = AdminSurface) {
                                AdminTab.entries.forEach { tab ->
                                    val icon = when (tab) {
                                        AdminTab.DASHBOARD -> Icons.Filled.Dashboard
                                        AdminTab.KEYS -> Icons.Filled.Key
                                        AdminTab.DEVICES -> Icons.Filled.Devices
                                        AdminTab.CONFIG -> Icons.Filled.Tune
                                        AdminTab.LOGS -> Icons.Filled.History
                                    }
                                    NavigationBarItem(
                                        selected = state.activeTab == tab,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { Icon(icon, contentDescription = tab.label) },
                                        label = { Text(tab.label, fontSize = 10.sp) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = AdminBg,
                                            selectedTextColor = AdminCyan,
                                            indicatorColor = AdminCyan,
                                            unselectedIconColor = AdminMuted,
                                            unselectedTextColor = AdminMuted
                                        )
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (state.activeTab) {
                                AdminTab.DASHBOARD -> DashboardTab(
                                    state = state,
                                    onRefresh = viewModel::refreshAll,
                                    onNavigate = viewModel::selectTab,
                                    onLogout = viewModel::logout
                                )
                                AdminTab.KEYS -> KeysTab(
                                    state = state,
                                    onCreateKey = viewModel::createKey,
                                    onRotateKey = viewModel::rotateKey,
                                    onToggleActive = viewModel::toggleKeyActive,
                                    onUpdateMaxDevices = viewModel::updateKeyMaxDevices,
                                    onDeleteKey = viewModel::deleteKey,
                                    onClearLastKey = viewModel::clearLastGeneratedKey,
                                    onToast = viewModel::showMessage
                                )
                                AdminTab.DEVICES -> DevicesTab(
                                    state = state,
                                    onRemoveDevice = viewModel::removeDevice,
                                    onSetBanned = viewModel::setDeviceBanned
                                )
                                AdminTab.CONFIG -> ConfigTab(
                                    state = state,
                                    onSaveConfig = viewModel::saveConfig
                                )
                                AdminTab.LOGS -> LogsTab(state = state)
                            }
                        }
                    }
                }
            }
        }
    }
}
