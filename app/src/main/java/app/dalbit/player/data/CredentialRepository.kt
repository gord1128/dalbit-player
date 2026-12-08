package app.dalbit.player.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CredentialRepository {
    fun getPassword(key: String): CharArray?
    fun savePassword(key: String, password: CharArray)
    fun removePassword(key: String)
}

class EncryptedCredentialRepository(
    private val context: Context,
    private val prefName: String = "dalbit_secure_credentials"
) : CredentialRepository {

    private val keyAlias = "dalbit_master_key"
    private val androidKeyStore = "AndroidKeyStore"
    private val transformation = "AES/GCM/NoPadding"
    private val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)

    init {
        migrateLegacyPlaintextIfPresent()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(androidKeyStore).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) {
            val entry = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
            if (entry != null) return entry.secretKey
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, androidKeyStore)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun migrateLegacyPlaintextIfPresent() {
        val legacyPrefs = context.getSharedPreferences("smb_auth", Context.MODE_PRIVATE)
        val legacyPassword = legacyPrefs.getString("password", null)
        if (!legacyPassword.isNullOrEmpty()) {
            savePassword("smb_default", legacyPassword.toCharArray())
            legacyPrefs.edit().remove("password").apply()
        }
    }

    override fun savePassword(key: String, password: CharArray) {
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv

        val passwordBytes = password.map { it.code.toByte() }.toByteArray()
        val encryptedBytes = cipher.doFinal(passwordBytes)
        passwordBytes.fill(0)

        val combined = ByteArray(1 + iv.size + encryptedBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encryptedBytes, 0, combined, 1 + iv.size, encryptedBytes.size)

        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        prefs.edit().putString("cred_$key", encoded).apply()
    }

    override fun getPassword(key: String): CharArray? {
        val encoded = prefs.getString("cred_$key", null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.isEmpty()) return null
            val ivSize = combined[0].toInt()
            val iv = ByteArray(ivSize)
            System.arraycopy(combined, 1, iv, 0, ivSize)
            val encryptedSize = combined.size - 1 - ivSize
            val encryptedBytes = ByteArray(encryptedSize)
            System.arraycopy(combined, 1 + ivSize, encryptedBytes, 0, encryptedSize)

            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(transformation)
            val spec = GCMParameterSpec(128, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
            val decryptedBytes = cipher.doFinal(encryptedBytes)

            val chars = decryptedBytes.map { it.toInt().toChar() }.toCharArray()
            decryptedBytes.fill(0)
            chars
        } catch (e: Exception) {
            null
        }
    }

    override fun removePassword(key: String) {
        prefs.edit().remove("cred_$key").apply()
    }
}
