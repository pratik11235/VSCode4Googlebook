package dev.vscode4googlebook.ide

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vscode4googlebook.ide.data.crypto.AndroidKeystoreSecretStore
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import dev.vscode4googlebook.ide.data.network.BootstrapCommandBuilder
import dev.vscode4googlebook.ide.data.network.HttpHealthChecker
import dev.vscode4googlebook.ide.data.network.JschSshTunnelManager
import dev.vscode4googlebook.ide.data.repository.FileProfileRepository
import dev.vscode4googlebook.ide.ui.components.ConnectionManagerPane
import dev.vscode4googlebook.ide.ui.components.LaunchWorkspaceDialog
import dev.vscode4googlebook.ide.ui.components.LocalWindowRequest
import dev.vscode4googlebook.ide.ui.components.OnboardingWizardDialog
import dev.vscode4googlebook.ide.ui.components.QuickWorkspaceSwitcherDialog
import dev.vscode4googlebook.ide.ui.components.ShortcutSettingsDialog
import dev.vscode4googlebook.ide.ui.components.WebViewIdeHost
import dev.vscode4googlebook.ide.ui.theme.VSCode4GooglebookTheme
import dev.vscode4googlebook.ide.ui.viewmodel.AppScreen
import dev.vscode4googlebook.ide.ui.viewmodel.IdeViewModel
import java.io.File

open class MainActivity : ComponentActivity() {

    private lateinit var viewModel: IdeViewModel
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            when {
                data?.clipData != null -> {
                    val clip = data.clipData!!
                    Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
                }
                data?.data != null -> arrayOf(data.data!!)
                else -> emptyArray()
            }
        } else {
            emptyArray()
        }
        pendingFileCallback?.onReceiveValue(uris)
        pendingFileCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val repository = FileProfileRepository(
            storageFile = File(filesDir, "profiles.json"),
            secretStore = AndroidKeystoreSecretStore(applicationContext)
        )
        viewModel = IdeViewModel(
            repository = repository,
            healthChecker = HttpHealthChecker(),
            sshTunnelManager = JschSshTunnelManager()
        )

        registerNetworkObserver()

        val initialProfileId = intent?.getStringExtra(EXTRA_PROFILE_ID)
        val initialFolder = intent?.getStringExtra(EXTRA_WORKSPACE_FOLDER)
        val initialEmpty = intent?.getBooleanExtra(EXTRA_EMPTY_WORKSPACE, false) ?: false
        if (savedInstanceState == null && !initialProfileId.isNullOrBlank()) {
            val windowLabel = when {
                initialEmpty -> "VSCode — Blank Workspace"
                !initialFolder.isNullOrBlank() -> "VSCode — ${initialFolder.substringAfterLast('/').ifBlank { initialFolder }}"
                else -> "VSCode4Googlebook"
            }
            title = windowLabel
            viewModel.connectAndOpen(
                profileId = initialProfileId,
                folderOverride = initialFolder,
                emptyWorkspace = initialEmpty
            )
        }

        setContent {
            VSCode4GooglebookTheme {
                IdeAppRoot(
                    viewModel = viewModel,
                    onLaunchTerminal = { launchAndroidTerminal() },
                    onOpenExternalUrl = { url -> openExternalUrl(url) },
                    onOpenNewWindow = { profile, folder, empty ->
                        openWorkspaceInNewWindow(profile, folder, empty)
                    },
                    onRequestFileChooser = { callback, params -> launchFileChooser(callback, params) },
                    onDownloadRequested = { url, ua, disp, mime -> enqueueDownload(url, ua, disp, mime) },
                    onRequestFullscreen = { enter -> togglePlatformFullscreen(enter) }
                )
            }
        }
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>?,
        menu: Menu?,
        deviceId: Int
    ) {
        val group = KeyboardShortcutGroup(
            "VSCode4Googlebook",
            listOf(
                KeyboardShortcutInfo("Quick Workspace Switcher", KeyEvent.KEYCODE_O, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON),
                KeyboardShortcutInfo("Toggle Fullscreen", KeyEvent.KEYCODE_F11, 0),
                KeyboardShortcutInfo("Zoom In", KeyEvent.KEYCODE_EQUALS, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Zoom Out", KeyEvent.KEYCODE_MINUS, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Quick Open (VS Code)", KeyEvent.KEYCODE_P, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Command Palette (VS Code)", KeyEvent.KEYCODE_P, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
            )
        )
        data?.add(group)
    }

    private fun registerNetworkObserver() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                viewModel.setNetworkOnline(true)
            }

            override fun onLost(network: Network) {
                viewModel.setNetworkOnline(false)
            }
        }
        networkCallback = cb
        runCatching { cm.registerDefaultNetworkCallback(cb) }
    }

    private fun launchAndroidTerminal() {
        val intent = BootstrapCommandBuilder.createLaunchTerminalIntent(this)
        if (intent != null) {
            startActivity(intent)
        } else {
            Toast.makeText(
                this,
                "Android Terminal app not found. Open your Linux VM terminal and paste the copied command.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    private fun openWorkspaceInNewWindow(
        profile: ConnectionProfile,
        folderPath: String? = null,
        emptyWorkspace: Boolean = false
    ) {
        val intent = Intent(this, WorkspaceWindowActivity::class.java).apply {
            putExtra(EXTRA_PROFILE_ID, profile.id)
            if (!folderPath.isNullOrBlank()) {
                putExtra(EXTRA_WORKSPACE_FOLDER, folderPath)
            }
            putExtra(EXTRA_EMPTY_WORKSPACE, emptyWorkspace)
            addFlags(
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            )
        }
        startActivity(intent)
    }

    private fun launchFileChooser(
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams
    ) {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = callback
        val intent = runCatching { params.createIntent() }.getOrElse {
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
        }
        fileChooserLauncher.launch(intent)
    }

    private fun enqueueDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
        runCatching {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                addRequestHeader("User-Agent", userAgent)
                val filename = URLUtil.guessFileName(url, contentDisposition, mimeType)
                setTitle(filename)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            }
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(this, "Downloading file...", Toast.LENGTH_SHORT).show()
        }
    }

    private fun togglePlatformFullscreen(enter: Boolean) {
        if (Build.VERSION.SDK_INT >= 35) {
            val mode = if (enter) Activity.FULLSCREEN_MODE_REQUEST_ENTER else Activity.FULLSCREEN_MODE_REQUEST_EXIT
            runCatching { requestFullscreenMode(mode, null) }
        }
    }

    override fun onDestroy() {
        networkCallback?.let { cb ->
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        const val EXTRA_WORKSPACE_FOLDER = "extra_workspace_folder"
        const val EXTRA_EMPTY_WORKSPACE = "extra_empty_workspace"
    }
}

