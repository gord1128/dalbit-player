package app.dalbit.player.data

import android.content.Context
import android.util.Base64
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class CredentialRepositoryTest {

    private val secretKey: SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun repository(context: Context) =
        EncryptedCredentialRepository(context, secretKey = { secretKey })

    @Test
    fun `round trips non-ascii password`() {
        val app = RuntimeEnvironment.getApplication()
        val repo = repository(app)
        val password = "비밀번호😀🔐".toCharArray()

        repo.savePassword("nas", password)

        assertArrayEquals(password, repo.getPassword("nas"))
    }

    @Test
    fun `stored preference values contain no plaintext`() {
        val app = RuntimeEnvironment.getApplication()
        val repo = repository(app)
        repo.savePassword("nas", "한글비번".toCharArray())

        val prefs = app.getSharedPreferences("dalbit_secure_credentials", Context.MODE_PRIVATE)
        prefs.all.values.forEach { value ->
            assertFalse(value.toString().contains("한글비번"))
        }
    }

    @Test
    fun `corrupted stored values return null`() {
        val app = RuntimeEnvironment.getApplication()
        val repo = repository(app)
        val prefs = app.getSharedPreferences("dalbit_secure_credentials", Context.MODE_PRIVATE)

        repo.savePassword("truncated", "password".toCharArray())
        val encoded = prefs.getString("cred_truncated", null)!!
        prefs.edit().putString("cred_truncated", encoded.dropLast(8)).apply()

        val oversizeIv = ByteArray(1 + 255).also { it[0] = 0xFF.toByte() }
        prefs.edit()
            .putString("cred_oversize_iv", Base64.encodeToString(oversizeIv, Base64.NO_WRAP))
            .apply()

        assertNull(repo.getPassword("truncated"))
        assertNull(repo.getPassword("oversize_iv"))
    }

    @Test
    fun `remove drops the stored password`() {
        val app = RuntimeEnvironment.getApplication()
        val repo = repository(app)
        repo.savePassword("nas", "secret".toCharArray())

        repo.removePassword("nas")

        assertNull(repo.getPassword("nas"))
    }
}
