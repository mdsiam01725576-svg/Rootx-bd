package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RootxAmber
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxBorderSubtle
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMagenta
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.hardware.ParsedImportSession
import com.example.hardware.XiaomiUnlockApiClient
import kotlinx.coroutines.delay

// Starting at Xiaomi Mi Community avoids the :10025 error caused by missing signed qs/callback params
private const val MI_COMMUNITY_HOME_URL = "https://new.c.mi.com/global/"
private const val MI_COMMUNITY_LEGACY_URL = "https://c.mi.com/global/"
private const val MI_PASSPORT_DIRECT_URL =
    "https://account.xiaomi.com/pass/serviceLogin?sid=18n_bbs_global&checkSafeAddress=false&passive=false&_locale=en_US"
private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

private val ALLOWED_DOMAINS = listOf(
    "mi.com",
    "xiaomi.com",
    "xiaomi.net",
    "miui.com",
    "mi-idc.com",
    "mi-img.com",
    "recaptcha.net",
    "hcaptcha.com",
    "gstatic.com"
)

private val COOKIE_URLS = listOf(
    "https://sgp-api.buy.mi.com",
    "https://new.c.mi.com",
    "https://new.c.mi.com/global/",
    "https://c.mi.com",
    "https://c.mi.com/global/",
    "https://api.c.mi.com",
    "https://account.xiaomi.com",
    "https://global.account.xiaomi.com",
    "https://mi.com",
    "https://www.mi.com"
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun XiaomiLoginDialog(
    initialQrMode: Boolean = false,
    onDismiss: () -> Unit,
    onTokenCaptured: (token: String, userId: String?, source: String) -> Unit,
    onMessage: (String) -> Unit,
    onUnlockSessionCaptured: ((session: ParsedImportSession, source: String) -> Unit)? = null
) {
    val context = LocalContext.current
    // 0=Community (recommended, avoids :10025), 1=QR (Desktop), 2=Direct, 3=Import Cookie
    var mode by remember { mutableIntStateOf(if (initialQrMode) 1 else 0) }
    var loading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(12) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var defaultUa by remember { mutableStateOf<String?>(null) }
    var captured by remember { mutableStateOf(false) }
    var bridgedToCommunity by remember { mutableStateOf(false) }

    // Manual/Browser cookie import fields
    var importCookieInput by remember { mutableStateOf("") }
    var importUserIdInput by remember { mutableStateOf("") }

    fun targetUrlForMode(targetMode: Int): String = when (targetMode) {
        1 -> MI_COMMUNITY_HOME_URL
        2 -> MI_PASSPORT_DIRECT_URL
        else -> MI_COMMUNITY_HOME_URL
    }

    fun parseCookieString(raw: String): Triple<String?, String?, String?> {
        var bbsToken: String? = null
        var anyServiceToken: String? = null
        var userId: String? = null
        raw.split(';', '\n').forEach { part ->
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                val key = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (value.isNotBlank()) {
                    when (key) {
                        "new_bbs_serviceToken" -> bbsToken = value
                        "serviceToken" -> if (anyServiceToken == null) anyServiceToken = value
                        "cUserId", "userId" -> if (userId == null) userId = value
                    }
                }
            }
        }
        return Triple(bbsToken, anyServiceToken, userId)
    }

    fun tryAutoCapture(allowFallback: Boolean): Boolean {
        if (captured) return true
        return runCatching {
            val cm = CookieManager.getInstance()
            cm.flush()
            var bbsToken: String? = null
            var anyServiceToken: String? = null
            var passToken: String? = null
            var userId: String? = null
            var cUserId: String? = null
            var hasAccountSession = false

            for (url in COOKIE_URLS) {
                val cookieStr = cm.getCookie(url).orEmpty()
                if (cookieStr.isBlank()) continue
                val parsed = XiaomiUnlockApiClient.parseImportedSession(cookieStr)
                if (!parsed.bbsServiceToken.isNullOrBlank()) bbsToken = parsed.bbsServiceToken
                if (anyServiceToken.isNullOrBlank() && !parsed.unlockServiceToken.isNullOrBlank()) {
                    anyServiceToken = parsed.unlockServiceToken
                }
                if (!parsed.passToken.isNullOrBlank()) {
                    passToken = parsed.passToken
                    hasAccountSession = true
                }
                if (!parsed.userId.isNullOrBlank()) {
                    userId = parsed.userId
                    hasAccountSession = true
                }
                if (!parsed.cUserId.isNullOrBlank()) cUserId = parsed.cUserId
                if (cookieStr.contains("userId_sig=")) hasAccountSession = true
            }

            if (!bbsToken.isNullOrBlank()) {
                captured = true
                val src = if (mode == 1) "qr_login" else "community_login"
                onUnlockSessionCaptured?.invoke(
                    ParsedImportSession(
                        bbsServiceToken = bbsToken,
                        unlockServiceToken = anyServiceToken,
                        passToken = passToken,
                        userId = userId,
                        cUserId = cUserId
                    ),
                    src
                )
                onTokenCaptured(bbsToken, userId, src)
                onDismiss()
                return@runCatching true
            }

            if (!passToken.isNullOrBlank() && onUnlockSessionCaptured != null && allowFallback) {
                captured = true
                val src = if (mode == 1) "qr_passToken" else "mi_passport_login"
                onUnlockSessionCaptured.invoke(
                    ParsedImportSession(
                        unlockServiceToken = anyServiceToken,
                        passToken = passToken,
                        userId = userId,
                        cUserId = cUserId
                    ),
                    src
                )
                if (!anyServiceToken.isNullOrBlank()) {
                    onTokenCaptured(anyServiceToken, userId, src)
                }
                onDismiss()
                return@runCatching true
            }

            if (hasAccountSession && !bridgedToCommunity) {
                val currentUrl = webViewRef?.url.orEmpty()
                if (currentUrl.contains("account.xiaomi.com") && !currentUrl.contains("/pass/serviceLogin")) {
                    bridgedToCommunity = true
                    webViewRef?.loadUrl(MI_COMMUNITY_HOME_URL)
                }
            }

            if (allowFallback && hasAccountSession && (!anyServiceToken.isNullOrBlank() || !passToken.isNullOrBlank())) {
                captured = true
                onUnlockSessionCaptured?.invoke(
                    ParsedImportSession(
                        unlockServiceToken = anyServiceToken,
                        passToken = passToken,
                        userId = userId,
                        cUserId = cUserId
                    ),
                    "session_token"
                )
                if (!anyServiceToken.isNullOrBlank()) {
                    onTokenCaptured(anyServiceToken, userId, "session_token")
                }
                onDismiss()
                return@runCatching true
            }
            false
        }.getOrDefault(false)
    }

    LaunchedEffect(mode) {
        if (mode != 3) {
            while (!captured) {
                delay(1500L)
                tryAutoCapture(allowFallback = false)
            }
        }
    }

    fun switchMode(newMode: Int) {
        mode = newMode
        errorText = null
        if (newMode == 3) return
        loading = true
        bridgedToCommunity = false
        val wv = webViewRef ?: return
        val useDesktop = newMode == 1
        wv.settings.userAgentString = if (useDesktop) DESKTOP_USER_AGENT else (defaultUa ?: wv.settings.userAgentString)
        wv.settings.useWideViewPort = true
        wv.settings.loadWithOverviewMode = useDesktop
        wv.settings.setSupportZoom(useDesktop)
        wv.settings.builtInZoomControls = useDesktop
        wv.settings.displayZoomControls = false
        wv.loadUrl(targetUrlForMode(newMode))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(RootxBg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(RootxBg)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close login", tint = RootxWhite)
                }
                LoginModePill("Web", mode == 0) { switchMode(0) }
                LoginModePill("QR", mode == 1) { switchMode(1) }
                LoginModePill("Direct", mode == 2) { switchMode(2) }
                LoginModePill("Import", mode == 3) { switchMode(3) }
                Spacer(Modifier.weight(1f))
                if (mode != 3) {
                    IconButton(onClick = {
                        errorText = null
                        loading = true
                        webViewRef?.reload()
                    }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Reload", tint = RootxCyan)
                    }
                    RootxNeonButton(
                        label = "Save",
                        accent = RootxGreen,
                        horizontalPadding = 10.dp,
                        verticalPadding = 8.dp,
                        onClick = {
                            if (!tryAutoCapture(allowFallback = true)) {
                                onMessage("Complete sign-in first — or use Import tab if :10025 appears")
                            }
                        }
                    )
                }
            }

            RgbDividerLine(height = 2.5.dp)

            if (mode == 3) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(RootxBg)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlassCard(
                        corner = 14.dp,
                        borderAccent = RootxAmber,
                        useRgb = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "MiUnlock #session / Cookie Import",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = RootxAmber
                            )
                            Text(
                                text = "For official MiUnlock server unlock, paste your Xiaomi 'passToken' + 'userId' OR the JSON/Cookie session containing 'ssecurity' & 'serviceToken' (same format as miunlock-webtool #session). Everything is encrypted with Android Keystore.",
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = RootxWhite.copy(alpha = 0.88f)
                            )
                            RootxNeonButton(
                                label = "Open Mi Community in Browser",
                                accent = RootxCyan,
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MI_COMMUNITY_HOME_URL)))
                                    }.onFailure { onMessage("No browser found") }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    OutlinedTextField(
                        value = importUserIdInput,
                        onValueChange = { importUserIdInput = it },
                        singleLine = true,
                        label = { Text("Xiaomi User ID (optional)", fontSize = 11.5.sp) },
                        textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 12.5.sp, color = RootxWhite),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RootxCyan,
                            unfocusedBorderColor = RootxBorderSubtle,
                            focusedTextColor = RootxWhite,
                            unfocusedTextColor = RootxWhite,
                            cursorColor = RootxCyan
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = importCookieInput,
                        onValueChange = { importCookieInput = it },
                        minLines = 3,
                        maxLines = 6,
                        label = { Text("passToken / ssecurity JSON / Cookie", fontSize = 11.5.sp) },
                        textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, color = RootxWhite),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RootxMagenta,
                            unfocusedBorderColor = RootxBorderSubtle,
                            focusedTextColor = RootxWhite,
                            unfocusedTextColor = RootxWhite,
                            cursorColor = RootxMagenta
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    RootxNeonButton(
                        label = "Verify & Save Account",
                        accent = RootxGreen,
                        onClick = {
                            val raw = importCookieInput.trim()
                            if (raw.isEmpty()) {
                                onMessage("Paste your session token / JSON first")
                                return@RootxNeonButton
                            }
                            val parsed = XiaomiUnlockApiClient.parseImportedSession(raw)
                            val uid = importUserIdInput.trim().ifBlank { parsed.userId.orEmpty() }
                            val enriched = parsed.copy(userId = uid.ifBlank { null })
                            val hasAnything = !enriched.bbsServiceToken.isNullOrBlank() ||
                                !enriched.unlockServiceToken.isNullOrBlank() ||
                                !enriched.passToken.isNullOrBlank()
                            if (!hasAnything) {
                                onMessage("No passToken, serviceToken, or new_bbs_serviceToken found")
                                return@RootxNeonButton
                            }
                            captured = true
                            onUnlockSessionCaptured?.invoke(enriched, "session_import")
                            val displayToken = enriched.bbsServiceToken ?: enriched.unlockServiceToken ?: enriched.passToken.orEmpty()
                            onTokenCaptured(displayToken, uid.ifBlank { null }, "session_import")
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                if (loading) {
                    LinearProgressIndicator(
                        progress = { (progress.coerceIn(5, 100) / 100f) },
                        color = RootxMagenta,
                        trackColor = RootxBorderSubtle,
                        modifier = Modifier.fillMaxWidth().height(3.5.dp)
                    )
                }

                if (errorText != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RootxCardDark)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = errorText!!,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = RootxRed,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        RootxNeonButton(
                            label = "Alt",
                            accent = RootxCyan,
                            horizontalPadding = 10.dp,
                            verticalPadding = 6.dp,
                            onClick = { webViewRef?.loadUrl(MI_COMMUNITY_LEGACY_URL) }
                        )
                        RootxNeonButton(
                            label = "Import",
                            accent = RootxAmber,
                            horizontalPadding = 10.dp,
                            verticalPadding = 6.dp,
                            onClick = { switchMode(3) }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Color.White)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webViewRef = this
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(Color.WHITE)
                                defaultUa = settings.userAgentString
                                val cm = CookieManager.getInstance()
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(this, true)

                                settings.apply {
                                    javaScriptEnabled = true
                                    javaScriptCanOpenWindowsAutomatically = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    useWideViewPort = true
                                    loadWithOverviewMode = initialQrMode
                                    setSupportZoom(initialQrMode)
                                    builtInZoomControls = initialQrMode
                                    displayZoomControls = false
                                    if (initialQrMode) {
                                        userAgentString = DESKTOP_USER_AGENT
                                    }
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                        if (newProgress >= 85) loading = false
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val uri = request?.url ?: return true
                                        if (!uri.scheme.equals("https", ignoreCase = true)) {
                                            return true
                                        }
                                        val host = uri.host?.lowercase().orEmpty()
                                        if (host == "accounts.google.com" || host.endsWith(".facebook.com")) {
                                            onMessage("Use Xiaomi email/phone or Import tab — Google blocks WebView login")
                                            return true
                                        }
                                        val allowed = ALLOWED_DOMAINS.any { host == it || host.endsWith(".$it") }
                                        return !allowed
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        loading = true
                                        errorText = null
                                    }

                                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                                        loading = false
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        loading = false
                                        tryAutoCapture(allowFallback = false)
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            loading = false
                                            errorText = "Load failed: ${error?.description ?: "Network error"}"
                                        }
                                    }
                                }

                                loadUrl(targetUrlForMode(mode))
                            }
                        },
                        onRelease = { view ->
                            view.stopLoading()
                            view.destroy()
                        }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RootxBg)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (mode) {
                            1 -> "Tap Sign In -> QR on page • Auto-saves to Account Manager"
                            2 -> "Direct login • If :10025 appears, switch to Web or Import"
                            else -> "Tap Sign In on Mi Community • Avoids :10025 • Auto-saves"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = RootxCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) RootxMagenta.copy(alpha = 0.28f) else RootxCardDark)
            .border(1.dp, if (selected) RootxMagenta else RootxBorderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp)
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp,
            color = if (selected) RootxWhite else RootxMuted,
            maxLines = 1
        )
    }
}
