package dev.vscode4googlebook.ide.data.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class GeneratedSshKeyPair(
    val privateKeyPem: String,
    val publicKeyOpenSsh: String
)

interface KeyGeneratorService {
    fun generateAuthToken(byteLength: Int = 24): String
    fun generateEd25519KeyPair(comment: String = "vscode4googlebook"): GeneratedSshKeyPair
}

class DefaultKeyGeneratorService : KeyGeneratorService {
    private val secureRandom = SecureRandom()

    override fun generateAuthToken(byteLength: Int): String {
        val bytes = ByteArray(byteLength)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    override fun generateEd25519KeyPair(comment: String): GeneratedSshKeyPair {
        val jsch = JSch()
        // Android's built-in JCA provider does not expose Ed25519 to JSch without BouncyCastle;
        // try Ed25519 first, then cleanly fall back to ECDSA (256-bit) and RSA (2048-bit).
        val keyPair = runCatching { KeyPair.genKeyPair(jsch, KeyPair.ED25519) }
            .recoverCatching { KeyPair.genKeyPair(jsch, KeyPair.ECDSA, 256) }
            .recoverCatching { KeyPair.genKeyPair(jsch, KeyPair.RSA, 2048) }
            .getOrThrow()
        return try {
            val privOut = ByteArrayOutputStream()
            val pubOut = ByteArrayOutputStream()
            keyPair.writePrivateKey(privOut)
            keyPair.writePublicKey(pubOut, comment)
            GeneratedSshKeyPair(
                privateKeyPem = privOut.toString(Charsets.UTF_8.name()).trim(),
                publicKeyOpenSsh = pubOut.toString(Charsets.UTF_8.name()).trim()
            )
        } finally {
            keyPair.dispose()
        }
    }
}

interface SecretStore {
    fun putSecret(key: String, value: String)
    fun getSecret(key: String): String?
    fun removeSecret(key: String)
}

/**
 * Encrypts sensitive credentials (OpenVSCode tokens, SSH private keys) using
 * an AES-256-GCM key stored in Android Keystore.
 */
class AndroidKeystoreSecretStore(context: Context) : SecretStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun putSecret(key: String, value: String) {
        val secretKey = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        prefs.edit().putString(key, encoded).apply()
    }

    override fun getSecret(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun removeSecret(key: String) {
        prefs.edit().remove(key).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "vscode4googlebook_master_key"
        private const val PREFS_NAME = "vscode4googlebook_secrets"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128
    }
}

class InMemorySecretStore : SecretStore {
    private val map = mutableMapOf<String, String>()
    override fun putSecret(key: String, value: String) {
        map[key] = value
    }

    override fun getSecret(key: String): String? = map[key]
    override fun removeSecret(key: String) {
        map.remove(key)
    }
}
