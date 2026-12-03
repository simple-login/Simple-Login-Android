package io.simplelogin.core.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EncryptedDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun databaseFileIsEncryptedAndRejectsWrongKey() {
        System.loadLibrary("sqlcipher")
        val name = "encrypted-test.db"
        val file = context.getDatabasePath(name)
        file.delete()
        val passphrase = ByteArray(32) { it.toByte() }

        val database = Room.databaseBuilder(context, SimpleLoginDatabase::class.java, name)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .build()
        database.openHelper.writableDatabase
        database.close()

        val header = File(file.path).inputStream().use { input ->
            ByteArray(15).also { input.read(it) }
        }.decodeToString()
        assertFalse(header.startsWith("SQLite format 3"))

        val wrongKeyDatabase = Room.databaseBuilder(
            context,
            SimpleLoginDatabase::class.java,
            name
        ).openHelperFactory(SupportOpenHelperFactory(ByteArray(32) { 0x7f }))
            .build()
        assertThrows(Exception::class.java) {
            wrongKeyDatabase.openHelper.writableDatabase
        }
        wrongKeyDatabase.close()
        file.delete()
    }

    @Test
    fun exportedVersionOneSchemaCanBeCreated() {
        val helper = MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            SimpleLoginDatabase::class.java
        )
        helper.createDatabase("schema-test.db", 1).close()
    }
}
