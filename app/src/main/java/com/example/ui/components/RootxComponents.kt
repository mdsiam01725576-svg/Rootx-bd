package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.MiRegions
import com.example.hardware.TerminalLevel
import com.example.hardware.TerminalLine
import com.example.hardware.UsbDeviceSummary
import com.example.ui.ToolScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderGlow
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxCardMid
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxDrawerBg
import com.example.ui.theme.RootxElectricBlue
import com.example.ui.theme.RootxGlassHighlight
import com.example.ui.theme.RootxGold
import com.example.ui.theme.RootxGoldDeep
import com.example.ui.theme.RootxGoldLight
import com.example.ui.theme.RootxGoldMid
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMiOrange
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxPurple
import com.example.ui.theme.RootxPurpleBright
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxViolet
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily

fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}

/**
 * Angled chamfered corner card shape matching the ROOTX BD cyberpunk mockup.
 */
class ChamferedShape(private val corner: Dp = 14.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val c = with(density) { corner.toPx() }.coerceAtMost(minOf(size.width, size.height) / 3f)
        val path = Path().apply {
            moveTo(c, 0f)
            lineTo(size.width - c, 0f)
            lineTo(size.width, c)
            lineTo(size.width, size.height - c)
            lineTo(size.width - c, size.height)
            lineTo(c, size.height)
            lineTo(0f, size.height - c)
            lineTo(0f, c)
            close()
        }
        return Outline.Generic(path)
    }
}

/**
 * Static zero-overhead luxury gold shimmer anchor (eliminates frame-dropping infinite animations).
 */
@Composable
fun rememberRgbHue(durationMs: Int = 3800): Float = 43f

@Composable
fun rememberRgbPulse(durationMs: Int = 1050): Float = 0.85f

/**
 * Curated metallic champagne-gold / royal-gold / antique-bronze spectrum mapped deterministically
 * by offset so every existing screen stays effortlessly cohesive and silky-smooth at 120fps.
 */
fun rgbColorAt(hue: Float, offset: Float = 0f, alpha: Float = 1f): Color {
    val idx = ((((offset / 45f).toInt()) % 4) + 4) % 4
    val base = when (idx) {
        0 -> Color(0xFFFBE3A8) // Champagne Light Gold
        1 -> Color(0xFFD4AF37) // Royal Metallic Gold
        2 -> Color(0xFFE6C875) // Satin Warm Gold
        else -> Color(0xFFB58E2D) // Burnished Antique Gold
    }
    return base.copy(alpha = alpha)
}

@Composable
fun RgbDividerLine(
    modifier: Modifier = Modifier,
    height: Dp = 1.5.dp
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        Color(0xAA5EEAD4),
                        RootxGoldLight,
                        Color(0xAAC084FC),
                        RootxGold,
                        Color.Transparent
                    )
                )
            )
    )
}

@Composable
fun RootxNeonCard(
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    borderAccent: Color = RootxGold,
    useRgb: Boolean = false,
    backgroundTint: Color? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(corner)
    val borderBrush = if (useRgb) {
        Brush.linearGradient(
            listOf(
                RootxGoldLight.copy(alpha = 0.92f),
                RootxGold.copy(alpha = 0.72f),
                RootxGoldDeep.copy(alpha = 0.55f),
                RootxGoldLight.copy(alpha = 0.85f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                borderAccent.copy(alpha = 0.75f),
                RootxGoldDeep.copy(alpha = 0.42f),
                borderAccent.copy(alpha = 0.52f)
            )
        )
    }
    Box(
        contentAlignment = contentAlignment,
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        RootxCardMid.copy(alpha = 0.96f),
                        RootxCardDark,
                        Color(0xFF0E0C08)
                    )
                )
            )
            .then(if (backgroundTint != null) Modifier.background(backgroundTint) else Modifier)
            .border(
                width = if (useRgb) 1.2.dp else 0.9.dp,
                brush = borderBrush,
                shape = shape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        content()
    }
}

@Composable
fun XiaomiBadge(sizeDp: Dp = 36.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(sizeDp * 0.26f))
            .background(RootxMiOrange)
    ) {
        Text(
            text = "MI",
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (sizeDp.value * 0.42f).sp,
            color = Color.White,
            letterSpacing = (-0.5).sp
        )
    }
}

