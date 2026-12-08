package app.dalbit.player.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Arrays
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
    context: Context,
    private val prefName: String = "dalbit_secure_credentials",
    private val secretKey: () -> SecretKey = { AndroidKeyStoreKey.getOrCreate() },
) : CredentialRepository {

    private val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)

    override fun savePassword(key: String, password: CharArray) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv

        val plainBytes = encodeUtf8(password)
        val encryptedBytes = try {
            cipher.doFinal(plainBytes)
        } finally {
            plainBytes.fill(0)
        }

        val combined = ByteArray(1 + iv.size + encryptedBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encryptedBytes, 0, combined, 1 + iv.size, encryptedBytes.size)

        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        prefs.edit().putString(storageKey(key), encoded).apply()
    }

    override fun getPassword(key: String): CharArray? {
        val encoded = prefs.getString(storageKey(key), null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivSize = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivSize) return null

            val iv = ByteArray(ivSize)
            System.arraycopy(combined, 1, iv, 0, ivSize)
            val encryptedBytes = ByteArray(combined.size - 1 - ivSize)
            System.arraycopy(combined, 1 + ivSize, encryptedBytes, 0, encryptedBytes.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            val decryptedBytes = cipher.doFinal(encryptedBytes)
            try {
                decodeUtf8(decryptedBytes)
            } finally {
                decryptedBytes.fill(0)
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun removePassword(key: String) {
        prefs.edit().remove(storageKey(key)).apply()
    }

    private fun storageKey(key: String) = "cred_$key"

    private fun encodeUtf8(chars: CharArray): ByteArray {
        val buffer = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(chars))
        try {
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            return bytes
        } finally {
            wipe(buffer)
        }
    }

    private fun decodeUtf8(bytes: ByteArray): CharArray {
        val buffer = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes))
        try {
            val chars = CharArray(buffer.remaining())
            buffer.get(chars)
            return chars
        } finally {
            wipe(buffer)
        }
    }

    private fun wipe(buffer: ByteBuffer) {
        buffer.clear()
        while (buffer.hasRemaining()) buffer.put(0.toByte())
    }

    private fun wipe(buffer: CharBuffer) {
        if (!buffer.hasArray()) return
        Arrays.fill(buffer.array(), '\u0000')
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** Key store-backed key shared by every repository instance; creation is serialized. */
private object AndroidKeyStoreKey {
    private const val KEY_STORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "dalbit_master_key"

    @Synchronized
    fun getOrCreate(): SecretKey {
        val keyStore = KeyStore.getInstance(KEY_STORE).apply { load(null) }
        val entry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (entry != null) return entry.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEY_STORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
