package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cloud.InAppApkUpdater
import com.example.cloud.UpdateDownloadState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxGold
import com.example.ui.theme.RootxGoldLight
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

@Composable
fun InAppUpdateDialog(
    currentVersion: String,
    latestVersion: String,
    updateMessage: String,
    hasValidUrl: Boolean,
    mustForceUpdate: Boolean,
    downloadState: UpdateDownloadState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDownloading = downloadState is UpdateDownloadState.Downloading
    val accent = when {
        downloadState is UpdateDownloadState.Error -> RootxRed
        downloadState is UpdateDownloadState.ReadyToInstall -> RootxGreen
        mustForceUpdate -> RootxRed
        else -> RootxGoldLight
    }

    AlertDialog(
        containerColor = RootxCardDark,
        titleContentColor = accent,
        textContentColor = RootxWhite,
        onDismissRequest = {
            if (!mustForceUpdate && !isDownloading) onDismiss()
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = when (downloadState) {
                            is UpdateDownloadState.ReadyToInstall -> Icons.Filled.InstallMobile
                            is UpdateDownloadState.Error -> Icons.Filled.Warning
                            is UpdateDownloadState.NeedsPermission -> Icons.Filled.Security
                            is UpdateDownloadState.NeedsBrowser -> Icons.Filled.OpenInBrowser
                            else -> Icons.Filled.CloudDownload
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = if (mustForceUpdate) "REQUIRED UPDATE" else "ONLINE AUTO-UPDATE",
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(RootxGreen.copy(alpha = 0.14f))
                        .border(
                            1.dp,
                            Brush.horizontalGradient(listOf(RootxGold, RootxGreen)),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "v$currentVersion  →  v$latestVersion",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = RootxGreen
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = updateMessage.ifBlank {
                        "নতুন ভার্সন আপডেট পাওয়া গেছে! সেরা ফিচার ও সিকিউরিটির জন্য অ্যাপ থেকেই সরাসরি ডাউনলোড ও ইনস্টল করুন।"
                    },
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = RootxWhite
                )

                when (downloadState) {
                    is UpdateDownloadState.Idle -> {
                        if (!hasValidUrl) {
                            Text(
                                text = "অ্যাডমিন এখনো ডাইরেক্ট HTTPS .apk লিংক সেট করেননি।",
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 11.5.sp,
                                color = RootxAmber
                            )
                        } else {
                            Text(
                                text = "অ্যাপ থেকেই সরাসরি ডাউনলোড হবে। Android নিয়ম অনুযায়ী ডাউনলোড শেষে একবার 'Install' চাপতে হবে।",
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = RootxMuted
                            )
                        }
                    }

                    is UpdateDownloadState.Downloading -> {
                        val frac = downloadState.percent?.let { it / 100f }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (frac != null) {
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = RootxGoldLight,
                                    trackColor = RootxMuted.copy(alpha = 0.25f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = RootxGoldLight,
                                    trackColor = RootxMuted.copy(alpha = 0.25f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (downloadState.totalBytes > 0L) {
                                        "${InAppApkUpdater.formatMb(downloadState.bytesDownloaded)} / ${InAppApkUpdater.formatMb(downloadState.totalBytes)}"
                                    } else {
                                        InAppApkUpdater.formatMb(downloadState.bytesDownloaded)
                                    },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.5.sp,
                                    color = RootxGoldLight
                                )
                                Text(
                                    text = downloadState.percent?.let { "$it%" } ?: "Downloading...",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp,
                                    color = RootxGreen
                                )
                            }
                        }
                    }

                    is UpdateDownloadState.ReadyToInstall -> {
                        Text(
                            text = "ডাউনলোড সম্পূর্ণ (${InAppApkUpdater.formatMb(downloadState.sizeBytes)})! এখন নিচের 'INSTALL APK' বাটনে চাপ দিয়ে আপডেট শেষ করুন।",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 12.sp,
                            color = RootxGreen
                        )
                    }

                    is UpdateDownloadState.NeedsPermission -> {
                        Text(
                            text = "ডাউনলোড সম্পূর্ণ (${InAppApkUpdater.formatMb(downloadState.sizeBytes)})। আপডেট ইনস্টল করতে একবার 'Install Unknown Apps' অনুমতি দিন, তারপর ফিরে এসে 'INSTALL APK' চাপুন।",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = RootxAmber
                        )
                    }

                    is UpdateDownloadState.NeedsBrowser -> {
                        Text(
                            text = downloadState.reason,
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = RootxAmber
                        )
                    }

                    is UpdateDownloadState.Error -> {
                        Text(
                            text = downloadState.message,
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = RootxRed
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (downloadState) {
                is UpdateDownloadState.Idle -> {
                    TextButton(enabled = hasValidUrl, onClick = onStartDownload) {
                        Text(
                            text = "UPDATE NOW",
                            color = if (hasValidUrl) RootxGreen else RootxMuted,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                is UpdateDownloadState.Downloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text(text = "CANCEL", color = RootxRed, fontWeight = FontWeight.Bold)
                    }
                }

                is UpdateDownloadState.ReadyToInstall -> {
                    TextButton(onClick = onInstallApk) {
                        Text(text = "INSTALL APK", color = RootxGreen, fontWeight = FontWeight.ExtraBold)
                    }
                }

                is UpdateDownloadState.NeedsPermission -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onOpenPermissionSettings) {
                            Text(text = "ALLOW", color = RootxAmber, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onInstallApk) {
                            Text(text = "INSTALL", color = RootxGreen, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                is UpdateDownloadState.NeedsBrowser -> {
                    TextButton(onClick = onOpenInBrowser) {
                        Text(text = "OPEN BROWSER", color = RootxGoldLight, fontWeight = FontWeight.ExtraBold)
                    }
                }

                is UpdateDownloadState.Error -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (downloadState.fallbackUrl.isNotEmpty()) {
                            TextButton(onClick = onOpenInBrowser) {
                                Text(text = "BROWSER", color = RootxGoldLight, fontWeight = FontWeight.Bold)
                            }
                        }
                        TextButton(onClick = onStartDownload) {
                            Text(text = "RETRY", color = RootxGreen, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        },
        dismissButton = if (!mustForceUpdate && !isDownloading) {
            {
                TextButton(onClick = onDismiss) {
                    Text(text = "LATER", color = RootxMuted)
                }
            }
        } else null
    )
}