@Composable
fun RootxScreenHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF1A150D), RootxBg))
                )
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = RootxGoldLight
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.5.sp,
                    color = RootxWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = RootxMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF1C160C))
                    .border(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(
                            listOf(RootxGoldDeep, RootxGoldLight, RootxGold)
                        ),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "ROOTX BD",
                    style = TextStyle(
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontStyle = FontStyle.Italic,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.6.sp,
                        brush = Brush.horizontalGradient(
                            listOf(RootxGoldLight, RootxGold, RootxGoldLight)
                        )
                    ),
                    maxLines = 1
                )
            }
        }
        RgbDividerLine(height = 1.dp)
    }
}

@Composable
fun RootxNeonButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = RootxPurple,
    enabled: Boolean = true,
    horizontalPadding: Dp = 14.dp,
    verticalPadding: Dp = 12.dp
) {
    RootxNeonCard(
        corner = 10.dp,
        borderAccent = if (enabled) accent else RootxBorderSubtle,
        backgroundTint = if (enabled) accent.copy(alpha = 0.22f) else Color(0xFF0A0514),
        contentAlignment = Alignment.Center,
        onClick = if (enabled) onClick else null,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding)
        ) {
            Text(
                text = label,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = if (enabled) RootxWhite else RootxMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun RootxLogPanel(
    lines: List<TerminalLine>,
    modifier: Modifier = Modifier,
    minHeightDp: Int = 130,
    maxHeightDp: Int = 240
) {
    val scroll = rememberScrollState()
    LaunchedEffect(lines.size) {
        scroll.animateScrollTo(scroll.maxValue)
    }
    RootxNeonCard(
        corner = 12.dp,
        borderAccent = RootxViolet,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeightDp.dp, max = maxHeightDp.dp)
                .background(Color(0xFF06020D))
                .verticalScroll(scroll)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (lines.isEmpty()) {
                Text(
                    text = "rootx@bd:~$ ready",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    color = RootxMuted
                )
            } else {
                lines.forEach { line ->
                    val color = when (line.level) {
                        TerminalLevel.AMBER -> RootxMiOrange
                        TerminalLevel.CYAN -> RootxCyan
                        TerminalLevel.SUCCESS -> RootxGreen
                        TerminalLevel.WARNING -> RootxMagenta
                        TerminalLevel.ERROR -> RootxRed
                        TerminalLevel.DEFAULT -> RootxWhite
                    }
                    Text(
                        text = line.text,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = color
                    )
                }
            }
        }
    }
}

@Composable
fun RootxRegionChips(
    selectedCode: String,
    onSelectRegion: (String) -> Unit
) {
    val zone = MiRegions.byCode(selectedCode)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Region: ${zone.code}  •  dataCenterZone: ${zone.dataCenterZone}",
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.5.sp,
            color = RootxGreen
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MiRegions.zones.take(3).forEach { r ->
                RegionPill(r.code, r.dataCenterZone, r.code == selectedCode, Modifier.weight(1f)) {
                    onSelectRegion(r.code)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MiRegions.zones.drop(3).forEach { r ->
                RegionPill(r.code, r.dataCenterZone, r.code == selectedCode, Modifier.weight(1f)) {
                    onSelectRegion(r.code)
                }
            }
        }
    }
}

