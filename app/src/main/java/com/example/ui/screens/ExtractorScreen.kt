package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hardware.ArchiveEntryInfo
import com.example.hardware.EntryCategory
import com.example.hardware.FirmwareArchiveReader
import com.example.ui.MiToolUiState
import com.example.ui.components.RootxLogPanel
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
import com.example.ui.theme.RootxMiOrange
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

@Composable
fun ExtractorScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    onPickArchive: (Uri) -> Unit,
    onFilterChanged: (String) -> Unit,
    onExtractDirect: (ArchiveEntryInfo) -> Unit,
    onExtractBatch: (List<ArchiveEntryInfo>, String) -> Unit,
    onCancelExtract: () -> Unit,
    onExtractDestSelected: (Uri) -> Unit,
    onPreviewScript: (ArchiveEntryInfo) -> Unit,
    onClosePreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableIntStateOf(0) } // 0=All, 1=Images, 2=Scripts, 3=Other
    var confirmExtractAll by remember { mutableStateOf(false) }

    val archivePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickArchive(uri) }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { dest ->
        if (dest != null) onExtractDestSelected(dest) else onCancelExtract()
    }

    LaunchedEffect(state.pendingExtractEntry) {
        state.pendingExtractEntry?.let { saveLauncher.launch(it.displayName) }
    }

    val allEntries = state.extractScan?.entries.orEmpty()
    val imageCount = allEntries.count { it.category == EntryCategory.IMAGE || it.category == EntryCategory.PAYLOAD }
    val scriptCount = allEntries.count { it.category == EntryCategory.SCRIPT }
    val otherCount = allEntries.size - imageCount - scriptCount
    val bootEntries = allEntries.filter {
        val n = it.displayName.lowercase()
        n == "boot.img" || n == "init_boot.img" || n == "vendor_boot.img" ||
            n == "recovery.img" || n == "vbmeta.img" || n == "dtbo.img"
    }
    val scriptEntries = allEntries.filter { it.category == EntryCategory.SCRIPT }
    val totalArchiveSize = allEntries.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    val filtered = allEntries.filter { entry ->
        val matchesCategory = when (selectedCategory) {
            1 -> entry.category == EntryCategory.IMAGE || entry.category == EntryCategory.PAYLOAD
            2 -> entry.category == EntryCategory.SCRIPT
            3 -> entry.category == EntryCategory.CONFIG || entry.category == EntryCategory.OTHER
            else -> true
        }
        val q = state.extractFilter.trim().lowercase()
        matchesCategory && (q.isEmpty() || entry.displayName.lowercase().contains(q) || entry.path.lowercase().contains(q))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RootxBg)
    ) {
        RootxScreenHeader(
            title = "Firmware Extractor",
            subtitle = "Save to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                RootxNeonButton(
                    label = if (state.isBusy) "Working..." else "Open ROM (.tgz / .tar.gz / .zip)",
                    accent = RootxMagenta,
                    enabled = !state.isBusy,
                    onClick = { archivePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth().testTag("extractor_open_button")
                )
            }

            if (state.isBusy) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (state.progressLabel.isNotBlank()) {
                            Text(
                                text = state.progressLabel,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = RootxCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (state.progressFraction != null) {
                            LinearProgressIndicator(
                                progress = { state.progressFraction },
                                color = RootxMagenta,
                                trackColor = RootxBorderSubtle,
                                modifier = Modifier.fillMaxWidth().height(5.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                color = RootxMagenta,
                                trackColor = RootxBorderSubtle,
                                modifier = Modifier.fillMaxWidth().height(5.dp)
                            )
                        }
                    }
                }
            }

            if (state.extractScan == null && !state.isBusy) {
                item {
                    RootxNeonCard(
                        corner = 14.dp,
                        borderAccent = RootxBorderSubtle,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = RootxCyan,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Select any Fastboot (.tgz / .tar) or Recovery (.zip)",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = RootxWhite
                            )
                            Text(
                                text = "All extracted files (boot.img, init_boot.img, scripts, etc.) save straight to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = RootxMuted
                            )
                        }
                    }
                }
            }

            if (state.extractScan != null) {
                item {
                    RootxNeonCard(
                        corner = 12.dp,
                        borderAccent = RootxGreen,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = state.extractScan.fileName,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = RootxGreen,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${allEntries.size} files • ${FirmwareArchiveReader.formatBytes(totalArchiveSize)} • Saves to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                color = RootxCyan
                            )
                            if (state.extractScan.truncated) {
                                Text(
                                    text = "Partial scan: archive hit limit or trailing error — listed files can still be extracted.",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = RootxAmber
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (bootEntries.isNotEmpty()) {
                                    RootxNeonButton(
                                        label = "Boot (${bootEntries.size})",
                                        accent = RootxMiOrange,
                                        enabled = !state.isBusy,
                                        horizontalPadding = 8.dp,
                                        verticalPadding = 10.dp,
                                        onClick = { onExtractBatch(bootEntries, "Boot Images") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (scriptEntries.isNotEmpty()) {
                                    RootxNeonButton(
                                        label = "Scripts (${scriptEntries.size})",
                                        accent = RootxCyan,
                                        enabled = !state.isBusy,
                                        horizontalPadding = 8.dp,
                                        verticalPadding = 10.dp,
                                        onClick = { onExtractBatch(scriptEntries, "Scripts") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                RootxNeonButton(
                                    label = "All",
                                    accent = RootxGreen,
                                    enabled = !state.isBusy && allEntries.isNotEmpty(),
                                    horizontalPadding = 8.dp,
                                    verticalPadding = 10.dp,
                                    onClick = { confirmExtractAll = true },
                                    modifier = Modifier.weight(0.85f)
                                )
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = state.extractFilter,
                        onValueChange = onFilterChanged,
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Filled.Search, contentDescription = null, tint = RootxMuted)
                        },
                        trailingIcon = {
                            if (state.extractFilter.isNotEmpty()) {
                                IconButton(onClick = { onFilterChanged("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear filter", tint = RootxMuted)
                                }
                            }
                        },
                        placeholder = { Text("Search boot.img, vendor_boot, super...", fontSize = 12.sp, color = RootxMuted) },
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.5.sp,
                            color = RootxWhite
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RootxMagenta,
                            unfocusedBorderColor = RootxBorderSubtle,
                            focusedTextColor = RootxWhite,
                            unfocusedTextColor = RootxWhite,
                            cursorColor = RootxMagenta,
                            focusedContainerColor = RootxCardDark,
                            unfocusedContainerColor = RootxCardDark
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("extractor_search_input")
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterPill("All (${allEntries.size})", selectedCategory == 0, RootxMagenta) { selectedCategory = 0 }
                        FilterPill("Images ($imageCount)", selectedCategory == 1, RootxMiOrange) { selectedCategory = 1 }
                        FilterPill("Scripts ($scriptCount)", selectedCategory == 2, RootxCyan) { selectedCategory = 2 }
                        FilterPill("Other ($otherCount)", selectedCategory == 3, RootxPurple) { selectedCategory = 3 }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = "No archive files match this filter.",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.5.sp,
                            color = RootxMuted,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                itemsIndexed(
                    items = filtered,
                    key = { index, entry -> "${index}_${entry.path}_${entry.sizeBytes}" }
                ) { _, entry ->
                    val badgeInfo = entryBadge(entry)
                    val isSaved = entry.path in state.savedExtractPaths
                    val folderPrefix = entry.path.replace('\\', '/').substringBeforeLast('/', "").let {
                        if (it.isBlank()) "" else "${it.substringAfterLast('/')}/ • "
                    }
                    RootxNeonCard(
                        corner = 10.dp,
                        borderAccent = when {
                            entry.isDangerousLockScript -> RootxRed
                            isSaved -> RootxGreen
                            else -> RootxBorderSubtle
                        },
                        useRgb = entry.displayName.equals("boot.img", ignoreCase = true) ||
                            entry.displayName.equals("init_boot.img", ignoreCase = true),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(badgeInfo.second.copy(alpha = 0.2f))
                                    .border(1.dp, badgeInfo.second.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                            ) {
                                Text(
                                    text = badgeInfo.first,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = badgeInfo.second,
                                    maxLines = 1
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isSaved) "✓ ${entry.displayName}" else entry.displayName,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = when {
                                        entry.isDangerousLockScript -> RootxRed
                                        isSaved -> RootxGreen
                                        else -> RootxWhite
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$folderPrefix${FirmwareArchiveReader.formatBytes(entry.sizeBytes)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.5.sp,
                                    color = RootxMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (entry.category == EntryCategory.SCRIPT || entry.category == EntryCategory.CONFIG) {
                                RootxNeonButton(
                                    label = "View",
                                    accent = RootxCyan,
                                    horizontalPadding = 10.dp,
                                    verticalPadding = 10.dp,
                                    onClick = { onPreviewScript(entry) }
                                )
                            }
                            RootxNeonButton(
                                label = if (isSaved) "✓" else "Save",
                                accent = RootxGreen,
                                enabled = !state.isBusy,
                                horizontalPadding = 12.dp,
                                verticalPadding = 10.dp,
                                onClick = { onExtractDirect(entry) }
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(2.dp))
                RootxLogPanel(lines = state.extractLog, minHeightDp = 95, maxHeightDp = 160)
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (confirmExtractAll) {
        AlertDialog(
            containerColor = RootxCardDark,
            onDismissRequest = { confirmExtractAll = false },
            title = {
                Text(
                    "Extract All Files?",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = RootxGreen
                )
            },
            text = {
                Text(
                    "Save all ${allEntries.size} files (${FirmwareArchiveReader.formatBytes(totalArchiveSize)}) to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/?\n\nMake sure your phone has enough free storage.",
                    color = RootxWhite,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmExtractAll = false
                        onExtractBatch(allEntries, "All Files")
                    }
                ) {
                    Text("Extract All", color = RootxGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmExtractAll = false }) {
                    Text("Cancel", color = RootxMuted)
                }
            }
        )
    }

    if (state.scriptPreviewTitle != null) {
        AlertDialog(
            containerColor = RootxCardDark,
            onDismissRequest = onClosePreview,
            title = {
                Text(
                    state.scriptPreviewTitle,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = RootxMagenta,
                    fontSize = 13.5.sp
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(
                        text = state.scriptPreviewContent ?: "loading...",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = RootxWhite
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onClosePreview) {
                    Text("Close", color = RootxMagenta)
                }
            }
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accent.copy(alpha = 0.25f) else RootxCardDark)
            .border(1.dp, if (active) accent else RootxBorderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp,
            color = if (active) RootxWhite else RootxMuted,
            maxLines = 1
        )
    }
}

private fun entryBadge(entry: ArchiveEntryInfo): Pair<String, Color> {
    val lower = entry.displayName.lowercase()
    return when {
        entry.isDangerousLockScript -> "LOCK" to RootxRed
        lower == "boot.img" || lower == "init_boot.img" -> "BOOT" to RootxGreen
        entry.category == EntryCategory.PAYLOAD -> "PAY" to RootxAmber
        entry.category == EntryCategory.IMAGE -> "IMG" to RootxMiOrange
        entry.category == EntryCategory.SCRIPT -> "SH" to RootxCyan
        entry.category == EntryCategory.CONFIG -> "CFG" to RootxPurple
        else -> "FILE" to RootxMuted
    }
}
