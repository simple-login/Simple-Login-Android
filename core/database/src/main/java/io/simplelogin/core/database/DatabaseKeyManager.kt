package io.simplelogin.core.database

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import io.simplelogin.core.datastore.Crypto
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DatabaseKeyManager @Inject constructor(
    private val crypto: Crypto,
    @ApplicationContext private val context: Context
) {
    private val keyFile: File
        get() = File(context.noBackupFilesDir, KEY_FILE_NAME)

    @Synchronized
    fun getOrCreatePassphrase(): ByteArray {
        val file = keyFile
        if (file.exists()) {
            val encrypted = runCatching { Base64.decode(file.readText(), Base64.NO_WRAP) }
                .getOrElse { throw IOException("Unable to read database key", it) }
            return try {
                crypto.decrypt(encrypted).also {
                    if (it.size != KEY_SIZE) throw IOException("Invalid database key length")
                }
            } catch (error: Exception) {
                throw IOException("Unable to decrypt database key", error)
            }
        }

        val passphrase = ByteArray(KEY_SIZE).also(SecureRandom()::nextBytes)
        val encrypted = crypto.encrypt(passphrase)
        file.writeText(Base64.encodeToString(encrypted, Base64.NO_WRAP))
        return passphrase
    }

    private companion object {
        const val KEY_FILE_NAME = "alias_database_key"
        const val KEY_SIZE = 32
    }
}