@Composable
private fun RegionPill(
    code: String,
    zone: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) RootxPurple.copy(alpha = 0.28f) else RootxCardDark)
            .border(1.dp, if (active) RootxMagenta else RootxBorderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
    ) {
        Text(
            text = "$code:$zone",
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            color = if (active) RootxWhite else RootxMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun RootxDrawerContent(
    currentScreen: ToolScreen,
    selectedAdbTab: Int = 0,
    onNavigate: (ToolScreen, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(292.dp)
            .fillMaxHeight()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF14100A), RootxDrawerBg, Color(0xFF070605))
                )
            )
            .border(width = 0.8.dp, color = RootxBorderSubtle)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val drawerEmblemPreview = if (LocalInspectionMode.current) painterResource(R.drawable.img_rootx_emblem) else null
        Box(
            modifier = Modifier
                .size(116.dp)
                .clip(CircleShape)
                .background(Color(0xFF0A0806))
                .border(
                    width = 2.6.dp,
                    brush = Brush.sweepGradient(
                        listOf(
                            RootxGoldLight,
                            RootxGold,
                            Color(0xDD5EEAD4),
                            Color(0xDDC084FC),
                            Color(0xCCF472B6),
                            RootxGold,
                            RootxGoldLight
                        )
                    ),
                    shape = CircleShape
                )
                .padding(4.dp)
                .clip(CircleShape)
        ) {
            AsyncImage(
                model = R.drawable.img_rootx_emblem,
                contentDescription = "ROOTX BD logo",
                placeholder = drawerEmblemPreview,
                error = drawerEmblemPreview,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "ROOTX BD",
            style = TextStyle(
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontStyle = FontStyle.Italic,
                fontSize = 24.sp,
                letterSpacing = 1.2.sp,
                brush = Brush.horizontalGradient(
                    listOf(RootxGoldLight, RootxGold, RootxGoldLight)
                )
            )
        )
        Text(
            text = "GOLD EDITION • UNLOCK TOOL",
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.1.sp,
            color = RootxGoldMid
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Unlock Your Phone's Full Potential",
            fontFamily = SpaceGroteskFontFamily,
            fontStyle = FontStyle.Italic,
            fontSize = 11.sp,
            color = RootxMuted,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, RootxGold.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                .background(RootxCardMid)
                .padding(horizontal = 14.dp, vertical = 5.dp)
        ) {
            Text(
                text = "Xiaomi • Redmi • POCO",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = RootxGoldLight
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        DrawerItem("Home", Icons.Filled.Home, currentScreen == ToolScreen.MENU) { onNavigate(ToolScreen.MENU, 0) }
        DrawerItem("Root Hub", Icons.Filled.Bolt, currentScreen == ToolScreen.ROOT_HUB) { onNavigate(ToolScreen.ROOT_HUB, 0) }
        DrawerItem("Xiaomi BL Unlock", Icons.Filled.Lock, currentScreen == ToolScreen.UNLOCK) { onNavigate(ToolScreen.UNLOCK, 0) }
        DrawerItem("Universal BL Unlock", Icons.Filled.Bolt, currentScreen == ToolScreen.UNIVERSAL_UNLOCK) { onNavigate(ToolScreen.UNIVERSAL_UNLOCK, 0) }
        DrawerItem("Boot Image Lab", Icons.Filled.Storage, currentScreen == ToolScreen.BACKUP_DUMPER) { onNavigate(ToolScreen.BACKUP_DUMPER, 0) }
        DrawerItem("ROM Flashing", Icons.Filled.Bolt, currentScreen == ToolScreen.FLASH_ROM) { onNavigate(ToolScreen.FLASH_ROM, 0) }
        DrawerItem("ROM Extractor", Icons.Filled.ViewInAr, currentScreen == ToolScreen.EXTRACTOR) { onNavigate(ToolScreen.EXTRACTOR, 0) }
        DrawerItem("Mi Assistant", Icons.Filled.Memory, currentScreen == ToolScreen.MI_ASSISTANT, isMi = true) { onNavigate(ToolScreen.MI_ASSISTANT, 0) }
        DrawerItem("Qualcomm / MTK", Icons.Filled.DeveloperBoard, currentScreen == ToolScreen.CHIPSET_CENTER) { onNavigate(ToolScreen.CHIPSET_CENTER, 0) }
        DrawerItem("ADB & Fastboot CLI", Icons.Filled.Terminal, currentScreen == ToolScreen.APPLY_PERMISSION && selectedAdbTab == 0) { onNavigate(ToolScreen.APPLY_PERMISSION, 0) }
        DrawerItem("Apply Permission", Icons.Outlined.Schedule, currentScreen == ToolScreen.APPLY_PERMISSION && selectedAdbTab == 2) { onNavigate(ToolScreen.APPLY_PERMISSION, 2) }
        DrawerItem("Advanced Flash Lab", Icons.Filled.Memory, currentScreen == ToolScreen.ADVANCED_TOOLS) { onNavigate(ToolScreen.ADVANCED_TOOLS, 0) }
        DrawerItem("Repair & APK Lab", Icons.Filled.Build, currentScreen == ToolScreen.REPAIR_CENTER) { onNavigate(ToolScreen.REPAIR_CENTER, 0) }
        DrawerItem("AI Safety Guide", Icons.Filled.AutoAwesome, currentScreen == ToolScreen.AI_ASSISTANT) { onNavigate(ToolScreen.AI_ASSISTANT, 0) }
        DrawerItem("Device Information", Icons.Filled.Info, currentScreen == ToolScreen.DEVICE_INFO) { onNavigate(ToolScreen.DEVICE_INFO, 0) }
        DrawerItem("Account & Settings", Icons.Filled.Person, currentScreen == ToolScreen.ACCOUNT_CENTER) { onNavigate(ToolScreen.ACCOUNT_CENTER, 0) }

        Spacer(modifier = Modifier.height(14.dp))

        val ctx = androidx.compose.ui.platform.LocalContext.current
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(RootxCyan.copy(alpha = 0.14f))
                .border(1.dp, RootxCyan.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .clickable { openTelegramChannel(ctx) }
                .padding(horizontal = 12.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Open Telegram Channel", tint = RootxCyan, modifier = Modifier.size(18.dp))
            Text(
                text = "𓆩 ROOTX BD 𓆪 • Telegram",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = RootxCyan
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        RootxNeonCard(corner = 14.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WorkspacePremium,
                    contentDescription = null,
                    tint = RootxMagenta,
                    modifier = Modifier.size(28.dp)
                )
                Column {
                    Text(
                        text = "ROOTX BD TEAM",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.5.sp,
                        color = RootxWhite
                    )
                    Text(
                        text = "Owner: Siam",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = RootxGoldLight
                    )
                }
            }
        }
    }
}

fun openTelegramChannel(context: Context) {
    val url = "https://t.me/rootxbd44"
    val tgIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        setPackage("org.telegram.messenger")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val opened = runCatching { context.startActivity(tgIntent); true }.getOrDefault(false)
    if (!opened) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    isMi: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) Brush.horizontalGradient(listOf(RootxPurpleBright, RootxViolet))
                else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
            )
            .then(
                if (selected) Modifier.border(1.dp, RootxMagenta, RoundedCornerShape(12.dp)) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isMi) {
            XiaomiBadge(sizeDp = 24.dp)
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) RootxWhite else RootxPurple,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 14.sp,
            color = RootxWhite,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = RootxWhite,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Unmistakable USB connection indicator banner shown across tool screens so users can
 * tell at a glance whether the target phone is connected in Fastboot mode, ADB mode,
 * awaiting USB permission, or disconnected.
 */
@Composable
fun UsbStatusBanner(
    usbDevices: List<UsbDeviceSummary>,
    modifier: Modifier = Modifier,
    onGrantUsb: (() -> Unit)? = null,
    onScanUsb: (() -> Unit)? = null
) {
    val fbDevice = usbDevices.firstOrNull { it.hasFastbootInterface }
    val adbDevice = usbDevices.firstOrNull { it.hasAdbInterface }
    val otherDevice = usbDevices.firstOrNull()
    val active = fbDevice ?: adbDevice ?: otherDevice
    val pulse = rememberRgbPulse(900)

    val (dotColor, title, subtitle, actionLabel) = when {
        fbDevice != null && fbDevice.hasPermission -> UsbBannerInfo(
            RootxGreen,
            "● FASTBOOT CONNECTED",
            "${fbDevice.vendorLabel} ${fbDevice.productName} • ${fbDevice.vendorIdHex}:${fbDevice.productIdHex}",
            null
        )
        fbDevice != null -> UsbBannerInfo(
            RootxAmber,
            "● FASTBOOT • PERMISSION NEEDED",
            "${fbDevice.vendorLabel} ${fbDevice.vendorIdHex}:${fbDevice.productIdHex}",
            "Grant"
        )
        adbDevice != null && adbDevice.hasPermission -> UsbBannerInfo(
            RootxCyan,
            "● ADB / MI ASSISTANT READY",
            "${adbDevice.vendorLabel} ${adbDevice.productName} • ${adbDevice.vendorIdHex}:${adbDevice.productIdHex}",
            null
        )
        adbDevice != null -> UsbBannerInfo(
            RootxAmber,
            "● ADB • PERMISSION NEEDED",
            "${adbDevice.vendorLabel} ${adbDevice.vendorIdHex}:${adbDevice.productIdHex}",
            "Grant"
        )
        active != null -> UsbBannerInfo(
            RootxMiOrange,
            "● USB DETECTED (NON-FASTBOOT)",
            "${active.vendorLabel} ${active.vendorIdHex}:${active.productIdHex}",
            if (!active.hasPermission) "Grant" else "Scan"
        )
        else -> UsbBannerInfo(
            RootxRed,
            "● NO USB OTG DEVICE",
            "Connect target phone in Fastboot or ADB via OTG",
            if (onScanUsb != null) "Scan" else null
        )
    }

    val isFastbootReady = fbDevice != null && fbDevice.hasPermission
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                dotColor.copy(
                    alpha = if (isFastbootReady) 0.14f + 0.10f * pulse else 0.10f
                )
            )
            .border(
                width = if (isFastbootReady) (1.5f + 0.6f * pulse).dp else 1.dp,
                color = dotColor.copy(
                    alpha = if (isFastbootReady) 0.65f + 0.35f * pulse else 0.65f
                ),
                shape = RoundedCornerShape(12.dp)
            )
            .then(
                when {
                    active != null && !active.hasPermission && onGrantUsb != null -> Modifier.clickable(onClick = onGrantUsb)
                    onScanUsb != null -> Modifier.clickable(onClick = onScanUsb)
                    else -> Modifier
                }
            )
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Usb,
                contentDescription = title,
                tint = dotColor,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = dotColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = RootxWhite.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (actionLabel != null) {
                val clickHandler = if (actionLabel == "Grant") onGrantUsb else onScanUsb
                if (clickHandler != null) {
                    RootxNeonButton(
                        label = actionLabel,
                        accent = dotColor,
                        horizontalPadding = 10.dp,
                        verticalPadding = 8.dp,
                        onClick = clickHandler
                    )
                }
            }
        }
    }
}

