package com.example.ui

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferences
import com.example.data.MiRegions
import com.example.hardware.ApkAnalysisResult
import com.example.hardware.ArchiveEntryInfo
import com.example.hardware.ArchiveScanResult
import com.example.hardware.BootImageInspection
import com.example.hardware.BootImageInspector
import com.example.hardware.DeviceDiagnostics
import com.example.hardware.FastbootResult
import com.example.hardware.FastbootUsbManager
import com.example.hardware.FirmwareArchiveReader
import com.example.hardware.FlashStep
import com.example.hardware.FlashStepType
import com.example.hardware.HostPartitionInfo
import com.example.hardware.HostRootManager
import com.example.hardware.HostRootStatus
import com.example.hardware.InstalledAppSummary
import com.example.hardware.MiAssistantResult
import com.example.hardware.MiAssistantUsbClient
import com.example.hardware.ParsedFlashScript
import com.example.hardware.ScatterPartitionEntry
import com.example.hardware.SystemDiagnosticsSnapshot
import com.example.hardware.TerminalLevel
import com.example.hardware.TerminalLine
import com.example.hardware.TokenInspection
import com.example.hardware.UsbDeviceSummary
import com.example.hardware.ParsedImportSession
import com.example.hardware.XiaomiApplyOutcome
import com.example.hardware.XiaomiClockClient
import com.example.hardware.XiaomiServerUnlockOutcome
import com.example.hardware.XiaomiUnlockApiClient
import com.example.hardware.XiaomiUnlockApplyClient
import com.example.hardware.XiaomiUnlockSession
import com.example.security.HistoryEntry
import com.example.security.SavedXiaomiAccount
import com.example.security.SecureSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.TimeZone

enum class ToolScreen {
    MENU, ROOT_HUB, ADVANCED_TOOLS, UNLOCK, UNIVERSAL_UNLOCK, FLASH_ROM, MI_ASSISTANT, EXTRACTOR,
    BACKUP_DUMPER, CHIPSET_CENTER, REPAIR_CENTER,
    ACCOUNT_CENTER, DEVICE_INFO, APPLY_PERMISSION, CLOUD_ADMIN, AI_ASSISTANT
}

data class DevicePartitionInfo(
    val name: String,
    val sizeLabel: String,
    val blockPath: String = "",
    val isBootCritical: Boolean = false
)

data class MiToolUiState(
    val currentScreen: ToolScreen = ToolScreen.MENU,
    val selectedRegionCode: String = "BD",
    val usbDevices: List<UsbDeviceSummary> = emptyList(),
    val isBusy: Boolean = false,
    val progressFraction: Float? = null,
    val progressLabel: String = "",
    val toastMessage: String? = null,
    val deviceInfoLog: List<TerminalLine> = emptyList(),
    // Option 1: Unlock Bootloader
    val loginChoice: Int = 1,
    val unlockCodename: String? = null,
    val unlockState: String? = null,
    val unlockToken: String? = null,
    val unlockSerial: String? = null,
    val unlockTimerHint: String? = null,
    val unlockCountdownTargetMillis: Long = 0L,
    val unlockServerStatus: String? = null,
    val tokenFileInfo: TokenInspection? = null,
    val unlockLog: List<TerminalLine> = emptyList(),
    // Option 2: Flash Fastboot ROM.tgz
    val romUri: Uri? = null,
    val romScan: ArchiveScanResult? = null,
    val selectedScriptEntry: ArchiveEntryInfo? = null,
    val parsedScript: ParsedFlashScript? = null,
    val singleImgUri: Uri? = null,
    val singleImgInfo: TokenInspection? = null,
    val singlePartitionName: String = "boot",
    val flashLog: List<TerminalLine> = emptyList(),
    // Option 3: Mi Assistant
    val assistantLog: List<TerminalLine> = emptyList(),
    // Option 4: Firmware Content Extractor
    val extractUri: Uri? = null,
    val extractScan: ArchiveScanResult? = null,
    val extractFilter: String = "",
    val pendingExtractEntry: ArchiveEntryInfo? = null,
    val scriptPreviewTitle: String? = null,
    val scriptPreviewContent: String? = null,
    val extractLog: List<TerminalLine> = emptyList(),
    val savedExtractPaths: Set<String> = emptySet(),
    // Option 6: Separate No-TWRP ROM & Boot Dumper
    val dumperCodename: String? = null,
    val dumperRootDetected: Boolean? = null,
    val dumperPartitions: List<DevicePartitionInfo> = emptyList(),
    val dumperLog: List<TerminalLine> = emptyList(),
    // Option 5: ADB Shell, Root/Boot Flash & Apply Permission
    val adbTab: Int = 0,
    val adbFastbootLog: List<TerminalLine> = emptyList(),
    val commandHistory: List<String> = emptyList(),
    val bootInspection: BootImageInspection? = null,
    val selectedBootPartition: String = "boot",
    val activeSlot: String? = null,
    val serverOffsetMillis: Long? = null,
    val serverClockError: String? = null,
    val nowMillis: Long = System.currentTimeMillis(),
    // Auto Apply Permission (Xiaomi Community) + Persistent Account Manager
    val xiaomiLoggedIn: Boolean = false,
    val xiaomiAccountLabel: String? = null,
    val savedXiaomiAccount: SavedXiaomiAccount? = null,
    val applyAutoMidnight: Boolean = true,
    val applyRunning: Boolean = false,
    val applyStatusText: String = "Login required",
    val applyLog: List<TerminalLine> = emptyList(),
    // Host Root Boot Image Lab
    val hostRootStatus: HostRootStatus? = null,
    val hostPartitions: List<HostPartitionInfo> = emptyList(),
    val pendingHostSavePartition: HostPartitionInfo? = null,
    val lastHostBootInspection: BootImageInspection? = null,
    // Repair Center, Diagnostics, APK Analyzer & History
    val diagnostics: SystemDiagnosticsSnapshot? = null,
    val apkAnalysis: ApkAnalysisResult? = null,
    val installedApps: List<InstalledAppSummary> = emptyList(),
    val historyEntries: List<HistoryEntry> = emptyList(),
    // Scatter File Inspector (MediaTek Firmware)
    val scatterEntries: List<ScatterPartitionEntry> = emptyList(),
    val scatterFileName: String? = null,
    // Universal Bootloader Unlock (All Brands, separate from Xiaomi)
    val universalProduct: String? = null,
    val universalUnlocked: String? = null,
    val universalSlot: String? = null,
    val universalUnlockData: String? = null,
    val universalUnlockLog: List<TerminalLine> = emptyList(),
    // Home Feature Search
    val homeSearchQuery: String = ""
)

class MiForgeViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences(application)
    private val secureStore = SecureSessionStore(application)
    private val _uiState = MutableStateFlow(
        MiToolUiState(selectedRegionCode = prefs.selectedRegionCode)
    )
    val uiState: StateFlow<MiToolUiState> = _uiState.asStateFlow()

    private var pendingUsbAction: (() -> Unit)? = null
    private var xiaomiServiceToken: String? = null
    private val xiaomiDeviceId: String = prefs.getOrCreateXiaomiDeviceId {
        XiaomiUnlockApplyClient.generateDeviceId()
    }
    private var applyJob: Job? = null
    @Volatile private var cancelHostDumpFlag: Boolean = false

    private val fastbootManager = FastbootUsbManager(
        context = application,
        onDevicesChanged = { refreshUsbDevices() },
        onEvent = { msg, lvl ->
            when (_uiState.value.currentScreen) {
                ToolScreen.UNLOCK -> logUnlock(msg, lvl)
                ToolScreen.UNIVERSAL_UNLOCK -> logUniversalUnlock(msg, lvl)
                ToolScreen.FLASH_ROM -> logFlash(msg, lvl)
                ToolScreen.MI_ASSISTANT -> logAssistant(msg, lvl)
                ToolScreen.DEVICE_INFO -> logDeviceInfo(msg, lvl)
                ToolScreen.APPLY_PERMISSION,
                ToolScreen.ROOT_HUB,
                ToolScreen.ADVANCED_TOOLS -> logAdbFastboot(msg, lvl)
                ToolScreen.EXTRACTOR -> logExtract(msg, lvl)
                ToolScreen.BACKUP_DUMPER -> logDumper(msg, lvl)
                ToolScreen.CHIPSET_CENTER,
                ToolScreen.REPAIR_CENTER,
                ToolScreen.ACCOUNT_CENTER,
                ToolScreen.CLOUD_ADMIN,
                ToolScreen.AI_ASSISTANT,
                ToolScreen.MENU -> if (lvl == TerminalLevel.ERROR || lvl == TerminalLevel.SUCCESS) {
                    showToast(msg)
                }
            }
        },
        onPermissionGranted = {
            val action = pendingUsbAction
            pendingUsbAction = null
            if (action != null) {
                action()
            } else {
                showToast("USB permission granted")
            }
        }
    )
    private val miAssistant = MiAssistantUsbClient(application, fastbootManager)

    init {
        fastbootManager.register()
        refreshUsbDevices()
        // Auto-detect region & Xiaomi dataCenterZone from SIM/timezone/locale
        val autoZone = MiRegions.detectAutoRegion(application)
        prefs.selectedRegionCode = autoZone.code
        // Move Keystore decryption, device diagnostics, and root detection off Main Thread
        viewModelScope.launch(Dispatchers.IO) {
            val restored = secureStore.loadAccount()
            val history = secureStore.loadHistory()
            val diag = DeviceDiagnostics.collectDiagnostics(application)
            val savedWaitTarget = prefs.unlockCountdownTargetMillis.takeIf { it > System.currentTimeMillis() } ?: 0L
            val savedWaitMsg = if (savedWaitTarget > 0L) prefs.unlockCountdownMessage.ifBlank { null } else null
            if (restored != null) {
                xiaomiServiceToken = restored.serviceToken
                _uiState.update {
                    it.copy(
                        selectedRegionCode = autoZone.code,
                        xiaomiLoggedIn = true,
                        xiaomiAccountLabel = restored.maskedUserId,
                        savedXiaomiAccount = restored,
                        applyStatusText = restored.lastStatusText,
                        unlockCountdownTargetMillis = savedWaitTarget,
                        unlockTimerHint = savedWaitMsg ?: it.unlockTimerHint,
                        historyEntries = history,
                        diagnostics = diag
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        selectedRegionCode = autoZone.code,
                        unlockCountdownTargetMillis = savedWaitTarget,
                        unlockTimerHint = savedWaitMsg ?: it.unlockTimerHint,
                        historyEntries = history,
                        diagnostics = diag
                    )
                }
            }
            val rootStatus = HostRootManager.checkRootStatus(application, requestPermission = false)
            _uiState.update { it.copy(hostRootStatus = rootStatus) }
        }
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                val s = _uiState.value
                val tickApply = s.currentScreen == ToolScreen.APPLY_PERMISSION && s.adbTab == 2
                val tickUnlock = s.currentScreen == ToolScreen.UNLOCK && s.unlockCountdownTargetMillis > 0L
                if (tickApply || tickUnlock) {
                    _uiState.update { it.copy(nowMillis = System.currentTimeMillis()) }
                }
            }
        }
    }

    override fun onCleared() {
        fastbootManager.unregister()
        File(getApplication<Application>().cacheDir, "encryptData_tmp").delete()
        File(getApplication<Application>().cacheDir, "single_flash.img").delete()
        File(getApplication<Application>().cacheDir, "root_boot_tmp.img").delete()
        super.onCleared()
    }

    fun navigate(screen: ToolScreen, adbTab: Int = _uiState.value.adbTab) {
        _uiState.update { it.copy(currentScreen = screen, adbTab = adbTab) }
        refreshUsbDevices()
        if (screen == ToolScreen.APPLY_PERMISSION && _uiState.value.serverOffsetMillis == null) {
            syncXiaomiClock()
        }
    }

    fun selectAdbTab(tab: Int) {
        _uiState.update { it.copy(adbTab = tab, nowMillis = System.currentTimeMillis()) }
        if (tab == 2 && _uiState.value.serverOffsetMillis == null) {
            syncXiaomiClock()
        }
    }

    fun setLoginChoice(choice: Int) {
        _uiState.update { it.copy(loginChoice = choice) }
    }

    fun selectRegion(code: String) {
        prefs.selectedRegionCode = code
        _uiState.update { it.copy(selectedRegionCode = code) }
        val zone = MiRegions.byCode(code)
        logUnlock("dataCenterZone: ${zone.dataCenterZone} (${zone.code})", TerminalLevel.SUCCESS)
        showToast("Region set: ${zone.code} (${zone.dataCenterZone})")
    }

    fun refreshUsbDevices() {
        _uiState.update { it.copy(usbDevices = fastbootManager.listDevices()) }
    }

    fun scanUsbWithFeedback() {
        refreshUsbDevices()
        val devices = _uiState.value.usbDevices
        val target = devices.firstOrNull { it.hasFastbootInterface || it.hasAdbInterface } ?: devices.firstOrNull()
        when {
            target == null -> showToast("No USB OTG device found. Plug in phone via OTG.")
            !target.hasPermission -> {
                showToast("Requesting USB permission for ${target.vendorLabel}...")
                fastbootManager.requestPermission(target)
            }
            else -> {
                val mode = when {
                    target.hasFastbootInterface -> "Fastboot"
                    target.hasAdbInterface -> "Mi Assistant / ADB"
                    else -> "USB"
                }
                showToast("Connected: ${target.vendorLabel} ${target.vendorIdHex}:${target.productIdHex} ($mode)")
            }
        }
    }

    fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun requestUsbPermission(forAdb: Boolean = false) {
        val target = findTargetDevice(forAdb)
        if (target == null) {
            val msg = if (forAdb) "No Mi Assistant USB device found." else "No Fastboot USB device found."
            when {
                forAdb -> logAssistant(msg, TerminalLevel.WARNING)
                _uiState.value.currentScreen == ToolScreen.FLASH_ROM -> logFlash(msg, TerminalLevel.WARNING)
                _uiState.value.currentScreen == ToolScreen.DEVICE_INFO -> logDeviceInfo(msg, TerminalLevel.WARNING)
                _uiState.value.currentScreen == ToolScreen.APPLY_PERMISSION -> logAdbFastboot(msg, TerminalLevel.WARNING)
                _uiState.value.currentScreen == ToolScreen.BACKUP_DUMPER -> logDumper(msg, TerminalLevel.WARNING)
                else -> logUnlock(msg, TerminalLevel.WARNING)
            }
            showToast(msg)
            return
        }
        fastbootManager.requestPermission(target)
    }

    private fun findTargetDevice(forAdb: Boolean): UsbDeviceSummary? {
        val list = _uiState.value.usbDevices
        return if (forAdb) {
            list.firstOrNull { it.hasAdbInterface } ?: list.firstOrNull()
        } else {
            list.firstOrNull { it.hasFastbootInterface } ?: list.firstOrNull()
        }
    }

    // ---------------------------------------------------------
    // Option 1: Unlock Bootloader
    // ---------------------------------------------------------
    fun readFastbootDeviceInfo() {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logUnlock("[ Ensure your Xiaomi device is in fastboot mode ] <", TerminalLevel.AMBER)
            logUnlock("< waiting for any device >", TerminalLevel.WARNING)
            showToast("Connect Xiaomi device in Fastboot mode via OTG")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { readFastbootDeviceInfo() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val product = queryVar(target, "getvar:product")
            val unlocked = queryVar(target, "getvar:unlocked")
            val serial = queryVar(target, "getvar:serialno")
            val token = queryVar(target, "getvar:token")

            if (product != null) logUnlock("Device Codename: $product", TerminalLevel.SUCCESS)
            if (unlocked != null) logUnlock("unlocked: $unlocked", TerminalLevel.CYAN)
            if (serial != null) logUnlock("serialno: $serial", TerminalLevel.DEFAULT)
            if (token != null) logUnlock("token: $token", TerminalLevel.CYAN)

            _uiState.update {
                it.copy(
                    isBusy = false,
                    unlockCodename = product ?: it.unlockCodename,
                    unlockState = unlocked ?: it.unlockState,
                    unlockSerial = serial ?: it.unlockSerial,
                    unlockToken = token ?: it.unlockToken
                )
            }
            if (product != null) {
                showToast("Read Fastboot OK: $product${unlocked?.let { " (unlocked: $it)" }.orEmpty()}")
            }
        }
    }

    private suspend fun queryVar(target: UsbDeviceSummary, cmd: String): String? {
        return when (val res = fastbootManager.sendCommand(target, cmd)) {
            is FastbootResult.Success -> extractVarValue(cmd.substringAfter("getvar:"), res)
            is FastbootResult.Failure -> {
                logUnlock("$cmd -> FAILED (${res.message})", TerminalLevel.ERROR)
                null
            }
        }
    }

    private fun extractVarValue(varName: String, res: FastbootResult.Success): String? {
        val prefix = "${varName.lowercase()}:"
        val parts = (res.infoLines + res.response)
            .map { line ->
                val trimmed = line.trim()
                when {
                    trimmed.lowercase().startsWith(prefix) -> trimmed.substring(prefix.length).trim()
                    trimmed.contains(":") && varName.equals("token", ignoreCase = true) -> trimmed.substringAfter(":").trim()
                    else -> trimmed
                }
            }
            .filter { it.isNotBlank() }
        val joined = if (varName.equals("token", ignoreCase = true)) {
            parts.joinToString("")
        } else {
            parts.joinToString(" ")
        }
        return joined.trim().ifBlank { null }
    }

    fun loadEncryptDataFile(uri: Uri) {
        viewModelScope.launch {
            val tmp = File(getApplication<Application>().cacheDir, "encryptData_tmp")
            val res = FirmwareArchiveReader.copyUriToTempFile(getApplication(), uri, tmp)
            res.onSuccess { info ->
                _uiState.update { it.copy(tokenFileInfo = info) }
                logUnlock(
                    "Loaded '${info.fileName}' (${info.sizeBytes} bytes / ${info.fastbootKbDisplay} KB)",
                    if (info.isEmpty) TerminalLevel.ERROR else TerminalLevel.SUCCESS
                )
                if (info.isEmpty) {
                    logUnlock("ERROR: encryptData is 0 bytes (empty file).", TerminalLevel.ERROR)
                    showToast("Selected token file is empty (0 bytes)")
                } else {
                    showToast("Loaded ${info.fileName} (${info.sizeBytes} B)")
                }
            }.onFailure { err ->
                logUnlock("Failed to load file: ${err.message}", TerminalLevel.ERROR)
                showToast("Failed to load file: ${err.message}")
            }
        }
    }

    fun executeUnlock(finalCommand: String) {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logUnlock("< waiting for any device >", TerminalLevel.WARNING)
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { executeUnlock(finalCommand) }
            fastbootManager.requestPermission(target)
            return
        }
        val tmp = File(getApplication<Application>().cacheDir, "encryptData_tmp")
        val info = _uiState.value.tokenFileInfo
        if (info == null || !tmp.exists() || tmp.length() == 0L) {
            logUnlock("Sending 'encryptData' (0 KB) FAILED (file missing or 0 bytes)", TerminalLevel.ERROR)
            showToast("Load a non-empty encryptData token file first")
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Sending ${info.fileName}") }
            logUnlock("Sending '${info.fileName}' (${info.fastbootKbDisplay} KB) -> $finalCommand", TerminalLevel.AMBER)
            val res = fastbootManager.downloadAndRun(target, tmp, finalCommand) { sent, total ->
                _uiState.update { it.copy(progressFraction = sent.toFloat() / total.toFloat()) }
            }
            when (res) {
                is FastbootResult.Success -> {
                    res.infoLines.forEach { logUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                    logUnlock("OKAY [ ${res.response.ifBlank { "unlocked" }} ]", TerminalLevel.SUCCESS)
                }
                is FastbootResult.Failure -> {
                    res.infoLines.forEach { logUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                    logUnlock("FAILED (${res.message})", TerminalLevel.ERROR)
                    logUnlock("fastboot: error: Command failed", TerminalLevel.ERROR)
                }
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    /**
     * Captures a full Xiaomi MiUnlock session (passToken, ssecurity, serviceToken, cUserId)
     * from WebView login or #session JSON/cookie import and exchanges passToken automatically
     * for official unlockApi credentials encrypted via Android Keystore.
     */
    fun onXiaomiUnlockSessionCaptured(parsed: ParsedImportSession, source: String = "session_import") {
        val existing = secureStore.loadAccount()
        val resolvedUid = parsed.userId?.trim().orEmpty().ifBlank { existing?.userId.orEmpty() }
        val resolvedCuid = parsed.cUserId?.trim().orEmpty().ifBlank { existing?.cUserId.orEmpty() }
        val resolvedPass = parsed.passToken?.trim().orEmpty().ifBlank { existing?.passToken.orEmpty() }
        val resolvedSsec = parsed.ssecurity?.trim().orEmpty().ifBlank { existing?.ssecurity.orEmpty() }
        val resolvedUnlockTok = parsed.unlockServiceToken?.trim().orEmpty().ifBlank { existing?.unlockServiceToken.orEmpty() }
        val resolvedBbs = parsed.bbsServiceToken?.trim().orEmpty()
            .ifBlank { existing?.serviceToken.orEmpty() }
            .ifBlank { resolvedUnlockTok }

        val saved = SavedXiaomiAccount(
            userId = resolvedUid,
            serviceToken = resolvedBbs.ifBlank { resolvedUnlockTok },
            source = source,
            savedAtMillis = existing?.savedAtMillis ?: System.currentTimeMillis(),
            lastVerifiedMillis = existing?.lastVerifiedMillis ?: 0L,
            lastStatusText = existing?.lastStatusText ?: "MiUnlock session saved",
            passToken = resolvedPass,
            ssecurity = resolvedSsec,
            unlockServiceToken = resolvedUnlockTok,
            cUserId = resolvedCuid
        )
        secureStore.saveAccount(saved)
        if (resolvedBbs.isNotBlank()) xiaomiServiceToken = resolvedBbs
        _uiState.update {
            it.copy(
                xiaomiLoggedIn = true,
                xiaomiAccountLabel = saved.maskedUserId,
                savedXiaomiAccount = saved,
                unlockServerStatus = when {
                    resolvedSsec.isNotBlank() && resolvedUnlockTok.isNotBlank() -> "MiUnlock API Ready"
                    resolvedPass.isNotBlank() -> "Exchanging passToken..."
                    else -> "Login via MiUnlock / #session for server unlock"
                }
            )
        }
        if (resolvedPass.isNotBlank() && (resolvedSsec.isBlank() || resolvedUnlockTok.isBlank())) {
            viewModelScope.launch {
                logUnlock("Exchanging Xiaomi passToken for unlockApi session...", TerminalLevel.CYAN)
                val res = XiaomiUnlockApiClient.exchangePassTokenForUnlockSession(
                    passToken = resolvedPass,
                    userId = resolvedUid,
                    deviceId = xiaomiDeviceId
                )
                res.onSuccess { session ->
                    val updated = saved.copy(
                        userId = session.userId,
                        cUserId = session.cUserId,
                        ssecurity = session.ssecurity,
                        unlockServiceToken = session.serviceToken,
                        passToken = session.passToken,
                        lastStatusText = "MiUnlock API Ready"
                    )
                    secureStore.saveAccount(updated)
                    _uiState.update {
                        it.copy(
                            savedXiaomiAccount = updated,
                            xiaomiAccountLabel = updated.maskedUserId,
                            unlockServerStatus = "MiUnlock API Ready"
                        )
                    }
                    logUnlock("OK: MiUnlock API session active (${updated.maskedUserId})", TerminalLevel.SUCCESS)
                    showToast("MiUnlock session verified!")
                }.onFailure { err ->
                    val msg = err.message ?: "passToken exchange failed"
                    logUnlock("WARN: $msg", TerminalLevel.WARNING)
                    _uiState.update { it.copy(unlockServerStatus = "Session exchange failed") }
                    showToast(msg)
                }
            }
        }
    }

    private suspend fun ensureUnlockApiSession(): XiaomiUnlockSession? {
        val acc = secureStore.loadAccount() ?: return null
        if (acc.ssecurity.isNotBlank() && acc.unlockServiceToken.isNotBlank()) {
            return XiaomiUnlockSession(
                userId = acc.userId,
                cUserId = acc.cUserId,
                ssecurity = acc.ssecurity,
                serviceToken = acc.unlockServiceToken,
                passToken = acc.passToken
            )
        }
        if (acc.passToken.isNotBlank()) {
            logUnlock("[1/4] Exchanging passToken with Xiaomi Passport...", TerminalLevel.CYAN)
            val res = XiaomiUnlockApiClient.exchangePassTokenForUnlockSession(
                passToken = acc.passToken,
                userId = acc.userId,
                deviceId = xiaomiDeviceId
            )
            return res.getOrElse { err ->
                logUnlock("FAILED: ${err.message}", TerminalLevel.ERROR)
                _uiState.update { it.copy(unlockTimerHint = err.message, unlockServerStatus = "Login required") }
                null
            }?.also { session ->
                val updated = acc.copy(
                    userId = session.userId,
                    cUserId = session.cUserId,
                    ssecurity = session.ssecurity,
                    unlockServiceToken = session.serviceToken
                )
                secureStore.saveAccount(updated)
                _uiState.update { it.copy(savedXiaomiAccount = updated, unlockServerStatus = "MiUnlock API Ready") }
            }
        }
        return null
    }

    /**
     * Contacts Xiaomi's official unlock server (/api/v2/nonce -> /api/v3/ahaUnlock)
     * to check approval status / remaining waiting hours WITHOUT wiping the phone.
     */
    fun checkXiaomiUnlockServerStatus() {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logUnlock("< waiting for Fastboot USB device >", TerminalLevel.WARNING)
            showToast("Connect Xiaomi phone in Fastboot mode first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { checkXiaomiUnlockServerStatus() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Checking Xiaomi Unlock server...") }
            val outcome = fetchServerUnlockOutcome(target)
            handleServerOutcomeForCheckOnly(outcome)
            _uiState.update { it.copy(isBusy = false, progressLabel = "") }
        }
    }

    private suspend fun fetchServerUnlockOutcome(target: UsbDeviceSummary): XiaomiServerUnlockOutcome? {
        val session = ensureUnlockApiSession()
        if (session == null) {
            logUnlock("MiUnlock API session missing! Sign in via Mi Login or import passToken/#session JSON.", TerminalLevel.WARNING)
            _uiState.update {
                it.copy(
                    unlockTimerHint = "Official Xiaomi unlock needs a MiUnlock session (passToken or ssecurity+serviceToken via Mi Login / Import tab)."
                )
            }
            return null
        }

        val product = _uiState.value.unlockCodename ?: queryVar(target, "getvar:product")
        val fbToken = _uiState.value.unlockToken ?: queryVar(target, "getvar:token")
        if (product != null || fbToken != null) {
            _uiState.update {
                it.copy(
                    unlockCodename = product ?: it.unlockCodename,
                    unlockToken = fbToken ?: it.unlockToken
                )
            }
        }
        val zone = MiRegions.byCode(_uiState.value.selectedRegionCode)
        logUnlock("[2/4] Contacting ${zone.serverHost} (${zone.dataCenterZone})...", TerminalLevel.CYAN)
        logUnlock("[3/4] Requesting nonce + signed ahaUnlock for '$product'...", TerminalLevel.CYAN)
        return XiaomiUnlockApiClient.requestUnlockData(
            session = session,
            primaryHost = zone.serverHost,
            productCodename = product.orEmpty(),
            fastbootToken = fbToken.orEmpty(),
            deviceId = xiaomiDeviceId,
            regionCode = zone.code
        )
    }

    private fun handleServerOutcomeForCheckOnly(outcome: XiaomiServerUnlockOutcome?) {
        when (outcome) {
            null -> return
            is XiaomiServerUnlockOutcome.Authorized -> {
                prefs.unlockCountdownTargetMillis = 0L
                prefs.unlockCountdownMessage = ""
                logUnlock("APPROVED by ${outcome.hostUsed}! Official encryptData received (${outcome.encryptDataBytes.size} bytes).", TerminalLevel.SUCCESS)
                _uiState.update {
                    it.copy(
                        unlockCountdownTargetMillis = 0L,
                        unlockTimerHint = "APPROVED! Tap 'Unlock Bootloader (Wipes Data)' to flash official token.",
                        unlockServerStatus = "APPROVED • Ready to Unlock"
                    )
                }
                showToast("Approved by Xiaomi! Ready to unlock.")
            }
            is XiaomiServerUnlockOutcome.WaitingPeriod -> {
                prefs.unlockCountdownTargetMillis = outcome.targetMillis
                prefs.unlockCountdownMessage = outcome.message
                logUnlock("WAITING (${outcome.hoursRemaining}h): ${outcome.message}", TerminalLevel.AMBER)
                _uiState.update {
                    it.copy(
                        unlockCountdownTargetMillis = outcome.targetMillis,
                        unlockTimerHint = "${outcome.message} (${outcome.hoursRemaining}h left)",
                        unlockServerStatus = "Waiting: ${outcome.hoursRemaining}h"
                    )
                }
                recordHistory("OPERATION", "MiUnlock Wait Timer", "${outcome.hoursRemaining}h remaining", true)
                showToast("Wait timer active: ${outcome.hoursRemaining}h remaining")
            }
            is XiaomiServerUnlockOutcome.SessionExpired -> {
                logUnlock("SESSION EXPIRED: ${outcome.message}", TerminalLevel.ERROR)
                _uiState.update { it.copy(unlockTimerHint = outcome.message, unlockServerStatus = "Session expired") }
                showToast("Xiaomi session expired — please re-login")
            }
            is XiaomiServerUnlockOutcome.Failed -> {
                logUnlock("SERVER ERROR (${outcome.code}): ${outcome.message}", TerminalLevel.ERROR)
                logUnlock("HINT: ${outcome.fixHint}", TerminalLevel.AMBER)
                _uiState.update {
                    it.copy(
                        unlockTimerHint = "[${outcome.code}] ${outcome.message}\n${outcome.fixHint}",
                        unlockServerStatus = "Error ${outcome.code}"
                    )
                }
                showToast("Xiaomi error ${outcome.code}")
            }
        }
    }

    /**
     * Full MiUnlock-equivalent workflow:
     *  1) Manual encryptData file if loaded, OR
     *  2) Automatic Xiaomi unlockApi handshake (nonce -> ahaUnlock -> official encryptData),
     *  3) Live waiting period timer if Xiaomi returns 20036,
     *  4) USB Fastboot download + oem unlock (fallback flashing unlock) once authorized.
     */
    fun executeSmartUnlock() {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logUnlock("< waiting for any device >", TerminalLevel.WARNING)
            showToast("Connect phone in Fastboot mode via USB OTG")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { executeSmartUnlock() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Unlocking bootloader...") }
            val tmp = File(getApplication<Application>().cacheDir, "encryptData_tmp")
            var hasTokenFile = _uiState.value.tokenFileInfo != null && tmp.exists() && tmp.length() > 0L

            // If no manual encryptData file is loaded, fetch official signed encryptData from Xiaomi server
            if (!hasTokenFile) {
                val acc = secureStore.loadAccount()
                if (acc != null && acc.hasUnlockApiSession) {
                    val outcome = fetchServerUnlockOutcome(target)
                    when (outcome) {
                        is XiaomiServerUnlockOutcome.Authorized -> {
                            tmp.writeBytes(outcome.encryptDataBytes)
                            hasTokenFile = true
                            prefs.unlockCountdownTargetMillis = 0L
                            prefs.unlockCountdownMessage = ""
                            logUnlock("OK: Official encryptData received (${outcome.encryptDataBytes.size} bytes) from ${outcome.hostUsed}", TerminalLevel.SUCCESS)
                            _uiState.update {
                                it.copy(
                                    unlockCountdownTargetMillis = 0L,
                                    unlockTimerHint = null,
                                    unlockServerStatus = "APPROVED • Flashing token..."
                                )
                            }
                        }
                        is XiaomiServerUnlockOutcome.WaitingPeriod,
                        is XiaomiServerUnlockOutcome.SessionExpired,
                        is XiaomiServerUnlockOutcome.Failed -> {
                            handleServerOutcomeForCheckOnly(outcome)
                            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
                            return@launch
                        }
                        null -> {
                            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
                            return@launch
                        }
                    }
                } else {
                    logUnlock("No MiUnlock session (passToken/ssecurity) found. Attempting direct fastboot fallback...", TerminalLevel.WARNING)
                }
            }

            // Step 4: Flash official encryptData via USB Fastboot (oem unlock first for Xiaomi)
            val primaryCmd = if (hasTokenFile) "oem unlock" else "flashing unlock"
            val fallbackCmd = if (hasTokenFile) "flashing unlock" else "oem unlock"
            logUnlock("[4/4] $ fastboot $primaryCmd${if (hasTokenFile) " (with encryptData)" else ""}", TerminalLevel.AMBER)
            val firstRes = if (hasTokenFile) {
                fastbootManager.downloadAndRun(target, tmp, primaryCmd)
            } else {
                fastbootManager.sendCommand(target, primaryCmd)
            }
            when (firstRes) {
                is FastbootResult.Success -> {
                    firstRes.infoLines.forEach { logUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                    logUnlock("OKAY [ ${firstRes.response.ifBlank { "unlocked" }} ]", TerminalLevel.SUCCESS)
                    prefs.unlockCountdownTargetMillis = 0L
                    prefs.unlockCountdownMessage = ""
                    _uiState.update { it.copy(unlockTimerHint = null, unlockCountdownTargetMillis = 0L, unlockServerStatus = "UNLOCKED!") }
                    recordHistory("OPERATION", "Bootloader Unlock", "OK via $primaryCmd", true)
                    showToast("Bootloader unlocked successfully!")
                }
                is FastbootResult.Failure -> {
                    firstRes.infoLines.forEach { logUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                    val msgLower = firstRes.message.lowercase()
                    if (msgLower.contains("unknown") || msgLower.contains("invalid") || msgLower.contains("not support")) {
                        logUnlock("Fallback -> $ fastboot $fallbackCmd", TerminalLevel.AMBER)
                        val fbRes = if (hasTokenFile) {
                            fastbootManager.downloadAndRun(target, tmp, fallbackCmd)
                        } else {
                            fastbootManager.sendCommand(target, fallbackCmd)
                        }
                        when (fbRes) {
                            is FastbootResult.Success -> {
                                fbRes.infoLines.forEach { logUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                                logUnlock("OKAY [ ${fbRes.response.ifBlank { "unlocked" }} ]", TerminalLevel.SUCCESS)
                                prefs.unlockCountdownTargetMillis = 0L
                                prefs.unlockCountdownMessage = ""
                                _uiState.update { it.copy(unlockTimerHint = null, unlockCountdownTargetMillis = 0L, unlockServerStatus = "UNLOCKED!") }
                                recordHistory("OPERATION", "Bootloader Unlock", "OK via $fallbackCmd", true)
                                showToast("Bootloader unlocked successfully!")
                            }
                            is FastbootResult.Failure -> {
                                fbRes.infoLines.forEach { logUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                                val hint = parseUnlockErrorHint(fbRes.message, fbRes.infoLines)
                                _uiState.update { it.copy(unlockTimerHint = hint) }
                                logUnlock("FAILED (${fbRes.message})", TerminalLevel.ERROR)
                                recordHistory("OPERATION", "Bootloader Unlock", fbRes.message, false)
                                showToast("Unlock failed: ${fbRes.message}")
                            }
                        }
                    } else {
                        val hint = parseUnlockErrorHint(firstRes.message, firstRes.infoLines)
                        _uiState.update { it.copy(unlockTimerHint = hint) }
                        logUnlock("FAILED (${firstRes.message})", TerminalLevel.ERROR)
                        recordHistory("OPERATION", "Bootloader Unlock", firstRes.message, false)
                        showToast("Unlock failed: ${firstRes.message}")
                    }
                }
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    private fun parseUnlockErrorHint(message: String, infoLines: List<String>): String? {
        val combined = (listOf(message) + infoLines).joinToString(" ")
        val lower = combined.lowercase()
        val waitMatch = Regex("""(\d+)\s*(hour|hr|hrs|h|day|days)\b""", RegexOption.IGNORE_CASE).find(combined)
        return when {
            waitMatch != null -> "Waiting Period: ${waitMatch.groupValues[1]} ${waitMatch.groupValues[2]} remaining — keep SIM active & Mi Account signed in."
            lower.contains("20091") || lower.contains("20041") || lower.contains("not bound") ->
                "Bind Error: Turn ON mobile data (SIM), turn OFF Wi-Fi, then tap 'Add account and device' in Developer Options > Mi Unlock Status."
            lower.contains("token") || lower.contains("verify") || lower.contains("signature") ->
                "Token Verification Failed: Sign in via Mi Login (or Import passToken/#session JSON) to fetch an official signed unlock token from Xiaomi."
            lower.contains("already unlock") -> "Bootloader is already unlocked!"
            lower.contains("oem unlock") || lower.contains("not allow") ->
                "Enable Developer Options > OEM Unlocking on the target phone first."
            else -> message.take(180).ifBlank { null }
        }
    }

    // ---------------------------------------------------------
    // Option 2: Flash Fastboot ROM.tgz & single partition .img
    // ---------------------------------------------------------
    fun loadFastbootRomArchive(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, romUri = uri, romScan = null, selectedScriptEntry = null, parsedScript = null)
            }
            logFlash("Scanning archive...", TerminalLevel.CYAN)
            val res = FirmwareArchiveReader.scanArchive(getApplication(), uri)
            res.onSuccess { scan ->
                val defaultScript = scan.entries.firstOrNull { it.displayName == "flash_all.sh" }
                    ?: scan.entries.firstOrNull { it.displayName == "flash_all.bat" }
                    ?: scan.entries.firstOrNull { it.displayName.startsWith("flash_all") }
                _uiState.update { it.copy(romScan = scan, isBusy = false) }
                logFlash("Loaded ${scan.fileName} (${scan.entries.size} files)", TerminalLevel.SUCCESS)
                showToast("Scanned ${scan.fileName} (${scan.entries.size} files)")
                if (defaultScript != null) {
                    selectFlashScript(defaultScript)
                } else {
                    logFlash("No flash_all script found inside archive.", TerminalLevel.WARNING)
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false) }
                logFlash("Scan failed: ${err.message}", TerminalLevel.ERROR)
                showToast("ROM scan failed: ${err.message}")
            }
        }
    }

    fun selectFlashScript(entry: ArchiveEntryInfo) {
        val uri = _uiState.value.romUri ?: return
        val scan = _uiState.value.romScan ?: return
        viewModelScope.launch {
            val res = FirmwareArchiveReader.readScriptPreview(getApplication(), uri, scan.archiveKind, entry.path)
            res.onSuccess { text ->
                val parsed = FirmwareArchiveReader.parseFlashScript(text)
                _uiState.update { it.copy(selectedScriptEntry = entry, parsedScript = parsed) }
                logFlash(
                    "Parsed ${entry.displayName}: ${parsed.steps.size} steps (product=${parsed.expectedProduct ?: "any"})",
                    if (entry.isDangerousLockScript) TerminalLevel.ERROR else TerminalLevel.CYAN
                )
            }.onFailure { err ->
                logFlash("Failed to read ${entry.displayName}: ${err.message}", TerminalLevel.ERROR)
            }
        }
    }

    fun runParsedFlashRom() {
        val state = _uiState.value
        val romUri = state.romUri ?: return
        val scan = state.romScan ?: return
        val parsed = state.parsedScript ?: return
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logFlash("< waiting for any device >", TerminalLevel.WARNING)
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { runParsedFlashRom() }
            fastbootManager.requestPermission(target)
            return
        }
        if (state.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f) }
            val connectedProduct = queryVarSilent(target, "getvar:product")
            if (connectedProduct != null) {
                logFlash("Device Codename: $connectedProduct", TerminalLevel.CYAN)
            }
            if (parsed.expectedProduct != null && connectedProduct != null &&
                !connectedProduct.equals(parsed.expectedProduct, ignoreCase = true)
            ) {
                logFlash(
                    "ABORT: Mismatch! ROM='${parsed.expectedProduct}' vs device='$connectedProduct'",
                    TerminalLevel.ERROR
                )
                _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
                return@launch
            }

            val total = parsed.steps.size.coerceAtLeast(1)
            val tmpImg = File(getApplication<Application>().cacheDir, "rom_part_tmp.img")
            try {
                for ((idx, step) in parsed.steps.withIndex()) {
                    _uiState.update {
                        it.copy(
                            progressFraction = idx.toFloat() / total.toFloat(),
                            progressLabel = "[${idx + 1}/$total] ${step.rawCommand}"
                        )
                    }
                    when (step.type) {
                        FlashStepType.FLASH -> {
                            val wantedName = step.imageRef.substringAfterLast('/').substringAfterLast('\\')
                            val entry = scan.entries.firstOrNull {
                                it.displayName.equals(wantedName, ignoreCase = true) ||
                                    it.path.replace('\\', '/').endsWith(step.imageRef.replace('\\', '/'), ignoreCase = true)
                            }
                            if (entry == null) {
                                logFlash("Skip missing image: ${step.imageRef}", TerminalLevel.WARNING)
                                continue
                            }
                            logFlash("Extracting ${entry.displayName}...", TerminalLevel.DEFAULT)
                            val ext = FirmwareArchiveReader.extractEntryToFile(
                                getApplication(), romUri, scan.archiveKind, entry.path, tmpImg
                            )
                            if (ext.isFailure) {
                                logFlash("Extract failed: ${ext.exceptionOrNull()?.message}", TerminalLevel.ERROR)
                                break
                            }
                            logFlash("Flashing ${step.partition} (${FirmwareArchiveReader.formatBytes(tmpImg.length())})...", TerminalLevel.AMBER)
                            val res = fastbootManager.downloadAndRun(target, tmpImg, "flash:${step.partition}")
                            if (res is FastbootResult.Failure) {
                                logFlash("FAILED (${res.message})", TerminalLevel.ERROR)
                                break
                            } else {
                                logFlash("OKAY: ${step.partition}", TerminalLevel.SUCCESS)
                            }
                        }
                        FlashStepType.ERASE -> {
                            val res = fastbootManager.sendCommand(target, "erase:${step.partition}")
                            logStepResult(step, res)
                            if (res is FastbootResult.Failure) break
                        }
                        FlashStepType.SET_ACTIVE -> {
                            val res = fastbootManager.sendCommand(target, "set_active:${step.partition}")
                            logStepResult(step, res)
                            if (res is FastbootResult.Failure) break
                        }
                        FlashStepType.REBOOT -> {
                            val res = fastbootManager.sendCommand(target, "reboot")
                            logStepResult(step, res)
                        }
                    }
                }
            } finally {
                tmpImg.delete()
                _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
            }
        }
    }

    private fun logStepResult(step: FlashStep, res: FastbootResult) {
        when (res) {
            is FastbootResult.Success -> logFlash("OKAY: ${step.rawCommand}", TerminalLevel.SUCCESS)
            is FastbootResult.Failure -> logFlash("FAILED ${step.rawCommand}: ${res.message}", TerminalLevel.ERROR)
        }
    }

    private suspend fun queryVarSilent(target: UsbDeviceSummary, cmd: String): String? {
        return when (val res = fastbootManager.sendCommand(target, cmd)) {
            is FastbootResult.Success -> extractVarValue(cmd.substringAfter("getvar:"), res)
            is FastbootResult.Failure -> null
        }
    }

    fun updateSinglePartitionName(name: String) {
        _uiState.update { it.copy(singlePartitionName = name) }
    }

    fun loadSingleImgUri(uri: Uri) {
        viewModelScope.launch {
            val tmp = File(getApplication<Application>().cacheDir, "single_flash.img")
            val res = FirmwareArchiveReader.copyUriToTempFile(getApplication(), uri, tmp)
            res.onSuccess { info ->
                _uiState.update { it.copy(singleImgUri = uri, singleImgInfo = info) }
                logFlash("Selected image: ${info.fileName} (${FirmwareArchiveReader.formatBytes(info.sizeBytes)})", TerminalLevel.CYAN)
                showToast("Ready: ${info.fileName}")
            }.onFailure { err ->
                logFlash("Error loading image: ${err.message}", TerminalLevel.ERROR)
                showToast("Image load failed: ${err.message}")
            }
        }
    }

    fun flashSinglePartition() {
        val target = findTargetDevice(forAdb = false)
        val partition = _uiState.value.singlePartitionName.trim()
        val tmp = File(getApplication<Application>().cacheDir, "single_flash.img")
        if (target == null) {
            logFlash("< waiting for any device >", TerminalLevel.WARNING)
            showToast("Connect Fastboot device via USB OTG")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { flashSinglePartition() }
            fastbootManager.requestPermission(target)
            return
        }
        if (partition.isEmpty() || !tmp.exists() || tmp.length() == 0L) {
            logFlash("Select an .img file and enter partition name.", TerminalLevel.WARNING)
            showToast("Select an .img file and partition name")
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Flashing $partition") }
            logFlash("$ fastboot flash $partition ${tmp.name}", TerminalLevel.AMBER)
            val res = fastbootManager.downloadAndRun(target, tmp, "flash:$partition") { sent, total ->
                _uiState.update { it.copy(progressFraction = sent.toFloat() / total.toFloat()) }
            }
            when (res) {
                is FastbootResult.Success -> logFlash("OKAY [ ${res.response.ifBlank { "flashed" }} ]", TerminalLevel.SUCCESS)
                is FastbootResult.Failure -> logFlash("FAILED (${res.message})", TerminalLevel.ERROR)
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    // ---------------------------------------------------------
    // Option 3: Mi Assistant (Real ADB/Sideload USB Protocol)
    // ---------------------------------------------------------
    fun runMiAssistantService(service: String) {
        val target = findTargetDevice(forAdb = true)
        if (target == null) {
            logAssistant("[ Connect device in Recovery > Connect with MIAssistant ]", TerminalLevel.AMBER)
            logAssistant("< waiting for Mi Assistant device >", TerminalLevel.WARNING)
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { runMiAssistantService(service) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            logAssistant("> miassistant $service", TerminalLevel.AMBER)
            when (val res = miAssistant.connectAndRun(
                summary = target,
                service = service,
                onStatus = { status ->
                    logAssistant(status, TerminalLevel.CYAN)
                    showToast(status)
                }
            )) {
                is MiAssistantResult.Success -> {
                    logAssistant(res.output, TerminalLevel.SUCCESS)
                    showToast("OK: $service")
                }
                is MiAssistantResult.Failure -> {
                    logAssistant("FAILED: ${res.message}", TerminalLevel.ERROR)
                    showToast("FAILED: ${res.message}")
                }
            }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun sideloadRecoveryZip(uri: Uri) {
        val target = findTargetDevice(forAdb = true)
        if (target == null) {
            logAssistant("< waiting for Mi Assistant device >", TerminalLevel.WARNING)
            showToast("Connect device in Recovery > Connect with MIAssistant")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { sideloadRecoveryZip(uri) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Sideloading ZIP") }
            val res = miAssistant.sideloadZip(
                context = getApplication(),
                summary = target,
                zipUri = uri,
                onStatus = { logAssistant(it, TerminalLevel.CYAN) },
                onProgress = { sent, total ->
                    _uiState.update { it.copy(progressFraction = sent.toFloat() / total.toFloat()) }
                }
            )
            when (res) {
                is MiAssistantResult.Success -> logAssistant(res.output, TerminalLevel.SUCCESS)
                is MiAssistantResult.Failure -> logAssistant("FAILED: ${res.message}", TerminalLevel.ERROR)
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    // ---------------------------------------------------------
    // Option 4: Firmware Content Extractor
    // ---------------------------------------------------------
    fun scanExtractArchive(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    extractUri = uri,
                    extractScan = null,
                    extractFilter = "",
                    savedExtractPaths = emptySet()
                )
            }
            logExtract("Scanning archive...", TerminalLevel.CYAN)
            val res = FirmwareArchiveReader.scanArchive(getApplication(), uri)
            res.onSuccess { scan ->
                _uiState.update { it.copy(isBusy = false, extractScan = scan) }
                logExtract("Found ${scan.entries.size} files in ${scan.fileName}", TerminalLevel.SUCCESS)
                showToast("Found ${scan.entries.size} files in ${scan.fileName}")
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false) }
                logExtract("ERROR: ${err.message}", TerminalLevel.ERROR)
                showToast("Archive scan failed: ${err.message}")
            }
        }
    }

    fun updateExtractFilter(q: String) {
        _uiState.update { it.copy(extractFilter = q) }
    }

    fun prepareExtract(entry: ArchiveEntryInfo) {
        _uiState.update { it.copy(pendingExtractEntry = entry) }
    }

    fun cancelExtract() {
        _uiState.update { it.copy(pendingExtractEntry = null) }
    }

    fun extractEntryDirect(entry: ArchiveEntryInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            prepareExtract(entry)
            return
        }
        val state = _uiState.value
        val src = state.extractUri ?: return
        val scan = state.extractScan ?: return
        if (state.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progressFraction = null,
                    progressLabel = "Saving ${entry.displayName}..."
                )
            }
            logExtract("Saving ${entry.displayName} to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/...", TerminalLevel.CYAN)
            val res = FirmwareArchiveReader.extractEntryToDownloads(
                context = getApplication(),
                archiveUri = src,
                kind = scan.archiveKind,
                entry = entry
            )
            res.onSuccess { (savedPath, bytes) ->
                val sizeLabel = FirmwareArchiveReader.formatBytes(bytes)
                _uiState.update { it.copy(savedExtractPaths = it.savedExtractPaths + entry.path) }
                logExtract("Saved: $savedPath ($sizeLabel)", TerminalLevel.SUCCESS)
                showToast("Saved to $savedPath ($sizeLabel)")
            }.onFailure { err ->
                logExtract("Extract failed: ${err.message}", TerminalLevel.ERROR)
                showToast("Save failed: ${err.message}")
            }
            _uiState.update { it.copy(isBusy = false, progressLabel = "") }
        }
    }

    fun extractBatchToDownloads(entries: List<ArchiveEntryInfo>, label: String) {
        if (entries.isEmpty()) {
            showToast("No files to extract")
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            extractEntryDirect(entries.first())
            return
        }
        val state = _uiState.value
        val src = state.extractUri ?: return
        val scan = state.extractScan ?: return
        if (state.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progressFraction = 0f,
                    progressLabel = "Extracting $label..."
                )
            }
            logExtract(
                "Extracting ${entries.size} file(s) to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/...",
                TerminalLevel.CYAN
            )
            val res = FirmwareArchiveReader.extractEntriesToDownloads(
                context = getApplication(),
                archiveUri = src,
                kind = scan.archiveKind,
                entries = entries,
                onProgress = { done, total, currentName ->
                    _uiState.update {
                        it.copy(
                            progressFraction = done.toFloat() / total.coerceAtLeast(1).toFloat(),
                            progressLabel = "[$done/$total] $currentName"
                        )
                    }
                }
            )
            res.onSuccess { batch ->
                val totalLabel = FirmwareArchiveReader.formatBytes(batch.totalBytes)
                val newSaved = if (batch.savedCount >= entries.size) {
                    entries.map { it.path }.toSet()
                } else {
                    emptySet()
                }
                _uiState.update { it.copy(savedExtractPaths = it.savedExtractPaths + newSaved) }
                logExtract(
                    "Saved ${batch.savedCount} file(s) ($totalLabel) -> ${batch.folderLabel}/",
                    TerminalLevel.SUCCESS
                )
                showToast("Saved ${batch.savedCount} files to ${batch.folderLabel}/")
            }.onFailure { err ->
                logExtract("Batch extract failed: ${err.message}", TerminalLevel.ERROR)
                showToast("Extract failed: ${err.message}")
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    fun finishExtractTo(destUri: Uri) {
        val state = _uiState.value
        val src = state.extractUri ?: return
        val scan = state.extractScan ?: return
        val entry = state.pendingExtractEntry ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, pendingExtractEntry = null) }
            val res = FirmwareArchiveReader.extractEntry(getApplication(), src, scan.archiveKind, entry.path, destUri)
            res.onSuccess { bytes ->
                val sizeLabel = FirmwareArchiveReader.formatBytes(bytes)
                _uiState.update { it.copy(savedExtractPaths = it.savedExtractPaths + entry.path) }
                logExtract("Extracted ${entry.displayName} ($sizeLabel)", TerminalLevel.SUCCESS)
                showToast("Saved ${entry.displayName} ($sizeLabel)")
            }.onFailure { err ->
                logExtract("Extract failed: ${err.message}", TerminalLevel.ERROR)
                showToast("Extract failed: ${err.message}")
            }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun previewScript(entry: ArchiveEntryInfo) {
        val src = _uiState.value.extractUri ?: return
        val scan = _uiState.value.extractScan ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(scriptPreviewTitle = entry.displayName, scriptPreviewContent = null) }
            val res = FirmwareArchiveReader.readScriptPreview(getApplication(), src, scan.archiveKind, entry.path)
            res.onSuccess { text ->
                _uiState.update { it.copy(scriptPreviewContent = text) }
            }.onFailure { err ->
                _uiState.update { it.copy(scriptPreviewTitle = null) }
                logExtract("Preview failed: ${err.message}", TerminalLevel.ERROR)
            }
        }
    }

    fun closeScriptPreview() {
        _uiState.update { it.copy(scriptPreviewTitle = null, scriptPreviewContent = null) }
    }

    // ---------------------------------------------------------
    // Option 5: Live Xiaomi GMT+8 Clock Sync & Auto-Apply
    // ---------------------------------------------------------
    fun syncXiaomiClock() {
        viewModelScope.launch {
            _uiState.update { it.copy(serverClockError = null) }
            val res = XiaomiClockClient.fetchServerOffsetMillis()
            res.onSuccess { offset ->
                _uiState.update {
                    it.copy(serverOffsetMillis = offset, nowMillis = System.currentTimeMillis())
                }
                logApply("GMT+8 clock synced", TerminalLevel.SUCCESS)
                showToast("Synced with Xiaomi GMT+8 server")
            }.onFailure { err ->
                _uiState.update { it.copy(serverClockError = err.message ?: "Clock sync failed") }
                logApply("Clock sync failed", TerminalLevel.ERROR)
                showToast("Clock sync failed")
            }
        }
    }

    fun onXiaomiTokenCaptured(token: String, userId: String?, source: String = "webview") {
        val clean = token.trim()
        if (clean.isEmpty()) return
        val cleanUid = userId?.trim().orEmpty()
        val existing = secureStore.loadAccount()
        // Prevent duplicate session records for the same account; update cleanly in place
        val isSameAccount = existing != null &&
            ((cleanUid.isNotBlank() && existing.userId == cleanUid) || existing.serviceToken == clean)
        val saved = SavedXiaomiAccount(
            userId = cleanUid.ifBlank { existing?.userId.orEmpty() },
            serviceToken = clean,
            source = source,
            savedAtMillis = if (isSameAccount && existing != null) existing.savedAtMillis else System.currentTimeMillis(),
            lastVerifiedMillis = 0L,
            lastStatusText = "Verifying with Xiaomi...",
            passToken = if (isSameAccount) existing?.passToken.orEmpty() else "",
            ssecurity = if (isSameAccount) existing?.ssecurity.orEmpty() else "",
            unlockServiceToken = if (isSameAccount) existing?.unlockServiceToken.orEmpty() else "",
            cUserId = if (isSameAccount) existing?.cUserId.orEmpty() else ""
        )
        xiaomiServiceToken = clean
        secureStore.saveAccount(saved)
        _uiState.update {
            it.copy(
                xiaomiLoggedIn = true,
                xiaomiAccountLabel = saved.maskedUserId,
                savedXiaomiAccount = saved,
                applyStatusText = "Verifying with Xiaomi..."
            )
        }
        logApply("Saved Xiaomi session (${saved.maskedUserId}) • Verifying...", TerminalLevel.CYAN)
        recordHistory("OPERATION", "Xiaomi Login", "Account ${saved.maskedUserId} ($source)", true)
        showToast("Xiaomi session saved (${saved.maskedUserId}) — verifying...")
        checkXiaomiApplyEligibility()
    }

    fun logoutXiaomi() {
        stopAutoApplyPermission()
        xiaomiServiceToken = null
        prefs.unlockCountdownTargetMillis = 0L
        prefs.unlockCountdownMessage = ""
        secureStore.clearAccount()
        _uiState.update {
            it.copy(
                xiaomiLoggedIn = false,
                xiaomiAccountLabel = null,
                savedXiaomiAccount = null,
                unlockServerStatus = null,
                unlockCountdownTargetMillis = 0L,
                applyStatusText = "Login required"
            )
        }
        logApply("Logged out & cleared encrypted session", TerminalLevel.WARNING)
        recordHistory("OPERATION", "Xiaomi Logout", "Cleared Keystore session", true)
        showToast("Logged out")
    }

    fun setApplyAutoMidnight(autoMidnight: Boolean) {
        _uiState.update { it.copy(applyAutoMidnight = autoMidnight) }
    }

    fun checkXiaomiApplyEligibility() {
        val token = xiaomiServiceToken
        if (token.isNullOrBlank()) {
            _uiState.update { it.copy(applyStatusText = "Login required") }
            showToast("Login to Xiaomi account first")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(applyStatusText = "Checking...") }
            val outcome = XiaomiUnlockApplyClient.checkEligibility(token, xiaomiDeviceId)
            handleApplyOutcome(outcome)
        }
    }

    fun startAutoApplyPermission() {
        val token = xiaomiServiceToken
        if (token.isNullOrBlank()) {
            showToast("Login to Xiaomi account first")
            logApply("Login required", TerminalLevel.WARNING)
            return
        }
        if (_uiState.value.applyRunning) return

        applyJob = viewModelScope.launch {
            _uiState.update { it.copy(applyRunning = true, applyStatusText = "Syncing clock...") }
            val offsetRes = XiaomiClockClient.fetchServerOffsetMillis()
            val offset = offsetRes.getOrElse {
                _uiState.value.serverOffsetMillis ?: 0L
            }
            if (offsetRes.isSuccess) {
                _uiState.update { it.copy(serverOffsetMillis = offset, nowMillis = System.currentTimeMillis()) }
                logApply("GMT+8 synced", TerminalLevel.CYAN)
            }

            if (_uiState.value.applyAutoMidnight) {
                val bjTz = TimeZone.getTimeZone("GMT+08:00")
                val targetCal = Calendar.getInstance(bjTz).apply {
                    timeInMillis = System.currentTimeMillis() + offset
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val fireAt = targetCal.timeInMillis - 400L
                logApply("Auto armed for 00:00 GMT+8", TerminalLevel.AMBER)
                while (true) {
                    val nowSynced = System.currentTimeMillis() + offset
                    val remMs = fireAt - nowSynced
                    if (remMs <= 0L) break
                    val sec = remMs / 1000L
                    _uiState.update {
                        it.copy(
                            nowMillis = System.currentTimeMillis(),
                            applyStatusText = String.format("Auto %02d:%02d:%02d", sec / 3600L, (sec % 3600L) / 60L, sec % 60L)
                        )
                    }
                    delay(minOf(remMs, 500L))
                }
            }

            val maxAttempts = if (_uiState.value.applyAutoMidnight) 6 else 3
            for (attempt in 1..maxAttempts) {
                _uiState.update { it.copy(applyStatusText = "Applying ($attempt/$maxAttempts)...") }
                logApply("Sending apply ($attempt/$maxAttempts)...", TerminalLevel.CYAN)
                val outcome = XiaomiUnlockApplyClient.applyOnce(token, xiaomiDeviceId)
                handleApplyOutcome(outcome)
                when (outcome) {
                    is XiaomiApplyOutcome.Approved,
                    is XiaomiApplyOutcome.Blocked,
                    is XiaomiApplyOutcome.AuthExpired -> break
                    is XiaomiApplyOutcome.QuotaReached -> {
                        if (attempt < maxAttempts) delay(900L)
                    }
                    is XiaomiApplyOutcome.Failed,
                    is XiaomiApplyOutcome.Eligible -> {
                        if (attempt < maxAttempts) delay(700L)
                    }
                }
            }
            _uiState.update { it.copy(applyRunning = false) }
        }
    }

    fun stopAutoApplyPermission() {
        applyJob?.cancel()
        applyJob = null
        _uiState.update {
            it.copy(
                applyRunning = false,
                applyStatusText = if (it.xiaomiLoggedIn) "Stopped" else "Login required"
            )
        }
    }

    private fun handleApplyOutcome(outcome: XiaomiApplyOutcome) {
        when (outcome) {
            is XiaomiApplyOutcome.Approved -> {
                logApply(outcome.message, TerminalLevel.SUCCESS)
                secureStore.updateAccountStatus(outcome.message, verifiedNow = true)
                _uiState.update {
                    it.copy(applyStatusText = outcome.message, savedXiaomiAccount = secureStore.loadAccount())
                }
                showToast(outcome.message)
            }
            is XiaomiApplyOutcome.Eligible -> {
                logApply(outcome.message, TerminalLevel.CYAN)
                secureStore.updateAccountStatus(outcome.message, verifiedNow = true)
                _uiState.update {
                    it.copy(applyStatusText = outcome.message, savedXiaomiAccount = secureStore.loadAccount())
                }
            }
            is XiaomiApplyOutcome.QuotaReached -> {
                logApply(outcome.message, TerminalLevel.AMBER)
                secureStore.updateAccountStatus(outcome.message, verifiedNow = true)
                _uiState.update {
                    it.copy(applyStatusText = outcome.message, savedXiaomiAccount = secureStore.loadAccount())
                }
            }
            is XiaomiApplyOutcome.Blocked -> {
                logApply(outcome.message, TerminalLevel.ERROR)
                secureStore.updateAccountStatus(outcome.message, verifiedNow = true)
                _uiState.update {
                    it.copy(applyStatusText = outcome.message, savedXiaomiAccount = secureStore.loadAccount())
                }
            }
            is XiaomiApplyOutcome.AuthExpired -> {
                xiaomiServiceToken = null
                secureStore.clearAccount()
                logApply(outcome.message, TerminalLevel.ERROR)
                _uiState.update {
                    it.copy(
                        xiaomiLoggedIn = false,
                        xiaomiAccountLabel = null,
                        savedXiaomiAccount = null,
                        applyStatusText = outcome.message
                    )
                }
                showToast(outcome.message)
            }
            is XiaomiApplyOutcome.Failed -> {
                logApply(outcome.message, TerminalLevel.ERROR)
                secureStore.updateAccountStatus(outcome.message, verifiedNow = false)
                _uiState.update {
                    it.copy(applyStatusText = outcome.message, savedXiaomiAccount = secureStore.loadAccount())
                }
            }
        }
    }

    // ---------------------------------------------------------
    // ADB & Fastboot Custom Command Console (Auto-detects mode)
    // ---------------------------------------------------------
    fun clearAdbFastbootLog() {
        _uiState.update { it.copy(adbFastbootLog = emptyList()) }
    }

    fun selectBootPartition(partition: String) {
        _uiState.update { it.copy(selectedBootPartition = partition.trim()) }
    }

    fun loadRootBootImage(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Inspecting image...") }
            val tmp = File(getApplication<Application>().cacheDir, "root_boot_tmp.img")
            val copyRes = FirmwareArchiveReader.copyUriToTempFile(getApplication(), uri, tmp)
            copyRes.onSuccess { info ->
                val inspection = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    BootImageInspector.inspect(tmp, info.fileName)
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        progressLabel = "",
                        bootInspection = inspection,
                        selectedBootPartition = inspection.suggestedPartition
                    )
                }
                logAdbFastboot("Image: ${inspection.fileName} (${FirmwareArchiveReader.formatBytes(inspection.sizeBytes)})", TerminalLevel.CYAN)
                logAdbFastboot(
                    inspection.summary,
                    if (inspection.isValidBootImage || inspection.isVbmeta) TerminalLevel.SUCCESS else TerminalLevel.WARNING
                )
                logAdbFastboot("SHA-256: ${inspection.sha256.take(24)}...", TerminalLevel.DEFAULT)
                showToast("Suggested partition: ${inspection.suggestedPartition}")
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, progressLabel = "") }
                logAdbFastboot("Failed to load image: ${err.message}", TerminalLevel.ERROR)
                showToast("Image load failed: ${err.message}")
            }
        }
    }

    fun checkActiveSlot() {
        val fb = _uiState.value.usbDevices.firstOrNull { it.hasFastbootInterface }
        val adb = _uiState.value.usbDevices.firstOrNull { it.hasAdbInterface }
        val target = fb ?: adb
        if (target == null) {
            showToast("Connect phone via USB OTG first")
            logAdbFastboot("< waiting for USB OTG device >", TerminalLevel.WARNING)
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { checkActiveSlot() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            if (target.hasFastbootInterface) {
                logAdbFastboot("$ fastboot getvar current-slot", TerminalLevel.AMBER)
                when (val res = fastbootManager.sendCommand(target, "getvar:current-slot")) {
                    is FastbootResult.Success -> {
                        val slot = extractVarValue("current-slot", res)?.trim()?.trimStart('_') ?: "unknown"
                        _uiState.update { it.copy(activeSlot = slot) }
                        logAdbFastboot("current-slot: $slot", TerminalLevel.SUCCESS)
                        showToast("Active slot: $slot")
                    }
                    is FastbootResult.Failure -> {
                        logAdbFastboot("FAILED (${res.message})", TerminalLevel.ERROR)
                        showToast("Slot check failed: ${res.message}")
                    }
                }
            } else {
                logAdbFastboot("$ adb shell getprop ro.boot.slot_suffix", TerminalLevel.AMBER)
                when (val res = miAssistant.connectAndRun(
                    summary = target,
                    service = "shell:getprop ro.boot.slot_suffix",
                    onStatus = { status -> showToast(status); logAdbFastboot(status, TerminalLevel.CYAN) }
                )) {
                    is MiAssistantResult.Success -> {
                        val slot = res.output.trim().trimStart('_').ifBlank { "non-A/B" }
                        _uiState.update { it.copy(activeSlot = slot) }
                        logAdbFastboot("slot_suffix: $slot", TerminalLevel.SUCCESS)
                        showToast("Active slot: $slot")
                    }
                    is MiAssistantResult.Failure -> {
                        logAdbFastboot("FAILED: ${res.message}", TerminalLevel.ERROR)
                        showToast("FAILED: ${res.message}")
                    }
                }
            }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun flashRootBootImage() {
        val target = findTargetDevice(forAdb = false)
        val partition = _uiState.value.selectedBootPartition.trim()
        val tmp = File(getApplication<Application>().cacheDir, "root_boot_tmp.img")
        if (target == null) {
            logAdbFastboot("< waiting for Fastboot device > Tap 'Reboot Fastboot' if in ADB mode.", TerminalLevel.WARNING)
            showToast("Phone must be in Fastboot mode to flash")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { flashRootBootImage() }
            fastbootManager.requestPermission(target)
            return
        }
        if (partition.isEmpty() || !tmp.exists() || tmp.length() == 0L) {
            logAdbFastboot("Pick a boot/init_boot .img file first.", TerminalLevel.WARNING)
            showToast("Select a patched .img file first")
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Flashing $partition") }
            logAdbFastboot("$ fastboot flash $partition ${tmp.name} (${FirmwareArchiveReader.formatBytes(tmp.length())})", TerminalLevel.AMBER)
            val res = fastbootManager.downloadAndRun(target, tmp, "flash:$partition") { sent, total ->
                _uiState.update { it.copy(progressFraction = sent.toFloat() / total.toFloat()) }
            }
            when (res) {
                is FastbootResult.Success -> {
                    res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                    logAdbFastboot("OKAY [ flashed $partition ] -> You can reboot system now!", TerminalLevel.SUCCESS)
                    showToast("Flashed $partition successfully!")
                }
                is FastbootResult.Failure -> {
                    res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                    logAdbFastboot("FAILED (${res.message})", TerminalLevel.ERROR)
                    showToast("Flash failed: ${res.message}")
                }
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    /**
     * Real temporary root via standard Fastboot RAM boot ('fastboot boot <patched.img>').
     * Never flashes permanently — rebooting restores the phone's stock boot image.
     */
    fun tempBootPatchedImage(uri: Uri) {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logAdbFastboot("< waiting for Fastboot device > Connect target phone in Bootloader mode.", TerminalLevel.WARNING)
            showToast("Connect phone in Fastboot mode first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { tempBootPatchedImage(uri) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Loading image...") }
            val app = getApplication<Application>()
            val tmp = File(app.cacheDir, "temp_boot_tmp.img")
            val copied = runCatching {
                app.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Cannot open selected image.")
            }
            if (copied.isFailure || !tmp.exists() || tmp.length() == 0L) {
                logAdbFastboot("Failed to read image: ${copied.exceptionOrNull()?.localizedMessage}", TerminalLevel.ERROR)
                showToast("Could not read selected .img file")
                _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
                return@launch
            }
            logAdbFastboot("$ fastboot boot ${tmp.name} (${FirmwareArchiveReader.formatBytes(tmp.length())})", TerminalLevel.AMBER)
            val res = fastbootManager.downloadAndRun(target, tmp, "boot") { sent, total ->
                _uiState.update { it.copy(progressFraction = sent.toFloat() / total.toFloat(), progressLabel = "Temp booting...") }
            }
            when (res) {
                is FastbootResult.Success -> {
                    res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                    logAdbFastboot("OKAY [ temp boot sent ] Phone is booting into RAM image!", TerminalLevel.SUCCESS)
                    showToast("Temp boot sent! Phone will boot with temporary root.")
                }
                is FastbootResult.Failure -> {
                    res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                    logAdbFastboot("FAILED (${res.message})", TerminalLevel.ERROR)
                    showToast("Temp boot failed: ${res.message}")
                }
            }
            runCatching { tmp.delete() }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    fun runCustomFastbootCommand(rawInput: String) {
        val raw = rawInput.trim()
        if (raw.isEmpty()) {
            showToast("Enter an ADB or Fastboot command first")
            return
        }
        _uiState.update {
            val updated = (listOf(raw) + it.commandHistory.filterNot { h -> h == raw }).take(12)
            it.copy(commandHistory = updated)
        }
        val fb = _uiState.value.usbDevices.firstOrNull { it.hasFastbootInterface }
        val adb = _uiState.value.usbDevices.firstOrNull { it.hasAdbInterface }
        val target = fb ?: adb
        if (target == null) {
            logAdbFastboot("< waiting for USB OTG device (ADB or Fastboot) >", TerminalLevel.WARNING)
            showToast("Connect phone via USB OTG (ADB or Fastboot)")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { runCustomFastbootCommand(rawInput) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            if (target.hasFastbootInterface) {
                val cleaned = normalizeFastbootCommand(raw)
                logAdbFastboot("$ fastboot $cleaned", TerminalLevel.AMBER)
                when (val res = fastbootManager.sendCommand(target, cleaned)) {
                    is FastbootResult.Success -> {
                        res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                        logAdbFastboot("OKAY [ ${res.response.ifBlank { "done" }} ]", TerminalLevel.SUCCESS)
                    }
                    is FastbootResult.Failure -> {
                        res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                        logAdbFastboot("FAILED (${res.message})", TerminalLevel.ERROR)
                    }
                }
            } else {
                val svc = normalizeAdbService(raw)
                logAdbFastboot("$ adb $raw", TerminalLevel.AMBER)
                when (val res = miAssistant.connectAndRun(
                    summary = target,
                    service = svc,
                    onStatus = { status ->
                        logAdbFastboot(status, TerminalLevel.CYAN)
                        showToast(status)
                    }
                )) {
                    is MiAssistantResult.Success -> {
                        res.output.lines().forEach { line ->
                            if (line.isNotBlank()) logAdbFastboot(line, TerminalLevel.SUCCESS)
                        }
                    }
                    is MiAssistantResult.Failure -> {
                        logAdbFastboot("FAILED: ${res.message}", TerminalLevel.ERROR)
                        showToast("FAILED: ${res.message}")
                    }
                }
            }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    private fun normalizeAdbService(raw: String): String {
        val trimmed = raw.trim().removePrefix("$").trim().removePrefix("adb").trim()
        val lower = trimmed.lowercase()
        return when {
            lower == "reboot" -> "reboot:"
            lower == "reboot bootloader" || lower == "reboot-bootloader" -> "reboot:bootloader"
            lower == "reboot recovery" || lower == "reboot-recovery" -> "reboot:recovery"
            lower == "reboot fastboot" || lower == "reboot-fastboot" -> "reboot:fastboot"
            lower.startsWith("shell ") -> "shell:${trimmed.substring(6).trim()}"
            lower.startsWith("shell:") -> trimmed
            lower == "getinfo:" || lower == "getinfo" -> "getinfo:"
            lower.startsWith("getprop ") -> "shell:$trimmed"
            else -> "shell:$trimmed"
        }
    }

    private fun normalizeFastbootCommand(raw: String): String {
        val trimmed = raw.trim().removePrefix("$").trim()
            .removePrefix("fastboot.exe").trim()
            .removePrefix("fastboot").trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        return when {
            lower == "reboot bootloader" -> "reboot-bootloader"
            lower == "reboot recovery" -> "reboot-recovery"
            lower == "reboot fastboot" -> "reboot-fastboot"
            lower.startsWith("getvar ") -> "getvar:${trimmed.substring(7).trim()}"
            lower.startsWith("erase ") -> "erase:${trimmed.substring(6).trim()}"
            lower.startsWith("set_active ") -> "set_active:${trimmed.substring(11).trim()}"
            else -> trimmed
        }
    }

    // ---------------------------------------------------------
    // Device Information: Real Fastboot getvar:all OR ADB getprop
    // ---------------------------------------------------------
    fun readAllDeviceVars() {
        val fb = _uiState.value.usbDevices.firstOrNull { it.hasFastbootInterface }
        val adb = _uiState.value.usbDevices.firstOrNull { it.hasAdbInterface }
        val target = fb ?: adb
        if (target == null) {
            logDeviceInfo("< waiting for USB OTG device (ADB or Fastboot) >", TerminalLevel.WARNING)
            showToast("Connect phone via USB OTG first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { readAllDeviceVars() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            if (target.hasFastbootInterface) {
                logDeviceInfo("$ fastboot getvar all", TerminalLevel.AMBER)
                when (val res = fastbootManager.sendCommand(target, "getvar:all")) {
                    is FastbootResult.Success -> {
                        res.infoLines.forEach { logDeviceInfo("(bootloader) $it", TerminalLevel.CYAN) }
                        if (res.response.isNotBlank()) logDeviceInfo("OKAY [ ${res.response} ]", TerminalLevel.SUCCESS)
                        showToast("Loaded ${res.infoLines.size} bootloader variables")
                    }
                    is FastbootResult.Failure -> {
                        logDeviceInfo("FAILED (${res.message})", TerminalLevel.ERROR)
                        showToast("getvar:all failed: ${res.message}")
                    }
                }
            } else {
                logDeviceInfo("$ adb shell getprop (target info)", TerminalLevel.AMBER)
                val propCmd = "shell:echo brand=\$(getprop ro.product.brand); echo model=\$(getprop ro.product.model); echo codename=\$(getprop ro.product.device); echo android=\$(getprop ro.build.version.release); echo hyperos=\$(getprop ro.mi.os.version.name); echo miui=\$(getprop ro.miui.ui.version.name); echo flash_locked=\$(getprop ro.boot.flash.locked); echo vbmeta=\$(getprop ro.boot.vbmeta.device_state); echo serial=\$(getprop ro.serialno)"
                when (val res = miAssistant.connectAndRun(
                    summary = target,
                    service = propCmd,
                    onStatus = { status ->
                        logDeviceInfo(status, TerminalLevel.CYAN)
                        showToast(status)
                    }
                )) {
                    is MiAssistantResult.Success -> {
                        res.output.lines().forEach { line ->
                            if (line.isNotBlank()) {
                                logDeviceInfo(line, TerminalLevel.CYAN)
                                if (line.startsWith("codename=")) {
                                    val code = line.removePrefix("codename=").trim()
                                    if (code.isNotBlank()) {
                                        _uiState.update { it.copy(unlockCodename = code) }
                                    }
                                }
                                if (line.startsWith("flash_locked=")) {
                                    val locked = line.removePrefix("flash_locked=").trim()
                                    if (locked == "0") _uiState.update { it.copy(unlockState = "yes") }
                                    else if (locked == "1") _uiState.update { it.copy(unlockState = "no") }
                                }
                            }
                        }
                        showToast("Target phone info loaded via ADB")
                    }
                    is MiAssistantResult.Failure -> {
                        logDeviceInfo("FAILED: ${res.message}", TerminalLevel.ERROR)
                        showToast("FAILED: ${res.message}")
                    }
                }
            }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    // ---------------------------------------------------------
    // Quick Tools on Home Dashboard
    // ---------------------------------------------------------
    fun runQuickAction(action: String) {
        val fb = _uiState.value.usbDevices.firstOrNull { it.hasFastbootInterface }
        val adb = _uiState.value.usbDevices.firstOrNull { it.hasAdbInterface }
        val target = fb ?: adb
        if (target == null) {
            _uiState.update { it.copy(toastMessage = "Connect a Xiaomi phone via USB OTG first") }
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { runQuickAction(action) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val resultMsg = if (target.hasFastbootInterface) {
                val cmd = when (action) {
                    "reboot" -> "reboot"
                    "recovery" -> "reboot-recovery"
                    "fastboot" -> "reboot-bootloader"
                    "fastbootd" -> "reboot-fastboot"
                    "clean" -> "erase:userdata"
                    else -> "reboot"
                }
                when (val r = fastbootManager.sendCommand(target, cmd)) {
                    is FastbootResult.Success -> "OKAY: $cmd"
                    is FastbootResult.Failure -> "FAILED: ${r.message}"
                }
            } else {
                val svc = when (action) {
                    "reboot" -> "reboot:"
                    "recovery" -> "reboot-recovery:"
                    "fastboot" -> "reboot-bootloader:"
                    "fastbootd" -> "reboot-fastboot:"
                    "clean" -> "format-data:"
                    else -> "reboot:"
                }
                when (val r = miAssistant.connectAndRun(
                    summary = target,
                    service = svc,
                    onStatus = { status -> showToast(status) }
                )) {
                    is MiAssistantResult.Success -> {
                        if (action == "clean" && r.usedAdbAuth) {
                            "Switch to Fastboot or Mi Assistant Recovery to wipe data"
                        } else {
                            r.output.take(80).ifBlank { "OK: $svc" }
                        }
                    }
                    is MiAssistantResult.Failure -> "FAILED: ${r.message}"
                }
            }
            _uiState.update { it.copy(isBusy = false, toastMessage = resultMsg) }
        }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    // ---------------------------------------------------------
    // Option 6: Separate No-TWRP ROM & Boot Dumper
    // ---------------------------------------------------------
    private val safePartitionRegex = Regex("""^[a-zA-Z0-9_-]{1,40}$""")
    private val bootCriticalNames = setOf(
        "boot", "boot_a", "boot_b",
        "init_boot", "init_boot_a", "init_boot_b",
        "vendor_boot", "vendor_boot_a", "vendor_boot_b",
        "recovery", "recovery_a", "recovery_b",
        "vbmeta", "vbmeta_a", "vbmeta_b",
        "dtbo", "dtbo_a", "dtbo_b"
    )

    fun scanDumperDevice() {
        val fb = _uiState.value.usbDevices.firstOrNull { it.hasFastbootInterface }
        val adb = _uiState.value.usbDevices.firstOrNull { it.hasAdbInterface }
        val target = fb ?: adb
        if (target == null) {
            logDumper("No USB OTG device found. Connect phone in ADB or Fastboot mode.", TerminalLevel.WARNING)
            showToast("Connect phone via USB OTG first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { scanDumperDevice() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Scanning partitions...") }
            if (target.hasFastbootInterface) {
                logDumper("$ fastboot getvar all (scanning partitions...)", TerminalLevel.AMBER)
                when (val res = fastbootManager.sendCommand(target, "getvar:all")) {
                    is FastbootResult.Success -> {
                        var codename: String? = null
                        val parsed = mutableListOf<DevicePartitionInfo>()
                        res.infoLines.forEach { rawLine ->
                            val clean = rawLine.trim()
                            if (clean.startsWith("product:", ignoreCase = true)) {
                                codename = clean.substringAfter(":").trim().ifBlank { null }
                            } else if (clean.startsWith("partition-size:", ignoreCase = true)) {
                                val after = clean.substringAfter(":")
                                val pName = after.substringBefore(":").trim()
                                val hexSize = after.substringAfter(":", "").trim().removePrefix("0x").removePrefix("0X")
                                val bytes = hexSize.toLongOrNull(16)
                                if (pName.matches(safePartitionRegex)) {
                                    parsed.add(
                                        DevicePartitionInfo(
                                            name = pName,
                                            sizeLabel = bytes?.let { FirmwareArchiveReader.formatBytes(it) } ?: "0x$hexSize",
                                            blockPath = "fastboot:$pName",
                                            isBootCritical = pName.lowercase() in bootCriticalNames
                                        )
                                    )
                                }
                            }
                        }
                        val sorted = parsed.sortedWith(compareByDescending<DevicePartitionInfo> { it.isBootCritical }.thenBy { it.name })
                        _uiState.update {
                            it.copy(
                                dumperCodename = codename ?: it.dumperCodename,
                                dumperRootDetected = false,
                                dumperPartitions = sorted
                            )
                        }
                        logDumper(
                            "Fastboot scan OK: ${codename ?: "device"} • ${sorted.size} partitions listed.",
                            TerminalLevel.SUCCESS
                        )
                        logDumper(
                            "NOTE: Stock Fastboot cannot read back raw boot.img directly. Use ADB+Root dump OR Stock ROM Extractor.",
                            TerminalLevel.AMBER
                        )
                        showToast("Found ${sorted.size} Fastboot partitions")
                    }
                    is FastbootResult.Failure -> {
                        logDumper("FAILED: ${res.message}", TerminalLevel.ERROR)
                        showToast("Fastboot scan failed: ${res.message}")
                    }
                }
            } else {
                logDumper("$ adb shell checking codename, root (su) & partitions...", TerminalLevel.AMBER)
                val probeCmd = "shell:echo CODENAME=\$(getprop ro.product.device); echo ROOT=\$(su -c id 2>/dev/null || echo NO); ls -l /dev/block/by-name 2>/dev/null || ls -l /dev/block/bootdevice/by-name 2>/dev/null"
                when (val res = miAssistant.connectAndRun(
                    summary = target,
                    service = probeCmd,
                    onStatus = { status -> logDumper(status, TerminalLevel.CYAN) }
                )) {
                    is MiAssistantResult.Success -> {
                        var codename: String? = null
                        var hasRoot = false
                        val parsed = mutableListOf<DevicePartitionInfo>()
                        res.output.lineSequence().forEach { rawLine ->
                            val line = rawLine.trim()
                            when {
                                line.startsWith("CODENAME=") -> codename = line.removePrefix("CODENAME=").trim().ifBlank { null }
                                line.startsWith("ROOT=") -> hasRoot = line.contains("uid=0")
                                line.contains(" -> ") -> {
                                    val left = line.substringBefore(" -> ").trim()
                                    val partName = left.substringAfterLast(' ').trim()
                                    val targetBlock = line.substringAfter(" -> ").trim()
                                    if (partName.matches(safePartitionRegex) && parsed.none { it.name == partName }) {
                                        parsed.add(
                                            DevicePartitionInfo(
                                                name = partName,
                                                sizeLabel = targetBlock.substringAfterLast('/'),
                                                blockPath = targetBlock,
                                                isBootCritical = partName.lowercase() in bootCriticalNames
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        val sorted = parsed.sortedWith(compareByDescending<DevicePartitionInfo> { it.isBootCritical }.thenBy { it.name })
                        _uiState.update {
                            it.copy(
                                dumperCodename = codename ?: it.dumperCodename,
                                dumperRootDetected = hasRoot,
                                dumperPartitions = sorted
                            )
                        }
                        logDumper(
                            "ADB scan OK: ${codename ?: "device"} • Root=${if (hasRoot) "YES (su)" else "NO"} • ${sorted.size} partitions",
                            if (hasRoot) TerminalLevel.SUCCESS else TerminalLevel.CYAN
                        )
                        if (!hasRoot) {
                            logDumper("Unrooted ADB: you can dump partition map, getprop & package list; raw boot.img needs root or stock ROM.", TerminalLevel.AMBER)
                        }
                        showToast("ADB scan: ${sorted.size} partitions (Root: ${if (hasRoot) "Yes" else "No"})")
                    }
                    is MiAssistantResult.Failure -> {
                        logDumper("FAILED: ${res.message}", TerminalLevel.ERROR)
                        showToast("ADB scan failed: ${res.message}")
                    }
                }
            }
            _uiState.update { it.copy(isBusy = false, progressLabel = "") }
        }
    }

    fun dumpPartitionViaAdb(partitionName: String) {
        val cleanName = partitionName.trim()
        if (!cleanName.matches(safePartitionRegex)) {
            logDumper("Invalid partition name rejected: $cleanName", TerminalLevel.ERROR)
            return
        }
        val adb = _uiState.value.usbDevices.firstOrNull { it.hasAdbInterface }
        if (adb == null) {
            logDumper("Raw partition dump requires ADB mode with root (su). Stock Fastboot does not support readback.", TerminalLevel.WARNING)
            showToast("Switch phone to ADB mode (with root) to dump $cleanName.img")
            return
        }
        if (!adb.hasPermission) {
            pendingUsbAction = { dumpPartitionViaAdb(cleanName) }
            fastbootManager.requestPermission(adb)
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, progressFraction = null, progressLabel = "Checking root for $cleanName...")
            }
            val rootCheck = miAssistant.connectAndRun(
                summary = adb,
                service = "shell:su -c 'id' 2>&1"
            )
            val isRooted = rootCheck is MiAssistantResult.Success && rootCheck.output.contains("uid=0")
            if (!isRooted) {
                logDumper("Root (su) required on target phone to dump raw '$cleanName.img' without TWRP.", TerminalLevel.ERROR)
                logDumper("Tip: Tap 'Dump Info' (no root needed) or extract '$cleanName.img' from your stock ROM.", TerminalLevel.AMBER)
                showToast("Root (su) required to dump $cleanName.img")
                _uiState.update { it.copy(dumperRootDetected = false, isBusy = false, progressLabel = "") }
                return@launch
            }

            _uiState.update { it.copy(dumperRootDetected = true, progressLabel = "Dumping $cleanName.img...") }
            val codenamePrefix = _uiState.value.dumperCodename?.takeIf { it.matches(safePartitionRegex) }?.let { "${it}_" }.orEmpty()
            val outName = "${codenamePrefix}${cleanName}.img"
            logDumper("$ adb exec su -c 'cat /dev/block/by-name/$cleanName' -> Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/$outName", TerminalLevel.AMBER)

            var lastBytes = 0L
            val dumpRes = FirmwareArchiveReader.saveStreamToDownloads(
                context = getApplication(),
                displayName = outName
            ) { out ->
                val inner = miAssistant.pullCommandToStream(
                    summary = adb,
                    service = "exec:su -c 'if [ -e /dev/block/by-name/$cleanName ]; then cat /dev/block/by-name/$cleanName; else cat /dev/block/bootdevice/by-name/$cleanName; fi'",
                    out = out,
                    onStatus = { status -> logDumper(status, TerminalLevel.CYAN) },
                    onProgress = { bytes ->
                        if (bytes - lastBytes >= 4L * 1024L * 1024L) {
                            lastBytes = bytes
                            _uiState.update {
                                it.copy(progressLabel = "Dumping $outName (${FirmwareArchiveReader.formatBytes(bytes)})")
                            }
                        }
                    }
                )
                inner.getOrThrow()
            }

            dumpRes.onSuccess { (savedPath, bytes) ->
                if (bytes == 0L) {
                    logDumper("Dump produced 0 bytes for $cleanName. Verify partition exists on this device.", TerminalLevel.ERROR)
                    showToast("Empty dump (0 bytes) for $cleanName")
                } else {
                    logDumper("OK: Saved $savedPath (${FirmwareArchiveReader.formatBytes(bytes)})", TerminalLevel.SUCCESS)
                    showToast("Saved $outName (${FirmwareArchiveReader.formatBytes(bytes)})")
                }
            }.onFailure { err ->
                logDumper("Dump failed: ${err.message}", TerminalLevel.ERROR)
                showToast("Dump failed: ${err.message}")
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    fun dumpDeviceInfoToDownloads() {
        val fb = _uiState.value.usbDevices.firstOrNull { it.hasFastbootInterface }
        val adb = _uiState.value.usbDevices.firstOrNull { it.hasAdbInterface }
        val target = fb ?: adb
        if (target == null) {
            logDumper("Connect target phone via USB OTG first.", TerminalLevel.WARNING)
            showToast("Connect phone via USB OTG first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { dumpDeviceInfoToDownloads() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Dumping firmware info...") }
            val reportText: String?
            val modeName: String
            if (target.hasFastbootInterface) {
                modeName = "fastboot"
                logDumper("Reading fastboot getvar:all for backup report...", TerminalLevel.CYAN)
                reportText = when (val res = fastbootManager.sendCommand(target, "getvar:all")) {
                    is FastbootResult.Success -> buildString {
                        appendLine("# ROOTX BD Fastboot Firmware & Partition Report")
                        res.infoLines.forEach { appendLine(it) }
                        if (res.response.isNotBlank()) appendLine("status: ${res.response}")
                    }
                    is FastbootResult.Failure -> {
                        logDumper("FAILED: ${res.message}", TerminalLevel.ERROR)
                        null
                    }
                }
            } else {
                modeName = "adb"
                logDumper("Reading ADB getprop, partition map & system packages (no root needed)...", TerminalLevel.CYAN)
                val cmd = "shell:echo '=== DEVICE PROPS ==='; getprop; echo '=== PARTITIONS ==='; ls -l /dev/block/by-name 2>/dev/null || ls -l /dev/block/bootdevice/by-name 2>/dev/null; echo '=== SYSTEM PACKAGES ==='; pm list packages -s 2>/dev/null"
                reportText = when (val res = miAssistant.connectAndRun(summary = target, service = cmd)) {
                    is MiAssistantResult.Success -> "# ROOTX BD ADB Firmware Report\n${res.output}\n"
                    is MiAssistantResult.Failure -> {
                        logDumper("FAILED: ${res.message}", TerminalLevel.ERROR)
                        null
                    }
                }
            }

            if (!reportText.isNullOrBlank()) {
                val safeCode = _uiState.value.dumperCodename?.takeIf { it.matches(safePartitionRegex) } ?: "device"
                val fileName = "${safeCode}_${modeName}_dump_info.txt"
                FirmwareArchiveReader.saveTextToDownloads(getApplication(), fileName, reportText)
                    .onSuccess { path ->
                        logDumper("Saved report -> $path (${FirmwareArchiveReader.formatBytes(reportText.toByteArray().size.toLong())})", TerminalLevel.SUCCESS)
                        showToast("Saved $fileName to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/")
                    }
                    .onFailure { err ->
                        logDumper("Save failed: ${err.message}", TerminalLevel.ERROR)
                        showToast("Save failed: ${err.message}")
                    }
            }
            _uiState.update { it.copy(isBusy = false, progressLabel = "") }
        }
    }

    // ---------------------------------------------------------
    // Boot Image Lab: Host Root Extraction, Diagnostics, APK & History
    // ---------------------------------------------------------
    fun updateHomeSearch(query: String) {
        _uiState.update { it.copy(homeSearchQuery = query) }
    }

    fun checkHostRoot(requestPermission: Boolean) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Checking root (su)...") }
            val status = HostRootManager.checkRootStatus(getApplication(), requestPermission)
            _uiState.update { it.copy(hostRootStatus = status, isBusy = false, progressLabel = "") }
            logDumper(status.detail, if (status.rootGranted) TerminalLevel.SUCCESS else TerminalLevel.AMBER)
            recordHistory("OPERATION", "Root Check", status.detail, status.rootGranted)
            showToast(if (status.rootGranted) "Root granted (${status.rootManagerName})" else status.detail)
            if (status.rootGranted && _uiState.value.hostPartitions.isEmpty()) {
                scanHostPartitions()
            }
        }
    }

    fun scanHostPartitions() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Scanning host partitions...") }
            val res = HostRootManager.listHostPartitions()
            res.onSuccess { list ->
                _uiState.update { it.copy(hostPartitions = list, isBusy = false, progressLabel = "") }
                logDumper("Host scan OK: ${list.size} partitions found.", TerminalLevel.SUCCESS)
                showToast("Found ${list.size} partitions on this phone")
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, progressLabel = "") }
                logDumper("Host scan failed: ${err.message}", TerminalLevel.ERROR)
                showToast(err.message ?: "Root required to scan partitions")
            }
        }
    }

    fun cancelHostDump() {
        cancelHostDumpFlag = true
        showToast("Cancelling backup...")
    }

    fun dumpHostPartitionToDownloads(part: HostPartitionInfo) {
        if (_uiState.value.isBusy) return
        cancelHostDumpFlag = false
        viewModelScope.launch {
            val outName = "${Build.DEVICE.ifBlank { "host" }}_${part.name}.img"
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Dumping $outName...") }
            logDumper("Dumping host '${part.name}' -> Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/$outName", TerminalLevel.CYAN)
            val tmpInspect = File(getApplication<Application>().cacheDir, "host_boot_inspect.img")
            val res = FirmwareArchiveReader.saveStreamToDownloads(
                context = getApplication(),
                displayName = outName
            ) { out ->
                val inner = HostRootManager.dumpHostPartitionToStream(
                    partition = part,
                    out = out,
                    isCancelled = { cancelHostDumpFlag },
                    onProgress = { bytes ->
                        val frac = if (part.sizeBytes > 0L) (bytes.toFloat() / part.sizeBytes.toFloat()).coerceIn(0f, 1f) else null
                        _uiState.update {
                            it.copy(
                                progressFraction = frac,
                                progressLabel = "Dumping $outName (${FirmwareArchiveReader.formatBytes(bytes)})"
                            )
                        }
                    }
                )
                inner.getOrThrow()
            }
            res.onSuccess { (savedPath, bytes) ->
                val sizeLabel = FirmwareArchiveReader.formatBytes(bytes)
                logDumper("Saved $savedPath ($sizeLabel)", TerminalLevel.SUCCESS)
                recordHistory("BACKUP", outName, "$savedPath ($sizeLabel)", true)
                showToast("Saved $outName ($sizeLabel)")
            }.onFailure { err ->
                logDumper("Backup failed: ${err.message}", TerminalLevel.ERROR)
                recordHistory("BACKUP", outName, err.message ?: "Failed", false)
                showToast(err.message ?: "Backup failed")
            }
            runCatching { tmpInspect.delete() }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    fun prepareHostPartitionSaveAs(part: HostPartitionInfo) {
        _uiState.update { it.copy(pendingHostSavePartition = part) }
    }

    fun cancelHostPartitionSaveAs() {
        _uiState.update { it.copy(pendingHostSavePartition = null) }
    }

    fun finishHostPartitionSaveAs(destUri: Uri) {
        val part = _uiState.value.pendingHostSavePartition ?: return
        _uiState.update { it.copy(pendingHostSavePartition = null) }
        if (_uiState.value.isBusy) return
        cancelHostDumpFlag = false
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Saving ${part.name}.img...") }
            val res = runCatching {
                getApplication<Application>().contentResolver.openOutputStream(destUri)?.use { out ->
                    HostRootManager.dumpHostPartitionToStream(
                        partition = part,
                        out = out,
                        isCancelled = { cancelHostDumpFlag },
                        onProgress = { bytes ->
                            val frac = if (part.sizeBytes > 0L) (bytes.toFloat() / part.sizeBytes.toFloat()).coerceIn(0f, 1f) else null
                            _uiState.update {
                                it.copy(
                                    progressFraction = frac,
                                    progressLabel = "Saving ${part.name}.img (${FirmwareArchiveReader.formatBytes(bytes)})"
                                )
                            }
                        }
                    ).getOrThrow()
                } ?: error("Cannot open selected folder/file.")
            }
            res.onSuccess { bytes ->
                val sizeLabel = FirmwareArchiveReader.formatBytes(bytes)
                logDumper("Saved ${part.name}.img ($sizeLabel) to chosen location", TerminalLevel.SUCCESS)
                recordHistory("BACKUP", "${part.name}.img", "Custom folder ($sizeLabel)", true)
                showToast("Saved ${part.name}.img ($sizeLabel)")
            }.onFailure { err ->
                logDumper("Save failed: ${err.message}", TerminalLevel.ERROR)
                recordHistory("BACKUP", "${part.name}.img", err.message ?: "Failed", false)
                showToast(err.message ?: "Save failed")
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    fun refreshDiagnostics() {
        val snap = DeviceDiagnostics.collectDiagnostics(getApplication())
        _uiState.update { it.copy(diagnostics = snap) }
        showToast("Diagnostics refreshed")
    }

    fun analyzeApk(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Analyzing APK...") }
            DeviceDiagnostics.analyzeApkUri(getApplication(), uri)
                .onSuccess { result ->
                    _uiState.update { it.copy(apkAnalysis = result, isBusy = false, progressLabel = "") }
                    recordHistory("OPERATION", "APK Analyzed", "${result.packageName} v${result.versionName}", true)
                    showToast("Analyzed ${result.appLabel}")
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isBusy = false, progressLabel = "") }
                    showToast("APK error: ${err.message}")
                }
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            val apps = DeviceDiagnostics.loadInstalledApps(getApplication())
            _uiState.update { it.copy(installedApps = apps) }
        }
    }

    fun recordHistory(category: String, title: String, detail: String, success: Boolean) {
        secureStore.appendHistory(category, title, detail, success)
        _uiState.update { it.copy(historyEntries = secureStore.loadHistory()) }
    }

    fun clearHistory(categoryFilter: String? = null) {
        secureStore.clearHistory(categoryFilter)
        _uiState.update { it.copy(historyEntries = secureStore.loadHistory()) }
        showToast("History cleared")
    }

    // ---------------------------------------------------------
    // Universal Bootloader Unlock (All Brands, separate from Xiaomi)
    // ---------------------------------------------------------
    fun readUniversalFastbootInfo() {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logUniversalUnlock("< waiting for any Fastboot device >", TerminalLevel.WARNING)
            showToast("Connect phone in Fastboot mode via USB OTG")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { readUniversalFastbootInfo() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Reading Fastboot info...") }
            val product = queryVarSilent(target, "getvar:product")
            val unlocked = queryVarSilent(target, "getvar:unlocked")
            val slot = queryVarSilent(target, "getvar:current-slot")
            logUniversalUnlock("product: ${product ?: "unknown"} | unlocked: ${unlocked ?: "unknown"} | slot: ${slot ?: "non-A/B"}", TerminalLevel.CYAN)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    progressLabel = "",
                    universalProduct = product ?: it.universalProduct,
                    universalUnlocked = unlocked ?: it.universalUnlocked,
                    universalSlot = slot ?: it.universalSlot
                )
            }
            if (product != null) showToast("Fastboot OK: $product")
        }
    }

    fun executeUniversalCommand(command: String) {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logUniversalUnlock("< waiting for Fastboot device >", TerminalLevel.WARNING)
            showToast("Connect phone in Fastboot mode via USB OTG")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { executeUniversalCommand(command) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Running $command...") }
            logUniversalUnlock("$ fastboot $command", TerminalLevel.AMBER)
            when (val res = fastbootManager.sendCommand(target, command)) {
                is FastbootResult.Success -> {
                    res.infoLines.forEach { logUniversalUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                    logUniversalUnlock("OKAY [ ${res.response.ifBlank { "done" }} ]", TerminalLevel.SUCCESS)
                    if (command.contains("get_unlock_data")) {
                        val joined = (res.infoLines + res.response).joinToString("") { it.trim() }
                        _uiState.update { it.copy(universalUnlockData = joined.ifBlank { null }) }
                    }
                    recordHistory("OPERATION", "Universal Fastboot", "$command -> OK", true)
                }
                is FastbootResult.Failure -> {
                    res.infoLines.forEach { logUniversalUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                    logUniversalUnlock("FAILED (${res.message})", TerminalLevel.ERROR)
                    recordHistory("OPERATION", "Universal Fastboot", "$command -> ${res.message}", false)
                }
            }
            _uiState.update { it.copy(isBusy = false, progressLabel = "") }
        }
    }

    fun executeUniversalSmartUnlock() {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logUniversalUnlock("< waiting for Fastboot device >", TerminalLevel.WARNING)
            showToast("Connect phone in Fastboot mode via USB OTG")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { executeUniversalSmartUnlock() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Unlocking bootloader...") }
            logUniversalUnlock("$ fastboot flashing unlock", TerminalLevel.AMBER)
            when (val first = fastbootManager.sendCommand(target, "flashing unlock")) {
                is FastbootResult.Success -> {
                    first.infoLines.forEach { logUniversalUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                    logUniversalUnlock("OKAY [ ${first.response.ifBlank { "unlocked" }} ]", TerminalLevel.SUCCESS)
                    recordHistory("OPERATION", "Universal Unlock", "OK via flashing unlock", true)
                    showToast("Unlock command accepted — confirm on phone screen!")
                }
                is FastbootResult.Failure -> {
                    first.infoLines.forEach { logUniversalUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                    val low = first.message.lowercase()
                    if (low.contains("unknown") || low.contains("invalid") || low.contains("not support")) {
                        logUniversalUnlock("Fallback -> $ fastboot oem unlock", TerminalLevel.AMBER)
                        when (val fb = fastbootManager.sendCommand(target, "oem unlock")) {
                            is FastbootResult.Success -> {
                                fb.infoLines.forEach { logUniversalUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                                logUniversalUnlock("OKAY [ ${fb.response.ifBlank { "unlocked" }} ]", TerminalLevel.SUCCESS)
                                recordHistory("OPERATION", "Universal Unlock", "OK via oem unlock", true)
                                showToast("Unlock command accepted — confirm on phone screen!")
                            }
                            is FastbootResult.Failure -> {
                                fb.infoLines.forEach { logUniversalUnlock("(bootloader) $it", TerminalLevel.CYAN) }
                                logUniversalUnlock("FAILED (${fb.message})", TerminalLevel.ERROR)
                                recordHistory("OPERATION", "Universal Unlock", fb.message, false)
                                showToast("Unlock failed: ${fb.message}")
                            }
                        }
                    } else {
                        logUniversalUnlock("FAILED (${first.message})", TerminalLevel.ERROR)
                        recordHistory("OPERATION", "Universal Unlock", first.message, false)
                        showToast("Unlock failed: ${first.message}")
                    }
                }
            }
            _uiState.update { it.copy(isBusy = false, progressLabel = "") }
        }
    }

    // ---------------------------------------------------------
    // Fastboot Fetch Backup (TWRP-less, where bootloader allows)
    // ---------------------------------------------------------
    fun fetchPartitionViaFastboot(partitionName: String) {
        val cleanName = partitionName.trim()
        if (!cleanName.matches(safePartitionRegex)) return
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logDumper("Connect device in Fastboot mode via USB OTG.", TerminalLevel.WARNING)
            showToast("Connect Fastboot device via OTG")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { fetchPartitionViaFastboot(cleanName) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            val outName = "${_uiState.value.dumperCodename ?: "fastboot"}_${cleanName}.img"
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Fetching $cleanName...") }
            logDumper("$ fastboot fetch $cleanName -> Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/$outName", TerminalLevel.AMBER)
            var shaHex = ""
            val res = FirmwareArchiveReader.saveStreamToDownloads(getApplication(), outName) { out ->
                val inner = fastbootManager.fetchPartition(target, cleanName, out) { done, total ->
                    _uiState.update {
                        it.copy(
                            progressFraction = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null,
                            progressLabel = "Fetching $cleanName (${FirmwareArchiveReader.formatBytes(done)})"
                        )
                    }
                }
                val (bytes, sha) = inner.getOrThrow()
                shaHex = sha
                bytes
            }
            res.onSuccess { (savedPath, bytes) ->
                val sizeLabel = FirmwareArchiveReader.formatBytes(bytes)
                logDumper("OK: $savedPath ($sizeLabel) SHA-256: ${shaHex.take(18)}...", TerminalLevel.SUCCESS)
                recordHistory("BACKUP", outName, "$sizeLabel • SHA256:${shaHex.take(12)}", true)
                showToast("Fetched $outName ($sizeLabel)")
            }.onFailure { err ->
                logDumper("Fetch unavailable: ${err.message}", TerminalLevel.ERROR)
                recordHistory("BACKUP", outName, err.message ?: "Fetch not supported", false)
                showToast(err.message ?: "Bootloader does not support fastboot fetch")
            }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    // ---------------------------------------------------------
    // MediaTek Scatter File Inspector & Diagnostics Report Export
    // ---------------------------------------------------------
    fun parseScatterUri(uri: Uri) {
        viewModelScope.launch {
            val fileName = FirmwareArchiveReader.resolveDisplayName(getApplication(), uri)
            DeviceDiagnostics.parseScatterFile(getApplication(), uri)
                .onSuccess { entries ->
                    _uiState.update { it.copy(scatterEntries = entries, scatterFileName = fileName) }
                    recordHistory("FIRMWARE", "Scatter Inspected", "$fileName (${entries.size} partitions)", true)
                    showToast("Parsed ${entries.size} partitions from $fileName")
                }
                .onFailure { err ->
                    showToast(err.message ?: "Invalid scatter file")
                }
        }
    }

    fun exportDiagnosticsReport() {
        viewModelScope.launch {
            val snap = DeviceDiagnostics.collectDiagnostics(getApplication())
            _uiState.update { it.copy(diagnostics = snap) }
            val root = _uiState.value.hostRootStatus
            val report = buildString {
                appendLine("=== ROOTX BD DIAGNOSTICS & SERVICE REPORT ===")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
                appendLine("Build: ${snap.buildNumber}")
                appendLine("Android: ${snap.chipset.androidVersion} | Patch: ${snap.chipset.securityPatch}")
                appendLine("Chipset: ${snap.chipset.vendor} ${snap.chipset.socModel} | Cores: ${snap.cpuCores}")
                appendLine("ABIs: ${snap.chipset.abis}")
                appendLine("Storage Free: ${FirmwareArchiveReader.formatBytes(snap.storageFreeBytes)} / ${FirmwareArchiveReader.formatBytes(snap.storageTotalBytes)}")
                appendLine("RAM Free: ${FirmwareArchiveReader.formatBytes(snap.ramFreeBytes)} / ${FirmwareArchiveReader.formatBytes(snap.ramTotalBytes)}")
                appendLine("Battery: ${snap.batteryPercent}% (${snap.batteryStatus}, ${snap.batteryHealth}, ${snap.batteryTempC}C, ${snap.batteryVoltageMv}mV)")
                appendLine("USB Host OTG: ${snap.usbHostSupported}")
                appendLine("Developer Options: ${snap.developerOptionsEnabled} | USB Debugging: ${snap.usbDebuggingEnabled} | OEM Unlock: ${snap.oemUnlockingEnabled}")
                appendLine("Root: ${root?.rootManagerName ?: "Unknown"} | Granted: ${root?.rootGranted == true} | SELinux: ${root?.selinuxMode ?: "Unknown"} | Slot: ${root?.activeSlot ?: "Unknown"}")
                appendLine()
                appendLine("=== RECENT HISTORY (${_uiState.value.historyEntries.size}) ===")
                _uiState.value.historyEntries.take(25).forEach { h ->
                    appendLine("[${h.category}] ${h.title} — ${h.detail} (${if (h.success) "OK" else "FAIL"})")
                }
            }
            val fileName = "rootx_report_${Build.DEVICE.ifBlank { "device" }}.txt"
            FirmwareArchiveReader.saveTextToDownloads(getApplication(), fileName, report)
                .onSuccess { path ->
                    recordHistory("OPERATION", "Report Exported", path, true)
                    showToast("Saved report to Download/${FirmwareArchiveReader.DOWNLOAD_SUBFOLDER}/$fileName")
                }
                .onFailure { err ->
                    showToast("Export failed: ${err.message}")
                }
        }
    }

    private fun logUnlock(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(unlockLog = (it.unlockLog + TerminalLine(text, level)).takeLast(120)) }
    }

    private fun logUniversalUnlock(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(universalUnlockLog = (it.universalUnlockLog + TerminalLine(text, level)).takeLast(120)) }
    }

    private fun logFlash(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(flashLog = (it.flashLog + TerminalLine(text, level)).takeLast(120)) }
    }

    private fun logAssistant(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(assistantLog = (it.assistantLog + TerminalLine(text, level)).takeLast(120)) }
    }

    private fun logExtract(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(extractLog = (it.extractLog + TerminalLine(text, level)).takeLast(120)) }
    }

    private fun logDumper(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(dumperLog = (it.dumperLog + TerminalLine(text, level)).takeLast(120)) }
    }

    private fun logDeviceInfo(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(deviceInfoLog = (it.deviceInfoLog + TerminalLine(text, level)).takeLast(120)) }
    }

    private fun logAdbFastboot(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(adbFastbootLog = (it.adbFastbootLog + TerminalLine(text, level)).takeLast(120)) }
    }

    private fun logApply(text: String, level: TerminalLevel) {
        _uiState.update { it.copy(applyLog = (it.applyLog + TerminalLine(text, level)).takeLast(60)) }
    }

    // ---------------------------------------------------------
    // Advanced Lab: Slot Manager, Verified Partition/GSI Flasher & EFS Backup
    // ---------------------------------------------------------
    fun setActiveSlot(slot: String) {
        val clean = slot.trim().lowercase()
        if (clean != "a" && clean != "b") return
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logAdbFastboot("< waiting for Fastboot device >", TerminalLevel.WARNING)
            showToast("Connect phone in Fastboot mode first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { setActiveSlot(clean) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Switching slot...") }
            logAdbFastboot("$ fastboot set_active $clean", TerminalLevel.AMBER)
            when (val res = fastbootManager.sendCommand(target, "set_active:$clean")) {
                is FastbootResult.Success -> {
                    _uiState.update { it.copy(activeSlot = clean) }
                    logAdbFastboot("OKAY [ active slot -> $clean ]", TerminalLevel.SUCCESS)
                    showToast("Active slot set to $clean")
                }
                is FastbootResult.Failure -> {
                    logAdbFastboot("FAILED (${res.message})", TerminalLevel.ERROR)
                    showToast("Slot change failed: ${res.message}")
                }
            }
            _uiState.update { it.copy(isBusy = false, progressLabel = "") }
        }
    }

    fun flashVerifiedPartitionImage(partition: String, uri: Uri) {
        val cleanPart = partition.trim().lowercase()
        if (!cleanPart.matches(Regex("^[a-z0-9_]{2,24}$"))) {
            showToast("Invalid partition name")
            return
        }
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logAdbFastboot("< waiting for Fastboot device >", TerminalLevel.WARNING)
            showToast("Connect phone in Fastboot mode first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { flashVerifiedPartitionImage(cleanPart, uri) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Inspecting $cleanPart.img...") }
            val app = getApplication<Application>()
            val tmp = File(app.cacheDir, "verified_flash_tmp.img")
            val copied = runCatching {
                app.contentResolver.openInputStream(uri)?.use { inp ->
                    tmp.outputStream().use { out -> inp.copyTo(out) }
                } ?: error("Cannot open selected image.")
            }
            if (copied.isFailure || !tmp.exists() || tmp.length() == 0L) {
                logAdbFastboot("Failed to read image.", TerminalLevel.ERROR)
                showToast("Could not read selected .img")
                _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
                return@launch
            }
            val name = FirmwareArchiveReader.resolveDisplayName(app, uri)
            val check = BootImageInspector.inspect(tmp, name)
            logAdbFastboot("Verified: ${check.summary} • SHA256 ${check.sha256.take(12)}…", TerminalLevel.CYAN)
            if (cleanPart in setOf("boot", "init_boot", "recovery", "vendor_boot") && !check.isValidBootImage) {
                logAdbFastboot("BLOCKED: Not a valid ANDROID! boot/recovery header for '$cleanPart'.", TerminalLevel.ERROR)
                showToast("Blocked incompatible image for $cleanPart!")
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
                return@launch
            }
            if (cleanPart == "vbmeta" && !check.isVbmeta) {
                logAdbFastboot("BLOCKED: Not a valid AVB0 vbmeta image.", TerminalLevel.ERROR)
                showToast("Blocked invalid vbmeta image!")
                runCatching { tmp.delete() }
                _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
                return@launch
            }
            logAdbFastboot("$ fastboot flash $cleanPart $name", TerminalLevel.AMBER)
            when (val res = fastbootManager.downloadAndRun(target, tmp, "flash:$cleanPart") { sent, total ->
                _uiState.update { it.copy(progressFraction = sent.toFloat() / total.toFloat(), progressLabel = "Flashing $cleanPart...") }
            }) {
                is FastbootResult.Success -> {
                    res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                    logAdbFastboot("OKAY [ flashed $cleanPart ]", TerminalLevel.SUCCESS)
                    recordHistory("FLASH", "Flash $cleanPart", name, true)
                    showToast("Flashed $cleanPart successfully!")
                }
                is FastbootResult.Failure -> {
                    res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                    logAdbFastboot("FAILED (${res.message})", TerminalLevel.ERROR)
                    recordHistory("FLASH", "Flash $cleanPart", res.message, false)
                    showToast("Flash failed: ${res.message}")
                }
            }
            runCatching { tmp.delete() }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    fun flashGsiSystemImage(uri: Uri) {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logAdbFastboot("< waiting for FastbootD device >", TerminalLevel.WARNING)
            showToast("Connect phone in FastbootD mode first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { flashGsiSystemImage(uri) }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressFraction = 0f, progressLabel = "Preparing GSI system.img...") }
            val app = getApplication<Application>()
            val tmp = File(app.cacheDir, "gsi_system_tmp.img")
            val copied = runCatching {
                app.contentResolver.openInputStream(uri)?.use { inp ->
                    tmp.outputStream().use { out -> inp.copyTo(out) }
                } ?: error("Cannot open GSI image.")
            }
            if (copied.isFailure || !tmp.exists() || tmp.length() == 0L) {
                logAdbFastboot("Failed to read GSI image.", TerminalLevel.ERROR)
                showToast("Could not read GSI image")
                _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
                return@launch
            }
            logAdbFastboot("$ fastboot flash system (${FirmwareArchiveReader.formatBytes(tmp.length())})", TerminalLevel.AMBER)
            when (val res = fastbootManager.downloadAndRun(target, tmp, "flash:system") { sent, total ->
                _uiState.update { it.copy(progressFraction = sent.toFloat() / total.toFloat(), progressLabel = "Flashing GSI...") }
            }) {
                is FastbootResult.Success -> {
                    res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                    logAdbFastboot("OKAY [ GSI flashed to system ]", TerminalLevel.SUCCESS)
                    showToast("GSI flashed! Wipe userdata if changing ROM.")
                }
                is FastbootResult.Failure -> {
                    res.infoLines.forEach { logAdbFastboot("(bootloader) $it", TerminalLevel.CYAN) }
                    logAdbFastboot("FAILED (${res.message})", TerminalLevel.ERROR)
                    showToast("GSI flash failed: ${res.message}")
                }
            }
            runCatching { tmp.delete() }
            _uiState.update { it.copy(isBusy = false, progressFraction = null, progressLabel = "") }
        }
    }

    fun readEfsFastbootInfo() {
        val target = findTargetDevice(forAdb = false)
        if (target == null) {
            logAdbFastboot("< waiting for Fastboot device >", TerminalLevel.WARNING)
            showToast("Connect phone in Fastboot mode first")
            return
        }
        if (!target.hasPermission) {
            pendingUsbAction = { readEfsFastbootInfo() }
            fastbootManager.requestPermission(target)
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progressLabel = "Reading serial/EFS vars...") }
            val vars = listOf("serialno", "product", "unlocked", "current-slot", "version-baseband", "imei")
            vars.forEach { v ->
                val valStr = queryVarSilent(target, "getvar:$v")
                if (!valStr.isNullOrBlank()) logAdbFastboot("$v: $valStr", TerminalLevel.SUCCESS)
            }
            showToast("Device vars read")
            _uiState.update { it.copy(isBusy = false, progressLabel = "") }
        }
    }

    fun backupEfsPartitionToDownloads(partitionName: String) {
        val part = HostPartitionInfo(
            name = partitionName,
            blockPath = "/dev/block/by-name/$partitionName",
            sizeBytes = 0L,
            isBootCritical = false
        )
        dumpHostPartitionToDownloads(part)
        logAdbFastboot("EFS backup requested for '$partitionName' (saved to Downloads/ROOTX_BD if rooted).", TerminalLevel.CYAN)
    }
}
