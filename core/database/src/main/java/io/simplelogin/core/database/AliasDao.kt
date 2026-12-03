package io.simplelogin.core.database

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AliasDao {
    @Transaction
    @Query(
        """
        SELECT aliases.* FROM aliases
        INNER JOIN alias_filter_membership
            ON aliases.id = alias_filter_membership.alias_id
        WHERE alias_filter_membership.filter_mode = :filterMode
        ORDER BY aliases.pinned DESC, aliases.sort_timestamp DESC, aliases.id DESC
        """
    )
    fun pagingSource(filterMode: String): PagingSource<Int, AliasWithMailboxes>

    @Transaction
    @Query("SELECT * FROM aliases WHERE id = :id")
    fun observeById(id: Int): Flow<AliasWithMailboxes?>

    @Transaction
    @Query(
        """
        SELECT aliases.* FROM aliases
        INNER JOIN aliases_fts ON aliases.id = aliases_fts.rowid
        WHERE aliases_fts MATCH :matchQuery
        ORDER BY aliases.pinned DESC, aliases.sort_timestamp DESC, aliases.id DESC
        """
    )
    fun search(matchQuery: String): PagingSource<Int, AliasWithMailboxes>

    @Upsert
    suspend fun insertAliases(aliases: List<AliasEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAliasIfAbsent(alias: AliasEntity): Long

    @Suppress("LongParameterList")
    @Query(
        """
        UPDATE aliases SET
            email = :email, name = :name, enabled = :enabled,
            creationTimestamp = :creationTimestamp, blockCount = :blockCount,
            forwardCount = :forwardCount, replyCount = :replyCount, note = :note,
            pgpSupported = :pgpSupported, pgpDisabled = :pgpDisabled,
            latestAction = :latestAction, latestContactEmail = :latestContactEmail,
            latestContactName = :latestContactName,
            latestContactReverseAlias = :latestContactReverseAlias,
            latestActivityTimestamp = :latestActivityTimestamp, pinned = :pinned,
            sort_timestamp = :sortTimestamp
        WHERE id = :id AND (
            email IS NOT :email OR name IS NOT :name OR enabled IS NOT :enabled
            OR creationTimestamp IS NOT :creationTimestamp OR blockCount IS NOT :blockCount
            OR forwardCount IS NOT :forwardCount OR replyCount IS NOT :replyCount
            OR note IS NOT :note OR pgpSupported IS NOT :pgpSupported
            OR pgpDisabled IS NOT :pgpDisabled OR latestAction IS NOT :latestAction
            OR latestContactEmail IS NOT :latestContactEmail
            OR latestContactName IS NOT :latestContactName
            OR latestContactReverseAlias IS NOT :latestContactReverseAlias
            OR latestActivityTimestamp IS NOT :latestActivityTimestamp
            OR pinned IS NOT :pinned OR sort_timestamp IS NOT :sortTimestamp
        )
        """
    )
    suspend fun updateAliasIfChanged(
        id: Int,
        email: String,
        name: String?,
        enabled: Boolean,
        creationTimestamp: Double,
        blockCount: Int,
        forwardCount: Int,
        replyCount: Int,
        note: String?,
        pgpSupported: Boolean,
        pgpDisabled: Boolean,
        latestAction: String?,
        latestContactEmail: String?,
        latestContactName: String?,
        latestContactReverseAlias: String?,
        latestActivityTimestamp: Double?,
        pinned: Boolean,
        sortTimestamp: Double
    ): Int

    @Query("UPDATE aliases SET enabled = :enabled WHERE id = :id AND enabled != :enabled")
    suspend fun setEnabled(id: Int, enabled: Boolean)

    @Query("UPDATE aliases SET pinned = :pinned WHERE id = :id AND pinned != :pinned")
    suspend fun setPinned(id: Int, pinned: Boolean)

    @Query("UPDATE aliases SET note = :note WHERE id = :id AND note IS NOT :note")
    suspend fun setNote(id: Int, note: String)

    @Query("UPDATE aliases SET name = :name WHERE id = :id AND name IS NOT :name")
    suspend fun setName(id: Int, name: String)

    @Query("DELETE FROM aliases WHERE id = :id")
    suspend fun delete(id: Int)

    @Query("DELETE FROM aliases")
    suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMemberships(rows: List<AliasFilterMembershipEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMembership(row: AliasFilterMembershipEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markSeen(rows: List<AliasFilterSeenEntity>)

    @Query(
        "DELETE FROM alias_filter_membership WHERE alias_id = :aliasId AND filter_mode = :filterMode"
    )
    suspend fun deleteMembership(aliasId: Int, filterMode: String)

    @Query("SELECT EXISTS(SELECT 1 FROM aliases WHERE id = :id)")
    suspend fun contains(id: Int): Boolean

    @Query("SELECT COUNT(*) FROM aliases")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM alias_filter_membership WHERE filter_mode = :filterMode")
    suspend fun countMembership(filterMode: String): Int

    @Query(
        """
        DELETE FROM alias_filter_membership
        WHERE filter_mode = :filterMode AND alias_id NOT IN (
            SELECT alias_id FROM alias_filter_seen
            WHERE filter_mode = :filterMode AND generation = :generation
        )
        """
    )
    suspend fun pruneUnseenMembership(filterMode: String, generation: Long)

    @Query("DELETE FROM alias_filter_seen WHERE filter_mode = :filterMode AND generation != :generation")
    suspend fun pruneStaleSeen(filterMode: String, generation: Long)

    @Query(
        "DELETE FROM aliases WHERE id NOT IN (SELECT alias_id FROM alias_filter_membership WHERE filter_mode = 'ALL')"
    )
    suspend fun pruneNotInAll()
}

/** Inserts or updates [alias] without touching the row when nothing changed, so Room doesn't invalidate queries. */
suspend fun AliasDao.upsertIfChanged(alias: AliasEntity) {
    if (insertAliasIfAbsent(alias) != -1L) return
    updateAliasIfChanged(
        id = alias.id,
        email = alias.email,
        name = alias.name,
        enabled = alias.enabled,
        creationTimestamp = alias.creationTimestamp,
        blockCount = alias.blockCount,
        forwardCount = alias.forwardCount,
        replyCount = alias.replyCount,
        note = alias.note,
        pgpSupported = alias.pgpSupported,
        pgpDisabled = alias.pgpDisabled,
        latestAction = alias.latestAction,
        latestContactEmail = alias.latestContactEmail,
        latestContactName = alias.latestContactName,
        latestContactReverseAlias = alias.latestContactReverseAlias,
        latestActivityTimestamp = alias.latestActivityTimestamp,
        pinned = alias.pinned,
        sortTimestamp = alias.sort_timestamp
    )
}

@Dao
interface MailboxDao {
    @Query("SELECT * FROM mailboxes ORDER BY creationTimestamp DESC")
    fun observeAll(): Flow<List<MailboxEntity>>

    @Query(
        """
        INSERT OR IGNORE INTO mailboxes (id, email, isDefault, creationTimestamp, aliasCount, verified)
        VALUES (:id, :email, NULL, NULL, NULL, NULL)
        """
    )
    suspend fun insertLiteMailboxIfAbsent(id: Int, email: String)

    @Query("UPDATE mailboxes SET email = :email WHERE id = :id AND email IS NOT :email")
    suspend fun updateEmailIfChanged(id: Int, email: String)

    @Upsert
    suspend fun upsertMailboxes(rows: List<MailboxEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMailboxIfAbsent(row: MailboxEntity): Long

    @Suppress("LongParameterList")
    @Query(
        """
        UPDATE mailboxes SET email = :email, isDefault = :isDefault,
            creationTimestamp = :creationTimestamp, aliasCount = :aliasCount, verified = :verified
        WHERE id = :id AND (
            email IS NOT :email OR isDefault IS NOT :isDefault
            OR creationTimestamp IS NOT :creationTimestamp OR aliasCount IS NOT :aliasCount
            OR verified IS NOT :verified
        )
        """
    )
    suspend fun updateMailboxIfChanged(
        id: Int,
        email: String,
        isDefault: Boolean?,
        creationTimestamp: Double?,
        aliasCount: Int?,
        verified: Boolean?
    ): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLinks(rows: List<AliasMailboxEntity>)

    @Query("DELETE FROM alias_mailbox WHERE alias_id = :aliasId")
    suspend fun deleteLinksForAlias(aliasId: Int)

    @Query("DELETE FROM alias_mailbox WHERE alias_id = :aliasId AND mailbox_id NOT IN (:mailboxIds)")
    suspend fun deleteLinksNotIn(aliasId: Int, mailboxIds: List<Int>)

    @Query("DELETE FROM mailboxes WHERE id NOT IN (:mailboxIds)")
    suspend fun deleteMailboxesNotIn(mailboxIds: List<Int>)

    @Query(
        "UPDATE mailboxes SET isDefault = CASE WHEN id = :defaultId THEN 1 ELSE 0 END WHERE isDefault IS NOT NULL"
    )
    suspend fun setDefault(defaultId: Int)

    @Query(
        "INSERT OR IGNORE INTO alias_mailbox (alias_id, mailbox_id) " +
            "SELECT alias_id, :targetId FROM alias_mailbox WHERE mailbox_id = :sourceId"
    )
    suspend fun transferAliasLinks(sourceId: Int, targetId: Int)

    @Query("DELETE FROM mailboxes WHERE id = :id")
    suspend fun delete(id: Int)

    @Query("DELETE FROM mailboxes")
    suspend fun clear()
}

suspend fun MailboxDao.upsertLiteIfChanged(id: Int, email: String) {
    insertLiteMailboxIfAbsent(id, email)
    updateEmailIfChanged(id, email)
}

suspend fun MailboxDao.upsertIfChanged(mailbox: MailboxEntity) {
    if (insertMailboxIfAbsent(mailbox) != -1L) return
    updateMailboxIfChanged(
        id = mailbox.id,
        email = mailbox.email,
        isDefault = mailbox.isDefault,
        creationTimestamp = mailbox.creationTimestamp,
        aliasCount = mailbox.aliasCount,
        verified = mailbox.verified
    )
}

/** Replaces the alias's mailbox links, writing only links that were added or removed. */
suspend fun MailboxDao.replaceLinksIfChanged(aliasId: Int, mailboxIds: List<Int>) {
    if (mailboxIds.isEmpty()) {
        deleteLinksForAlias(aliasId)
    } else {
        deleteLinksNotIn(aliasId, mailboxIds)
        insertLinks(mailboxIds.map { AliasMailboxEntity(alias_id = aliasId, mailbox_id = it) })
    }
}

/** Replaces cached mailboxes with [mailboxes], writing only rows that changed. */
suspend fun MailboxDao.replaceAllIfChanged(mailboxes: List<MailboxEntity>) {
    mailboxes.forEach { upsertIfChanged(it) }
    if (mailboxes.isEmpty()) clear() else deleteMailboxesNotIn(mailboxes.map { it.id })
}

@Dao
interface StatsDao {
    @Query("SELECT * FROM stats WHERE id = 0")
    fun observe(): Flow<StatsEntity?>

    @Upsert
    suspend fun upsert(stats: StatsEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(stats: StatsEntity): Long

    @Query(
        """
        UPDATE stats SET aliasCount = :aliasCount, blockCount = :blockCount,
            forwardCount = :forwardCount, replyCount = :replyCount, updatedAt = :updatedAt
        WHERE id = 0 AND (
            aliasCount != :aliasCount OR blockCount != :blockCount
            OR forwardCount != :forwardCount OR replyCount != :replyCount
        )
        """
    )
    suspend fun updateCountsIfChanged(
        aliasCount: Int,
        blockCount: Int,
        forwardCount: Int,
        replyCount: Int,
        updatedAt: Long
    ): Int

    @Query("DELETE FROM stats")
    suspend fun clear()
}

suspend fun StatsDao.upsertIfChanged(stats: StatsEntity) {
    if (insertIfAbsent(stats) != -1L) return
    updateCountsIfChanged(
        aliasCount = stats.aliasCount,
        blockCount = stats.blockCount,
        forwardCount = stats.forwardCount,
        replyCount = stats.replyCount,
        updatedAt = stats.updatedAt
    )
}

@Dao
interface SyncMetaDao {
    @Query("SELECT * FROM sync_meta WHERE filter_mode = :filterMode")
    suspend fun get(filterMode: String): SyncMetaEntity?

    @Upsert
    suspend fun upsert(meta: SyncMetaEntity)

    @Query("DELETE FROM sync_meta")
    suspend fun clear()
}

@Dao
interface AliasFilterMembershipDao {
    @Query("DELETE FROM alias_filter_membership")
    suspend fun clear()

    @Query("DELETE FROM alias_filter_seen")
    suspend fun clearSeen()
}
