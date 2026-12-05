package dev.vscode4googlebook.ide.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vscode4googlebook.ide.data.model.ConnectionHealth
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import dev.vscode4googlebook.ide.data.model.ConnectionType
import dev.vscode4googlebook.ide.data.model.ServerBackend
import dev.vscode4googlebook.ide.ui.viewmodel.IdeUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionManagerPane(
    state: IdeUiState,
    onTextInputFocusChanged: (Boolean) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSaveProfile: (ConnectionProfile) -> Unit,
    onAutoSaveProfile: (ConnectionProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onTestConnection: (String) -> Unit,
    onRestartServer: (String) -> Unit,
    onConnect: (String) -> Unit,
    onOpenFolder: (ConnectionProfile, String) -> Unit,
    onOpenNewWindow: (ConnectionProfile) -> Unit,
    onOpenOnboarding: (String) -> Unit,
    onOpenQuickSwitcher: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onLaunchTerminal: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddWorkspaceDialog by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val isWide = maxWidth >= 600.dp

        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.widthIn(min = 88.dp)
                ) {
                    Spacer(Modifier.height(12.dp))
                    NavigationRailItem(
                        selected = true,
                        onClick = {},
                        icon = { Icon(Icons.Default.Computer, contentDescription = null) },
                        label = { Text("Hosts", maxLines = 1, softWrap = false) }
                    )
                    NavigationRailItem(
                        selected = false,
                        onClick = onOpenQuickSwitcher,
                        icon = { Icon(Icons.Default.SwapHoriz, contentDescription = null) },
                        label = { Text("Switch", maxLines = 1, softWrap = false) }
                    )
                    NavigationRailItem(
                        selected = false,
                        onClick = onLaunchTerminal,
                        icon = { Icon(Icons.Default.Terminal, contentDescription = null) },
                        label = { Text("Terminal", maxLines = 1, softWrap = false) }
                    )
                    NavigationRailItem(
                        selected = false,
                        onClick = onOpenShortcuts,
                        icon = { Icon(Icons.Default.Keyboard, contentDescription = null) },
                        label = { Text("Keys", maxLines = 1, softWrap = false) }
                    )
                }

                // Master list pane
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .padding(vertical = 12.dp)
                        .width(292.dp)
                        .fillMaxHeight()
                ) {
                    ProfileListColumn(
                        state = state,
                        onSelectProfile = onSelectProfile,
                        onAddNew = { showAddWorkspaceDialog = true },
                        onConnect = onConnect,
                        onOpenNewWindow = onOpenNewWindow,
                        onTogglePin = onTogglePin,
                        onDeleteProfile = onDeleteProfile
                    )
                }

                Spacer(Modifier.width(12.dp))

                // Ultra-Minimal Launchpad + Slide-Over Settings Sheet
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 12.dp, end = 12.dp)
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    val selected = state.selectedProfile
                    if (selected != null) {
                        WorkspaceLaunchpadPane(
                            profile = selected,
                            health = state.healthByProfile[selected.id] ?: ConnectionHealth.Idle,
                            isNetworkOnline = state.isNetworkOnline,
                            bannerMessage = state.bannerMessage,
                            onTextInputFocusChanged = onTextInputFocusChanged,
                            onAutoSaveProfile = onAutoSaveProfile,
                            onTestConnection = { onTestConnection(selected.id) },
                            onRestartServer = { onRestartServer(selected.id) },
                            onConnect = { onConnect(selected.id) },
                            onOpenFolder = { folder -> onOpenFolder(selected, folder) },
                            onOpenNewWindow = { onOpenNewWindow(selected) },
                            onOpenOnboarding = { onOpenOnboarding(selected.id) },
                            onLaunchTerminal = onLaunchTerminal
                        )
                    }
                }
            }
        } else {
            // Compact layout fallback (< 600dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    ProfileListColumn(
                        state = state,
                        onSelectProfile = onSelectProfile,
                        onAddNew = { showAddWorkspaceDialog = true },
                        onConnect = onConnect,
                        onOpenNewWindow = onOpenNewWindow,
                        onTogglePin = onTogglePin,
                        onDeleteProfile = onDeleteProfile
                    )
                }
            }
        }
    }

    AddWorkspaceDialog(
        visible = showAddWorkspaceDialog,
        onCreate = { created -> onSaveProfile(created) },
        onDismiss = { showAddWorkspaceDialog = false }
    )
}

