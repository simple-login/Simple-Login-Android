package io.simplelogin.core.database

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.Junction
import androidx.room.Relation
import io.simplelogin.core.model.api.Alias
import io.simplelogin.core.model.api.AliasId
import io.simplelogin.core.model.api.Mailbox
import io.simplelogin.core.model.api.MailboxLite

@Entity(
    tableName = "aliases",
    indices = [Index(value = ["pinned", "sort_timestamp", "id"])]
)
data class AliasEntity(
    @androidx.room.PrimaryKey val id: Int,
    val email: String,
    val name: String?,
    val enabled: Boolean,
    val creationTimestamp: Double,
    val blockCount: Int,
    val forwardCount: Int,
    val replyCount: Int,
    val note: String?,
    val pgpSupported: Boolean,
    val pgpDisabled: Boolean,
    val latestAction: String?,
    val latestContactEmail: String?,
    val latestContactName: String?,
    val latestContactReverseAlias: String?,
    val latestActivityTimestamp: Double?,
    val pinned: Boolean,
    val sort_timestamp: Double
)

@Fts4(contentEntity = AliasEntity::class)
@Entity(tableName = "aliases_fts")
data class AliasFtsEntity(
    val email: String,
    val name: String?,
    val note: String?
)

@Entity(tableName = "mailboxes")
data class MailboxEntity(
    @androidx.room.PrimaryKey val id: Int,
    val email: String,
    val isDefault: Boolean?,
    val creationTimestamp: Double?,
    val aliasCount: Int?,
    val verified: Boolean?
)

@Entity(
    tableName = "alias_mailbox",
    primaryKeys = ["alias_id", "mailbox_id"],
    foreignKeys = [
        ForeignKey(
            entity = AliasEntity::class,
            parentColumns = ["id"],
            childColumns = ["alias_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MailboxEntity::class,
            parentColumns = ["id"],
            childColumns = ["mailbox_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("mailbox_id")]
)
data class AliasMailboxEntity(val alias_id: Int, val mailbox_id: Int)

@Entity(
    tableName = "alias_filter_membership",
    primaryKeys = ["alias_id", "filter_mode"],
    foreignKeys = [
        ForeignKey(
            entity = AliasEntity::class,
            parentColumns = ["id"],
            childColumns = ["alias_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("filter_mode")]
)
data class AliasFilterMembershipEntity(
    val alias_id: Int,
    val filter_mode: String
)

// Kept separate from alias_filter_membership so recording a refresh doesn't invalidate the list query.
@Entity(
    tableName = "alias_filter_seen",
    primaryKeys = ["alias_id", "filter_mode"],
    foreignKeys = [
        ForeignKey(
            entity = AliasEntity::class,
            parentColumns = ["id"],
            childColumns = ["alias_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["filter_mode", "generation"])]
)
data class AliasFilterSeenEntity(
    val alias_id: Int,
    val filter_mode: String,
    val generation: Long
)

@Entity(tableName = "stats")
data class StatsEntity(
    @androidx.room.PrimaryKey val id: Int = 0,
    val aliasCount: Int,
    val blockCount: Int,
    val forwardCount: Int,
    val replyCount: Int,
    val updatedAt: Long
)

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @androidx.room.PrimaryKey val filter_mode: String,
    val next_page: Int?,
    val generation: Long,
    val last_refreshed_at: Long
)

data class AliasWithMailboxes(
    @Embedded val alias: AliasEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = AliasMailboxEntity::class,
            parentColumn = "alias_id",
            entityColumn = "mailbox_id"
        )
    )
    val mailboxes: List<MailboxEntity>
)

fun Alias.toEntity(): AliasEntity {
    val activity = latestActivity
    val activityTimestamp = activity?.timestamp
    return AliasEntity(
        id = id.value,
        email = email,
        name = name,
        enabled = enabled,
        creationTimestamp = creationTimestamp,
        blockCount = blockCount,
        forwardCount = forwardCount,
        replyCount = replyCount,
        note = note,
        pgpSupported = pgpSupported,
        pgpDisabled = pgpDisabled,
        latestAction = activity?.action?.name,
        latestContactEmail = activity?.contact?.email,
        latestContactName = activity?.contact?.name,
        latestContactReverseAlias = activity?.contact?.reverseAlias,
        latestActivityTimestamp = activityTimestamp,
        pinned = pinned,
        sort_timestamp = maxOf(creationTimestamp, activityTimestamp ?: creationTimestamp)
    )
}

fun AliasWithMailboxes.toModel(): Alias {
    val row = alias
    val activity = row.latestAction?.let { action ->
        Alias.LatestActivity(
            action = enumValueOf(action),
            contact = Alias.LatestActivity.Contact(
                email = requireNotNull(row.latestContactEmail),
                name = row.latestContactName,
                reverseAlias = requireNotNull(row.latestContactReverseAlias)
            ),
            timestamp = requireNotNull(row.latestActivityTimestamp)
        )
    }
    return Alias(
        id = AliasId(row.id),
        email = row.email,
        name = row.name,
        enabled = row.enabled,
        creationTimestamp = row.creationTimestamp,
        blockCount = row.blockCount,
        forwardCount = row.forwardCount,
        replyCount = row.replyCount,
        note = row.note,
        pgpSupported = row.pgpSupported,
        pgpDisabled = row.pgpDisabled,
        mailboxes = mailboxes.map { MailboxLite(it.id, it.email) },
        latestActivity = activity,
        pinned = row.pinned
    )
}

fun Mailbox.toEntity() = MailboxEntity(
    id = id,
    email = email,
    isDefault = default,
    creationTimestamp = creationTimestamp,
    aliasCount = aliasCount,
    verified = verified
)

fun MailboxLite.toEntity() = MailboxEntity(
    id = id,
    email = email,
    isDefault = null,
    creationTimestamp = null,
    aliasCount = null,
    verified = null
)

fun MailboxEntity.toModelOrNull(): Mailbox? {
    val mailboxDefault = isDefault ?: return null
    val created = creationTimestamp ?: return null
    val count = aliasCount ?: return null
    val isVerified = verified ?: return null
    return Mailbox(
        id = id,
        email = email,
        default = mailboxDefault,
        creationTimestamp = created,
        aliasCount = count,
        verified = isVerified
    )
}
