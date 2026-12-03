package io.simplelogin.core.data

import androidx.room.withTransaction
import io.simplelogin.core.database.SimpleLoginDatabase
import io.simplelogin.core.database.replaceAllIfChanged
import io.simplelogin.core.database.toEntity
import io.simplelogin.core.database.toModelOrNull
import io.simplelogin.core.database.upsertIfChanged
import io.simplelogin.core.model.Result
import io.simplelogin.core.model.api.ApiError
import io.simplelogin.core.model.api.ApiKey
import io.simplelogin.core.model.api.Mailbox
import io.simplelogin.core.model.api.UpdateMailboxOption
import io.simplelogin.core.network.datasource.MailboxesRemoteDatasource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MailboxRepository @Inject constructor(
    private val database: SimpleLoginDatabase,
    private val datasource: MailboxesRemoteDatasource
) {
    fun observeMailboxes(): Flow<List<Mailbox>> =
        database.mailboxDao().observeAll().map { rows ->
            rows.mapNotNull { it.toModelOrNull() }
        }

    suspend fun refresh(apiKey: ApiKey): Result<List<Mailbox>, ApiError> =
        datasource.getMailboxes(apiKey).fold(
            onSuccess = { response ->
                val mailboxes = response.value
                database.withTransaction {
                    database.mailboxDao().replaceAllIfChanged(mailboxes.map { it.toEntity() })
                }
                Result.Success(mailboxes)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun create(apiKey: ApiKey, email: String): Result<Mailbox, ApiError> =
        datasource.createMailbox(apiKey, email).fold(
            onSuccess = { mailbox ->
                database.mailboxDao().upsertIfChanged(mailbox.toEntity())
                Result.Success(mailbox)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun setDefault(apiKey: ApiKey, mailbox: Mailbox): Result<Boolean, ApiError> =
        datasource.updateMailbox(apiKey, mailbox, UpdateMailboxOption.Default(true)).fold(
            onSuccess = { updated ->
                if (updated) database.mailboxDao().setDefault(mailbox.id)
                Result.Success(updated)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun delete(
        apiKey: ApiKey,
        mailbox: Mailbox,
        transferredMailbox: Mailbox?
    ): Result<Boolean, ApiError> =
        datasource.deleteMailbox(apiKey, mailbox, transferredMailbox).fold(
            onSuccess = { deleted ->
                if (deleted) {
                    database.withTransaction {
                        transferredMailbox?.let {
                            database.mailboxDao().transferAliasLinks(mailbox.id, it.id)
                        }
                        database.mailboxDao().delete(mailbox.id)
                    }
                }
                Result.Success(deleted)
            },
            onFailure = { Result.Failure(it) }
        )
}