@Composable
private fun ProfileListColumn(
    state: IdeUiState,
    onSelectProfile: (String) -> Unit,
    onAddNew: () -> Unit,
    onConnect: (String) -> Unit,
    onOpenNewWindow: (ConnectionProfile) -> Unit,
    onTogglePin: (String) -> Unit,
    onDeleteProfile: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val sorted = remember(state.profiles) {
        state.profiles.sortedWith(
            compareByDescending<ConnectionProfile> { it.pinned }
                .thenByDescending { it.lastConnectedAtMs }
                .thenBy { it.name.lowercase() }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Workspaces",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            DesktopIconTooltipButton(
                tooltip = "Add workspace",
                onClick = onAddNew
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add workspace")
            }
        }

        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(sorted, key = { it.id }) { profile ->
                ProfileRowItem(
                    profile = profile,
                    selected = profile.id == state.selectedProfile?.id,
                    health = state.healthByProfile[profile.id] ?: ConnectionHealth.Idle,
                    onClick = { onSelectProfile(profile.id) },
                    onConnect = { onConnect(profile.id) },
                    onOpenNewWindow = { onOpenNewWindow(profile) },
                    onTogglePin = { onTogglePin(profile.id) },
                    onDelete = { onDeleteProfile(profile.id) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProfileRowItem(
    profile: ConnectionProfile,
    selected: Boolean,
    health: ConnectionHealth,
    onClick: () -> Unit,
    onConnect: () -> Unit,
    onOpenNewWindow: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val containerColor = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        isHovered -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainer
    }

    Box {
        Surface(
            color = containerColor,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .minimumInteractiveComponentSize()
                .defaultMinSize(minHeight = 56.dp)
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(profile.id) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.buttons.isSecondaryPressed) {
                                menuExpanded = true
                            }
                        }
                    }
                }
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onDoubleClick = onConnect,
                    onLongClick = { menuExpanded = true }
                )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (profile.type == ConnectionType.LOCAL_VM) Icons.Default.Terminal else Icons.Default.Dns,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (profile.type == ConnectionType.LOCAL_VM) {
                            "127.0.0.1:${profile.port}"
                        } else {
                            "${profile.sshUsername}@${profile.sshHost.ifBlank { "host" }}:${profile.sshPort}"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (health is ConnectionHealth.Healthy) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Connected",
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                } else if (profile.pinned) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            DropdownMenuItem(
                text = { Text("Launch IDE") },
                leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onConnect()
                }
            )
            DropdownMenuItem(
                text = { Text("Open Blank Window") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onOpenNewWindow()
                }
            )
            DropdownMenuItem(
                text = { Text(if (profile.pinned) "Unpin" else "Pin to Top") },
                leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onTogglePin()
                }
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onDelete()
                }
            )
        }
    }
}

