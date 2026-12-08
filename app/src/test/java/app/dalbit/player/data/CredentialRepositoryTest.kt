package app.dalbit.player.data

import android.content.Context
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class CredentialRepositoryTest {

    @Test
    fun `migrates plaintext legacy password and clears legacy storage`() {
        val app = RuntimeEnvironment.getApplication()
        val legacyPrefs = app.getSharedPreferences("smb_auth", Context.MODE_PRIVATE)
        legacyPrefs.edit().putString("password", "secret123").commit()

        val repo = EncryptedCredentialRepository(app)
        val retrieved = repo.getPassword("smb_default")

        assertArrayEquals("secret123".toCharArray(), retrieved)
        assertNull(legacyPrefs.getString("password", null))
    }

    @Test
    fun `saves and retrieves encrypted password cleanly`() {
        val app = RuntimeEnvironment.getApplication()
        val repo = EncryptedCredentialRepository(app)

        repo.savePassword("nas_user", "myP@ssw0rd!".toCharArray())
        val retrieved = repo.getPassword("nas_user")

        assertArrayEquals("myP@ssw0rd!".toCharArray(), retrieved)

        repo.removePassword("nas_user")
        assertNull(repo.getPassword("nas_user"))
    }
}
