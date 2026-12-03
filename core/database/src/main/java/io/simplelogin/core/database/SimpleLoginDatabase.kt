package io.simplelogin.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        AliasEntity::class,
        AliasFtsEntity::class,
        MailboxEntity::class,
        AliasMailboxEntity::class,
        AliasFilterMembershipEntity::class,
        AliasFilterSeenEntity::class,
        StatsEntity::class,
        SyncMetaEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class SimpleLoginDatabase : RoomDatabase() {
    abstract fun aliasDao(): AliasDao
    abstract fun mailboxDao(): MailboxDao
    abstract fun statsDao(): StatsDao
    abstract fun syncMetaDao(): SyncMetaDao
    abstract fun membershipDao(): AliasFilterMembershipDao

    suspend fun clearAll() {
        clearAllTransaction()
    }

    @androidx.room.Transaction
    open suspend fun clearAllTransaction() {
        aliasDao().clear()
        membershipDao().clear()
        membershipDao().clearSeen()
        mailboxDao().clear()
        statsDao().clear()
        syncMetaDao().clear()
    }
}
