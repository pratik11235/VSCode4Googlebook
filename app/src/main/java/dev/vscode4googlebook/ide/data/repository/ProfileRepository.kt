package dev.vscode4googlebook.ide.data.repository

import dev.vscode4googlebook.ide.data.crypto.SecretStore
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import dev.vscode4googlebook.ide.data.model.ConnectionType
import dev.vscode4googlebook.ide.data.model.ShortcutConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

interface ProfileRepository {
    fun loadProfiles(): List<ConnectionProfile>
    fun saveProfiles(profiles: List<ConnectionProfile>)
    fun loadShortcutConfig(): ShortcutConfig
    fun saveShortcutConfig(config: ShortcutConfig)
    fun saveSshPrivateKey(profileId: String, privateKeyPem: String)
    fun getSshPrivateKey(profileId: String): String?
    fun saveSshPublicKey(profileId: String, publicKeyOpenSsh: String)
    fun getSshPublicKey(profileId: String): String?
}

@Serializable
private data class PersistedState(
    val profiles: List<ConnectionProfile> = emptyList(),
    val shortcutConfig: ShortcutConfig = ShortcutConfig()
)

class FileProfileRepository(
    private val storageFile: File,
    private val secretStore: SecretStore
) : ProfileRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    override fun loadProfiles(): List<ConnectionProfile> {
        val state = readState()
        if (state.profiles.isEmpty()) {
            val defaultProfile = defaultLocalVmProfile()
            saveProfiles(listOf(defaultProfile))
            return listOf(defaultProfile)
        }
        return state.profiles.map { profile ->
            profile.copy(
                token = secretStore.getSecret(tokenKey(profile.id)) ?: profile.token,
                sshPassword = secretStore.getSecret(passwordKey(profile.id)) ?: profile.sshPassword
            )
        }
    }

    override fun saveProfiles(profiles: List<ConnectionProfile>) {
        val sanitized = profiles.map { profile ->
            if (profile.token.isNotBlank()) {
                secretStore.putSecret(tokenKey(profile.id), profile.token)
            }
            if (profile.sshPassword.isNotBlank()) {
                secretStore.putSecret(passwordKey(profile.id), profile.sshPassword)
            }
            profile.copy(token = "", sshPassword = "")
        }
        val current = readState()
        writeState(current.copy(profiles = sanitized))
    }

    override fun loadShortcutConfig(): ShortcutConfig = readState().shortcutConfig

    override fun saveShortcutConfig(config: ShortcutConfig) {
        val current = readState()
        writeState(current.copy(shortcutConfig = config))
    }

    override fun saveSshPrivateKey(profileId: String, privateKeyPem: String) {
        secretStore.putSecret(sshPrivKey(profileId), privateKeyPem)
    }

    override fun getSshPrivateKey(profileId: String): String? =
        secretStore.getSecret(sshPrivKey(profileId))

    override fun saveSshPublicKey(profileId: String, publicKeyOpenSsh: String) {
        secretStore.putSecret(sshPubKey(profileId), publicKeyOpenSsh)
    }

    override fun getSshPublicKey(profileId: String): String? =
        secretStore.getSecret(sshPubKey(profileId))

    private fun readState(): PersistedState {
        if (!storageFile.exists()) return PersistedState()
        return runCatching {
            json.decodeFromString<PersistedState>(storageFile.readText())
        }.getOrDefault(PersistedState())
    }

    private fun writeState(state: PersistedState) {
        storageFile.parentFile?.mkdirs()
        storageFile.writeText(json.encodeToString(state))
    }

    companion object {
        const val DEFAULT_LOCAL_VM_ID = "local-android-vm"

        fun defaultLocalVmProfile(): ConnectionProfile = ConnectionProfile(
            id = DEFAULT_LOCAL_VM_ID,
            name = "Local Linux VM",
            type = ConnectionType.LOCAL_VM,
            host = "127.0.0.1",
            port = 3000,
            sshHost = "127.0.0.1",
            sshPort = 2222,
            sshUsername = "droid",
            sshUseKeyAuth = true,
            pinned = true
        )

        private fun tokenKey(id: String) = "token_$id"
        private fun passwordKey(id: String) = "pwd_$id"
        private fun sshPrivKey(id: String) = "ssh_priv_$id"
        private fun sshPubKey(id: String) = "ssh_pub_$id"
    }
}
