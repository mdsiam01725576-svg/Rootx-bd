package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.MiToolUiState
import com.example.ui.ToolScreen
import com.example.ui.components.openTelegramChannel
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxGold
import com.example.ui.theme.RootxGoldDeep
import com.example.ui.theme.RootxGoldLight
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

private data class HomeToolItem(
    val title: String,
    val subtitle: String,
    val screen: ToolScreen,
    val tab: Int = 0,
    val tag: String,
    val icon: ImageVector? = null,
    val badgeText: String? = null,
    val prismAccent: Color = Color(0xFF56D8FF)
)

// Obsidian & Liquid Champagne Gold + subtle static prismatic RGB (zero animation overhead, silky 120fps)
private val GoldBgTop = Color(0xFF14110D)
private val GoldBgMid = Color(0xFF0B0907)
private val GoldBgBottom = Color(0xFF060504)
private val GoldGlassTop = Color(0xF2211B13)
private val GoldGlassBot = Color(0xF0110E0A)

private val PrismCyan = Color(0xFF5EEAD4)
private val PrismBlue = Color(0xFF60A5FA)
private val PrismViolet = Color(0xFFC084FC)
private val PrismRose = Color(0xFFF472B6)
private val PrismAmber = Color(0xFFFBBF24)

private val HeroPrismRim = Brush.linearGradient(
    listOf(
        RootxGoldLight,
        PrismCyan.copy(alpha = 0.85f),
        PrismViolet.copy(alpha = 0.80f),
        PrismRose.copy(alpha = 0.72f),
        RootxGold,
        RootxGoldLight
    )
)

private val GoldPrismRing = Brush.sweepGradient(
    listOf(
        RootxGoldLight,
        RootxGold,
        PrismCyan.copy(alpha = 0.85f),
        PrismViolet.copy(alpha = 0.85f),
        PrismRose.copy(alpha = 0.75f),
        RootxGold,
        RootxGoldLight
    )
)

private val GoldBadgeBrush = Brush.verticalGradient(
    listOf(
        Color(0xFFFBE3A8),
        Color(0xFFD4AF37),
        Color(0xFF9E7921)
    )
)

private val GoldBadgeTextBrush = Brush.horizontalGradient(
    listOf(RootxGoldLight, RootxGold, Color(0xFFFFF1C9))
)

// 14 unique, working tool modules with subtle prismatic edge accents
private val ALL_HOME_TOOLS = listOf(
    HomeToolItem("Xiaomi Unlock", "Mi ID & Timer", ToolScreen.UNLOCK, 0, "card_unlock", Icons.Filled.Lock, prismAccent = PrismViolet),
    HomeToolItem("Universal BL", "Fastboot Brands", ToolScreen.UNIVERSAL_UNLOCK, 0, "card_universal_unlock", Icons.Filled.Bolt, prismAccent = PrismBlue),
    HomeToolItem("Boot Image Lab", "Dump & Patch", ToolScreen.BACKUP_DUMPER, 0, "card_dumper", Icons.Filled.Storage, prismAccent = PrismCyan),
    HomeToolItem("ROM Flasher", "Fastboot / .img", ToolScreen.FLASH_ROM, 0, "card_flash", Icons.Filled.Bolt, prismAccent = PrismAmber),
    HomeToolItem("ROM Extractor", ".tgz / .zip", ToolScreen.EXTRACTOR, 0, "card_extractor", Icons.Filled.Memory, prismAccent = PrismCyan),
    HomeToolItem("Mi Assistant", "Sideload", ToolScreen.MI_ASSISTANT, 0, "card_assistant", badgeText = "MI", prismAccent = PrismRose),
    HomeToolItem("EDL / BROM", "Chipset & Loop", ToolScreen.CHIPSET_CENTER, 0, "card_chipset", badgeText = "Q", prismAccent = PrismBlue),
    HomeToolItem("ADB / Fastboot", "USB CLI Shell", ToolScreen.APPLY_PERMISSION, 0, "card_apply", Icons.Filled.Terminal, prismAccent = PrismCyan),
    HomeToolItem("Apply Perm", "GMT+8 Quota", ToolScreen.APPLY_PERMISSION, 2, "card_apply_perm", Icons.Outlined.Schedule, prismAccent = PrismAmber),
    HomeToolItem("Repair & APK", "Diag & Apps", ToolScreen.REPAIR_CENTER, 0, "card_repair", Icons.Filled.Build, prismAccent = PrismViolet),
    HomeToolItem("Advanced Lab", "Slot / GSI / EFS", ToolScreen.ADVANCED_TOOLS, 0, "card_advanced", Icons.Filled.DeveloperBoard, prismAccent = PrismBlue),
    HomeToolItem("Device Info", "Specs & Vars", ToolScreen.DEVICE_INFO, 0, "card_device_info", Icons.Filled.Info, prismAccent = PrismCyan),
    HomeToolItem("Account", "Key & Settings", ToolScreen.ACCOUNT_CENTER, 0, "card_account", Icons.Filled.Person, prismAccent = PrismRose),
    HomeToolItem("AI Safety", "Smart Guide", ToolScreen.AI_ASSISTANT, 0, "card_ai_assistant", Icons.Filled.AutoAwesome, prismAccent = PrismViolet)
)

