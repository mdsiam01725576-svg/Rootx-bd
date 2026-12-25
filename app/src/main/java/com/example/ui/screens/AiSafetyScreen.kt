package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AiChatMessage
import com.example.ui.AiSafetyUiState
import com.example.ui.AiSafetyViewModel
import com.example.ui.MiToolUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxScreenHeader
import com.example.ui.components.buildLiveToolContext
import com.example.ui.components.rememberRgbHue
import com.example.ui.components.rgbColorAt
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGold
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

@Composable
fun AiSafetyScreen(
    state: MiToolUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    aiViewModel: AiSafetyViewModel = viewModel()
) {
    val uiState by aiViewModel.uiState.collectAsStateWithLifecycle()
    val messages by aiViewModel.messages.collectAsStateWithLifecycle()
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val hue = rememberRgbHue(3600)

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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF17120A), RootxBg, Color(0xFF070605)))
            )
    ) {
        RootxScreenHeader(
            title = "AI Safety Assistant",
            subtitle = "Pre-flash checks • MiUnlock error help • Live guide",
            onBack = onBack
        )

        // Quick-Action Prompt Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiQuickChip("Check My Status", rgbColorAt(hue, 0f)) {
                submit("আমার বর্তমান কানেক্টেড ডিভাইস ও MiUnlock স্ট্যাটাস চেক করে বলো পরের নিরাপদ ধাপ কী?")
            }
            AiQuickChip("MiUnlock Errors", rgbColorAt(hue, 80f)) {
                submit("Xiaomi MiUnlock error codes 20031, 20036, 20045, 20091 ও 10013 এর সহজ সমাধান বাংলায় দাও।")
            }
            AiQuickChip("boot vs init_boot", rgbColorAt(hue, 160f)) {
                submit("Android 13+ ফোনে boot.img আর init_boot.img কোনটা ফ্ল্যাশ করা নিরাপদ এবং কীভাবে ভুল এড়াবো?")
            }
            AiQuickChip("Permission Apply", rgbColorAt(hue, 240f)) {
                submit("Mi Community থেকে HyperOS bootloader unlock permission নেওয়ার সঠিক GMT+8 নিয়ম ও সাধারণ ভুলগুলো বলো।")
            }
        }

        // Conversation List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messages.isEmpty() && !isBusy && uiState !is AiSafetyUiState.Error) {
                item {
                    GlassCard(corner = 16.dp, useRgb = true, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = rgbColorAt(hue, 40f),
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "Smart Mistake-Prevention Guide",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = RootxWhite
                                )
                            }
                            Text(
                                text = "ফ্ল্যাশ, বুট ইমেজ সিলেকশন, A/B স্লট অথবা Xiaomi Unlock করার আগে এখানে প্রশ্ন করুন — কোনো ভুল হওয়ার আগেই ধাপে ধাপে সতর্কতা ও সমাধান পাবেন।",
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = RootxMuted
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x441C160C))
                                    .border(1.dp, RootxBorderSubtle, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.Security, contentDescription = null, tint = RootxGreen, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Live context attached automatically • $liveContext",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.5.sp,
                                        lineHeight = 13.sp,
                                        color = RootxCyan
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(items = messages, key = { "ai_msg_${it.id}" }) { msg ->
                AiChatBubble(message = msg, hue = hue)
            }

            if (uiState is AiSafetyUiState.Loading) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(RootxCardDark)
                            .border(1.dp, rgbColorAt(hue, 120f, alpha = 0.6f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = rgbColorAt(hue, 120f),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Analyzing safety steps...",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = RootxWhite
                        )
                    }
                }
            }

            if (streamingText != null) {
                item {
                    AiChatBubble(
                        message = AiChatMessage(id = -1L, isUser = false, text = streamingText),
                        hue = hue
                    )
                }
            }

            val errState = uiState as? AiSafetyUiState.Error
            if (errState != null) {
                item {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(RootxRed.copy(alpha = 0.16f))
                            .border(1.dp, RootxRed, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                            .testTag("ai_error_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = RootxRed, modifier = Modifier.size(18.dp))
                            Text(
                                text = "AI Error",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = RootxRed
                            )
                        }
                        Text(
                            text = errState.message,
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.5.sp,
                            color = RootxWhite
                        )
                        if (errState.message.contains("403") && com.example.BuildConfig.DEBUG) {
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
                                        verticalPadding = 7.dp,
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
                                        verticalPadding = 7.dp,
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
                                        verticalPadding = 7.dp,
                                        onClick = {
                                            com.example.security.setForceDebugAppCheckEnabled(ctx, false)
                                            forceDebug = false
                                            android.widget.Toast.makeText(ctx, "Switched to reCAPTCHA mode. Restart app to apply.", android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    )
                                }
                            }
                        }
                        val lastUser = messages.lastOrNull { it.isUser }?.text
                        if (!lastUser.isNullOrBlank()) {
                            RootxNeonButton(
                                label = "Retry",
                                accent = RootxCyan,
                                verticalPadding = 8.dp,
                                onClick = { aiViewModel.retryLastPrompt(liveContext) }
                            )
                        }
                    }
                }
            }
        }

        // Bottom Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xF015110B))
                .border(
                    1.dp,
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFF8C6A1B),
                            Color(0xFFFBE3A8),
                            Color(0xFFD4AF37),
                            Color(0xFF8C6A1B)
                        )
                    ),
                    RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (messages.isNotEmpty()) {
                IconButton(
                    onClick = { aiViewModel.clearConversation() },
                    modifier = Modifier.testTag("ai_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Clear chat",
                        tint = RootxMuted
                    )
                }
            }
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = "Ask about unlock, boot.img, errors...",
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 12.sp,
                        color = RootxMuted
                    )
                },
                textStyle = TextStyle(
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 13.sp,
                    color = RootxWhite
                ),
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = rgbColorAt(hue, 0f),
                    unfocusedBorderColor = RootxBorderSubtle,
                    focusedTextColor = RootxWhite,
                    unfocusedTextColor = RootxWhite,
                    cursorColor = rgbColorAt(hue, 0f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_prompt_input")
            )
            IconButton(
                onClick = { submit(inputText) },
                enabled = !isBusy && inputText.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (!isBusy && inputText.isNotBlank()) {
                            Brush.linearGradient(listOf(rgbColorAt(hue, 0f), rgbColorAt(hue, 120f)))
                        } else {
                            Brush.linearGradient(listOf(RootxCardDark, RootxCardDark))
                        }
                    )
                    .testTag("ai_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send prompt",
                    tint = if (!isBusy && inputText.isNotBlank()) Color.White else RootxMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun AiQuickChip(label: String, accent: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.24f))
            .border(1.5.dp, accent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = RootxWhite
        )
    }
}

@Composable
private fun AiChatBubble(message: AiChatMessage, hue: Float) {
    val align = if (message.isUser) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleBg = if (message.isUser) Color(0xEE231C11) else Color(0xEE14110C)
    val borderBrush = if (message.isUser) {
        Brush.horizontalGradient(listOf(Color(0xFFFBE3A8), Color(0xFFD4AF37)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFFB58E2D), Color(0xFFE8C872)))
    }
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .clip(RoundedCornerShape(14.dp))
                .background(bubbleBg)
                .border(1.dp, borderBrush, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = if (message.isUser) "YOU" else "ROOTX AI SAFETY",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                color = if (message.isUser) Color(0xFFFBE3A8) else Color(0xFFD4AF37)
            )
            Text(
                text = message.text,
                fontFamily = SpaceGroteskFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = RootxWhite
            )
        }
    }
}
