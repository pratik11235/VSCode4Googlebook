package dev.vscode4googlebook.ide.data.network

import android.content.Context
import android.content.Intent
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import dev.vscode4googlebook.ide.data.model.ConnectionHealth
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

interface HealthChecker {
    suspend fun check(urlString: String, port: Int, timeoutMs: Int = 2500): ConnectionHealth
}

class HttpHealthChecker : HealthChecker {
    override suspend fun check(urlString: String, port: Int, timeoutMs: Int): ConnectionHealth =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    // Do not follow the 302 -> / redirect without a CookieManager,
                    // since OpenVSCode Server sets the vscode-tkn cookie on the 302 response
                    // and rejects an unauthenticated redirected GET / with HTTP 403.
                    instanceFollowRedirects = false
                }
                val code = conn.responseCode
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (code in 200..399) {
                    ConnectionHealth.Healthy(latencyMs = latency, activePort = port)
                } else if (code == 401 || code == 403) {
                    ConnectionHealth.Unreachable("Authentication rejected (HTTP $code) — check your connection token.")
                } else {
                    ConnectionHealth.Unreachable("Server responded with HTTP $code.")
                }
            } catch (_: ConnectException) {
                ConnectionHealth.VmAsleep("Connection refused on port $port. Open Terminal to wake the Linux VM or run setup.")
            } catch (_: SocketTimeoutException) {
                ConnectionHealth.Unreachable("Connection timed out after ${timeoutMs}ms.")
            } catch (e: Exception) {
                ConnectionHealth.Unreachable(e.message ?: "Unable to reach server.")
            } finally {
                conn?.disconnect()
            }
        }
}

data class TunnelResult(
    val localPort: Int,
    val remoteOutput: String = ""
)

interface SshTunnelManager {
    suspend fun openTunnel(
        profile: ConnectionProfile,
        privateKeyPem: String?,
        remoteControlCommand: String? = null
    ): Result<TunnelResult>

    suspend fun runControlCommand(
        profile: ConnectionProfile,
        privateKeyPem: String?,
        command: String
    ): Result<String>

    fun getActiveLocalPort(profileId: String): Int?
    fun closeTunnel(profileId: String)
    fun closeAll()
}

class JschSshTunnelManager : SshTunnelManager {
    private data class ActiveTunnel(val session: Session, val localPort: Int)

    private val tunnels = ConcurrentHashMap<String, ActiveTunnel>()

    override suspend fun openTunnel(
        profile: ConnectionProfile,
        privateKeyPem: String?,
        remoteControlCommand: String?
    ): Result<TunnelResult> = withContext(Dispatchers.IO) {
        runCatching {
            closeTunnel(profile.id)
            val session = createConnectedSession(profile, privateKeyPem)
            val output = if (!remoteControlCommand.isNullOrBlank()) {
                execOnSession(session, remoteControlCommand)
            } else {
                ""
            }
            val assignedPort = session.setPortForwardingL("127.0.0.1", 0, "127.0.0.1", profile.port)
            tunnels[profile.id] = ActiveTunnel(session, assignedPort)
            TunnelResult(localPort = assignedPort, remoteOutput = output)
        }
    }

    override suspend fun runControlCommand(
        profile: ConnectionProfile,
        privateKeyPem: String?,
        command: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = tunnels[profile.id]?.session?.takeIf { it.isConnected }
            if (existing != null) {
                execOnSession(existing, command)
            } else {
                val session = createConnectedSession(profile, privateKeyPem)
                try {
                    execOnSession(session, command)
                } finally {
                    session.disconnect()
                }
            }
        }
    }

    override fun getActiveLocalPort(profileId: String): Int? {
        val active = tunnels[profileId] ?: return null
        return if (active.session.isConnected) active.localPort else null
    }

    override fun closeTunnel(profileId: String) {
        tunnels.remove(profileId)?.session?.disconnect()
    }

    override fun closeAll() {
        tunnels.keys.toList().forEach { closeTunnel(it) }
    }

    private fun createConnectedSession(
        profile: ConnectionProfile,
        privateKeyPem: String?
    ): Session {
        val jsch = JSch()
        if (profile.sshUseKeyAuth && !privateKeyPem.isNullOrBlank()) {
            jsch.addIdentity(
                "vscode4gb_${profile.id}",
                privateKeyPem.toByteArray(Charsets.UTF_8),
                null,
                null
            )
        }
        val session = jsch.getSession(profile.sshUsername.trim(), profile.sshHost.trim(), profile.sshPort)
        if (!profile.sshUseKeyAuth && profile.sshPassword.isNotBlank()) {
            session.setPassword(profile.sshPassword)
        }
        val config = Properties().apply {
            put("StrictHostKeyChecking", "no")
            put("PreferredAuthentications", if (profile.sshUseKeyAuth) "publickey,password" else "password,publickey")
        }
        session.setConfig(config)
        session.serverAliveInterval = 20_000
        session.serverAliveCountMax = 3
        session.connect(8_000)
        return session
    }

    private fun execOnSession(session: Session, command: String): String {
        val channel = session.openChannel("exec") as ChannelExec
        val out = ByteArrayOutputStream()
        channel.setCommand(command)
        channel.outputStream = out
        channel.setErrStream(out)
        channel.connect(5_000)
        val deadline = System.currentTimeMillis() + 10_000L
        while (!channel.isClosed && System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
        }
        channel.disconnect()
        return out.toString(Charsets.UTF_8.name()).trim()
    }
}

object BootstrapCommandBuilder {
    const val DEFAULT_SCRIPT_PATH =
        "/storage/emulated/10/Documents/antigravity/VSCode4Googlebook/scripts/setup-openvscode.sh"

    fun buildOneLineCommand(
        port: Int,
        token: String,
        sshPort: Int,
        publicKeyOpenSsh: String,
        backendCliValue: String = "openvscode",
        scriptPath: String = DEFAULT_SCRIPT_PATH
    ): String {
        val escapedPubKey = publicKeyOpenSsh.replace("'", "'\\''")
        return "bash '$scriptPath' --backend '$backendCliValue' --port $port --token '$token' --ssh-port $sshPort --ssh-pubkey '$escapedPubKey'"
    }

    fun createLaunchTerminalIntent(context: Context): Intent? {
        val candidates = listOf(
            "com.android.virtualization.terminal",
            "com.google.android.apps.terminal"
        )
        for (pkg in candidates) {
            context.packageManager.getLaunchIntentForPackage(pkg)?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return intent
            }
        }
        return null
    }
}
