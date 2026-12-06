package dev.vscode4googlebook.ide

import android.view.KeyEvent
import dev.vscode4googlebook.ide.data.crypto.GeneratedSshKeyPair
import dev.vscode4googlebook.ide.data.crypto.InMemorySecretStore
import dev.vscode4googlebook.ide.data.crypto.KeyGeneratorService
import dev.vscode4googlebook.ide.data.model.ConnectionHealth
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import dev.vscode4googlebook.ide.data.model.ConnectionType
import dev.vscode4googlebook.ide.data.model.ServerBackend
import dev.vscode4googlebook.ide.data.model.ShortcutConfig
import dev.vscode4googlebook.ide.data.network.BootstrapCommandBuilder
import dev.vscode4googlebook.ide.data.network.HealthChecker
import dev.vscode4googlebook.ide.data.network.SshTunnelManager
import dev.vscode4googlebook.ide.data.network.TunnelResult
import dev.vscode4googlebook.ide.data.repository.FileProfileRepository
import dev.vscode4googlebook.ide.ui.components.DesktopKeyBridge
import dev.vscode4googlebook.ide.ui.components.ExternalUrlRouter
import dev.vscode4googlebook.ide.ui.viewmodel.AppScreen
import dev.vscode4googlebook.ide.ui.viewmodel.IdeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class IdeViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FileProfileRepository
    private lateinit var fakeHealthChecker: FakeHealthChecker
    private lateinit var fakeTunnelManager: FakeSshTunnelManager
    private lateinit var fakeKeyGen: FakeKeyGeneratorService

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FileProfileRepository(
            storageFile = File(tempFolder.root, "profiles.json"),
            secretStore = InMemorySecretStore()
        )
        fakeHealthChecker = FakeHealthChecker()
        fakeTunnelManager = FakeSshTunnelManager()
        fakeKeyGen = FakeKeyGeneratorService()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = IdeViewModel(
        repository = repository,
        healthChecker = fakeHealthChecker,
        sshTunnelManager = fakeTunnelManager,
        keyGenerator = fakeKeyGen,
        clock = { 1_700_000_000_000L }
    )

    @Test
    fun initialState_seedsDefaultLocalVmProfile() {
        val vm = createViewModel()
        val profiles = vm.uiState.value.profiles
        assertEquals(1, profiles.size)
        assertEquals(ConnectionType.LOCAL_VM, profiles.first().type)
        assertEquals(3000, profiles.first().port)
        assertEquals(AppScreen.CONNECTIONS, vm.uiState.value.screen)
    }

    @Test
    fun buildWorkspaceUrl_encodesTokenAndFolder() {
        val profile = ConnectionProfile(
            name = "Local",
            type = ConnectionType.LOCAL_VM,
            host = "127.0.0.1",
            port = 3000,
            token = "abc123",
            workspacePath = "/home/droid/my project"
        )
        val url = profile.buildWorkspaceUrl()
        assertTrue(url.startsWith("http://127.0.0.1:3000/?"))
        assertTrue(url.contains("tkn=abc123"))
        assertTrue(url.contains("folder=%2Fhome%2Fdroid%2Fmy+project"))
    }

    @Test
    fun connectAndOpen_localVmHealthy_switchesToWorkspace() = runTest {
        fakeHealthChecker.nextResults.add(ConnectionHealth.Healthy(latencyMs = 12, activePort = 3000))
        val vm = createViewModel()
        val id = vm.uiState.value.profiles.first().id

        vm.connectAndOpen(id)
        advanceUntilIdle()

        assertEquals(AppScreen.WORKSPACE, vm.uiState.value.screen)
        assertEquals(id, vm.uiState.value.activeProfileId)
        assertNotNull(vm.uiState.value.activeWorkspaceUrl)
    }

    @Test
    fun connectAndOpen_localVmAsleep_autoStartsOverLocalSsh() = runTest {
        val vm = createViewModel()
        val id = vm.uiState.value.profiles.first().id
        repository.saveSshPrivateKey(id, "FAKE-ED25519-PRIVATE-KEY")

        fakeHealthChecker.nextResults.add(ConnectionHealth.VmAsleep("refused"))
        fakeHealthChecker.nextResults.add(ConnectionHealth.Healthy(latencyMs = 18, activePort = 3000))
        fakeTunnelManager.controlCommandResult = Result.success("started")

        vm.connectAndOpen(id)
        advanceUntilIdle()

        assertEquals(1, fakeTunnelManager.controlCommandsRun.size)
        assertTrue(fakeTunnelManager.controlCommandsRun.first().contains("vscode4gb-ctl start"))
        assertEquals(AppScreen.WORKSPACE, vm.uiState.value.screen)
    }

    @Test
    fun connectAndOpen_remoteSsh_opensTunnelAndConnectsOnForwardedPort() = runTest {
        val vm = createViewModel()
        val remote = ConnectionProfile(
            id = "remote-1",
            name = "Cloud Dev Box",
            type = ConnectionType.REMOTE_SSH,
            port = 3000,
            token = "tok999",
            sshHost = "dev.example.net",
            sshPort = 22,
            sshUsername = "alice"
        )
        vm.upsertProfile(remote)
        fakeTunnelManager.nextTunnelResult = Result.success(TunnelResult(localPort = 45123))
        fakeHealthChecker.nextResults.add(ConnectionHealth.Healthy(latencyMs = 45, activePort = 45123))

        vm.connectAndOpen(remote.id)
        advanceUntilIdle()

        assertEquals(AppScreen.WORKSPACE, vm.uiState.value.screen)
        assertTrue(vm.uiState.value.activeWorkspaceUrl!!.startsWith("http://127.0.0.1:45123/"))
    }

    @Test
    fun openOnboardingWizard_generatesKeysTokenAndBootstrapCommand() {
        val vm = createViewModel()
        val id = vm.uiState.value.profiles.first().id

        vm.openOnboardingWizard(id)

        val onboarding = vm.uiState.value.onboarding
        assertTrue(onboarding.isVisible)
        assertEquals("deadbeef1234", onboarding.generatedToken)
        assertTrue(onboarding.bootstrapCommand.contains("--token 'deadbeef1234'"))
        assertTrue(onboarding.bootstrapCommand.contains("--ssh-pubkey 'ssh-ed25519 AAAA_TEST'"))
        assertEquals("PRIVATE_PEM_TEST", repository.getSshPrivateKey(id))
    }

    @Test
    fun updateZoom_clampsBetween75And175() {
        val vm = createViewModel()
        val id = vm.uiState.value.profiles.first().id

        vm.updateZoom(id, 100)
        assertEquals(175, vm.uiState.value.profiles.first().zoomPercent)

        vm.updateZoom(id, -200)
        assertEquals(75, vm.uiState.value.profiles.first().zoomPercent)
    }

    @Test
    fun desktopKeyBridge_mapsConfiguredShortcutsAndRespectsToggles() {
        val cfg = ShortcutConfig(
            remapCtrlSpaceToAltSpace = true,
            forwardFunctionKeys = true,
            interceptCtrlW = true,
            interceptCtrlP = true
        )

        val intellisense = DesktopKeyBridge.mapKeyEvent(
            KeyEvent.KEYCODE_SPACE, isCtrlPressed = false, isShiftPressed = false, isAltPressed = true, config = cfg
        )
        assertNotNull(intellisense)
        assertTrue(intellisense!!.ctrlKey)
        assertEquals("Space", intellisense.code)

        val palette = DesktopKeyBridge.mapKeyEvent(
            KeyEvent.KEYCODE_P, isCtrlPressed = true, isShiftPressed = true, isAltPressed = false, config = cfg
        )
        assertNotNull(palette)
        assertEquals("P", palette!!.key)
        assertTrue(palette.ctrlKey && palette.shiftKey)

        val f11 = DesktopKeyBridge.mapKeyEvent(
            KeyEvent.KEYCODE_F11, isCtrlPressed = false, isShiftPressed = false, isAltPressed = false, config = cfg
        )
        assertNotNull(f11)
        assertEquals("F11", f11!!.key)

        val disabled = DesktopKeyBridge.mapKeyEvent(
            KeyEvent.KEYCODE_W,
            isCtrlPressed = true,
            isShiftPressed = false,
            isAltPressed = false,
            config = cfg.copy(interceptCtrlW = false)
        )
        assertNull(disabled)
    }

    @Test
    fun bootstrapCommandBuilder_escapesSingleQuotesAndIncludesBackend() {
        val cmd = BootstrapCommandBuilder.buildOneLineCommand(
            port = 3000,
            token = "tok",
            sshPort = 2222,
            publicKeyOpenSsh = "ssh-ed25519 AAAA test'key",
            backendCliValue = ServerBackend.CODE_SERVE_WEB.cliValue
        )
        assertTrue(cmd.contains("--backend 'code-serve-web'"))
        assertTrue(cmd.contains("test'\\''key"))
        assertFalse(cmd.contains("\n"))
    }

    @Test
    fun externalUrlRouter_keepsLocalhostInWebViewAndRoutesOAuthExternally() {
        assertFalse(ExternalUrlRouter.shouldOpenExternally("http://127.0.0.1:3000/?tkn=abc"))
        assertFalse(ExternalUrlRouter.shouldOpenExternally("http://localhost:3000/"))
        assertTrue(ExternalUrlRouter.shouldOpenExternally("https://github.com/login/device"))
        assertTrue(ExternalUrlRouter.shouldOpenExternally("https://login.microsoftonline.com/common/oauth2/v2.0/authorize"))
    }

    @Test
    fun connectAndOpen_localVmAsleepWithAutoWake_triggersWakeAndConnectsOnPoll() = runTest {
        val vm = createViewModel()
        val id = vm.uiState.value.profiles.first().id
        // Simulate an already-configured local VM profile (has token)
        vm.upsertProfile(vm.uiState.value.profiles.first().copy(token = "existing-token"))

        fakeHealthChecker.nextResults.add(ConnectionHealth.VmAsleep("refused"))
        fakeHealthChecker.nextResults.add(ConnectionHealth.Healthy(latencyMs = 15, activePort = 3000))

        vm.connectAndOpen(id)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.wakeTerminalRequestId > 0L)
        assertEquals(AppScreen.WORKSPACE, vm.uiState.value.screen)
        assertFalse(vm.uiState.value.isAutoWakePolling)
    }

    @Test
    fun connectAndOpen_unconfiguredLocalVmAsleep_opensOnboardingWizard() = runTest {
        val vm = createViewModel()
        val id = vm.uiState.value.profiles.first().id

        fakeHealthChecker.nextResults.add(ConnectionHealth.VmAsleep("refused"))

        vm.connectAndOpen(id)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.onboarding.isVisible)
        assertEquals(0L, vm.uiState.value.wakeTerminalRequestId)
    }

    @Test
    fun defaultKeyGeneratorService_generatesValidKeyPairAndToken() {
        val gen = dev.vscode4googlebook.ide.data.crypto.DefaultKeyGeneratorService()
        val token = gen.generateAuthToken()
        assertEquals(48, token.length)
        val pair = gen.generateEd25519KeyPair("test-comment")
        assertTrue(pair.privateKeyPem.contains("PRIVATE KEY"))
        assertTrue(pair.publicKeyOpenSsh.contains("test-comment"))
    }

    @Test
    fun httpHealthChecker_acceptsOpenVsCode302TokenRedirectWithoutCookieLoss() = runTest {
        val serverSocket = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val worker = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val client = serverSocket.accept()
                    client.use { sock ->
                        val reader = sock.getInputStream().bufferedReader()
                        val requestLine = reader.readLine() ?: ""
                        val response = if (requestLine.contains("tkn=valid")) {
                            "HTTP/1.1 302 Found\r\nLocation: /\r\nSet-Cookie: vscode-tkn=valid\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        } else {
                            "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        }
                        sock.getOutputStream().write(response.toByteArray(Charsets.UTF_8))
                        sock.getOutputStream().flush()
                    }
                }
            } catch (_: Exception) {
                // Socket closed cleanly after test
            }
        }
        worker.isDaemon = true
        worker.start()
        try {
            val checker = dev.vscode4googlebook.ide.data.network.HttpHealthChecker()
            val result = checker.check("http://127.0.0.1:$port/?tkn=valid", port)
            assertTrue("Expected Healthy on 302 token redirect, got $result", result is ConnectionHealth.Healthy)
        } finally {
            serverSocket.close()
        }
    }

    @Test
    fun buildWorkspaceUrl_emptyWorkspaceUsesEwTrue() {
        val profile = ConnectionProfile(
            name = "Local",
            token = "tok123",
            workspacePath = "/home/droid"
        )
        val url = profile.buildWorkspaceUrl(emptyWorkspace = true)
        assertTrue(url.contains("tkn=tok123"))
        assertTrue(url.contains("ew=true"))
        assertFalse(url.contains("folder="))
    }

    @Test
    fun localPopupRouter_parsesEmptyAndFolderNewWindowUrls() {
        val emptyReq = dev.vscode4googlebook.ide.ui.components.LocalPopupRouter
            .parseLocalWindowRequest("http://127.0.0.1:3000/?ew=true")
        assertNotNull(emptyReq)
        assertTrue(emptyReq!!.emptyWorkspace)
        assertNull(emptyReq.folderPath)

        val folderReq = dev.vscode4googlebook.ide.ui.components.LocalPopupRouter
            .parseLocalWindowRequest("http://localhost:3000/?folder=%2Fhome%2Fdroid%2Fapp")
        assertNotNull(folderReq)
        assertFalse(folderReq!!.emptyWorkspace)
        assertEquals("/home/droid/app", folderReq.folderPath)

        val external = dev.vscode4googlebook.ide.ui.components.LocalPopupRouter
            .parseLocalWindowRequest("https://github.com/login/device")
        assertNull(external)
    }

    @Test
    fun recordRecentFolder_deduplicatesAndCapsAtSix() {
        val vm = createViewModel()
        val id = vm.uiState.value.profiles.first().id

        for (i in 1..8) {
            vm.recordRecentFolder(id, "/home/droid/proj-$i")
        }
        vm.recordRecentFolder(id, "/home/droid/proj-5")

        val recent = vm.uiState.value.profiles.first().recentFolders
        assertEquals(6, recent.size)
        assertEquals("/home/droid/proj-5", recent.first())
    }

    @Test
    fun autoSaveProfile_persistsWithoutBannerNoise() {
        val vm = createViewModel()
        val first = vm.uiState.value.profiles.first()
        vm.autoSaveProfile(first.copy(name = "My Googlebook VM"))

        assertEquals("My Googlebook VM", vm.uiState.value.profiles.first().name)
        assertNull(vm.uiState.value.bannerMessage)
    }

    @Test
    fun cssCursorMapper_mapsEditorResizeAndPointerCursors() {
        assertEquals(
            android.view.PointerIcon.TYPE_TEXT,
            dev.vscode4googlebook.ide.ui.components.CssCursorMapper.toAndroidPointerIconType("text")
        )
        assertEquals(
            android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW,
            dev.vscode4googlebook.ide.ui.components.CssCursorMapper.toAndroidPointerIconType("ew-resize")
        )
        assertEquals(
            android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW,
            dev.vscode4googlebook.ide.ui.components.CssCursorMapper.toAndroidPointerIconType("col-resize")
        )
        assertEquals(
            android.view.PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW,
            dev.vscode4googlebook.ide.ui.components.CssCursorMapper.toAndroidPointerIconType("ns-resize")
        )
        assertEquals(
            android.view.PointerIcon.TYPE_HAND,
            dev.vscode4googlebook.ide.ui.components.CssCursorMapper.toAndroidPointerIconType("pointer")
        )
        assertEquals(
            android.view.PointerIcon.TYPE_ARROW,
            dev.vscode4googlebook.ide.ui.components.CssCursorMapper.toAndroidPointerIconType("default")
        )
    }
}

