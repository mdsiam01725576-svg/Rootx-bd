package com.example.ui.components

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AiChatMessage
import com.example.ui.AiSafetyUiState
import com.example.ui.AiSafetyViewModel
import com.example.ui.MiToolUiState
import com.example.ui.ToolScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGold
import com.example.ui.theme.RootxGoldLight
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

data class ToolAiProfile(
    val title: String,
    val chips: List<Pair<String, String>>
)

fun buildLiveToolContext(state: MiToolUiState): String = buildString {
    append("Screen: ").append(state.currentScreen.name)
    val usb = state.usbDevices.firstOrNull()
    append(" | USB: ").append(
        when {
            usb == null -> "Disconnected"
            usb.hasFastbootInterface -> "Fastboot (${usb.vendorLabel} ${usb.vendorIdHex}:${usb.productIdHex}, perm=${usb.hasPermission})"
            usb.hasAdbInterface -> "ADB (${usb.vendorLabel} ${usb.vendorIdHex}:${usb.productIdHex}, perm=${usb.hasPermission})"
            usb.isQualcommEdl -> "EDL 9008 (${usb.vendorIdHex}:${usb.productIdHex})"
            usb.isMediatekBrom -> "MTK BROM (${usb.vendorIdHex}:${usb.productIdHex})"
            else -> "${usb.vendorLabel} (${usb.vendorIdHex}:${usb.productIdHex})"
        }
    )
    append(" | Region: ").append(state.selectedRegionCode)
    append(" | Mi Login: ").append(if (state.xiaomiLoggedIn) "Yes" else "No")
    if (!state.unlockCodename.isNullOrBlank()) append(" | Codename: ").append(state.unlockCodename)
    if (!state.unlockState.isNullOrBlank()) append(" | BL State: ").append(state.unlockState)
    if (!state.activeSlot.isNullOrBlank()) append(" | Active Slot: ").append(state.activeSlot)
    if (!state.unlockServerStatus.isNullOrBlank()) append(" | Unlock Status: ").append(state.unlockServerStatus)
    if (!state.unlockTimerHint.isNullOrBlank()) append(" | Timer: ").append(state.unlockTimerHint)
    state.selectedScriptEntry?.let { append(" | ROM Script: ").append(it.displayName) }
    if (state.singlePartitionName.isNotBlank()) append(" | Partition: ").append(state.singlePartitionName)
    if (state.applyStatusText.isNotBlank()) append(" | Apply: ").append(state.applyStatusText)
    state.hostRootStatus?.let { append(" | Host Root: ").append(if (it.rootGranted) "GRANTED" else "NO") }
}

