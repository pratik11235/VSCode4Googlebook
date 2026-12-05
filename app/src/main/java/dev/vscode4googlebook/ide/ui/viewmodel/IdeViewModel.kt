package dev.vscode4googlebook.ide.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vscode4googlebook.ide.data.crypto.DefaultKeyGeneratorService
import dev.vscode4googlebook.ide.data.crypto.KeyGeneratorService
import dev.vscode4googlebook.ide.data.model.ConnectionHealth
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import dev.vscode4googlebook.ide.data.model.ConnectionType
import dev.vscode4googlebook.ide.data.model.ShortcutConfig
import dev.vscode4googlebook.ide.data.network.BootstrapCommandBuilder
import dev.vscode4googlebook.ide.data.network.HealthChecker
import dev.vscode4googlebook.ide.data.network.SshTunnelManager
import dev.vscode4googlebook.ide.data.repository.ProfileRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppScreen {
    CONNECTIONS,
    WORKSPACE
}

data class OnboardingState(
    val isVisible: Boolean = false,
    val profileId: String = "",
    val serverPort: Int = 3000,
    val sshPort: Int = 2222,
    val generatedToken: String = "",
    val generatedPublicKey: String = "",
    val bootstrapCommand: String = "",
    val isPolling: Boolean = false,
    val statusMessage: String = "Follow the steps above, then tap Verify & Connect."
)

data class IdeUiState(
    val screen: AppScreen = AppScreen.CONNECTIONS,
    val profiles: List<ConnectionProfile> = emptyList(),
    val selectedProfileId: String? = null,
    val activeWorkspaceUrl: String? = null,
    val activeProfileId: String? = null,
    val healthByProfile: Map<String, ConnectionHealth> = emptyMap(),
    val onboarding: OnboardingState = OnboardingState(),
    val shortcutConfig: ShortcutConfig = ShortcutConfig(),
    val showQuickSwitcher: Boolean = false,
    val showShortcutDialog: Boolean = false,
    val isNetworkOnline: Boolean = true,
    val bannerMessage: String? = null,
    val wakeTerminalRequestId: Long = 0L,
    val isAutoWakePolling: Boolean = false
) {
    val selectedProfile: ConnectionProfile?
        get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()

    val activeProfile: ConnectionProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId }
}