/**
 * Ultra-Minimal Launchpad (#1 + #2 + #4 + #5):
 * Clean Hero Header + Interactive Status Pill + ⋮ Menu + Recent Folders Cards +
 * Slide-Over Settings Sheet with Debounced Auto-Save.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkspaceLaunchpadPane(
    profile: ConnectionProfile,
    health: ConnectionHealth,
    isNetworkOnline: Boolean,
    bannerMessage: String?,
    onTextInputFocusChanged: (Boolean) -> Unit,
    onAutoSaveProfile: (ConnectionProfile) -> Unit,
    onTestConnection: () -> Unit,
    onRestartServer: () -> Unit,
    onConnect: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenNewWindow: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onLaunchTerminal: () -> Unit
) {
    var settingsSheetOpen by rememberSaveable(profile.id) { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }

    val quickFolders = remember(profile.id, profile.recentFolders, profile.workspacePath, profile.sshUsername) {
        buildList {
            addAll(profile.recentFolders)
            if (profile.workspacePath.isNotBlank() && profile.workspacePath !in this) {
                add(profile.workspacePath)
            }
            if (isEmpty() && profile.type == ConnectionType.LOCAL_VM) {
                add("/home/${profile.sshUsername.ifBlank { "droid" }}")
                add("/storage/emulated/10/Documents/antigravity")
            }
        }.distinct().take(5)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // 1. Minimal Hero Header with Interactive Status Pill, Settings Gear & ⋮ Menu
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(12.dp)) {
                        Icon(
                            imageVector = if (profile.type == ConnectionType.LOCAL_VM) Icons.Default.Terminal else Icons.Default.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        InteractiveStatusPill(
                            health = health,
                            isNetworkOnline = isNetworkOnline,
                            onClick = onTestConnection
                        )
                    }
                    Text(
                        text = if (profile.type == ConnectionType.LOCAL_VM) {
                            "${profile.serverBackend.displayLabel} · 127.0.0.1:${profile.port}"
                        } else {
                            "${profile.serverBackend.displayLabel} · ${profile.sshUsername}@${profile.sshHost}:${profile.sshPort}"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                DesktopIconTooltipButton(
                    tooltip = "Workspace settings",
                    onClick = { settingsSheetOpen = !settingsSheetOpen }
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Workspace settings")
                }

                Box {
                    DesktopIconTooltipButton(
                        tooltip = "More actions",
                        onClick = { overflowExpanded = true }
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More actions")
                    }
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false }
                    ) {
                        if (profile.type == ConnectionType.LOCAL_VM) {
                            DropdownMenuItem(
                                text = { Text("First-Time VM Setup") },
                                leadingIcon = { Icon(Icons.Default.Terminal, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    onOpenOnboarding()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Restart Server (SSH)") },
                            leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                onRestartServer()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Open Blank Window") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                onOpenNewWindow()
                            }
                        )
                    }
                }

                Button(
                    onClick = onConnect,
                    shape = CircleShape,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Launch IDE", maxLines = 1, softWrap = false)
                }
            }

            if (!bannerMessage.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = bannerMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (health is ConnectionHealth.VmAsleep) {
                            FilledTonalButton(
                                onClick = onLaunchTerminal,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Wake VM", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // 2. Recent Folders & Quick-Resume Cards
            Column(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Folders",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Click to open in a dedicated window",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    maxItemsInEachRow = 2
                ) {
                    quickFolders.forEach { folder ->
                        val title = folder.trimEnd('/').substringAfterLast('/').ifBlank { folder }
                        QuickFolderCard(
                            title = title,
                            subtitle = folder,
                            isBlank = false,
                            onClick = { onOpenFolder(folder) },
                            modifier = Modifier.weight(1f).widthIn(min = 240.dp)
                        )
                    }
                    QuickFolderCard(
                        title = "Blank Workspace",
                        subtitle = "Start with an empty VS Code window",
                        isBlank = true,
                        onClick = onOpenNewWindow,
                        modifier = Modifier.weight(1f).widthIn(min = 240.dp)
                    )
                }
            }

            // 3. Quiet Footer Card to Open Slide-Over Settings
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Connection & Security Settings",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Ports, SSH credentials, auth token, and auto-wake preferences",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { settingsSheetOpen = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Text("Configure", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // 4. Slide-Over Settings Sheet with Debounced Auto-Save
        AnimatedVisibility(
            visible = settingsSheetOpen,
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            SettingsSlideOverSheet(
                profile = profile,
                onTextInputFocusChanged = onTextInputFocusChanged,
                onAutoSaveProfile = onAutoSaveProfile,
                onClose = { settingsSheetOpen = false }
            )
        }
    }
}

@Composable
private fun QuickFolderCard(
    title: String,
    subtitle: String,
    isBlank: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isHovered) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 76.dp)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (isBlank) Icons.Default.AddBox else Icons.Default.FolderOpen,
                contentDescription = null,
                tint = if (isBlank) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = if (isBlank) FontFamily.SansSerif else FontFamily.Monospace
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun InteractiveStatusPill(
    health: ConnectionHealth,
    isNetworkOnline: Boolean,
    onClick: () -> Unit
) {
    val (dotColor, label) = when {
        !isNetworkOnline -> MaterialTheme.colorScheme.error to "Offline"
        health is ConnectionHealth.Healthy -> MaterialTheme.colorScheme.tertiary to "Online · ${health.latencyMs} ms"
        health is ConnectionHealth.Checking -> MaterialTheme.colorScheme.primary to "Checking..."
        health is ConnectionHealth.Tunneling -> MaterialTheme.colorScheme.primary to "Connecting..."
        health is ConnectionHealth.VmAsleep -> MaterialTheme.colorScheme.error to "VM Asleep"
        health is ConnectionHealth.Unreachable -> MaterialTheme.colorScheme.error to "Unreachable"
        else -> MaterialTheme.colorScheme.onSurfaceVariant to "Check Status"
    }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .clip(CircleShape)
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 48.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!isNetworkOnline) {
                Icon(Icons.Default.WifiOff, contentDescription = null, tint = dotColor, modifier = Modifier.size(14.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSlideOverSheet(
    profile: ConnectionProfile,
    onTextInputFocusChanged: (Boolean) -> Unit,
    onAutoSaveProfile: (ConnectionProfile) -> Unit,
    onClose: () -> Unit
) {
    var name by rememberSaveable(profile.id) { mutableStateOf(profile.name) }
    var type by rememberSaveable(profile.id) { mutableStateOf(profile.type) }
    var serverBackend by rememberSaveable(profile.id) { mutableStateOf(profile.serverBackend) }
    var autoWakeVm by rememberSaveable(profile.id) { mutableStateOf(profile.autoWakeVm) }
    var host by rememberSaveable(profile.id) { mutableStateOf(profile.host) }
    var portText by rememberSaveable(profile.id) { mutableStateOf(profile.port.toString()) }
    var token by rememberSaveable(profile.id) { mutableStateOf(profile.token) }
    var sshHost by rememberSaveable(profile.id) { mutableStateOf(profile.sshHost) }
    var sshPortText by rememberSaveable(profile.id) { mutableStateOf(profile.sshPort.toString()) }
    var sshUser by rememberSaveable(profile.id) { mutableStateOf(profile.sshUsername) }
    var sshUseKey by rememberSaveable(profile.id) { mutableStateOf(profile.sshUseKeyAuth) }
    var sshPassword by rememberSaveable(profile.id) { mutableStateOf(profile.sshPassword) }
    var workspacePath by rememberSaveable(profile.id) { mutableStateOf(profile.workspacePath) }
    var showAdvanced by rememberSaveable(profile.id) { mutableStateOf(false) }
    var saveStatus by remember(profile.id) { mutableStateOf("All changes saved") }

    val editedProfile = profile.copy(
        name = name.trim(),
        type = type,
        serverBackend = serverBackend,
        autoWakeVm = autoWakeVm,
        host = host.trim().ifBlank { "127.0.0.1" },
        port = portText.toIntOrNull() ?: 3000,
        token = token.trim(),
        sshHost = sshHost.trim(),
        sshPort = sshPortText.toIntOrNull() ?: if (type == ConnectionType.LOCAL_VM) 2222 else 22,
        sshUsername = sshUser.trim(),
        sshUseKeyAuth = sshUseKey,
        sshPassword = sshPassword,
        workspacePath = workspacePath.trim()
    )

    // Debounced Auto-Save (#5) — zero Save button clutter
    LaunchedEffect(editedProfile) {
        if (editedProfile != profile) {
            saveStatus = "Saving..."
            delay(450)
            if (editedProfile.isValid()) {
                onAutoSaveProfile(editedProfile)
                saveStatus = "All changes saved"
            } else {
                saveStatus = "Incomplete fields"
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .fillMaxHeight()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sheet Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Workspace Settings",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                DesktopIconTooltipButton(tooltip = "Close settings", onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close settings")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Scrollable Settings Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = type == ConnectionType.LOCAL_VM,
                        onClick = { type = ConnectionType.LOCAL_VM },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Local VM", maxLines = 1, softWrap = false)
                    }
                    SegmentedButton(
                        selected = type == ConnectionType.REMOTE_SSH,
                        onClick = { type = ConnectionType.REMOTE_SSH },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Remote SSH", maxLines = 1, softWrap = false)
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = serverBackend == ServerBackend.OPENVSCODE,
                        onClick = { serverBackend = ServerBackend.OPENVSCODE },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("OpenVSCode", maxLines = 1, softWrap = false)
                    }
                    SegmentedButton(
                        selected = serverBackend == ServerBackend.CODE_SERVE_WEB,
                        onClick = { serverBackend = ServerBackend.CODE_SERVE_WEB },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("code serve-web", maxLines = 1, softWrap = false)
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Workspace Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                )

                if (type == ConnectionType.LOCAL_VM) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit) },
                        label = { Text("Server Port") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                    )
                    OutlinedTextField(
                        value = workspacePath,
                        onValueChange = { workspacePath = it },
                        label = { Text("Default Folder") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                    )
                } else {
                    OutlinedTextField(
                        value = sshHost,
                        onValueChange = { sshHost = it },
                        label = { Text("SSH Host / IP") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = sshUser,
                            onValueChange = { sshUser = it },
                            label = { Text("SSH User") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(2f)
                                .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                        )
                        OutlinedTextField(
                            value = sshPortText,
                            onValueChange = { sshPortText = it.filter(Char::isDigit) },
                            label = { Text("SSH Port") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                        )
                    }
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit) },
                        label = { Text("Remote IDE Port") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                    )
                }

                // Collapsible Advanced & Security inside sheet
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { showAdvanced = !showAdvanced }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Advanced & Security",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null
                            )
                        }

                        AnimatedVisibility(visible = showAdvanced) {
                            Column(
                                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OutlinedTextField(
                                    value = token,
                                    onValueChange = { token = it },
                                    label = { Text("Connection Token (Keystore)") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                                )

                                if (type == ConnectionType.LOCAL_VM) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Auto-wake VM", style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = autoWakeVm, onCheckedChange = { autoWakeVm = it })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = host,
                                            onValueChange = { host = it },
                                            label = { Text("Host") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                                        )
                                        OutlinedTextField(
                                            value = sshPortText,
                                            onValueChange = { sshPortText = it.filter(Char::isDigit) },
                                            label = { Text("SSH Port") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("SSH Key Auth", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = sshUseKey, onCheckedChange = { sshUseKey = it })
                                }

                                if (!sshUseKey) {
                                    OutlinedTextField(
                                        value = sshPassword,
                                        onValueChange = { sshPassword = it },
                                        label = { Text("SSH Password") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onFocusChanged { onTextInputFocusChanged(it.isFocused) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quiet Auto-Save Footer
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = saveStatus,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    text = "Auto-save on",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