fun toolAiProfile(screen: ToolScreen): ToolAiProfile = when (screen) {
    ToolScreen.UNLOCK -> ToolAiProfile(
        title = "Xiaomi Unlock AI Guard",
        chips = listOf(
            "Check Readiness" to "আমার বর্তমান ডিভাইস ও MiUnlock স্ট্যাটাস দেখে বলো এখন আনলক করা নিরাপদ কিনা ও কোনো ভুল এড়াতে কী করব?",
            "Fix Error Code" to "Xiaomi MiUnlock error 20031, 20036, 20041, 20045, 20091 ও 10013 এর সহজ সমাধান বাংলায় দাও।",
            "Data Wipe?" to "Bootloader unlock করলে কী কী ডেটা যাবে এবং আগে কী ব্যাকআপ নেব?"
        )
    )
    ToolScreen.UNIVERSAL_UNLOCK -> ToolAiProfile(
        title = "Universal BL AI Guard",
        chips = listOf(
            "Brand Guide" to "Pixel, OnePlus, Motorola, Nothing ও Samsung এর নিরাপদ bootloader unlock নিয়ম সংক্ষেপে বলো।",
            "Fastboot Error" to "flashing unlock কাজ না করলে (FAILED / not allowed) কীভাবে ঠিক করব?",
            "Critical Unlock" to "unlock_critical কখন দরকার এবং কখন দেওয়া বিপজ্জনক?"
        )
    )
    ToolScreen.FLASH_ROM -> ToolAiProfile(
        title = "ROM Flash AI Guard",
        chips = listOf(
            "Check Script Safety" to "আমার নির্বাচিত ROM স্ক্রিপ্ট ও স্লট নিরাপদ কিনা যাচাই করার চেকলিস্ট দাও (flash_all vs flash_all_lock)।",
            "ARB Warning" to "Anti-Rollback (ARB) ও ভুল রিজিয়ন ROM ফ্ল্যাশ করলে কী হয় ও কীভাবে বাঁচব?",
            "boot vs init_boot" to "Android 13+ ফোনে boot.img নাকি init_boot.img ফ্ল্যাশ করব?"
        )
    )
    ToolScreen.MI_ASSISTANT -> ToolAiProfile(
        title = "Mi Assistant AI Guard",
        chips = listOf(
            "Sideload Safe?" to "Recovery Mi Assistant দিয়ে OTA zip sideload করার নিরাপদ নিয়ম ও সাধারণ ভুলগুলো বলো।",
            "Format Data?" to "Format Data কখন দরকার আর কখন করা উচিত নয়?"
        )
    )
    ToolScreen.EXTRACTOR -> ToolAiProfile(
        title = "Extractor AI Guard",
        chips = listOf(
            "Which .img?" to "Magisk/KernelSU রুট প্যাচ করার জন্য ROM থেকে ঠিক কোন .img ফাইল এক্সট্রাক্ট করব?",
            "payload.bin?" to "OTA payload.bin থেকে boot বা init_boot নেওয়ার নিয়ম বলো।"
        )
    )
    ToolScreen.BACKUP_DUMPER -> ToolAiProfile(
        title = "Boot & Backup AI Guard",
        chips = listOf(
            "Must Backup" to "ফ্ল্যাশ বা রুট করার আগে কোন পার্টিশনগুলো (boot, init_boot, efs, persist) ব্যাকআপ রাখা জরুরি?",
            "Need Root?" to "পার্টিশন ডাম্প করতে রুট না থাকলে নিরাপদ বিকল্প কী?"
        )
    )
    ToolScreen.CHIPSET_CENTER -> ToolAiProfile(
        title = "EDL / BROM AI Guard",
        chips = listOf(
            "Hard Bootloop" to "ফোন Recovery বা Fastboot-এ না ঢুকে হার্ড বুটলুপে থাকলে বাস্তব সমাধান কী?",
            "EDL vs BROM" to "Qualcomm EDL 9008 এবং MediaTek BROM-এর মধ্যে পার্থক্য ও নিরাপদ অফিসিয়াল টুল বলো।"
        )
    )
    ToolScreen.REPAIR_CENTER -> ToolAiProfile(
        title = "Repair & APK AI Guard",
        chips = listOf(
            "APK Safety" to "কোনো APK ইনস্টল করার আগে কোন পারমিশন ও SHA-256 সিগনেচার চেক করা উচিত?",
            "Bootloop Fix" to "সফট বুটলুপে ডেটা না হারিয়ে কীভাবে রিকভার করব?"
        )
    )
    ToolScreen.ADVANCED_TOOLS -> ToolAiProfile(
        title = "Advanced Lab AI Guard",
        chips = listOf(
            "A/B Slot Safety" to "সক্রিয় A/B স্লট পরিবর্তন করার আগে কী সতর্কতা নেওয়া জরুরি?",
            "GSI Check" to "GSI ফ্ল্যাশ করার আগে vbmeta, Treble ও partition size কীভাবে যাচাই করব?",
            "EFS Warning" to "EFS/Modem নষ্ট হলে কী হয় এবং নিরাপদ ব্যাকআপ টিপস দাও।"
        )
    )
    ToolScreen.DEVICE_INFO -> ToolAiProfile(
        title = "Device Info AI Guard",
        chips = listOf(
            "Read My Status" to "আমার বর্তমান USB ও ডিভাইস স্ট্যাটাস বিশ্লেষণ করে সহজ বাংলায় বুঝিয়ে দাও।",
            "getvar Help" to "গুরুত্বপূর্ণ Fastboot getvar ভ্যারিয়েবলগুলো (unlocked, current-slot, anti) বুঝিয়ে দাও।"
        )
    )
    ToolScreen.APPLY_PERMISSION -> ToolAiProfile(
        title = "Shell & Quota AI Guard",
        chips = listOf(
            "GMT+8 Tips" to "HyperOS Mi Community permission নেওয়ার সঠিক GMT+8 সময় ও সাধারণ ভুলগুলো বলো।",
            "Safe Commands" to "সবচেয়ে দরকারি ও নিরাপদ ADB/Fastboot চেক কমান্ডগুলো তালিকা দাও।"
        )
    )
    ToolScreen.ROOT_HUB -> ToolAiProfile(
        title = "Root Hub AI Guard",
        chips = listOf(
            "Magisk vs KSU" to "Magisk, KernelSU ও APatch-এর মধ্যে কোনটি কখন ভালো ও নিরাপদ?",
            "Bootloop Safe" to "ভুল patched boot ফ্ল্যাশ হয়ে বুটলুপ হলে কীভাবে স্টক boot ফিরিয়ে আনব?"
        )
    )
    else -> ToolAiProfile(
        title = "ROOTX AI Safety Guard",
        chips = listOf(
            "Check My Status" to "আমার বর্তমান ডিভাইস ও অ্যাপ স্ট্যাটাস দেখে বলো পরের নিরাপদ ধাপ কী?",
            "Safety Checklist" to "যেকোনো ফ্ল্যাশ বা আনলকের আগে ৫টি জরুরি সতর্কতা বাংলায় বলো।"
        )
    )
}