class IdeViewModel(
    private val repository: ProfileRepository,
    private val healthChecker: HealthChecker,
    private val sshTunnelManager: SshTunnelManager,
    private val keyGenerator: KeyGeneratorService = DefaultKeyGeneratorService(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<IdeUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null

    private fun loadInitialState(): IdeUiState {
        val loaded = repository.loadProfiles()
        val shortcuts = repository.loadShortcutConfig()
        return IdeUiState(
            profiles = loaded,
            selectedProfileId = loaded.firstOrNull()?.id,
            shortcutConfig = shortcuts
        )
    }

    fun selectProfile(profileId: String) {
        _uiState.update { it.copy(selectedProfileId = profileId, bannerMessage = null) }
    }

    fun upsertProfile(profile: ConnectionProfile, showSavedBanner: Boolean = true) {
        if (!profile.isValid()) {
            if (showSavedBanner) {
                _uiState.update { it.copy(bannerMessage = "Please fill in a valid name, host, and port.") }
            }
            return
        }
        _uiState.update { state ->
            val exists = state.profiles.any { it.id == profile.id }
            val updated = if (exists) {
                state.profiles.map { if (it.id == profile.id) profile else it }
            } else {
                state.profiles + profile
            }
            repository.saveProfiles(updated)
            state.copy(
                profiles = updated,
                selectedProfileId = profile.id,
                bannerMessage = if (showSavedBanner) "Saved profile \"${profile.name}\"" else state.bannerMessage
            )
        }
    }

    fun autoSaveProfile(profile: ConnectionProfile) {
        upsertProfile(profile, showSavedBanner = false)
    }

    fun recordRecentFolder(profileId: String, folderPath: String) {
        val cleaned = folderPath.trim()
        if (cleaned.isBlank()) return
        _uiState.update { state ->
            val updated = state.profiles.map { p ->
                if (p.id == profileId) {
                    val merged = (listOf(cleaned) + p.recentFolders.filterNot { it == cleaned }).take(6)
                    p.copy(workspacePath = cleaned, recentFolders = merged, lastConnectedAtMs = clock())
                } else {
                    p
                }
            }
            repository.saveProfiles(updated)
            state.copy(profiles = updated)
        }
    }

    fun restartServerViaSsh(profileId: String) {
        val profile = _uiState.value.profiles.firstOrNull { it.id == profileId } ?: return
        viewModelScope.launch {
            val privKey = repository.getSshPrivateKey(profileId)
            setHealth(profileId, ConnectionHealth.Tunneling)
            val res = sshTunnelManager.runControlCommand(
                profile = profile,
                privateKeyPem = privKey,
                command = "\$HOME/.local/bin/vscode4gb-ctl restart"
            )
            if (res.isSuccess) {
                delay(800)
                val health = healthChecker.check(profile.buildWorkspaceUrl(profile.port), profile.port)
                setHealth(profileId, health)
                _uiState.update { it.copy(bannerMessage = "Server restarted on port ${profile.port}.") }
            } else {
                setHealth(profileId, ConnectionHealth.VmAsleep("Could not reach SSH control channel on port ${profile.sshPort}."))
                _uiState.update {
                    it.copy(bannerMessage = "SSH restart failed: ${res.exceptionOrNull()?.message ?: "check SSH port ${profile.sshPort}"}")
                }
            }
        }
    }

    fun deleteProfile(profileId: String) {
        sshTunnelManager.closeTunnel(profileId)
        _uiState.update { state ->
            val remaining = state.profiles.filterNot { it.id == profileId }
            val safeList = if (remaining.isEmpty()) {
                listOf(dev.vscode4googlebook.ide.data.repository.FileProfileRepository.defaultLocalVmProfile())
            } else {
                remaining
            }
            repository.saveProfiles(safeList)
            state.copy(
                profiles = safeList,
                selectedProfileId = safeList.firstOrNull()?.id,
                activeProfileId = if (state.activeProfileId == profileId) null else state.activeProfileId,
                screen = if (state.activeProfileId == profileId) AppScreen.CONNECTIONS else state.screen
            )
        }
    }

    fun togglePinned(profileId: String) {
        _uiState.update { state ->
            val updated = state.profiles.map {
                if (it.id == profileId) it.copy(pinned = !it.pinned) else it
            }
            repository.saveProfiles(updated)
            state.copy(profiles = updated)
        }
    }

    fun updateZoom(profileId: String, deltaPercent: Int) {
        _uiState.update { state ->
            val updated = state.profiles.map {
                if (it.id == profileId) {
                    it.copy(zoomPercent = (it.zoomPercent + deltaPercent).coerceIn(75, 175))
                } else {
                    it
                }
            }
            repository.saveProfiles(updated)
            state.copy(profiles = updated)
        }
    }

    fun updateShortcutConfig(config: ShortcutConfig) {
        repository.saveShortcutConfig(config)
        _uiState.update { it.copy(shortcutConfig = config) }
    }

    fun setNetworkOnline(online: Boolean) {
        _uiState.update { it.copy(isNetworkOnline = online) }
    }

    fun setQuickSwitcherVisible(visible: Boolean) {
        _uiState.update { it.copy(showQuickSwitcher = visible) }
    }

    fun setShortcutDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showShortcutDialog = visible) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun returnToConnections() {
        _uiState.update { it.copy(screen = AppScreen.CONNECTIONS) }
    }

    fun testConnection(profileId: String) {
        val profile = _uiState.value.profiles.firstOrNull { it.id == profileId } ?: return
        viewModelScope.launch {
            setHealth(profileId, ConnectionHealth.Checking)
            val result = probeProfile(profile)
            setHealth(profileId, result)
        }
    }

    fun connectAndOpen(
        profileId: String,
        folderOverride: String? = null,
        emptyWorkspace: Boolean = false
    ) {
        val profile = _uiState.value.profiles.firstOrNull { it.id == profileId } ?: return
        viewModelScope.launch {
            val health = probeProfile(profile)
            setHealth(profileId, health)
            when (health) {
                is ConnectionHealth.Healthy -> {
                    val now = clock()
                    val url = profile.buildWorkspaceUrl(
                        effectivePort = health.activePort,
                        folderOverride = folderOverride,
                        emptyWorkspace = emptyWorkspace
                    )
                    _uiState.update { state ->
                        val updatedProfiles = state.profiles.map {
                            if (it.id == profileId) {
                                it.copy(
                                    lastConnectedAtMs = now,
                                    workspacePath = if (!emptyWorkspace && !folderOverride.isNullOrBlank()) {
                                        folderOverride
                                    } else {
                                        it.workspacePath
                                    }
                                )
                            } else {
                                it
                            }
                        }
                        repository.saveProfiles(updatedProfiles)
                        state.copy(
                            profiles = updatedProfiles,
                            selectedProfileId = profileId,
                            activeProfileId = profileId,
                            activeWorkspaceUrl = url,
                            screen = AppScreen.WORKSPACE,
                            showQuickSwitcher = false,
                            bannerMessage = null
                        )
                    }
                }
                is ConnectionHealth.VmAsleep -> {
                    val hasBeenConfigured = profile.token.isNotBlank() || !repository.getSshPrivateKey(profileId).isNullOrBlank()
                    if (profile.type == ConnectionType.LOCAL_VM && !hasBeenConfigured) {
                        openOnboardingWizard(profileId)
                    } else {
                        _uiState.update { it.copy(bannerMessage = health.message) }
                        if (profile.type == ConnectionType.LOCAL_VM && profile.autoWakeVm) {
                            triggerAutoWakeAndPoll(profileId)
                        }
                    }
                }
                is ConnectionHealth.Unreachable -> {
                    _uiState.update { it.copy(bannerMessage = health.reason) }
                }
                else -> Unit
            }
        }
    }

    /**
     * Probes a profile. For Local VM profiles, if OpenVSCode Server is not yet listening,
     * attempts to auto-start it over the local SSH control channel before reporting VmAsleep.
     * For Remote SSH profiles, opens or reuses an SSH local port forward.
     */
    private suspend fun probeProfile(profile: ConnectionProfile): ConnectionHealth {
        return when (profile.type) {
            ConnectionType.LOCAL_VM -> {
                val directUrl = profile.buildWorkspaceUrl(profile.port)
                val firstCheck = healthChecker.check(directUrl, profile.port)
                if (firstCheck is ConnectionHealth.Healthy) {
                    return firstCheck
                }
                // Try seamless auto-start via local SSH control channel if key is configured
                val privKey = repository.getSshPrivateKey(profile.id)
                if (!privKey.isNullOrBlank()) {
                    setHealth(profile.id, ConnectionHealth.Tunneling)
                    val startRes = sshTunnelManager.runControlCommand(
                        profile = profile,
                        privateKeyPem = privKey,
                        command = "\$HOME/.local/bin/vscode4gb-ctl start"
                    )
                    if (startRes.isSuccess) {
                        delay(800)
                        return healthChecker.check(directUrl, profile.port)
                    }
                }
                firstCheck
            }

            ConnectionType.REMOTE_SSH -> {
                setHealth(profile.id, ConnectionHealth.Tunneling)
                val existingPort = sshTunnelManager.getActiveLocalPort(profile.id)
                val effectivePort = if (existingPort != null) {
                    existingPort
                } else {
                    val privKey = repository.getSshPrivateKey(profile.id)
                    val tunnel = sshTunnelManager.openTunnel(
                        profile = profile,
                        privateKeyPem = privKey,
                        remoteControlCommand = "test -x \$HOME/.local/bin/vscode4gb-ctl && \$HOME/.local/bin/vscode4gb-ctl start || true"
                    )
                    tunnel.getOrElse { err ->
                        return ConnectionHealth.Unreachable("SSH tunnel failed: ${err.message ?: "check host/credentials"}")
                    }.localPort
                }
                healthChecker.check(profile.buildWorkspaceUrl(effectivePort), effectivePort)
            }
        }
    }

    fun openOnboardingWizard(profileId: String) {
        val profile = _uiState.value.profiles.firstOrNull { it.id == profileId } ?: return
        runCatching {
            val existingPub = repository.getSshPublicKey(profileId)
            val existingPriv = repository.getSshPrivateKey(profileId)

            val pubKey = if (!existingPub.isNullOrBlank() && !existingPriv.isNullOrBlank()) {
                existingPub
            } else {
                val pair = keyGenerator.generateEd25519KeyPair("vscode4googlebook-${profile.id}")
                repository.saveSshPrivateKey(profileId, pair.privateKeyPem)
                repository.saveSshPublicKey(profileId, pair.publicKeyOpenSsh)
                pair.publicKeyOpenSsh
            }

            val token = profile.token.ifBlank {
                val fresh = keyGenerator.generateAuthToken()
                upsertProfile(profile.copy(token = fresh))
                fresh
            }

            val cmd = BootstrapCommandBuilder.buildOneLineCommand(
                port = profile.port,
                token = token,
                sshPort = profile.sshPort,
                publicKeyOpenSsh = pubKey,
                backendCliValue = profile.serverBackend.cliValue
            )

            _uiState.update {
                it.copy(
                    onboarding = OnboardingState(
                        isVisible = true,
                        profileId = profileId,
                        serverPort = profile.port,
                        sshPort = profile.sshPort,
                        generatedToken = token,
                        generatedPublicKey = pubKey,
                        bootstrapCommand = cmd,
                        isPolling = false,
                        statusMessage = "Run the command in Terminal, enable port ${profile.port} in Terminal Settings → Port forwarding, then tap Verify & Connect."
                    )
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(bannerMessage = "Could not prepare VM setup: ${err.message ?: err::class.simpleName}")
            }
        }
    }

    fun dismissOnboardingWizard() {
        pollingJob?.cancel()
        pollingJob = null
        _uiState.update { it.copy(onboarding = it.onboarding.copy(isVisible = false, isPolling = false)) }
    }

    fun startOnboardingPoll(maxAttempts: Int = 30, intervalMs: Long = 2000L) {
        val profileId = _uiState.value.onboarding.profileId
        val profile = _uiState.value.profiles.firstOrNull { it.id == profileId } ?: return
        pollingJob?.cancel()
        _uiState.update {
            it.copy(
                onboarding = it.onboarding.copy(
                    isPolling = true,
                    statusMessage = "Waiting for OpenVSCode Server on 127.0.0.1:${profile.port}..."
                )
            )
        }
        pollingJob = viewModelScope.launch {
            repeat(maxAttempts) { attempt ->
                val health = healthChecker.check(profile.buildWorkspaceUrl(profile.port), profile.port)
                setHealth(profileId, health)
                if (health is ConnectionHealth.Healthy) {
                    _uiState.update {
                        it.copy(
                            onboarding = it.onboarding.copy(
                                isVisible = false,
                                isPolling = false,
                                statusMessage = "Connected!"
                            ),
                            activeProfileId = profileId,
                            activeWorkspaceUrl = profile.buildWorkspaceUrl(health.activePort),
                            screen = AppScreen.WORKSPACE
                        )
                    }
                    return@launch
                }
                val detail = when (health) {
                    is ConnectionHealth.VmAsleep -> "port ${profile.port} not open yet"
                    is ConnectionHealth.Unreachable -> health.reason
                    else -> "checking..."
                }
                _uiState.update {
                    it.copy(
                        onboarding = it.onboarding.copy(
                            statusMessage = "Waiting for VM setup (${attempt + 1}/$maxAttempts): $detail"
                        )
                    )
                }
                delay(intervalMs)
            }
            _uiState.update {
                it.copy(
                    onboarding = it.onboarding.copy(
                        isPolling = false,
                        statusMessage = "Still unreachable. Confirm the command finished in Terminal, then retry."
                    )
                )
            }
        }
    }

    fun triggerAutoWakeAndPoll(profileId: String, maxAttempts: Int = 20, intervalMs: Long = 1500L) {
        val profile = _uiState.value.profiles.firstOrNull { it.id == profileId } ?: return
        pollingJob?.cancel()
        _uiState.update {
            it.copy(
                wakeTerminalRequestId = it.wakeTerminalRequestId + 1L,
                isAutoWakePolling = true,
                bannerMessage = "Waking Linux VM and waiting for port ${profile.port}..."
            )
        }
        pollingJob = viewModelScope.launch {
            repeat(maxAttempts) { attempt ->
                delay(intervalMs)
                val health = probeProfile(profile)
                setHealth(profileId, health)
                if (health is ConnectionHealth.Healthy) {
                    val now = clock()
                    _uiState.update { state ->
                        val updatedProfiles = state.profiles.map {
                            if (it.id == profileId) it.copy(lastConnectedAtMs = now) else it
                        }
                        repository.saveProfiles(updatedProfiles)
                        state.copy(
                            profiles = updatedProfiles,
                            activeProfileId = profileId,
                            activeWorkspaceUrl = profile.buildWorkspaceUrl(health.activePort),
                            screen = AppScreen.WORKSPACE,
                            isAutoWakePolling = false,
                            bannerMessage = null
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(bannerMessage = "Waiting for Linux VM to wake (${attempt + 1}/$maxAttempts)...")
                }
            }
            _uiState.update {
                it.copy(
                    isAutoWakePolling = false,
                    bannerMessage = "VM did not respond on port ${profile.port}. Run First-Time VM Setup if not installed yet."
                )
            }
        }
    }

    private fun setHealth(profileId: String, health: ConnectionHealth) {
        _uiState.update { state ->
            state.copy(healthByProfile = state.healthByProfile + (profileId to health))
        }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        sshTunnelManager.closeAll()
        super.onCleared()
    }
}