private data class UsbBannerInfo(
    val color: Color,
    val title: String,
    val subtitle: String,
    val actionLabel: String?
)

/**
 * Glassmorphic neon card for premium AMOLED panels and feature sections.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    borderAccent: Color = RootxCyan,
    useRgb: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    RootxNeonCard(
        modifier = modifier,
        corner = corner,
        borderAccent = borderAccent,
        useRgb = useRgb,
        backgroundTint = RootxGlassHighlight,
        onClick = onClick,
        content = content
    )
}

/**
 * Sleek bottom navigation bar with RGB top divider for primary ROOTX BD hubs.
 */
@Composable
fun RootxBottomNavBar(
    currentScreen: ToolScreen,
    onNavigate: (ToolScreen) -> Unit,
    modifier: Modifier = Modifier
) {
    val navHue = rememberRgbHue(4200)
    val dockShape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(dockShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xF01C160E), Color(0xF50F0C08))
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        RootxGoldDeep.copy(alpha = 0.72f),
                        Color(0xAA5EEAD4),
                        RootxGoldLight.copy(alpha = 0.92f),
                        Color(0xAAC084FC),
                        Color(0x99F472B6),
                        RootxGold.copy(alpha = 0.85f)
                    )
                ),
                shape = dockShape
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavItem(
                label = "Home",
                icon = Icons.Filled.Home,
                selected = currentScreen == ToolScreen.MENU,
                modifier = Modifier.weight(1f)
            ) { onNavigate(ToolScreen.MENU) }
            BottomNavItem(
                label = "Root Hub",
                icon = Icons.Filled.Bolt,
                selected = currentScreen == ToolScreen.ROOT_HUB,
                modifier = Modifier.weight(1f)
            ) { onNavigate(ToolScreen.ROOT_HUB) }
            BottomNavItem(
                label = "Boot Lab",
                icon = Icons.Filled.Storage,
                selected = currentScreen == ToolScreen.BACKUP_DUMPER,
                modifier = Modifier.weight(1f)
            ) { onNavigate(ToolScreen.BACKUP_DUMPER) }
            BottomNavItem(
                label = "Chipset",
                icon = Icons.Filled.DeveloperBoard,
                selected = currentScreen == ToolScreen.CHIPSET_CENTER,
                modifier = Modifier.weight(1f)
            ) { onNavigate(ToolScreen.CHIPSET_CENTER) }
            BottomNavItem(
                label = "Account",
                icon = Icons.Filled.Person,
                selected = currentScreen == ToolScreen.ACCOUNT_CENTER,
                modifier = Modifier.weight(1f)
            ) { onNavigate(ToolScreen.ACCOUNT_CENTER) }
        }
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val pillShape = RoundedCornerShape(16.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 54.dp)
            .clip(pillShape)
            .then(
                if (selected) {
                    Modifier
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x3CD4AF37), Color(0x1E8C6A1B))
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(RootxGoldLight.copy(alpha = 0.85f), RootxGoldDeep.copy(alpha = 0.55f))
                            ),
                            shape = pillShape
                        )
                } else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) RootxGoldLight else RootxMuted,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 9.5.sp,
            color = if (selected) RootxGoldLight else RootxMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