@Composable
fun FloatingAiGuardPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderBrush = Brush.linearGradient(
        listOf(
            RootxGoldLight,
            Color(0xFF5EEAD4),
            Color(0xFFC084FC),
            RootxGold
        )
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xF5211B11), Color(0xF5141009))))
            .border(1.4.dp, borderBrush, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("floating_ai_guard_button")
    ) {
        Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = "Ask AI Safety Guard",
            tint = RootxGoldLight,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = "Ask AI",
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 12.sp,
            color = RootxGoldLight
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalAiSafetySheet(
    screen: ToolScreen,
    state: MiToolUiState,
    aiViewModel: AiSafetyViewModel,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uiState by aiViewModel.uiState.collectAsStateWithLifecycle()
    val messages by aiViewModel.messages.collectAsStateWithLifecycle()
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val profile = remember(screen) { toolAiProfile(screen) }
    val liveContext = remember(
        state.currentScreen,
        state.usbDevices,
        state.unlockCodename,
        state.unlockState,
        state.unlockServerStatus,
        state.unlockTimerHint,
        state.activeSlot,
        state.selectedRegionCode,
        state.xiaomiLoggedIn,
        state.selectedScriptEntry,
        state.singlePartitionName,
        state.applyStatusText,
        state.hostRootStatus
    ) {
        buildLiveToolContext(state)
    }

    val isBusy = uiState is AiSafetyUiState.Loading || uiState is AiSafetyUiState.Streaming
    val streamingText = (uiState as? AiSafetyUiState.Streaming)?.partialText
    val isImeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    LaunchedEffect(messages.size, streamingText?.length, isImeOpen) {
        val total = messages.size + (if (streamingText != null || uiState is AiSafetyUiState.Loading || uiState is AiSafetyUiState.Error) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem((total - 1).coerceAtLeast(0))
        }
    }

    fun submit(prompt: String) {
        if (prompt.isBlank() || isBusy) return
        aiViewModel.sendPrompt(prompt, liveContext)
        inputText = ""
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0E0B07),
        contentColor = RootxWhite,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = RootxGoldLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = profile.title,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.5.sp,
                            color = RootxGoldLight
                        )
                        Text(
                            text = "Live context attached automatically",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.5.sp,
                            color = RootxGreen
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close AI Guard", tint = RootxMuted)
                }
            }

            // Context-specific 1-tap safety chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                profile.chips.forEach { (label, prompt) ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1E180F))
                            .border(1.dp, RootxGold.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                            .clickable(enabled = !isBusy) { submit(prompt) }
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = label,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = RootxGoldLight
                        )
                    }
                }
            }

            // Chat area
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty() && !isBusy && uiState !is AiSafetyUiState.Error) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF16120B))
                                .border(1.dp, RootxBorderSubtle, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Security, contentDescription = null, tint = RootxGreen, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "এই স্ক্রিনে যেকোনো কাজ করার আগে সন্দেহ থাকলে প্রশ্ন করুন বা উপরের বাটনে চাপ দিন — ভুল হওয়ার আগেই ধাপে ধাপে গাইড পাবেন।\n\n$liveContext",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = RootxMuted
                                )
                            }
                        }
                    }
                }

                items(items = messages, key = { "sheet_ai_${it.id}" }) { msg ->
                    val align = if (msg.isUser) Alignment.CenterEnd else Alignment.CenterStart
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = align) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (msg.isUser) Color(0xFF241C11) else Color(0xFF14110C))
                                .border(
                                    1.dp,
                                    if (msg.isUser) RootxGoldLight.copy(alpha = 0.7f) else RootxGold.copy(alpha = 0.5f),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = if (msg.isUser) "YOU" else "ROOTX AI",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                color = if (msg.isUser) RootxGoldLight else RootxGold
                            )
                            Text(
                                text = msg.text,
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = RootxWhite
                            )
                        }
                    }
                }

                if (uiState is AiSafetyUiState.Loading) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(RootxCardDark)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            CircularProgressIndicator(color = RootxGoldLight, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text("Checking safety steps...", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = RootxWhite)
                        }
                    }
                }

                if (streamingText != null) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.92f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF14110C))
                                    .border(1.dp, RootxGold.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text("ROOTX AI", fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp, color = RootxGold)
                                Text(streamingText, fontFamily = SpaceGroteskFontFamily, fontSize = 12.5.sp, lineHeight = 18.sp, color = RootxWhite)
                            }
                        }
                    }
                }

                val err = uiState as? AiSafetyUiState.Error
                if (err != null) {
                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(RootxRed.copy(alpha = 0.16f))
                                .border(1.dp, RootxRed, RoundedCornerShape(12.dp))
                                .padding(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = RootxRed, modifier = Modifier.size(16.dp))
                                Text("AI Error", fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = RootxRed)
                            }
                            Text(err.message, fontFamily = SpaceGroteskFontFamily, fontSize = 11.sp, color = RootxWhite)
                            if (err.message.contains("403") && com.example.BuildConfig.DEBUG) {
                                val ctx = androidx.compose.ui.platform.LocalContext.current
                                var forceDebug by remember { mutableStateOf(com.example.security.isForceDebugAppCheckEnabled(ctx)) }
                                val token = remember { com.example.security.getOrCreateLocalDebugToken(ctx) }
                                if (token.isNotBlank()) {
                                    Text(
                                        text = "Debug Token: $token",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        color = RootxCyan
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        RootxNeonButton(
                                            label = if (forceDebug) "Copy Token" else "Copy & Use Debug",
                                            accent = RootxGreen,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("App Check Debug Token", token))
                                                com.example.security.setForceDebugAppCheckEnabled(ctx, true)
                                                forceDebug = true
                                                android.widget.Toast.makeText(ctx, "Token copied! Add in Firebase App Check & restart app.", android.widget.Toast.LENGTH_LONG).show()
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                        RootxNeonButton(
                                            label = "Open Console",
                                            accent = RootxCyan,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                runCatching {
                                                    ctx.startActivity(
                                                        android.content.Intent(
                                                            android.content.Intent.ACTION_VIEW,
                                                            android.net.Uri.parse("https://console.firebase.google.com/project/gen-lang-client-0610581441/appcheck/apps")
                                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (forceDebug) {
                                        RootxNeonButton(
                                            label = "Switch to reCAPTCHA",
                                            accent = RootxGold,
                                            verticalPadding = 6.dp,
                                            onClick = {
                                                com.example.security.setForceDebugAppCheckEnabled(ctx, false)
                                                forceDebug = false
                                                android.widget.Toast.makeText(ctx, "Switched to reCAPTCHA mode. Restart app to apply.", android.widget.Toast.LENGTH_LONG).show()
                                            }
                                        )
                                    }
                                }
                            }
                            if (messages.any { it.isUser }) {
                                RootxNeonButton(
                                    label = "Retry",
                                    accent = RootxCyan,
                                    verticalPadding = 6.dp,
                                    onClick = { aiViewModel.retryLastPrompt(liveContext) }
                                )
                            }
                        }
                    }
                }
            }

            // Input bar pinned cleanly above keyboard
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (messages.isNotEmpty()) {
                    IconButton(onClick = { aiViewModel.clearConversation() }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Clear AI chat", tint = RootxMuted)
                    }
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            "যেকোনো প্রশ্ন লিখুন...",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 12.sp,
                            color = RootxMuted
                        )
                    },
                    textStyle = TextStyle(fontFamily = SpaceGroteskFontFamily, fontSize = 13.sp, color = RootxWhite),
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = RootxGoldLight,
                        unfocusedBorderColor = RootxBorderSubtle,
                        focusedTextColor = RootxWhite,
                        unfocusedTextColor = RootxWhite,
                        cursorColor = RootxGoldLight
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { submit(inputText) },
                    enabled = !isBusy && inputText.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (!isBusy && inputText.isNotBlank()) RootxGold else RootxCardDark)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send prompt",
                        tint = if (!isBusy && inputText.isNotBlank()) Color.Black else RootxMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
