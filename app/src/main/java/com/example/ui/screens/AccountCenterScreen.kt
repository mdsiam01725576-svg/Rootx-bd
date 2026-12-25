package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.CookieManager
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
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.security.RemoteLicenseClient
import com.example.security.RemoteLicenseSession
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.RootxRegionChips
import com.example.ui.components.RootxScreenHeader
import com.example.ui.components.XiaomiLoginDialog
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AccountCenterScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onXiaomiTokenCaptured: (String, String?, String) -> Unit,
    onRefreshAccount: () -> Unit,
    onLogoutXiaomi: () -> Unit,
    onSelectRegion: (String) -> Unit,
    onLockApp: () -> Unit,
    onClearHistory: () -> Unit,
    onShowToast: (String) -> Unit,
    remoteSession: RemoteLicenseSession? = null,
    isVerifyingRemote: Boolean = false,
    onVerifyRemoteLicense: () -> Unit = {},
    googleUserEmail: String? = null,
    isOwnerAdmin: Boolean = false,
    onSignInGoogle: () -> Unit = {},
    onSignOutGoogle: () -> Unit = {},
    onOpenAdminPanel: () -> Unit = {},
    latestVersion: String = com.example.BuildConfig.VERSION_NAME,
    isCheckingUpdate: Boolean = false,
    onCheckUpdate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showLoginDialog by remember { mutableStateOf(false) }
    var loginQrMode by remember { mutableStateOf(false) }
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US) }
    val account = state.savedXiaomiAccount
    val isCloudSignedIn = !googleUserEmail.isNullOrBlank()
    val shortDeviceId = remember(context) { RemoteLicenseClient.shortDeviceId(context) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Account & Settings",
            subtitle = "License • Xiaomi Account",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Encrypted Xiaomi Account Manager Card
            GlassCard(
                corner = 14.dp,
                borderAccent = if (account != null) RootxGreen else RootxMagenta,
                useRgb = account != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.Person,
                                contentDescription = null,
                                tint = if (account != null) RootxGreen else RootxMagenta,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Xiaomi Account Manager",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = RootxWhite
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background((if (account != null) RootxGreen else RootxAmber).copy(alpha = 0.16f))
                                .border(
                                    1.dp,
                                    (if (account != null) RootxGreen else RootxAmber).copy(alpha = 0.7f),
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (account != null) "CONNECTED" else "EMPTY",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                color = if (account != null) RootxGreen else RootxAmber
                            )
                        }
                    }

                    if (account != null) {
                        AccInfoRow("Account ID", account.maskedUserId)
                        AccInfoRow("Status", state.applyStatusText)
                        if (account.lastVerifiedMillis > 0L) {
                            AccInfoRow("Verified", timeFmt.format(Date(account.lastVerifiedMillis)))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RootxNeonButton(
                                label = "Refresh Status",
                                accent = RootxCyan,
                                onClick = onRefreshAccount,
                                modifier = Modifier.weight(1f)
                            )
                            RootxNeonButton(
                                label = "Logout",
                                accent = RootxRed,
                                onClick = {
                                    CookieManager.getInstance().removeAllCookies(null)
                                    CookieManager.getInstance().flush()
                                    onLogoutXiaomi()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        RootxNeonButton(
                            label = "Re-Login / Import Cookie",
                            accent = RootxPurple,
                            onClick = {
                                loginQrMode = false
                                showLoginDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = "No Xiaomi session saved yet. Sign in via Mi Community, QR, or import cookies.",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = RootxWhite.copy(alpha = 0.85f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RootxNeonButton(
                                label = "Mi Login / Import",
                                accent = RootxMagenta,
                                onClick = {
                                    loginQrMode = false
                                    showLoginDialog = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                            RootxNeonButton(
                                label = "QR Login",
                                accent = RootxCyan,
                                onClick = {
                                    loginQrMode = true
                                    showLoginDialog = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Region Card
            RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Server Region / Data Center",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = RootxWhite
                    )
                    RootxRegionChips(
                        selectedCode = state.selectedRegionCode,
                        onSelectRegion = onSelectRegion
                    )
                }
            }

            // Streamlined Device License Card
            val isKeyExpired = remoteSession != null && !isOwnerAdmin && (
                remoteSession.status.equals("EXPIRED", ignoreCase = true) ||
                    remoteSession.expiresAtMillis in 1L..System.currentTimeMillis()
                )
            val syncBorderColor = when {
                isOwnerAdmin -> RootxMagenta
                isKeyExpired -> RootxRed
                isCloudSignedIn -> RootxGreen
                else -> RootxPurple
            }
            val syncBadgeText = when {
                isOwnerAdmin -> "OWNER ADMIN"
                isKeyExpired -> "EXPIRED"
                isCloudSignedIn -> "VERIFIED"
                else -> "LOCKED"
            }
            val syncBadgeColor = when {
                isOwnerAdmin -> RootxMagenta
                isKeyExpired -> RootxRed
                isCloudSignedIn -> RootxGreen
                else -> RootxAmber
            }
            GlassCard(
                corner = 14.dp,
                borderAccent = syncBorderColor,
                useRgb = isOwnerAdmin,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDone,
                                contentDescription = null,
                                tint = syncBorderColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "License & Cloud Sync",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = RootxWhite
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(syncBadgeColor.copy(alpha = 0.16f))
                                .border(
                                    1.dp,
                                    syncBadgeColor.copy(alpha = 0.7f),
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = syncBadgeText,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                color = syncBadgeColor
                            )
                        }
                    }

                    AccInfoRow("Device ID", shortDeviceId)
                    if (isCloudSignedIn) {
                        AccInfoRow("Account", googleUserEmail.orEmpty())
                    }
                    if (remoteSession != null) {
                        AccInfoRow("License Status", if (isKeyExpired) "EXPIRED" else remoteSession.status)
                        AccInfoRow(
                            "Expiry",
                            if (remoteSession.expiresAtMillis > 0L) timeFmt.format(Date(remoteSession.expiresAtMillis)) else "Lifetime"
                        )
                        if (remoteSession.lastVerifiedMillis > 0L) {
                            AccInfoRow("Last Verified", timeFmt.format(Date(remoteSession.lastVerifiedMillis)))
                        }
                    }

                    if (isOwnerAdmin) {
                        RootxNeonButton(
                            label = "Open Admin Panel",
                            accent = RootxMagenta,
                            onClick = onOpenAdminPanel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_cloud_admin_panel_button")
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RootxNeonButton(
                            label = "Copy Device ID",
                            accent = RootxCyan,
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("ROOTX BD Device ID", shortDeviceId))
                                onShowToast("Device ID copied: $shortDeviceId")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("copy_device_id_button")
                        )
                        if (isCloudSignedIn) {
                            RootxNeonButton(
                                label = if (isVerifyingRemote) "Checking..." else "Verify License",
                                accent = RootxGreen,
                                enabled = !isVerifyingRemote,
                                onClick = onVerifyRemoteLicense,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("verify_remote_license_button")
                            )
                        }
                    }

                    if (isCloudSignedIn) {
                        RootxNeonButton(
                            label = "Sign Out Google",
                            accent = RootxRed,
                            onClick = onSignOutGoogle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_google_sign_out_button")
                        )
                    } else {
                        RootxNeonButton(
                            label = "Sign in with Google",
                            accent = RootxCyan,
                            onClick = onSignInGoogle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_google_sign_in_button")
                        )
                    }
                }
            }

            // Minimal Essential Controls Only
            GlassCard(corner = 14.dp, borderAccent = RootxCyan, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = null,
                            tint = RootxCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "App Controls",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = RootxWhite
                        )
                    }

                    AccInfoRow("Current Version", "v${com.example.BuildConfig.VERSION_NAME}")
                    AccInfoRow("Latest Online", "v${latestVersion.ifBlank { com.example.BuildConfig.VERSION_NAME }}")
                    RootxNeonButton(
                        label = if (isCheckingUpdate) "Checking Update..." else "Check Online Update",
                        accent = RootxGreen,
                        enabled = !isCheckingUpdate,
                        onClick = onCheckUpdate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_update_button")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RootxNeonButton(
                            label = "Lock App",
                            accent = RootxAmber,
                            onClick = onLockApp,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lock_app_button")
                        )
                        RootxNeonButton(
                            label = "Clear History (${state.historyEntries.size})",
                            accent = RootxRed,
                            enabled = state.historyEntries.isNotEmpty(),
                            onClick = onClearHistory,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clear_history_button")
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    if (showLoginDialog) {
        XiaomiLoginDialog(
            initialQrMode = loginQrMode,
            onDismiss = { showLoginDialog = false },
            onTokenCaptured = onXiaomiTokenCaptured,
            onMessage = onShowToast
        )
    }
}

@Composable
private fun AccInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = RootxMuted)
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = RootxWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
