package dev.vscode4googlebook.ide

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.vscode4googlebook.ide.data.crypto.GeneratedSshKeyPair
import dev.vscode4googlebook.ide.data.crypto.InMemorySecretStore
import dev.vscode4googlebook.ide.data.crypto.KeyGeneratorService
import dev.vscode4googlebook.ide.data.model.ConnectionHealth
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import dev.vscode4googlebook.ide.data.network.HealthChecker
import dev.vscode4googlebook.ide.data.network.SshTunnelManager
import dev.vscode4googlebook.ide.data.network.TunnelResult
import dev.vscode4googlebook.ide.data.repository.FileProfileRepository
import dev.vscode4googlebook.ide.ui.theme.VSCode4GooglebookTheme
import dev.vscode4googlebook.ide.ui.viewmodel.IdeViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class DesktopUiRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildVm(): IdeViewModel {
        val repo = FileProfileRepository(
            storageFile = File(tempFolder.root, "ui_profiles.json"),
            secretStore = InMemorySecretStore()
        )
        val checker = object : HealthChecker {
            override suspend fun check(urlString: String, port: Int, timeoutMs: Int) =
                ConnectionHealth.Healthy(10L, port)
        }
        val ssh = object : SshTunnelManager {
            override suspend fun openTunnel(
                profile: ConnectionProfile,
                privateKeyPem: String?,
                remoteControlCommand: String?
            ) = Result.success(TunnelResult(44000))

            override suspend fun runControlCommand(
                profile: ConnectionProfile,
                privateKeyPem: String?,
                command: String
            ) = Result.success("ok")

            override fun getActiveLocalPort(profileId: String): Int? = null
            override fun closeTunnel(profileId: String) = Unit
            override fun closeAll() = Unit
        }
        val keys = object : KeyGeneratorService {
            override fun generateAuthToken(byteLength: Int) = "tok123456"
            override fun generateEd25519KeyPair(comment: String) =
                GeneratedSshKeyPair("PRIV", "ssh-ed25519 AAAA_UI_TEST")
        }
        return IdeViewModel(repo, checker, ssh, keys)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun desktopViewport_showsRailWorkspacesAndLaunchCta() {
        val vm = buildVm()
        composeTestRule.setContent {
            VSCode4GooglebookTheme(dynamicColor = false) {
                IdeAppRoot(
                    viewModel = vm,
                    onLaunchTerminal = {},
                    onOpenNewWindow = { _, _, _ -> },
                    onRequestFileChooser = { _, _ -> },
                    onDownloadRequested = { _, _, _, _ -> },
                    onRequestFullscreen = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Workspaces").assertIsDisplayed()
        composeTestRule.onNodeWithText("Launch IDE").assertIsDisplayed()
        composeTestRule.onNodeWithText("Recent Folders").assertIsDisplayed()
        composeTestRule.onNodeWithText("Blank Workspace").assertIsDisplayed()
        composeTestRule.onNodeWithText("Check Status").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun onboardingDialog_opensAndDismissesOnEscape() {
        val vm = buildVm()
        composeTestRule.setContent {
            VSCode4GooglebookTheme(dynamicColor = false) {
                IdeAppRoot(
                    viewModel = vm,
                    onLaunchTerminal = {},
                    onOpenNewWindow = { _, _, _ -> },
                    onRequestFileChooser = { _, _ -> },
                    onDownloadRequested = { _, _, _, _ -> },
                    onRequestFullscreen = {}
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("More actions").performClick()
        composeTestRule.onNodeWithText("First-Time VM Setup").performClick()
        composeTestRule.onNodeWithText("First-Time Linux VM Setup").assertIsDisplayed()
        composeTestRule.onNodeWithText("Setup Steps").assertIsDisplayed()
        composeTestRule.onNodeWithText("Copy Command").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open Terminal").assertIsDisplayed()

        composeTestRule.onNodeWithText("First-Time Linux VM Setup").performKeyInput {
            pressKey(Key.Escape)
        }
        composeTestRule.onNodeWithText("First-Time Linux VM Setup").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun compactViewport_rendersWorkspacesListCleanly() {
        val vm = buildVm()
        composeTestRule.setContent {
            VSCode4GooglebookTheme(dynamicColor = false) {
                IdeAppRoot(
                    viewModel = vm,
                    onLaunchTerminal = {},
                    onOpenNewWindow = { _, _, _ -> },
                    onRequestFileChooser = { _, _ -> },
                    onDownloadRequested = { _, _, _, _ -> },
                    onRequestFullscreen = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Workspaces").assertIsDisplayed()
        composeTestRule.onNodeWithText("Local Linux VM").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun launchIde_configuredProfile_opensWorkspaceFolderPickerAndLaunchesNewWindow() {
        val vm = buildVm()
        val first = vm.uiState.value.profiles.first()
        vm.upsertProfile(first.copy(token = "valid-token"))

        var launchedEmpty = false
        composeTestRule.setContent {
            VSCode4GooglebookTheme(dynamicColor = false) {
                IdeAppRoot(
                    viewModel = vm,
                    onLaunchTerminal = {},
                    onOpenNewWindow = { _, _, empty -> launchedEmpty = empty },
                    onRequestFileChooser = { _, _ -> },
                    onDownloadRequested = { _, _, _, _ -> },
                    onRequestFullscreen = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Launch IDE").performClick()
        composeTestRule.onNodeWithText("Open Workspace in New Window").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Blank Workspace").onLast().performClick()
        assert(launchedEmpty)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun addWorkspaceButton_createsRemoteSshWorkspaceAndAdvancedStartsCollapsed() {
        val vm = buildVm()
        composeTestRule.setContent {
            VSCode4GooglebookTheme(dynamicColor = false) {
                IdeAppRoot(
                    viewModel = vm,
                    onLaunchTerminal = {},
                    onOpenNewWindow = { _, _, _ -> },
                    onRequestFileChooser = { _, _ -> },
                    onDownloadRequested = { _, _, _, _ -> },
                    onRequestFullscreen = {}
                )
            }
        }

        // Settings sheet is closed by default on the minimal launchpad
        composeTestRule.onNodeWithText("Workspace Settings").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Workspace settings").performClick()
        composeTestRule.onNodeWithText("Workspace Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("All changes saved").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Close settings").performClick()

        // Add a new Remote SSH workspace via the + button
        composeTestRule.onNodeWithContentDescription("Add workspace").performClick()
        composeTestRule.onNodeWithText("Server Host / IP").performTextInput("10.0.0.42")
        composeTestRule.onNodeWithText("Create Workspace").performClick()

        assert(vm.uiState.value.profiles.size == 2)
        assert(vm.uiState.value.profiles.any { it.sshHost == "10.0.0.42" })
    }
}