@Composable
fun HomeDashboardScreen(
    state: MiToolUiState,
    onOpenDrawer: () -> Unit,
    onNavigate: (ToolScreen, Int) -> Unit,
    onSearchChange: (String) -> Unit,
    onScanUsb: () -> Unit,
    onQuickAction: (String) -> Unit,
    onLockApp: () -> Unit,
    onCheckUpdate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var confirmCleanData by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val heroPreview = if (isInspection) painterResource(R.drawable.img_hero_gold_rgb) else null
    val emblemPreview = if (isInspection) painterResource(R.drawable.img_rootx_emblem) else null

    val connectedDevice = state.usbDevices.firstOrNull { it.hasFastbootInterface || it.hasAdbInterface }
        ?: state.usbDevices.firstOrNull()
    val isConnected = connectedDevice != null
    val hasPermission = connectedDevice?.hasPermission == true
    val statusText = when {
        !isConnected -> "No USB"
        !hasPermission -> "Permit"
        connectedDevice.hasFastbootInterface -> "Fastboot"
        connectedDevice.hasAdbInterface -> "ADB"
        connectedDevice.isQualcommEdl -> "EDL 9008"
        connectedDevice.isMediatekBrom -> "BROM"
        else -> "USB"
    }
    val statusColor = when {
        !isConnected -> Color(0xFFEF6B6B)
        !hasPermission -> RootxGoldLight
        connectedDevice.hasFastbootInterface || connectedDevice.hasAdbInterface -> RootxGreen
        else -> PrismCyan
    }

    val query = state.homeSearchQuery.trim()
    val filteredTools = remember(query) {
        if (query.isEmpty()) ALL_HOME_TOOLS
        else ALL_HOME_TOOLS.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.subtitle.contains(query, ignoreCase = true)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(GoldBgTop, GoldBgMid, GoldBgBottom))
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // Dedicated clean top app bar (ZERO icons overlapping the hero logo)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenDrawer,
                    modifier = Modifier.testTag("open_drawer_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF19140E))
                            .border(
                                1.dp,
                                Brush.linearGradient(listOf(RootxGoldLight, PrismCyan.copy(alpha = 0.65f), RootxGold)),
                                CircleShape
                            )
                    ) {
                        Icon(Icons.Filled.Menu, contentDescription = "Open menu", tint = RootxGoldLight, modifier = Modifier.size(18.dp))
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { openTelegramChannel(context) }
                        .padding(horizontal = 2.dp)
                        .testTag("telegram_channel_chip")
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF18130D))
                            .border(
                                1.dp,
                                Brush.horizontalGradient(
                                    listOf(RootxGoldDeep, PrismCyan.copy(alpha = 0.7f), RootxGoldLight, PrismViolet.copy(alpha = 0.7f))
                                ),
                                RoundedCornerShape(999.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Open ROOTX BD Telegram channel",
                                tint = PrismCyan,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "𓆩 ROOTX BD 𓆪",
                                style = TextStyle(
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.5.sp,
                                    brush = GoldBadgeTextBrush
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                IconButton(onClick = onScanUsb) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF19140E))
                            .border(1.dp, statusColor.copy(alpha = 0.85f), CircleShape)
                    ) {
                        Icon(Icons.Outlined.Notifications, contentDescription = "Scan USB", tint = statusColor, modifier = Modifier.size(18.dp))
                    }
                }

                Box {
                    IconButton(onClick = { showOverflowMenu = true }) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF19140E))
                                .border(
                                    1.dp,
                                    Brush.linearGradient(listOf(RootxGold, PrismViolet.copy(alpha = 0.65f), RootxGoldLight)),
                                    CircleShape
                                )
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = RootxGoldLight, modifier = Modifier.size(18.dp))
                        }
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        modifier = Modifier.background(RootxCardDark)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Scan USB OTG", color = RootxWhite, fontFamily = SpaceGroteskFontFamily) },
                            onClick = { showOverflowMenu = false; onScanUsb() }
                        )
                        DropdownMenuItem(
                            text = { Text("Check for Update", color = RootxGoldLight, fontFamily = SpaceGroteskFontFamily) },
                            onClick = { showOverflowMenu = false; onCheckUpdate() }
                        )
                        DropdownMenuItem(
                            text = { Text("Lock App", color = RootxRed, fontFamily = SpaceGroteskFontFamily) },
                            onClick = { showOverflowMenu = false; onLockApp() }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Bespoke Luxury Obsidian-Gold + Subtle Prismatic RGB Hero Logo Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .border(width = 1.5.dp, brush = HeroPrismRim, shape = RoundedCornerShape(22.dp))
                ) {
                    AsyncImage(
                        model = R.drawable.img_hero_gold_rgb,
                        contentDescription = "ROOTX BD luxury obsidian gold background",
                        placeholder = heroPreview,
                        error = heroPreview,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Subtle left-to-right dark scrim so logo & title pop razor-sharp
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xB8090705), Color(0x660B0907), Color.Transparent)
                                )
                            )
                    )
                    // Clean symmetrical Emblem + Brand Typography (zero overlap!)
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Crisp Crowned X Shield Emblem with refined Gold + Aurora RGB Ring
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0A0806))
                                .border(width = 2.2.dp, brush = GoldPrismRing, shape = CircleShape)
                                .padding(3.dp)
                                .clip(CircleShape)
                        ) {
                            AsyncImage(
                                model = R.drawable.img_rootx_emblem,
                                contentDescription = "ROOTX BD emblem logo",
                                placeholder = emblemPreview,
                                error = emblemPreview,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Spacer(Modifier.width(14.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "ROOTX BD",
                                style = TextStyle(
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 26.sp,
                                    letterSpacing = 1.sp,
                                    brush = Brush.horizontalGradient(
                                        listOf(RootxGoldLight, RootxGold, Color(0xFFFFFFFF))
                                    )
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = "UNLOCK TOOL • PRO SUITE",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                letterSpacing = 1.1.sp,
                                color = Color(0xFFE5DECF),
                                maxLines = 1
                            )
                            Spacer(Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xB814100A))
                                    .border(
                                        0.9.dp,
                                        Brush.horizontalGradient(
                                            listOf(
                                                RootxGold.copy(alpha = 0.8f),
                                                PrismCyan.copy(alpha = 0.75f),
                                                PrismViolet.copy(alpha = 0.75f)
                                            )
                                        ),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.WorkspacePremium,
                                        contentDescription = null,
                                        tint = RootxGoldLight,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "GOLD • PRISM EDITION",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 8.5.sp,
                                        letterSpacing = 0.6.sp,
                                        color = RootxGoldLight,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    // Subtle prismatic gold-to-aurora bottom accent line
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.BottomCenter)
                            .background(HeroPrismRim)
                    )
                }

                // Compact Obsidian-Gold Status Strip (USB | Mi ID | Root)
                PrismGoldCard(corner = 18.dp, prismAccent = PrismCyan, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusSegment(
                            label = "USB",
                            value = statusText,
                            valueColor = statusColor,
                            icon = Icons.Filled.Usb,
                            accentDot = statusColor,
                            showArrow = false,
                            modifier = Modifier.weight(1f),
                            onClick = onScanUsb
                        )
                        GoldHairlineDivider()
                        StatusSegment(
                            label = "Mi ID",
                            value = if (state.xiaomiLoggedIn) (state.savedXiaomiAccount?.maskedUserId ?: "Saved") else "Login",
                            valueColor = if (state.xiaomiLoggedIn) RootxGreen else RootxGoldLight,
                            icon = Icons.Filled.Person,
                            accentDot = PrismViolet,
                            showArrow = true,
                            modifier = Modifier.weight(1.04f),
                            onClick = { onNavigate(ToolScreen.ACCOUNT_CENTER, 0) }
                        )
                        GoldHairlineDivider()
                        StatusSegment(
                            label = "Root",
                            value = when {
                                state.hostRootStatus?.rootGranted == true -> "OK"
                                state.hostRootStatus?.suBinaryFound == true -> "su"
                                else -> "Hub"
                            },
                            valueColor = when {
                                state.hostRootStatus?.rootGranted == true -> RootxGreen
                                state.hostRootStatus?.suBinaryFound == true -> RootxGoldLight
                                else -> PrismCyan
                            },
                            icon = Icons.Filled.Security,
                            accentDot = PrismRose,
                            showArrow = true,
                            modifier = Modifier.weight(0.95f),
                            onClick = { onNavigate(ToolScreen.ROOT_HUB, 0) }
                        )
                    }
                }

                // Sleek Search Bar with soft gold-aurora border
                PrismGoldCard(
                    corner = 16.dp,
                    prismAccent = PrismViolet,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search tools",
                            tint = RootxGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (state.homeSearchQuery.isEmpty()) {
                                Text(
                                    text = "Search tools...",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 12.5.sp,
                                    color = RootxMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = state.homeSearchQuery,
                                onValueChange = onSearchChange,
                                singleLine = true,
                                cursorBrush = SolidColor(RootxGoldLight),
                                textStyle = TextStyle(
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 13.sp,
                                    color = RootxWhite
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_search_input")
                            )
                        }
                        if (state.homeSearchQuery.isNotEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .clickable { onSearchChange("") }
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = RootxGoldLight, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }

                // Compact 2-Column Smoked Obsidian + Gold + Subtle Prismatic RGB Tiles
                val rows = filteredTools.chunked(2)
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { tool ->
                            PrismGoldToolTile(
                                item = tool,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(tool.tag),
                                onClick = { onNavigate(tool.screen, tool.tab) }
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

                if (filteredTools.isEmpty()) {
                    Text(
                        text = "No matching tool found for \"$query\".",
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 11.5.sp,
                        color = RootxMuted,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                // Compact Quick Actions Bar
                PrismGoldCard(corner = 18.dp, prismAccent = PrismAmber, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        QuickToolItem("Reboot", Icons.Filled.Refresh, RootxGoldLight, Modifier.weight(1f)) { onQuickAction("reboot") }
                        GoldHairlineDivider(height = 24.dp)
                        QuickToolItem("Recovery", Icons.Filled.Download, PrismCyan, Modifier.weight(1f)) { onQuickAction("recovery") }
                        GoldHairlineDivider(height = 24.dp)
                        QuickToolItem("Fastboot", Icons.Filled.Bolt, PrismAmber, Modifier.weight(1f)) { onQuickAction("fastboot") }
                        GoldHairlineDivider(height = 24.dp)
                        QuickToolItem("FastbootD", Icons.Filled.Memory, PrismViolet, Modifier.weight(1f)) { onQuickAction("fastbootd") }
                        GoldHairlineDivider(height = 24.dp)
                        QuickToolItem("Wipe", Icons.Filled.DeleteOutline, Color(0xFFEF6B6B), Modifier.weight(1f)) { confirmCleanData = true }
                    }
                }

                // Engraved gold + subtle aurora footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(Brush.horizontalGradient(listOf(Color.Transparent, PrismCyan.copy(alpha = 0.55f), RootxGold)))
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, tint = RootxGoldLight, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "ROOTX BD • OWNER: SIAM",
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            fontSize = 9.5.sp,
                            letterSpacing = 0.8.sp,
                            brush = GoldBadgeTextBrush
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(Brush.horizontalGradient(listOf(RootxGold, PrismViolet.copy(alpha = 0.55f), Color.Transparent)))
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    if (confirmCleanData) {
        AlertDialog(
            containerColor = RootxCardDark,
            onDismissRequest = { confirmCleanData = false },
            title = { Text("Clean Data", fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Bold, color = RootxRed) },
            text = {
                Text(
                    "Send erase:userdata / format-data to the connected USB device?",
                    fontFamily = SpaceGroteskFontFamily,
                    color = RootxWhite
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmCleanData = false; onQuickAction("clean") }) {
                    Text("Wipe", color = RootxRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanData = false }) {
                    Text("Cancel", color = RootxMuted)
                }
            }
        )
    }
}

/**
 * Smoked-obsidian glass surface with brushed champagne gold and a subtle static prismatic RGB edge.
 */
@Composable
private fun PrismGoldCard(
    corner: Dp,
    prismAccent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(GoldGlassTop, GoldGlassBot)))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        RootxGoldLight.copy(alpha = 0.72f),
                        RootxGold.copy(alpha = 0.42f),
                        prismAccent.copy(alpha = 0.48f),
                        RootxGoldDeep.copy(alpha = 0.42f)
                    )
                ),
                shape = shape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        // Fine machined top specular glass highlight
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .padding(horizontal = corner * 0.6f)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0x66FFF4D6), prismAccent.copy(alpha = 0.35f), Color.Transparent)
                    )
                )
                .align(Alignment.TopCenter)
        )
        content()
    }
}

