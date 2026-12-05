package dev.vscode4googlebook.ide.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import dev.vscode4googlebook.ide.data.model.ConnectionType
import dev.vscode4googlebook.ide.data.model.ShortcutConfig

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddWorkspaceDialog(
    visible: Boolean,
    onCreate: (ConnectionProfile) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val focusRequester = remember { FocusRequester() }
    var name by rememberSaveable { mutableStateOf("Remote Dev Server") }
    var type by rememberSaveable { mutableStateOf(ConnectionType.REMOTE_SSH) }
    var sshHost by rememberSaveable { mutableStateOf("") }
    var sshPort by rememberSaveable { mutableStateOf("22") }
    var sshUser by rememberSaveable { mutableStateOf("ubuntu") }
    var serverPort by rememberSaveable { mutableStateOf("3000") }
    var errorText by rememberSaveable { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Add Workspace", style = MaterialTheme.typography.titleLarge)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == ConnectionType.REMOTE_SSH,
                        onClick = {
                            type = ConnectionType.REMOTE_SSH
                            if (name == "Local Linux VM") name = "Remote Dev Server"
                            errorText = null
                        },
                        label = { Text("Remote SSH Server") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    FilterChip(
                        selected = type == ConnectionType.LOCAL_VM,
                        onClick = {
                            type = ConnectionType.LOCAL_VM
                            if (name == "Remote Dev Server") name = "Local Linux VM"
                            errorText = null
                        },
                        label = { Text("Local Linux VM") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorText = null },
                    label = { Text("Workspace Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (type == ConnectionType.REMOTE_SSH) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = sshHost,
                            onValueChange = { sshHost = it; errorText = null },
                            label = { Text("Server Host / IP") },
                            placeholder = { Text("dev.example.com or 10.0.0.5") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = sshPort,
                            onValueChange = { sshPort = it.filter(Char::isDigit) },
                            label = { Text("SSH Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = sshUser,
                            onValueChange = { sshUser = it; errorText = null },
                            label = { Text("SSH Username") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = serverPort,
                            onValueChange = { serverPort = it.filter(Char::isDigit) },
                            label = { Text("IDE Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = serverPort,
                        onValueChange = { serverPort = it.filter(Char::isDigit) },
                        label = { Text("OpenVSCode Port") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val profile = ConnectionProfile(
                                name = name.trim(),
                                type = type,
                                host = "127.0.0.1",
                                port = serverPort.toIntOrNull() ?: 3000,
                                sshHost = if (type == ConnectionType.REMOTE_SSH) sshHost.trim() else "127.0.0.1",
                                sshPort = if (type == ConnectionType.REMOTE_SSH) (sshPort.toIntOrNull() ?: 22) else 2222,
                                sshUsername = if (type == ConnectionType.REMOTE_SSH) sshUser.trim() else "droid",
                                sshUseKeyAuth = true
                            )
                            if (!profile.isValid()) {
                                errorText = if (type == ConnectionType.REMOTE_SSH) {
                                    "Enter a name, server host/IP, and SSH username."
                                } else {
                                    "Enter a valid workspace name and port."
                                }
                            } else {
                                onCreate(profile)
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Text("Create Workspace", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LaunchWorkspaceDialog(
    profile: ConnectionProfile?,
    onOpenFolder: (ConnectionProfile, String) -> Unit,
    onOpenBlankWorkspace: (ConnectionProfile) -> Unit,
    onDismiss: () -> Unit
) {
    if (profile == null) return
    val focusRequester = remember { FocusRequester() }
    var folderPath by rememberSaveable(profile.id) {
        mutableStateOf(profile.workspacePath.ifBlank { "/home/${profile.sshUsername.ifBlank { "droid" }}" })
    }
    val suggestedPaths = remember(profile.id, profile.workspacePath, profile.sshUsername) {
        buildList {
            if (profile.workspacePath.isNotBlank()) add(profile.workspacePath)
            add("/home/${profile.sshUsername.ifBlank { "droid" }}")
            add("/storage/emulated/10/Documents")
            add("/storage/emulated/10/Documents/antigravity")
        }.distinct()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Open Workspace in New Window",
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                Text(
                    text = "Choose a folder on ${profile.name} to open in a dedicated VS Code window, or start with a blank workspace.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = folderPath,
                    onValueChange = { folderPath = it },
                    label = { Text("Folder Path") },
                    placeholder = { Text("/home/droid/my-project") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestedPaths.forEach { path ->
                        FilterChip(
                            selected = folderPath == path,
                            onClick = { folderPath = path },
                            label = { Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenBlankWorkspace(profile)
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(Icons.Default.AddBox, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Blank Workspace", maxLines = 1, softWrap = false)
                    }

                    Spacer(Modifier.weight(1f))

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Cancel")
                    }

                    Button(
                        onClick = {
                            val chosen = folderPath.trim()
                            onDismiss()
                            if (chosen.isBlank()) {
                                onOpenBlankWorkspace(profile)
                            } else {
                                onOpenFolder(profile, chosen)
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Open Folder", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
fun QuickWorkspaceSwitcherDialog(
    visible: Boolean,
    profiles: List<ConnectionProfile>,
    onSelectConnect: (ConnectionProfile) -> Unit,
    onOpenNewWindow: (ConnectionProfile) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val focusRequester = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Quick Workspace Switcher", style = MaterialTheme.typography.titleLarge)

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(profiles, key = { it.id }) { profile ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 52.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { onSelectConnect(profile) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (profile.type == ConnectionType.LOCAL_VM) Icons.Default.Terminal else Icons.Default.Dns,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = profile.workspacePath.ifBlank { "Port ${profile.port}" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                DesktopIconTooltipButton(
                                    tooltip = "Open in new window",
                                    onClick = {
                                        onDismiss()
                                        onOpenNewWindow(profile)
                                    }
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = "Open in new window")
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
fun ShortcutSettingsDialog(
    visible: Boolean,
    config: ShortcutConfig,
    onUpdate: (ShortcutConfig) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val focusRequester = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Desktop Keyboard Shortcuts", style = MaterialTheme.typography.titleLarge)

                ShortcutToggleRow(
                    title = "Remap Alt+Space to Ctrl+Space",
                    subtitle = "Triggers IntelliSense when Android intercepts Ctrl+Space",
                    checked = config.remapCtrlSpaceToAltSpace,
                    onCheckedChange = { onUpdate(config.copy(remapCtrlSpaceToAltSpace = it)) }
                )

                ShortcutToggleRow(
                    title = "Forward Function Keys (F1–F12)",
                    subtitle = "Send function keys directly to OpenVSCode Server",
                    checked = config.forwardFunctionKeys,
                    onCheckedChange = { onUpdate(config.copy(forwardFunctionKeys = it)) }
                )

                ShortcutToggleRow(
                    title = "Intercept Ctrl+W for Editor Tabs",
                    subtitle = "Prevent WebView from losing tab-close shortcuts",
                    checked = config.interceptCtrlW,
                    onCheckedChange = { onUpdate(config.copy(interceptCtrlW = it)) }
                )

                ShortcutToggleRow(
                    title = "Intercept Ctrl+P / Ctrl+Shift+P",
                    subtitle = "Guarantee Quick Open and Command Palette delivery",
                    checked = config.interceptCtrlP,
                    onCheckedChange = { onUpdate(config.copy(interceptCtrlP = it)) }
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