class WorkspaceWindowActivity : MainActivity()

@Composable
fun IdeAppRoot(
    viewModel: IdeViewModel,
    onLaunchTerminal: () -> Unit,
    onOpenExternalUrl: (String) -> Unit = {},
    onOpenNewWindow: (ConnectionProfile, String?, Boolean) -> Unit,
    onRequestFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Unit,
    onDownloadRequested: (String, String, String, String) -> Unit,
    onRequestFullscreen: (Boolean) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isTextInputFocused by rememberSaveable { mutableStateOf(false) }
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var launchPickerProfileId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(state.wakeTerminalRequestId) {
        if (state.wakeTerminalRequestId > 0L) {
            onLaunchTerminal()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (event.key == Key.F11) {
                    isFullscreen = !isFullscreen
                    onRequestFullscreen(isFullscreen)
                    return@onPreviewKeyEvent true
                }
                // Respect Compose text-input focus before handling global app shortcuts
                if (isTextInputFocused) return@onPreviewKeyEvent false

                if (event.isCtrlPressed && event.isShiftPressed && event.key == Key.O) {
                    viewModel.setQuickSwitcherVisible(!state.showQuickSwitcher)
                    return@onPreviewKeyEvent true
                }
                if (event.isCtrlPressed && event.key == Key.Equals) {
                    state.activeProfile?.let { viewModel.updateZoom(it.id, 10) }
                    return@onPreviewKeyEvent true
                }
                if (event.isCtrlPressed && event.key == Key.Minus) {
                    state.activeProfile?.let { viewModel.updateZoom(it.id, -10) }
                    return@onPreviewKeyEvent true
                }
                false
            }
    ) {
        when (state.screen) {
            AppScreen.CONNECTIONS -> {
                ConnectionManagerPane(
                    state = state,
                    onTextInputFocusChanged = { isTextInputFocused = it },
                    onSelectProfile = viewModel::selectProfile,
                    onSaveProfile = viewModel::upsertProfile,
                    onAutoSaveProfile = viewModel::autoSaveProfile,
                    onDeleteProfile = viewModel::deleteProfile,
                    onTogglePin = viewModel::togglePinned,
                    onTestConnection = viewModel::testConnection,
                    onRestartServer = viewModel::restartServerViaSsh,
                    onConnect = { profileId ->
                        val target = state.profiles.firstOrNull { it.id == profileId }
                        if (target != null && target.type == dev.vscode4googlebook.ide.data.model.ConnectionType.LOCAL_VM && target.token.isBlank()) {
                            viewModel.openOnboardingWizard(profileId)
                        } else {
                            launchPickerProfileId = profileId
                        }
                    },
                    onOpenFolder = { profile, folder ->
                        viewModel.recordRecentFolder(profile.id, folder)
                        onOpenNewWindow(profile, folder, false)
                    },
                    onOpenNewWindow = { profile ->
                        onOpenNewWindow(profile, null, true)
                    },
                    onOpenOnboarding = viewModel::openOnboardingWizard,
                    onOpenQuickSwitcher = { viewModel.setQuickSwitcherVisible(true) },
                    onOpenShortcuts = { viewModel.setShortcutDialogVisible(true) },
                    onLaunchTerminal = onLaunchTerminal
                )
            }

            AppScreen.WORKSPACE -> {
                val activeProfile = state.activeProfile
                val activeUrl = state.activeWorkspaceUrl
                if (activeProfile != null && !activeUrl.isNullOrBlank()) {
                    WebViewIdeHost(
                        profile = activeProfile,
                        workspaceUrl = activeUrl,
                        shortcutConfig = state.shortcutConfig,
                        onLaunchTerminal = onLaunchTerminal,
                        onOpenExternalUrl = onOpenExternalUrl,
                        onOpenLocalWindowRequest = { req: LocalWindowRequest ->
                            onOpenNewWindow(activeProfile, req.folderPath, req.emptyWorkspace)
                        },
                        onRequestFileChooser = onRequestFileChooser,
                        onDownloadRequested = onDownloadRequested
                    )
                } else {
                    viewModel.returnToConnections()
                }
            }
        }

        val pickerProfile = state.profiles.firstOrNull { it.id == launchPickerProfileId }
        LaunchWorkspaceDialog(
            profile = pickerProfile,
            onOpenFolder = { profile, folder ->
                viewModel.recordRecentFolder(profile.id, folder)
                onOpenNewWindow(profile, folder, false)
            },
            onOpenBlankWorkspace = { profile ->
                onOpenNewWindow(profile, null, true)
            },
            onDismiss = { launchPickerProfileId = null }
        )

        OnboardingWizardDialog(
            state = state.onboarding,
            onCopySuccess = {},
            onLaunchTerminal = onLaunchTerminal,
            onStartPolling = { viewModel.startOnboardingPoll() },
            onDismiss = viewModel::dismissOnboardingWizard
        )

        QuickWorkspaceSwitcherDialog(
            visible = state.showQuickSwitcher,
            profiles = state.profiles,
            onSelectConnect = { profile ->
                viewModel.setQuickSwitcherVisible(false)
                launchPickerProfileId = profile.id
            },
            onOpenNewWindow = { profile -> onOpenNewWindow(profile, null, true) },
            onDismiss = { viewModel.setQuickSwitcherVisible(false) }
        )

        ShortcutSettingsDialog(
            visible = state.showShortcutDialog,
            config = state.shortcutConfig,
            onUpdate = viewModel::updateShortcutConfig,
            onDismiss = { viewModel.setShortcutDialogVisible(false) }
        )
    }
}
