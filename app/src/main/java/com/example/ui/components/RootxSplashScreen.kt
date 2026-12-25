package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxGold
import com.example.ui.theme.RootxGoldLight
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay

/**
 * Fast, zero-lag luxury obsidian & champagne-gold splash screen featuring the bespoke prism emblem.
 */
@Composable
fun RootxSplashScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    var visible by remember { mutableStateOf(false) }
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_rootx_emblem) else null
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.88f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "splash_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "splash_alpha"
    )

    LaunchedEffect(Unit) {
        visible = true
        delay(850L)
        onFinished()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1E170C),
                        Color(0xFF0E0B07),
                        RootxBg
                    )
                )
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .scale(scale)
                .alpha(alpha)
                .padding(32.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(156.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0A0806))
                    .border(
                        width = 3.dp,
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
                    .padding(5.dp)
                    .clip(CircleShape)
                    .border(1.dp, RootxGoldLight.copy(alpha = 0.45f), CircleShape)
            ) {
                AsyncImage(
                    model = R.drawable.img_rootx_emblem,
                    contentDescription = "ROOTX BD emblem logo",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = "ROOTX BD",
                style = TextStyle(
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic,
                    fontSize = 30.sp,
                    letterSpacing = 2.2.sp,
                    brush = Brush.horizontalGradient(
                        listOf(RootxGoldLight, RootxGold, Color.White)
                    )
                )
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "GOLD • PRISM EDITION",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                color = Color(0xFF5EEAD4)
            )
            Spacer(Modifier.height(22.dp))
            LinearProgressIndicator(
                color = RootxGold,
                trackColor = RootxBorderSubtle,
                modifier = Modifier
                    .fillMaxWidth(0.54f)
                    .height(3.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Preparing Hardware & Security Engines",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = RootxMuted
            )
        }
    }
}
