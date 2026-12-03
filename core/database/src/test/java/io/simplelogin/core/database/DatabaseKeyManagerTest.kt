package io.simplelogin.core.database

import io.simplelogin.core.datastore.Crypto
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseKeyManagerTest {
    private val context = RuntimeEnvironment.getApplication()
    private val keyFile = File(context.noBackupFilesDir, "alias_database_key")

    @Test
    fun createsAndReusesEncryptedPassphrase() {
        keyFile.delete()
        try {
            val manager = DatabaseKeyManager(ReverseCrypto, context)

            val first = manager.getOrCreatePassphrase()
            val second = manager.getOrCreatePassphrase()

            assertArrayEquals(first, second)
            assert(keyFile.exists())
        } finally {
            keyFile.delete()
        }
    }

    @Test
    fun invalidKeyFileFailsInsteadOfSilentlyReplacingTheDatabaseKey() {
        keyFile.writeText("not-base64")
        try {
            val manager = DatabaseKeyManager(ReverseCrypto, context)

            assertThrows(IOException::class.java) {
                manager.getOrCreatePassphrase()
            }
        } finally {
            keyFile.delete()
        }
    }

    private object ReverseCrypto : Crypto {
        override fun encrypt(bytes: ByteArray): ByteArray = bytes.reversedArray()
        override fun decrypt(bytes: ByteArray): ByteArray = bytes.reversedArray()
    }
}
