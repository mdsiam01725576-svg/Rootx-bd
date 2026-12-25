package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.cloud.FirestoreLicenseRepository
import com.example.cloud.isOwnerAdminUser
import com.example.cloud.onGoogleSignInClicked
import com.example.cloud.signOutGoogleAccount
import com.example.security.AppSecurityGuard
import com.example.security.RemoteLicenseClient
import com.example.security.RemoteLicenseSession
import com.example.security.SecureSessionStore
import com.example.ui.components.RgbDividerLine
import com.example.ui.components.RootxNeonButton
import com.example.ui.components.RootxNeonCard
import com.example.ui.components.rememberRgbHue
import com.example.ui.components.rgbColorAt
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxGold
import com.example.ui.theme.RootxGoldDeep
import com.example.ui.theme.RootxGoldLight
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Strict online-only access gate:
 * - No offline/hardcoded password bypass exists.
 * - Everyone must authenticate with Google first.
 * - Verified owner admin opens the tool directly; regular buyers must activate a
 *   server-enforced 1-Key-1-Device cloud license.
 */
@Composable
fun PasswordLockScreen(
    onUnlocked: (RemoteLicenseSession?) -> Unit,
    lockReasonBanner: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hue = rememberRgbHue(3000)
    val scope = rememberCoroutineScope()
    val shakeOffset = remember { Animatable(0f) }
    val sessionStore = remember(context) { SecureSessionStore(context) }
    val cloudRepo = remember(context) { FirestoreLicenseRepository(context) }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var currentGoogleUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    var licenseKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    var failedAttempts by remember { mutableIntStateOf(0) }
    var lockoutSeconds by remember { mutableIntStateOf(0) }
    var securityReport by remember { mutableStateOf<com.example.security.SecurityCheckReport?>(null) }
    LaunchedEffect(context) {
        securityReport = withContext(Dispatchers.IO) {
            AppSecurityGuard.inspectRuntime(context)
        }
    }

    fun openTelegramForKey() {
        val tgApp = Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=siammods"))
        val tgWeb = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/siammods"))
        val opened = runCatching { context.startActivity(tgApp) }.isSuccess ||
            runCatching { context.startActivity(tgWeb) }.isSuccess
        if (!opened) {
            Toast.makeText(context, "Telegram: @siammods", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(lockoutSeconds) {
        if (lockoutSeconds > 0) {
            delay(1000L)
            lockoutSeconds--
            if (lockoutSeconds == 0) {
                errorText = null
            }
        }
    }

    fun triggerErrorShake(message: String, countAsFailure: Boolean) {
        if (countAsFailure) {
            failedAttempts++
            if (failedAttempts >= 5) {
                failedAttempts = 0
                lockoutSeconds = 30
                errorText = "Too many tries. Wait 30s."
            } else {
                val left = 5 - failedAttempts
                errorText = "$message ($left tries left)"
            }
        } else {
            errorText = message
        }
        scope.launch {
            val pattern = listOf(-18f, 18f, -12f, 12f, -6f, 6f, 0f)
            pattern.forEach { target ->
                shakeOffset.animateTo(target, animationSpec = tween(42))
            }
        }
    }

    fun launchGoogleSignIn() {
        if (isVerifying) return
        if (securityReport?.isTampered == true) {
            triggerErrorShake("Security integrity violation detected.", false)
            return
        }
        isVerifying = true
        errorText = null
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = { user ->
                isVerifying = false
                currentGoogleUser = user
                if (isOwnerAdminUser(user)) {
                    onUnlocked(null)
                } else {
                    Toast.makeText(context, "Signed in. Enter your license key.", Toast.LENGTH_SHORT).show()
                }
            },
            onAuthError = { msg ->
                isVerifying = false
                triggerErrorShake(msg, false)
            },
            onAuthCancelled = {
                isVerifying = false
            }
        )
    }

    fun verifyAndUnlock() {
        if (lockoutSeconds > 0 || isVerifying) return
        val activeGoogleUser = currentGoogleUser
        if (activeGoogleUser == null) {
            launchGoogleSignIn()
            return
        }

        if (isOwnerAdminUser(activeGoogleUser)) {
            onUnlocked(null)
            return
        }

        val entered = licenseKey.trim()
        if (entered.isEmpty()) {
            triggerErrorShake("Enter your license key", false)
            return
        }

        isVerifying = true
        errorText = null
        scope.launch {
            val liveCheck = withContext(Dispatchers.IO) {
                AppSecurityGuard.inspectRuntime(context)
            }
            securityReport = liveCheck
            if (liveCheck.isTampered) {
                isVerifying = false
                triggerErrorShake("Security integrity violation detected.", false)
                return@launch
            }
            val res = cloudRepo.activateWithCloudKey(context, entered)
            isVerifying = false
            if (res.ok) {
                val session = RemoteLicenseSession(
                    token = "cloud:${res.keyHash}:${res.keyVersion}",
                    deviceHash = RemoteLicenseClient.deviceHash(context),
                    expiresAtMillis = res.expiresAtMillis,
                    lastVerifiedMillis = System.currentTimeMillis(),
                    status = res.status,
                    lastMessage = res.message,
                    maintenanceMode = res.maintenanceMode,
                    latestVersion = res.latestVersion,
                    disabledFeatures = res.disabledFeatures
                )
                sessionStore.saveRemoteSession(session)
                licenseKey = ""
                failedAttempts = 0
                errorText = null
                onUnlocked(session)
            } else {
                triggerErrorShake(res.message, res.status == "INVALID_KEY")
            }
        }
    }

    val isExpiredLock = remember(lockReasonBanner, errorText) {
        lockReasonBanner.orEmpty().contains("expired", ignoreCase = true) ||
            errorText.orEmpty().contains("expired", ignoreCase = true)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF19140C), Color(0xFF0E0B07), Color(0xFF070605))
                )
            )
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        RootxNeonCard(
            corner = 22.dp,
            useRgb = true,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val lockEmblemPreview = if (LocalInspectionMode.current) painterResource(R.drawable.img_rootx_emblem) else null
                Box(
                    modifier = Modifier
                        .size(112.dp)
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
                        placeholder = lockEmblemPreview,
                        error = lockEmblemPreview,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "ROOTX BD",
                        style = TextStyle(
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontStyle = FontStyle.Italic,
                            fontSize = 27.sp,
                            letterSpacing = 1.4.sp,
                            brush = Brush.horizontalGradient(
                                listOf(RootxGoldLight, RootxGold, RootxGoldLight)
                            )
                        )
                    )
                    Text(
                        text = "GOLD EDITION • 1 KEY = 1 DEVICE",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        letterSpacing = 1.sp,
                        color = RootxGold
                    )
                }

                RgbDividerLine(height = 1.dp)

                if (securityReport?.isTampered == true) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(RootxRed.copy(alpha = 0.16f))
                            .border(1.dp, RootxRed.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = RootxRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Tampering or debugger detected. Access blocked.",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = RootxRed
                        )
                    }
                }

                if (isExpiredLock) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(RootxRed.copy(alpha = 0.22f))
                            .border(1.5.dp, RootxRed, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("license_expired_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = "Key expired",
                                tint = RootxRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "KEY EXPIRED",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                letterSpacing = 1.1.sp,
                                color = RootxRed
                            )
                        }
                        Text(
                            text = errorText ?: lockReasonBanner ?: "Your license key has expired. Tap Get Key to renew.",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = RootxWhite,
                            textAlign = TextAlign.Center
                        )
                    }
                } else if (!lockReasonBanner.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(RootxAmber.copy(alpha = 0.14f))
                            .border(1.dp, RootxAmber.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = RootxAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = lockReasonBanner,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = RootxAmber
                        )
                    }
                }

                if (currentGoogleUser == null) {
                    Text(
                        text = "Sign in with Google to verify your license online.",
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 12.5.sp,
                        color = RootxMuted,
                        textAlign = TextAlign.Center
                    )

                    if (errorText != null) {
                        Text(
                            text = errorText.orEmpty(),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = RootxRed,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (isVerifying) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                color = RootxGold,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Connecting securely...",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = RootxGoldLight
                            )
                        }
                    }

                    RootxNeonButton(
                        label = if (isVerifying) "SIGNING IN..." else "Sign in with Google",
                        accent = RootxGold,
                        enabled = !isVerifying && securityReport?.isTampered != true,
                        onClick = { launchGoogleSignIn() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("google_sign_in_lock_button")
                    )
                } else {
                    Text(
                        text = "Account: ${currentGoogleUser?.email.orEmpty()}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.5.sp,
                        color = RootxGreen,
                        textAlign = TextAlign.Center
                    )

                    OutlinedTextField(
                        value = licenseKey,
                        onValueChange = {
                            licenseKey = it
                            errorText = null
                        },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = rgbColorAt(hue, 60f)
                            )
                        },
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showKey) "Hide key" else "Show key",
                                    tint = RootxMuted
                                )
                            }
                        },
                        placeholder = { Text("License Key", color = RootxMuted, fontSize = 13.sp) },
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { verifyAndUnlock() }),
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 14.sp,
                            color = RootxWhite
                        ),
                        isError = errorText != null,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = rgbColorAt(hue, 180f),
                            unfocusedBorderColor = RootxBorderSubtle,
                            errorBorderColor = RootxRed,
                            focusedTextColor = RootxWhite,
                            unfocusedTextColor = RootxWhite,
                            cursorColor = rgbColorAt(hue, 180f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("password_input")
                    )

                    if (errorText != null || lockoutSeconds > 0) {
                        Text(
                            text = if (lockoutSeconds > 0) "Locked • retry in ${lockoutSeconds}s" else errorText.orEmpty(),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = RootxRed,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (isVerifying) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                color = rgbColorAt(hue, 180f),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Verifying live with server...",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = rgbColorAt(hue, 180f)
                            )
                        }
                    }

                    RootxNeonButton(
                        label = when {
                            lockoutSeconds > 0 -> "WAIT ${lockoutSeconds}s"
                            isVerifying -> "VERIFYING..."
                            else -> "ACTIVATE KEY & ENTER"
                        },
                        accent = RootxGold,
                        enabled = lockoutSeconds == 0 && !isVerifying && securityReport?.isTampered != true,
                        onClick = { verifyAndUnlock() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("password_submit_button")
                    )

                    RootxNeonButton(
                        label = "Switch Google Account",
                        accent = RootxRed,
                        enabled = !isVerifying,
                        onClick = {
                            signOutGoogleAccount(
                                credentialManager = credentialManager,
                                scope = scope,
                                onComplete = {
                                    currentGoogleUser = null
                                    licenseKey = ""
                                    errorText = null
                                }
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("switch_google_account_button")
                    )
                }

                RootxNeonButton(
                    label = "Get Key",
                    accent = rgbColorAt(hue, 120f),
                    onClick = { openTelegramForKey() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("get_key_telegram_button")
                )

                Spacer(Modifier.height(2.dp))

                Text(
                    text = if (securityReport?.isTampered == true) "● SECURITY ALERT" else "● SHIELD PROTECTED",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = if (securityReport?.isTampered == true) RootxRed else RootxGreen
                )
                Text(
                    text = "ROOTX BD TEAM",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontStyle = FontStyle.Italic,
                    fontSize = 12.sp,
                    color = rgbColorAt(hue, 300f)
                )
                Text(
                    text = "Owner: Siam",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = rgbColorAt(hue, 60f)
                )
            }
        }
    }
}
