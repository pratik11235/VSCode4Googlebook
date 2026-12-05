package dev.vscode4googlebook.ide.data.model

import kotlinx.serialization.Serializable
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

@Serializable
enum class ConnectionType {
    LOCAL_VM,
    REMOTE_SSH
}

@Serializable
enum class ServerBackend(val cliValue: String, val displayLabel: String) {
    OPENVSCODE("openvscode", "OpenVSCode Server"),
    CODE_SERVE_WEB("code-serve-web", "Official code serve-web")
}

@Serializable
data class ConnectionProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: ConnectionType = ConnectionType.LOCAL_VM,
    val serverBackend: ServerBackend = ServerBackend.OPENVSCODE,
    val host: String = "127.0.0.1",
    val port: Int = 3000,
    val token: String = "",
    val sshHost: String = "127.0.0.1",
    val sshPort: Int = 2222,
    val sshUsername: String = "droid",
    val sshUseKeyAuth: Boolean = true,
    val sshPassword: String = "",
    val workspacePath: String = "",
    val recentFolders: List<String> = emptyList(),
    val zoomPercent: Int = 100,
    val autoWakeVm: Boolean = true,
    val pinned: Boolean = false,
    val lastConnectedAtMs: Long = 0L
) {
    /**
     * Builds the OpenVSCode Server URL for either a direct local VM port
     * or a dynamically assigned local SSH tunnel port.
     *
     * @param effectivePort Localhost port (direct or SSH-forwarded).
     * @param folderOverride Optional folder path overriding [workspacePath].
     * @param emptyWorkspace When true, opens an empty workspace (`ew=true`) ignoring default folders.
     */
    fun buildWorkspaceUrl(
        effectivePort: Int = port,
        folderOverride: String? = null,
        emptyWorkspace: Boolean = false
    ): String {
        val targetHost = if (type == ConnectionType.REMOTE_SSH) "127.0.0.1" else host.trim()
        val params = mutableListOf<String>()
        if (token.isNotBlank()) {
            params += "tkn=${URLEncoder.encode(token.trim(), StandardCharsets.UTF_8.name())}"
        }
        if (emptyWorkspace) {
            params += "ew=true"
        } else {
            val targetFolder = (folderOverride ?: workspacePath).trim()
            if (targetFolder.isNotBlank()) {
                params += "folder=${URLEncoder.encode(targetFolder, StandardCharsets.UTF_8.name())}"
            }
        }
        val query = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        return "http://$targetHost:$effectivePort/$query"
    }

    fun isValid(): Boolean {
        if (name.isBlank()) return false
        if (port !in 1..65535) return false
        return when (type) {
            ConnectionType.LOCAL_VM -> host.isNotBlank()
            ConnectionType.REMOTE_SSH -> sshHost.isNotBlank() && sshPort in 1..65535 && sshUsername.isNotBlank()
        }
    }
}

sealed interface ConnectionHealth {
    data object Idle : ConnectionHealth
    data object Checking : ConnectionHealth
    data object Tunneling : ConnectionHealth
    data class Healthy(val latencyMs: Long, val activePort: Int) : ConnectionHealth
    data class VmAsleep(val message: String) : ConnectionHealth
    data class Unreachable(val reason: String) : ConnectionHealth
}

@Serializable
data class ShortcutConfig(
    val remapCtrlSpaceToAltSpace: Boolean = true,
    val forwardFunctionKeys: Boolean = true,
    val interceptCtrlW: Boolean = true,
    val interceptCtrlP: Boolean = true
)