private class FakeHealthChecker : HealthChecker {
    val nextResults = ArrayDeque<ConnectionHealth>()
    override suspend fun check(urlString: String, port: Int, timeoutMs: Int): ConnectionHealth {
        return nextResults.removeFirstOrNull() ?: ConnectionHealth.Unreachable("no stub")
    }
}

private class FakeSshTunnelManager : SshTunnelManager {
    var nextTunnelResult: Result<TunnelResult> = Result.failure(IllegalStateException("not stubbed"))
    var controlCommandResult: Result<String> = Result.failure(IllegalStateException("not stubbed"))
    val controlCommandsRun = mutableListOf<String>()
    private val activePorts = mutableMapOf<String, Int>()

    override suspend fun openTunnel(
        profile: ConnectionProfile,
        privateKeyPem: String?,
        remoteControlCommand: String?
    ): Result<TunnelResult> {
        return nextTunnelResult.onSuccess { activePorts[profile.id] = it.localPort }
    }

    override suspend fun runControlCommand(
        profile: ConnectionProfile,
        privateKeyPem: String?,
        command: String
    ): Result<String> {
        controlCommandsRun += command
        return controlCommandResult
    }

    override fun getActiveLocalPort(profileId: String): Int? = activePorts[profileId]
    override fun closeTunnel(profileId: String) {
        activePorts.remove(profileId)
    }

    override fun closeAll() {
        activePorts.clear()
    }
}

private class FakeKeyGeneratorService : KeyGeneratorService {
    override fun generateAuthToken(byteLength: Int): String = "deadbeef1234"
    override fun generateEd25519KeyPair(comment: String): GeneratedSshKeyPair =
        GeneratedSshKeyPair(
            privateKeyPem = "PRIVATE_PEM_TEST",
            publicKeyOpenSsh = "ssh-ed25519 AAAA_TEST"
        )
}
