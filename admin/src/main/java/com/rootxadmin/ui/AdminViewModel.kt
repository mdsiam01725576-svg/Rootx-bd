package com.rootxadmin.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rootxadmin.data.AdminApiClient
import com.rootxadmin.data.AdminAuthSession
import com.rootxadmin.data.AdminSessionStore
import com.rootxadmin.data.AdminSummary
import com.rootxadmin.data.AuditLogItem
import com.rootxadmin.data.BoundDeviceItem
import com.rootxadmin.data.LicenseKeyItem
import com.rootxadmin.data.RemoteAppConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AdminTab(val label: String) {
    DASHBOARD("Home"),
    KEYS("Keys"),
    DEVICES("Devices"),
    CONFIG("Config"),
    LOGS("Logs")
}

data class AdminUiState(
    val session: AdminAuthSession? = null,
    val lastServerUrl: String = "",
    val activeTab: AdminTab = AdminTab.DASHBOARD,
    val isBusy: Boolean = false,
    val isAuthBusy: Boolean = false,
    val setupModeChecked: Boolean = false,
    val setupRequired: Boolean = false,
    val envManaged: Boolean = false,
    val authError: String? = null,
    val message: String? = null,
    val summary: AdminSummary? = null,
    val keys: List<LicenseKeyItem> = emptyList(),
    val devices: List<BoundDeviceItem> = emptyList(),
    val config: RemoteAppConfig = RemoteAppConfig(false, "", "1.0", emptyList(), 0L),
    val logs: List<AuditLogItem> = emptyList(),
    val lastGeneratedKeyPlain: String? = null
)

class AdminViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AdminSessionStore(app.applicationContext)
    private val _uiState = MutableStateFlow(
        AdminUiState(
            session = store.loadSession(),
            lastServerUrl = store.loadLastServerUrl()
        )
    )
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    init {
        if (_uiState.value.session != null) {
            refreshAll()
        }
    }

    fun selectTab(tab: AdminTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(message = msg) }
    }

    fun clearLastGeneratedKey() {
        _uiState.update { it.copy(lastGeneratedKeyPlain = null) }
    }

    fun checkServerStatus(serverUrl: String) {
        val normalized = AdminApiClient.normalizeHttpsUrl(serverUrl)
        if (normalized == null) {
            _uiState.update { it.copy(authError = "Use a valid https:// server URL.") }
            return
        }
        store.saveLastServerUrl(normalized)
        _uiState.update { it.copy(isAuthBusy = true, authError = null, lastServerUrl = normalized) }
        viewModelScope.launch {
            val res = AdminApiClient.checkBootstrapStatus(normalized)
            if (res.ok && res.data != null) {
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        setupModeChecked = true,
                        setupRequired = res.data.setupRequired,
                        envManaged = res.data.envManaged,
                        authError = null,
                        message = if (res.data.setupRequired) {
                            "First-run detected: claim your admin password now."
                        } else {
                            "Server reachable. Ready to sign in."
                        }
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        setupModeChecked = false,
                        authError = res.message
                    )
                }
            }
        }
    }

    fun submitAuth(serverUrl: String, username: String, password: String, isSetup: Boolean) {
        val normalized = AdminApiClient.normalizeHttpsUrl(serverUrl)
        if (normalized == null) {
            _uiState.update { it.copy(authError = "Use a valid https:// server URL.") }
            return
        }
        if (username.isBlank() || password.length < 6) {
            _uiState.update { it.copy(authError = "Enter username and password (min 6 chars).") }
            return
        }
        store.saveLastServerUrl(normalized)
        _uiState.update { it.copy(isAuthBusy = true, authError = null, lastServerUrl = normalized) }
        viewModelScope.launch {
            val res = if (isSetup) {
                AdminApiClient.setupFirstAdmin(normalized, username, password)
            } else {
                AdminApiClient.login(normalized, username, password)
            }
            if (res.ok && res.data != null && res.data.token.isNotBlank()) {
                store.saveSession(res.data)
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        session = res.data,
                        setupRequired = false,
                        authError = null,
                        activeTab = AdminTab.DASHBOARD,
                        message = if (isSetup) "Admin account claimed & signed in." else "Signed in as ${res.data.username}"
                    )
                }
                refreshAll()
            } else {
                _uiState.update {
                    it.copy(
                        isAuthBusy = false,
                        authError = res.message.ifBlank { "Authentication failed." }
                    )
                }
            }
        }
    }

    fun logout() {
        val current = _uiState.value.session
        viewModelScope.launch {
            if (current != null) {
                AdminApiClient.logout(current)
            }
            store.clearSession()
            _uiState.update {
                AdminUiState(
                    session = null,
                    lastServerUrl = store.loadLastServerUrl(),
                    message = "Signed out safely."
                )
            }
        }
    }

    fun refreshAll() {
        val session = _uiState.value.session ?: return
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val sumD = async { AdminApiClient.fetchSummary(session) }
            val keysD = async { AdminApiClient.fetchKeys(session) }
            val devsD = async { AdminApiClient.fetchDevices(session) }
            val cfgD = async { AdminApiClient.fetchConfig(session) }
            val logsD = async { AdminApiClient.fetchAuditLogs(session) }

            val sumR = sumD.await()
            val keysR = keysD.await()
            val devsR = devsD.await()
            val cfgR = cfgD.await()
            val logsR = logsD.await()

            if (listOf(sumR, keysR, devsR, cfgR, logsR).any { it.unauthorized }) {
                store.clearSession()
                _uiState.update {
                    AdminUiState(
                        lastServerUrl = store.loadLastServerUrl(),
                        authError = "Session expired. Please sign in again."
                    )
                }
                return@launch
            }

            val firstErr = listOf(sumR, keysR, devsR, cfgR, logsR).firstOrNull { !it.ok }?.message
            _uiState.update {
                it.copy(
                    isBusy = false,
                    summary = sumR.data ?: it.summary,
                    keys = keysR.data ?: it.keys,
                    devices = devsR.data ?: it.devices,
                    config = cfgR.data ?: it.config,
                    logs = logsR.data ?: it.logs,
                    message = firstErr
                )
            }
        }
    }

    fun createKey(rawKey: String, label: String, maxDevices: Int, expiryDays: Int) {
        val session = _uiState.value.session ?: return
        if (rawKey.trim().length < 4) {
            _uiState.update { it.copy(message = "Key must be at least 4 characters.") }
            return
        }
        val expiresAt = if (expiryDays > 0) {
            System.currentTimeMillis() + expiryDays * 86_400_000L
        } else 0L

        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = AdminApiClient.createKey(session, rawKey, label, maxDevices, expiresAt)
            if (handleUnauthorized(res.unauthorized)) return@launch
            _uiState.update {
                it.copy(
                    isBusy = false,
                    lastGeneratedKeyPlain = if (res.ok) rawKey.trim() else null,
                    message = if (res.ok) "License key created!" else res.message
                )
            }
            if (res.ok) refreshAll()
        }
    }

    fun rotateKey(keyId: String, newKey: String) {
        val session = _uiState.value.session ?: return
        if (newKey.trim().length < 4) {
            _uiState.update { it.copy(message = "New key must be at least 4 characters.") }
            return
        }
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = AdminApiClient.updateKey(session, keyId, newKey = newKey)
            if (handleUnauthorized(res.unauthorized)) return@launch
            _uiState.update {
                it.copy(
                    isBusy = false,
                    lastGeneratedKeyPlain = if (res.ok) newKey.trim() else null,
                    message = if (res.ok) "Key rotated! Old sessions will lock on next check." else res.message
                )
            }
            if (res.ok) refreshAll()
        }
    }

    fun toggleKeyActive(item: LicenseKeyItem) {
        val session = _uiState.value.session ?: return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = AdminApiClient.updateKey(session, item.id, active = !item.active)
            if (handleUnauthorized(res.unauthorized)) return@launch
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = if (res.ok) {
                        if (!item.active) "Key enabled." else "Key disabled & active sessions revoked."
                    } else res.message
                )
            }
            if (res.ok) refreshAll()
        }
    }

    fun updateKeyMaxDevices(item: LicenseKeyItem, newMax: Int) {
        val session = _uiState.value.session ?: return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = AdminApiClient.updateKey(session, item.id, maxDevices = newMax)
            if (handleUnauthorized(res.unauthorized)) return@launch
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = if (res.ok) "Device limit updated to $newMax." else res.message
                )
            }
            if (res.ok) refreshAll()
        }
    }

    fun deleteKey(item: LicenseKeyItem) {
        val session = _uiState.value.session ?: return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = AdminApiClient.deleteKey(session, item.id)
            if (handleUnauthorized(res.unauthorized)) return@launch
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = if (res.ok) "Key deleted." else res.message
                )
            }
            if (res.ok) refreshAll()
        }
    }

    fun removeDevice(device: BoundDeviceItem) {
        val session = _uiState.value.session ?: return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = AdminApiClient.removeDevice(session, device.deviceHash)
            if (handleUnauthorized(res.unauthorized)) return@launch
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = if (res.ok) "Device ${device.shortDeviceId} removed & revoked." else res.message
                )
            }
            if (res.ok) refreshAll()
        }
    }

    fun setDeviceBanned(device: BoundDeviceItem, banned: Boolean) {
        val session = _uiState.value.session ?: return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = AdminApiClient.setDeviceBanned(session, device.deviceHash, banned)
            if (handleUnauthorized(res.unauthorized)) return@launch
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = if (res.ok) {
                        if (banned) "Device ${device.shortDeviceId} banned." else "Device ${device.shortDeviceId} unbanned."
                    } else res.message
                )
            }
            if (res.ok) refreshAll()
        }
    }

    fun saveConfig(config: RemoteAppConfig) {
        val session = _uiState.value.session ?: return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = AdminApiClient.updateConfig(session, config)
            if (handleUnauthorized(res.unauthorized)) return@launch
            _uiState.update {
                it.copy(
                    isBusy = false,
                    config = res.data ?: it.config,
                    message = if (res.ok) "Remote config saved & live!" else res.message
                )
            }
            if (res.ok) refreshAll()
        }
    }

    private fun handleUnauthorized(unauthorized: Boolean): Boolean {
        if (!unauthorized) return false
        store.clearSession()
        _uiState.update {
            AdminUiState(
                lastServerUrl = store.loadLastServerUrl(),
                authError = "Session expired. Please sign in again."
            )
        }
        return true
    }
}