@Composable
private fun GoldPrismIconBadge(
    prismAccent: Color,
    sizeDp: Dp = 32.dp,
    iconSizeDp: Dp = 17.dp,
    icon: ImageVector? = null,
    badgeText: String? = null
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp)
            .clip(shape)
            .background(GoldBadgeBrush)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(Color(0xCCFFF4D6), prismAccent.copy(alpha = 0.75f))
                ),
                shape = shape
            )
    ) {
        if (badgeText != null) {
            Text(
                text = badgeText,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (badgeText.length > 1) 11.5.sp else 15.sp,
                color = Color(0xFF161106)
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xFF161106),
                modifier = Modifier.size(iconSizeDp)
            )
        }
    }
}

@Composable
private fun StatusSegment(
    label: String,
    value: String,
    valueColor: Color,
    icon: ImageVector,
    accentDot: Color,
    showArrow: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp)
    ) {
        GoldPrismIconBadge(
            prismAccent = accentDot,
            sizeDp = 28.dp,
            iconSizeDp = 15.dp,
            icon = icon
        )
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp, color = RootxMuted, maxLines = 1)
            Text(value, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 9.5.sp, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showArrow) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = RootxGold.copy(alpha = 0.72f), modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun PrismGoldToolTile(
    item: HomeToolItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    PrismGoldCard(
        corner = 16.dp,
        prismAccent = item.prismAccent,
        onClick = onClick,
        modifier = modifier.heightIn(min = 58.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GoldPrismIconBadge(
                prismAccent = item.prismAccent,
                sizeDp = 34.dp,
                iconSizeDp = 18.dp,
                icon = item.icon,
                badgeText = item.badgeText
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.2.sp,
                    lineHeight = 13.sp,
                    color = RootxWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 9.sp,
                    color = RootxMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = item.prismAccent.copy(alpha = 0.78f),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun QuickToolItem(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(2.dp))
        Text(text = label, fontFamily = SpaceGroteskFontFamily, fontWeight = FontWeight.Medium, fontSize = 9.sp, color = RootxWhite, maxLines = 1)
    }
}

@Composable
private fun GoldHairlineDivider(height: Dp = 26.dp) {
    Box(
        modifier = Modifier
            .width(0.8.dp)
            .height(height)
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, RootxGold.copy(alpha = 0.45f), Color.Transparent)
                )
            )
    )
}
