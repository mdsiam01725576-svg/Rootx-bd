package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.credentials.CredentialManager
import com.example.cloud.CloudAppConfig
import com.example.cloud.FirestoreLicenseRepository
import com.example.cloud.InAppApkUpdater
import com.example.cloud.UpdateDownloadState
import com.example.cloud.isAppUpdateAvailable
import com.example.cloud.isOwnerAdminUser
import com.example.cloud.onGoogleSignInClicked
import com.example.cloud.sanitizeHttpsUpdateUrl
import com.example.cloud.signOutGoogleAccount
import com.example.ui.components.InAppUpdateDialog
import com.example.security.AppSecurityGuard
import com.example.security.RemoteLicenseClient
import com.example.security.RemoteLicenseSession
import com.example.security.SecureSessionStore
import com.example.security.configureAppCheck
import com.example.ui.AiSafetyViewModel
import com.example.ui.MiForgeViewModel
import com.example.ui.ToolScreen
import com.example.ui.components.FloatingAiGuardPill
import com.example.ui.components.GlobalAiSafetySheet
import com.example.ui.components.RootxBottomNavBar
import com.example.ui.components.RootxDrawerContent
import com.example.ui.components.RootxSplashScreen
import com.example.ui.components.WelcomeVoiceSpeaker
import com.example.ui.components.rememberRgbHue
import com.example.ui.components.rgbColorAt
import com.example.ui.screens.AccountCenterScreen
import com.example.ui.screens.AdvancedToolsScreen
import com.example.ui.screens.AiSafetyScreen
import com.example.ui.screens.ApplyPermissionScreen
import com.example.ui.screens.BackupDumperScreen
import com.example.ui.screens.ChipsetCenterScreen
import com.example.ui.screens.CloudAdminPanelScreen
import com.example.ui.screens.DeviceInfoScreen
import com.example.ui.screens.ExtractorScreen
import com.example.ui.screens.FlashRomScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.MiAssistantScreen
import com.example.ui.screens.PasswordLockScreen
import com.example.ui.screens.RepairCenterScreen
import com.example.ui.screens.RootHubScreen
import com.example.ui.screens.UniversalUnlockScreen
import com.example.ui.screens.UnlockScreen
import com.example.ui.theme.MiForgeTheme
import com.example.ui.theme.RootxBg
import com.example.ui.theme.RootxCardDark
import com.example.ui.theme.RootxCyan
import com.example.ui.theme.RootxGreen
import com.example.ui.theme.RootxMuted
import com.example.ui.theme.RootxRed
import com.example.ui.theme.RootxWhite
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must run before setContent, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val viewModel: MiForgeViewModel = viewModel()
            val sharedAiViewModel: AiSafetyViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val drawerState = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            val snackbarHostState = remember { SnackbarHostState() }
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val sessionStore = remember(context) { SecureSessionStore(context) }
            val cloudRepo = remember(context) { FirestoreLicenseRepository(context) }
            val credentialManager = remember(context) { CredentialManager.create(context) }
            val welcomeVoice = remember(context) { WelcomeVoiceSpeaker(context) }
            DisposableEffect(welcomeVoice) {
                onDispose { welcomeVoice.shutdown() }
            }
            var currentGoogleUser by remember { mutableStateOf(Firebase.auth.currentUser) }
            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentGoogleUser = auth.currentUser
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }
            var showSplash by rememberSaveable { mutableStateOf(true) }
            var isAppUnlocked by rememberSaveable { mutableStateOf(false) }
            var lockReasonBanner by rememberSaveable { mutableStateOf<String?>(null) }
            var remoteSession by remember { mutableStateOf(sessionStore.loadRemoteSession()) }
            var isVerifyingRemote by remember { mutableStateOf(false) }
            var liveAppConfig by remember { mutableStateOf(CloudAppConfig()) }
            var dismissedUpdateVersion by rememberSaveable { mutableStateOf<String?>(null) }
            var forceShowUpdateDialog by remember { mutableStateOf(false) }
            var isCheckingUpdate by remember { mutableStateOf(false) }
            var updateDownloadState by remember { mutableStateOf<UpdateDownloadState>(UpdateDownloadState.Idle) }
            var updateDownloadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
            var showGlobalAiSheet by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) { InAppApkUpdater.cleanOldUpdates(context) }
            }

            fun checkForUpdatesNow(showFeedback: Boolean) {
                if (isCheckingUpdate) return
                if (currentGoogleUser == null) {
                    if (showFeedback) viewModel.showToast("Sign in with Google first to check online updates.")
                    return
                }
                isCheckingUpdate = true
                scope.launch {
                    val cfg = cloudRepo.fetchAppConfig(fromServerOnly = true)
                    liveAppConfig = cfg
                    isCheckingUpdate = false
                    val remote = cfg.latestVersion.trim()
                    if (isAppUpdateAvailable(BuildConfig.VERSION_NAME, remote)) {
                        dismissedUpdateVersion = null
                        forceShowUpdateDialog = true
                        if (showFeedback) viewModel.showToast("New update available: v$remote")
                    } else if (showFeedback) {
                        viewModel.showToast("You are on the latest version (v${BuildConfig.VERSION_NAME}).")
                    }
                }
            }

            fun startApkDownload(url: String, expectedSha256: String) {
                if (updateDownloadState is UpdateDownloadState.Downloading) return
                updateDownloadJob?.cancel()
                updateDownloadState = UpdateDownloadState.Downloading(0L, -1L, 0)
                updateDownloadJob = scope.launch {
                    val result = InAppApkUpdater.downloadApk(
                        context = context,
                        rawUrl = url,
                        expectedSha256 = expectedSha256,
                        onProgress = { done, total, pct ->
                            updateDownloadState = UpdateDownloadState.Downloading(done, total, pct)
                        }
                    )
                    updateDownloadState = result
                    if (result is UpdateDownloadState.ReadyToInstall) {
                        InAppApkUpdater.launchApkInstaller(context, result.apkFile)
                            .onFailure {
                                viewModel.showToast("Tap 'INSTALL APK' to launch installer.")
                            }
                    }
                }
            }

            fun forceLockApp(reason: String, clearCloudSession: Boolean = true) {
                if (clearCloudSession) {
                    sessionStore.clearRemoteSession()
                    remoteSession = null
                }
                lockReasonBanner = reason
                isAppUnlocked = false
            }

            fun parseCloudToken(token: String): Pair<String, Long>? {
                if (!token.startsWith("cloud:")) return null
                val parts = token.split(":")
                if (parts.size != 3) return null
                val keyHash = parts[1]
                val keyVersion = parts[2].toLongOrNull() ?: return null
                return if (keyHash.length == 64) keyHash to keyVersion else null
            }

            fun verifyRemoteLicenseNow(showFeedback: Boolean) {
                val googleUser = currentGoogleUser
                if (googleUser == null) {
                    forceLockApp("Sign in with Google to continue.")
                    return
                }

                if (isVerifyingRemote) return
                val isAdmin = isOwnerAdminUser(googleUser)
                val parsed = parseCloudToken(remoteSession?.token.orEmpty())
                if (!isAdmin && parsed == null) {
                    forceLockApp("License key required to continue.")
                    return
                }

                isVerifyingRemote = true
                scope.launch {
                    val tamperReport = withContext(Dispatchers.IO) {
                        AppSecurityGuard.inspectRuntime(context)
                    }
                    if (tamperReport.isTampered) {
                        isVerifyingRemote = false
                        forceLockApp("Security integrity violation detected.")
                        return@launch
                    }
                    val result = cloudRepo.verifyBoundDevice(
                        context = context,
                        storedKeyHash = parsed?.first.orEmpty(),
                        storedKeyVersion = parsed?.second ?: 0L
                    )
                    isVerifyingRemote = false
                    when {
                        result.shouldForceLock -> {
                            forceLockApp(result.message)
                        }
                        result.ok -> {
                            val updated = RemoteLicenseSession(
                                token = if (isAdmin) "cloud:owner:0" else "cloud:${result.keyHash}:${result.keyVersion}",
                                deviceHash = RemoteLicenseClient.deviceHash(context),
                                expiresAtMillis = result.expiresAtMillis,
                                lastVerifiedMillis = System.currentTimeMillis(),
                                status = result.status,
                                lastMessage = result.message,
                                maintenanceMode = result.maintenanceMode,
                                latestVersion = result.latestVersion,
                                disabledFeatures = result.disabledFeatures
                            )
                            sessionStore.saveRemoteSession(updated)
                            remoteSession = updated
                            if (showFeedback) viewModel.showToast("License verified: ${updated.status}")
                        }
                        !isAdmin && result.status == "NETWORK_ERROR" -> {
                            val lastOk = remoteSession?.lastVerifiedMillis ?: 0L
                            val offlineTooLong = (System.currentTimeMillis() - lastOk) > 15L * 60L * 1000L
                            if (offlineTooLong) {
                                forceLockApp("Internet connection required to verify license.", clearCloudSession = false)
                            } else if (showFeedback) {
                                viewModel.showToast(result.message)
                            }
                        }
                        showFeedback -> {
                            viewModel.showToast(result.message)
                        }
                    }
                }
            }

            fun featureFlagKey(target: ToolScreen): String? = when (target) {
                ToolScreen.UNLOCK -> "unlock"
                ToolScreen.UNIVERSAL_UNLOCK -> "universal_unlock"
                ToolScreen.FLASH_ROM -> "flash"
                ToolScreen.MI_ASSISTANT -> "mi_assistant"
                ToolScreen.EXTRACTOR -> "extractor"
                ToolScreen.BACKUP_DUMPER -> "dumper"
                ToolScreen.CHIPSET_CENTER -> "chipset"
                ToolScreen.REPAIR_CENTER -> "repair"
                ToolScreen.ADVANCED_TOOLS -> "advanced"
                ToolScreen.DEVICE_INFO -> "device_info"
                ToolScreen.APPLY_PERMISSION -> "apply"
                ToolScreen.MENU, ToolScreen.ROOT_HUB, ToolScreen.ACCOUNT_CENTER, ToolScreen.CLOUD_ADMIN, ToolScreen.AI_ASSISTANT -> null
            }

            fun navigateWithRemoteFlag(target: ToolScreen, tab: Int = 0) {
                if (target == ToolScreen.CLOUD_ADMIN && !isOwnerAdminUser(currentGoogleUser)) {
                    viewModel.showToast("Owner Admin Google Sign-In required.")
                    return
                }
                if (!isOwnerAdminUser(currentGoogleUser)) {
                    val key = featureFlagKey(target)
                    val disabled = remoteSession?.disabledFeatures.orEmpty()
                    if (key != null && disabled.contains(key)) {
                        viewModel.showToast("This module is temporarily disabled by admin.")
                        return
                    }
                }
                viewModel.navigate(target, tab)
            }

            // Real-time server revocation guard for active non-owner buyer sessions
            LaunchedEffect(isAppUnlocked, currentGoogleUser?.uid, remoteSession?.token) {
                val user = currentGoogleUser
                if (!isAppUnlocked || user == null || isOwnerAdminUser(user)) return@LaunchedEffect
                val parsed = parseCloudToken(remoteSession?.token.orEmpty()) ?: run {
                    forceLockApp("License key required to continue.")
                    return@LaunchedEffect
                }
                cloudRepo.observeLiveLicenseGuard(
                    context = context,
                    storedKeyHash = parsed.first,
                    storedKeyVersion = parsed.second
                ).collect { check ->
                    if (check.shouldForceLock) {
                        forceLockApp(check.message)
                    } else if (check.ok) {
                        val current = remoteSession
                        if (current != null &&
                            (current.disabledFeatures != check.disabledFeatures || current.latestVersion != check.latestVersion)
                        ) {
                            val updated = current.copy(
                                disabledFeatures = check.disabledFeatures,
                                latestVersion = check.latestVersion,
                                expiresAtMillis = check.expiresAtMillis,
                                lastVerifiedMillis = System.currentTimeMillis()
                            )
                            sessionStore.saveRemoteSession(updated)
                            remoteSession = updated
                        }
                    }
                }
            }

            // Real-time cloud app update watcher (triggers popup whenever Owner publishes a newer version)
            LaunchedEffect(currentGoogleUser?.uid) {
                if (currentGoogleUser == null) {
                    liveAppConfig = CloudAppConfig()
                    return@LaunchedEffect
                }
                cloudRepo.observeConfig()
                    .catch { e ->
                        if (e is CancellationException) throw e
                        emit(CloudAppConfig())
                    }
                    .collect { cfg -> liveAppConfig = cfg }
            }

            // Periodic background anti-tamper guard off the UI thread (prevents /proc/self/maps jank/freezes)
            LaunchedEffect(isAppUnlocked) {
                if (!isAppUnlocked) return@LaunchedEffect
                while (true) {
                    kotlinx.coroutines.delay(45_000L)
                    val report = withContext(Dispatchers.IO) {
                        AppSecurityGuard.inspectRuntime(context)
                    }
                    if (report.isTampered) {
                        forceLockApp("Security integrity violation detected.")
                        break
                    }
                }
            }

            DisposableEffect(lifecycleOwner, isAppUnlocked, currentGoogleUser) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        scope.launch {
                            val report = withContext(Dispatchers.IO) {
                                AppSecurityGuard.inspectRuntime(context)
                            }
                            if (report.isTampered) {
                                forceLockApp("Security integrity violation detected.")
                            } else {
                                val currentDl = updateDownloadState
                                if (currentDl is UpdateDownloadState.NeedsPermission &&
                                    InAppApkUpdater.canInstallPackages(context)
                                ) {
                                    updateDownloadState = UpdateDownloadState.ReadyToInstall(
                                        currentDl.apkFile,
                                        currentDl.sizeBytes
                                    )
                                }
                                if (isAppUnlocked) {
                                    verifyRemoteLicenseNow(showFeedback = false)
                                }
                            }
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val isOwnerVerified = isOwnerAdminUser(currentGoogleUser)
            LaunchedEffect(state.currentScreen, isOwnerVerified) {
                // Keep the Admin Console protected with FLAG_SECURE for non-owners.
                // Do NOT apply FLAG_SECURE on the Key Login screen so it never renders black
                // on screenshots, screen-shares, or virtual displays.
                val protectScreen = !isOwnerVerified && state.currentScreen == ToolScreen.CLOUD_ADMIN
                if (protectScreen) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            LaunchedEffect(state.toastMessage) {
                val msg = state.toastMessage
                if (msg != null && isAppUnlocked) {
                    snackbarHostState.showSnackbar(msg)
                    viewModel.consumeToast()
                }
            }

            BackHandler(enabled = !showSplash && isAppUnlocked && (drawerState.isOpen || state.currentScreen != ToolScreen.MENU)) {
                if (drawerState.isOpen) {
                    scope.launch { drawerState.close() }
                } else if (state.currentScreen == ToolScreen.CLOUD_ADMIN) {
                    viewModel.navigate(ToolScreen.ACCOUNT_CENTER)
                } else {
                    viewModel.navigate(ToolScreen.MENU)
                }
            }

            MiForgeTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        showSplash -> {
                            RootxSplashScreen(onFinished = { showSplash = false })
                        }
                        !isAppUnlocked -> {
                            Scaffold(
                                containerColor = RootxBg,
                                contentWindowInsets = WindowInsets.safeDrawing
                            ) { innerPadding ->
                                PasswordLockScreen(
                                    onUnlocked = { session ->
                                        currentGoogleUser = Firebase.auth.currentUser
                                        remoteSession = session ?: sessionStore.loadRemoteSession()
                                        lockReasonBanner = null
                                        isAppUnlocked = true
                                        welcomeVoice.speak("Welcome to Rootx BD")
                                    },
                                    lockReasonBanner = lockReasonBanner,
                                    modifier = Modifier.padding(innerPadding)
                                )
                            }
                        }
                        else -> {
                            ModalNavigationDrawer(
                                drawerState = drawerState,
                                drawerContent = {
                                    RootxDrawerContent(
                                        currentScreen = state.currentScreen,
                                        selectedAdbTab = state.adbTab,
                                        onNavigate = { target, tab ->
                                            scope.launch { drawerState.close() }
                                            navigateWithRemoteFlag(target, tab)
                                        },
                                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                    )
                                }
                            ) {
                                val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                                val showFloatingAi = !isImeVisible &&
                                    state.currentScreen != ToolScreen.MENU &&
                                    state.currentScreen != ToolScreen.AI_ASSISTANT &&
                                    state.currentScreen != ToolScreen.CLOUD_ADMIN

                                Scaffold(
                                    containerColor = RootxBg,
                                    contentWindowInsets = if (isImeVisible) WindowInsets.statusBars else WindowInsets.safeDrawing.exclude(WindowInsets.ime),
                                    snackbarHost = { SnackbarHost(snackbarHostState) },
                                    bottomBar = {
                                        if (!isImeVisible) {
                                            RootxBottomNavBar(
                                                currentScreen = state.currentScreen,
                                                onNavigate = { target -> navigateWithRemoteFlag(target, 0) }
                                            )
                                        }
                                    }
                                ) { innerPadding ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(innerPadding)
                                            .imePadding()
                                    ) {
                                        when (state.currentScreen) {
                                            ToolScreen.MENU -> HomeDashboardScreen(
                                                state = state,
                                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                                onNavigate = { target, tab -> navigateWithRemoteFlag(target, tab) },
                                                onSearchChange = viewModel::updateHomeSearch,
                                                onScanUsb = viewModel::scanUsbWithFeedback,
                                                onQuickAction = viewModel::runQuickAction,
                                                onLockApp = { isAppUnlocked = false },
                                                onCheckUpdate = { checkForUpdatesNow(showFeedback = true) }
                                            )
                                            ToolScreen.ROOT_HUB -> RootHubScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onCheckHostRoot = viewModel::checkHostRoot,
                                                onOpenBootLab = { viewModel.navigate(ToolScreen.BACKUP_DUMPER) },
                                                onLoadInstalledApps = viewModel::loadInstalledApps,
                                                onShowToast = viewModel::showToast
                                            )
                                            ToolScreen.UNLOCK -> UnlockScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onSelectLogin = viewModel::setLoginChoice,
                                                onSelectRegion = viewModel::selectRegion,
                                                onScanFastboot = viewModel::readFastbootDeviceInfo,
                                                onXiaomiTokenCaptured = viewModel::onXiaomiTokenCaptured,
                                                onXiaomiUnlockSessionCaptured = viewModel::onXiaomiUnlockSessionCaptured,
                                                onCheckUnlockStatus = viewModel::checkXiaomiUnlockServerStatus,
                                                onSmartUnlock = viewModel::executeSmartUnlock,
                                                onRebootFastboot = { viewModel.runQuickAction("fastboot") },
                                                onOpenAccountCenter = { viewModel.navigate(ToolScreen.ACCOUNT_CENTER) },
                                                onShowToast = viewModel::showToast
                                            )
                                            ToolScreen.UNIVERSAL_UNLOCK -> UniversalUnlockScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onScanUsb = viewModel::scanUsbWithFeedback,
                                                onReadDevice = viewModel::readUniversalFastbootInfo,
                                                onSmartUnlock = viewModel::executeUniversalSmartUnlock,
                                                onUnlockCritical = { viewModel.executeUniversalCommand("flashing unlock_critical") },
                                                onRunCustomCommand = viewModel::executeUniversalCommand,
                                                onRebootFastboot = { viewModel.runQuickAction("fastboot") },
                                                onRebootSystem = { viewModel.runQuickAction("reboot") },
                                                onOpenXiaomiUnlock = { viewModel.navigate(ToolScreen.UNLOCK) },
                                                onShowToast = viewModel::showToast
                                            )
                                            ToolScreen.FLASH_ROM -> FlashRomScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onPickRomArchive = viewModel::loadFastbootRomArchive,
                                                onSelectScript = viewModel::selectFlashScript,
                                                onStartRomFlash = viewModel::runParsedFlashRom,
                                                onPickSingleImg = viewModel::loadSingleImgUri,
                                                onPartitionChange = viewModel::updateSinglePartitionName,
                                                onFlashSingle = viewModel::flashSinglePartition,
                                                onGrantUsb = { viewModel.requestUsbPermission(forAdb = false) },
                                                onRebootFastboot = { viewModel.runQuickAction("fastboot") }
                                            )
                                            ToolScreen.MI_ASSISTANT -> MiAssistantScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onRunService = viewModel::runMiAssistantService,
                                                onSideloadZip = viewModel::sideloadRecoveryZip,
                                                onGrantUsb = { viewModel.requestUsbPermission(forAdb = true) }
                                            )
                                            ToolScreen.EXTRACTOR -> ExtractorScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onPickArchive = viewModel::scanExtractArchive,
                                                onFilterChanged = viewModel::updateExtractFilter,
                                                onExtractDirect = viewModel::extractEntryDirect,
                                                onExtractBatch = viewModel::extractBatchToDownloads,
                                                onCancelExtract = viewModel::cancelExtract,
                                                onExtractDestSelected = viewModel::finishExtractTo,
                                                onPreviewScript = viewModel::previewScript,
                                                onClosePreview = viewModel::closeScriptPreview
                                            )
                                            ToolScreen.BACKUP_DUMPER -> BackupDumperScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onCheckHostRoot = viewModel::checkHostRoot,
                                                onScanHostPartitions = viewModel::scanHostPartitions,
                                                onDumpHostPartition = viewModel::dumpHostPartitionToDownloads,
                                                onPrepareHostSaveAs = viewModel::prepareHostPartitionSaveAs,
                                                onCancelHostSaveAs = viewModel::cancelHostPartitionSaveAs,
                                                onFinishHostSaveAs = viewModel::finishHostPartitionSaveAs,
                                                onCancelHostDump = viewModel::cancelHostDump,
                                                onScanDevice = viewModel::scanDumperDevice,
                                                onDumpPartition = viewModel::dumpPartitionViaAdb,
                                                onFetchFastbootPartition = viewModel::fetchPartitionViaFastboot,
                                                onDumpInfoReport = viewModel::dumpDeviceInfoToDownloads,
                                                onRebootFastboot = { viewModel.runQuickAction("fastboot") },
                                                onOpenExtractor = { viewModel.navigate(ToolScreen.EXTRACTOR) },
                                                onGrantUsb = {
                                                    val hasFb = state.usbDevices.any { it.hasFastbootInterface }
                                                    viewModel.requestUsbPermission(forAdb = !hasFb)
                                                },
                                                onScanUsb = viewModel::scanUsbWithFeedback
                                            )
                                            ToolScreen.CHIPSET_CENTER -> ChipsetCenterScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onScanUsb = viewModel::scanUsbWithFeedback,
                                                onGrantUsb = {
                                                    val hasFb = state.usbDevices.any { it.hasFastbootInterface }
                                                    viewModel.requestUsbPermission(forAdb = !hasFb)
                                                },
                                                onOpenExtractor = { viewModel.navigate(ToolScreen.EXTRACTOR) },
                                                onOpenShell = { viewModel.navigate(ToolScreen.APPLY_PERMISSION, 0) },
                                                onParseScatter = viewModel::parseScatterUri
                                            )
                                            ToolScreen.REPAIR_CENTER -> RepairCenterScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onRefreshDiagnostics = viewModel::refreshDiagnostics,
                                                onExportReport = viewModel::exportDiagnosticsReport,
                                                onAnalyzeApk = viewModel::analyzeApk,
                                                onLoadInstalledApps = viewModel::loadInstalledApps,
                                                onClearHistory = viewModel::clearHistory,
                                                onShowToast = viewModel::showToast
                                            )
                                            ToolScreen.ADVANCED_TOOLS -> AdvancedToolsScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onQuickReboot = viewModel::runQuickAction,
                                                onCheckSlot = viewModel::checkActiveSlot,
                                                onSetActiveSlot = viewModel::setActiveSlot,
                                                onFlashPartitionImage = viewModel::flashVerifiedPartitionImage,
                                                onFlashGsiImage = viewModel::flashGsiSystemImage,
                                                onReadEfsVars = viewModel::readEfsFastbootInfo,
                                                onBackupEfsPartition = viewModel::backupEfsPartitionToDownloads,
                                                onLoadInstalledApps = viewModel::loadInstalledApps,
                                                onOpenExtractor = { viewModel.navigate(ToolScreen.EXTRACTOR) },
                                                onOpenBootLab = { viewModel.navigate(ToolScreen.BACKUP_DUMPER) },
                                                onScanUsb = viewModel::scanUsbWithFeedback,
                                                onShowToast = viewModel::showToast
                                            )
                                            ToolScreen.ACCOUNT_CENTER -> AccountCenterScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onXiaomiTokenCaptured = viewModel::onXiaomiTokenCaptured,
                                                onRefreshAccount = viewModel::checkXiaomiApplyEligibility,
                                                onLogoutXiaomi = viewModel::logoutXiaomi,
                                                onSelectRegion = viewModel::selectRegion,
                                                onLockApp = { isAppUnlocked = false },
                                                onClearHistory = { viewModel.clearHistory(null) },
                                                onShowToast = viewModel::showToast,
                                                remoteSession = remoteSession,
                                                isVerifyingRemote = isVerifyingRemote,
                                                onVerifyRemoteLicense = { verifyRemoteLicenseNow(showFeedback = true) },
                                                googleUserEmail = currentGoogleUser?.email,
                                                isOwnerAdmin = isOwnerAdminUser(currentGoogleUser),
                                                onSignInGoogle = {
                                                    onGoogleSignInClicked(
                                                        context = context,
                                                        credentialManager = credentialManager,
                                                        scope = scope,
                                                        onAuthSuccess = { user ->
                                                            currentGoogleUser = user
                                                            if (isOwnerAdminUser(user)) {
                                                                viewModel.showToast("Owner Admin signed in!")
                                                                verifyRemoteLicenseNow(showFeedback = false)
                                                            } else {
                                                                verifyRemoteLicenseNow(showFeedback = true)
                                                            }
                                                        },
                                                        onAuthError = { msg -> viewModel.showToast(msg) }
                                                    )
                                                },
                                                onSignOutGoogle = {
                                                    signOutGoogleAccount(
                                                        credentialManager = credentialManager,
                                                        scope = scope,
                                                        onComplete = {
                                                            currentGoogleUser = null
                                                            sessionStore.clearRemoteSession()
                                                            remoteSession = null
                                                            lockReasonBanner = null
                                                            isAppUnlocked = false
                                                            viewModel.navigate(ToolScreen.MENU)
                                                        }
                                                    )
                                                },
                                                onOpenAdminPanel = { navigateWithRemoteFlag(ToolScreen.CLOUD_ADMIN) },
                                                latestVersion = liveAppConfig.latestVersion,
                                                isCheckingUpdate = isCheckingUpdate,
                                                onCheckUpdate = { checkForUpdatesNow(showFeedback = true) }
                                            )
                                            ToolScreen.CLOUD_ADMIN -> {
                                                val adminUser = currentGoogleUser
                                                if (adminUser != null && isOwnerAdminUser(adminUser)) {
                                                    androidx.compose.runtime.key(adminUser.uid) {
                                                        CloudAdminPanelScreen(
                                                            repo = cloudRepo,
                                                            onBack = { viewModel.navigate(ToolScreen.ACCOUNT_CENTER) },
                                                            onShowToast = viewModel::showToast
                                                        )
                                                    }
                                                } else {
                                                    LaunchedEffect(Unit) {
                                                        viewModel.navigate(ToolScreen.MENU)
                                                    }
                                                }
                                            }
                                            ToolScreen.AI_ASSISTANT -> AiSafetyScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                aiViewModel = sharedAiViewModel
                                            )
                                            ToolScreen.DEVICE_INFO -> DeviceInfoScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onReadUsbVars = viewModel::readAllDeviceVars,
                                                onGrantUsb = {
                                                    val hasFb = state.usbDevices.any { it.hasFastbootInterface }
                                                    viewModel.requestUsbPermission(forAdb = !hasFb)
                                                },
                                                onShowToast = viewModel::showToast
                                            )
                                            ToolScreen.APPLY_PERMISSION -> ApplyPermissionScreen(
                                                state = state,
                                                onBack = { viewModel.navigate(ToolScreen.MENU) },
                                                onSelectTab = viewModel::selectAdbTab,
                                                onSelectRegion = viewModel::selectRegion,
                                                onSyncClock = viewModel::syncXiaomiClock,
                                                onRunCommand = viewModel::runCustomFastbootCommand,
                                                onClearLog = viewModel::clearAdbFastbootLog,
                                                onPickBootImage = viewModel::loadRootBootImage,
                                                onSelectPartition = viewModel::selectBootPartition,
                                                onCheckSlot = viewModel::checkActiveSlot,
                                                onFlashBootImage = viewModel::flashRootBootImage,
                                                onRebootFastboot = { viewModel.runQuickAction("fastboot") },
                                                onRebootSystem = { viewModel.runQuickAction("reboot") },
                                                onOpenExtractor = { viewModel.navigate(ToolScreen.EXTRACTOR) },
                                                onGrantUsb = {
                                                    val hasFb = state.usbDevices.any { it.hasFastbootInterface }
                                                    viewModel.requestUsbPermission(forAdb = !hasFb)
                                                },
                                                onShowToast = viewModel::showToast,
                                                onXiaomiTokenCaptured = viewModel::onXiaomiTokenCaptured,
                                                onLogoutXiaomi = viewModel::logoutXiaomi,
                                                onSetApplyAutoMidnight = viewModel::setApplyAutoMidnight,
                                                onCheckApplyStatus = viewModel::checkXiaomiApplyEligibility,
                                                onStartAutoApply = viewModel::startAutoApplyPermission,
                                                onStopAutoApply = viewModel::stopAutoApplyPermission
                                            )
                                        }
                                        if (showFloatingAi) {
                                            FloatingAiGuardPill(
                                                onClick = { showGlobalAiSheet = true },
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(end = 14.dp, bottom = 14.dp)
                                            )
                                        }
                                    }
                                }
                                if (showGlobalAiSheet) {
                                    GlobalAiSafetySheet(
                                        screen = state.currentScreen,
                                        state = state,
                                        aiViewModel = sharedAiViewModel,
                                        onDismiss = { showGlobalAiSheet = false }
                                    )
                                }
                            }
                        }
                    }

                    // Live In-App Online Auto-Update Dialog (downloads & installs APK directly via OkHttp + FileProvider)
                    val remoteLatest = liveAppConfig.latestVersion.trim()
                    val updateAvailable = !showSplash &&
                        currentGoogleUser != null &&
                        isAppUpdateAvailable(BuildConfig.VERSION_NAME, remoteLatest)
                    val mustForceUpdate = liveAppConfig.forceUpdate && !isOwnerVerified
                    val showUpdateDialog = updateAvailable &&
                        (mustForceUpdate || forceShowUpdateDialog || dismissedUpdateVersion != remoteLatest)

                    if (showUpdateDialog) {
                        val safeUrl = sanitizeHttpsUpdateUrl(liveAppConfig.updateUrl)
                        InAppUpdateDialog(
                            currentVersion = BuildConfig.VERSION_NAME,
                            latestVersion = remoteLatest,
                            updateMessage = liveAppConfig.updateMessage,
                            hasValidUrl = safeUrl.isNotEmpty(),
                            mustForceUpdate = mustForceUpdate,
                            downloadState = updateDownloadState,
                            onStartDownload = { startApkDownload(safeUrl, liveAppConfig.apkSha256) },
                            onCancelDownload = {
                                updateDownloadJob?.cancel()
                                updateDownloadJob = null
                                updateDownloadState = UpdateDownloadState.Idle
                            },
                            onInstallApk = {
                                val file = when (val st = updateDownloadState) {
                                    is UpdateDownloadState.ReadyToInstall -> st.apkFile
                                    is UpdateDownloadState.NeedsPermission -> st.apkFile
                                    else -> InAppApkUpdater.targetApkFile(context)
                                }
                                if (!InAppApkUpdater.canInstallPackages(context)) {
                                    viewModel.showToast("Allow 'Install Unknown Apps', then tap INSTALL.")
                                    InAppApkUpdater.openInstallUnknownAppsSettings(context)
                                } else {
                                    InAppApkUpdater.launchApkInstaller(context, file)
                                        .onFailure {
                                            viewModel.showToast("Install failed: ${it.localizedMessage ?: "Retry"}")
                                        }
                                }
                            },
                            onOpenPermissionSettings = {
                                if (!InAppApkUpdater.openInstallUnknownAppsSettings(context)) {
                                    viewModel.showToast("Open Android Settings > Apps > Unlock Tool > Install unknown apps.")
                                }
                            },
                            onOpenInBrowser = {
                                if (!InAppApkUpdater.openUrlInBrowser(context, safeUrl)) {
                                    viewModel.showToast("Could not open update link.")
                                }
                            },
                            onDismiss = {
                                forceShowUpdateDialog = false
                                dismissedUpdateVersion = remoteLatest
                            }
                        )
                    }
                }
            }
        }
    }
}
