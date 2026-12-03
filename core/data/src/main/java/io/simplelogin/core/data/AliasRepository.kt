package io.simplelogin.core.data

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.room.withTransaction
import io.simplelogin.core.common.PAGE_SIZE
import io.simplelogin.core.database.AliasFilterMembershipEntity
import io.simplelogin.core.database.AliasWithMailboxes
import io.simplelogin.core.database.SimpleLoginDatabase
import io.simplelogin.core.database.cacheAlias
import io.simplelogin.core.database.toModel
import io.simplelogin.core.model.Result
import io.simplelogin.core.model.api.Alias
import io.simplelogin.core.model.api.AliasId
import io.simplelogin.core.model.api.ApiError
import io.simplelogin.core.model.api.ApiKey
import io.simplelogin.core.model.api.RandomMode
import io.simplelogin.core.model.ui.AliasFilterMode
import io.simplelogin.core.network.datasource.AliasDetailsRemoteDatasource
import io.simplelogin.core.network.datasource.AliasesRemoteDatasource
import io.simplelogin.core.network.datasource.MailboxesRemoteDatasource
import io.simplelogin.core.network.datasource.pin
import io.simplelogin.core.network.datasource.unpin
import io.simplelogin.core.network.datasource.updateName
import io.simplelogin.core.network.datasource.updateNote
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(androidx.paging.ExperimentalPagingApi::class)
class AliasRepository @Inject constructor(
    private val database: SimpleLoginDatabase,
    private val aliasesDatasource: AliasesRemoteDatasource,
    private val aliasDetailsDatasource: AliasDetailsRemoteDatasource,
    private val mailboxesDatasource: MailboxesRemoteDatasource,
    private val connectivityObserver: NetworkStatus
) {
    fun aliases(apiKeyValue: String, filterMode: AliasFilterMode): Flow<PagingData<Alias>> =
        connectivityObserver.observe()
            .distinctUntilChanged()
            .flatMapLatest {
                Pager(
                    config = PagingConfig(pageSize = PAGE_SIZE, enablePlaceholders = false),
                    remoteMediator = AliasRemoteMediator(
                        apiKey = ApiKey(apiKeyValue),
                        filterMode = filterMode,
                        database = database,
                        aliasesDatasource = aliasesDatasource,
                        mailboxesDatasource = mailboxesDatasource,
                        connectivityObserver = connectivityObserver
                    ),
                    pagingSourceFactory = { database.aliasDao().pagingSource(filterMode.name) }
                ).flow
            }
            .map { pagingData -> pagingData.map(AliasWithMailboxes::toModel) }

    fun search(apiKeyValue: String, query: String): Flow<PagingData<Alias>> =
        connectivityObserver.observe()
            .distinctUntilChanged()
            .flatMapLatest { online ->
                val pagingSourceFactory = if (online) {
                    {
                        AliasSearchPagingSource(
                            apiKey = ApiKey(apiKeyValue),
                            query = query,
                            database = database,
                            datasource = aliasesDatasource
                        )
                    }
                } else {
                    {
                        database.aliasDao().search(query.toFtsMatchExpression())
                    }
                }
                Pager(
                    config = PagingConfig(pageSize = PAGE_SIZE, enablePlaceholders = false),
                    pagingSourceFactory = pagingSourceFactory
                ).flow
            }
            .map { pagingData -> pagingData.map(AliasWithMailboxes::toModel) }

    fun observeAlias(aliasId: AliasId): Flow<Alias?> =
        database.aliasDao().observeById(aliasId.value).map { it?.toModel() }

    suspend fun toggle(apiKey: ApiKey, aliasId: AliasId): Result<Unit, ApiError> =
        aliasesDatasource.toggle(apiKey, aliasId).fold(
            onSuccess = { response ->
                database.withTransaction {
                    val aliasDao = database.aliasDao()
                    aliasDao.setEnabled(aliasId.value, response.value)
                    updateFilterMembership(aliasId.value, AliasFilterMode.ENABLED, response.value)
                    updateFilterMembership(aliasId.value, AliasFilterMode.DISABLED, !response.value)
                }
                Result.Success(Unit)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun pin(apiKey: ApiKey, aliasId: AliasId): Result<Unit, ApiError> =
        aliasDetailsDatasource.pin(apiKey, aliasId).fold(
            onSuccess = {
                database.withTransaction {
                    database.aliasDao().setPinned(aliasId.value, true)
                    updateFilterMembership(aliasId.value, AliasFilterMode.PINNED, true)
                }
                Result.Success(Unit)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun unpin(apiKey: ApiKey, aliasId: AliasId): Result<Unit, ApiError> =
        aliasDetailsDatasource.unpin(apiKey, aliasId).fold(
            onSuccess = {
                database.withTransaction {
                    database.aliasDao().setPinned(aliasId.value, false)
                    updateFilterMembership(aliasId.value, AliasFilterMode.PINNED, false)
                }
                Result.Success(Unit)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun updateNote(
        apiKey: ApiKey,
        aliasId: AliasId,
        note: String
    ): Result<Unit, ApiError> =
        aliasDetailsDatasource.updateNote(apiKey, aliasId, note).fold(
            onSuccess = {
                database.aliasDao().setNote(aliasId.value, note)
                Result.Success(Unit)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun updateName(
        apiKey: ApiKey,
        aliasId: AliasId,
        name: String
    ): Result<Unit, ApiError> =
        aliasDetailsDatasource.updateName(apiKey, aliasId, name).fold(
            onSuccess = {
                database.aliasDao().setName(aliasId.value, name)
                Result.Success(Unit)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun delete(apiKey: ApiKey, aliasId: AliasId): Result<Unit, ApiError> =
        aliasesDatasource.delete(apiKey, aliasId).fold(
            onSuccess = {
                database.aliasDao().delete(aliasId.value)
                Result.Success(Unit)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun randomAlias(
        apiKey: ApiKey,
        mode: RandomMode,
        note: String?
    ): Result<Alias, ApiError> =
        aliasesDatasource.random(apiKey, mode, note).fold(
            onSuccess = { alias ->
                saveCreatedAlias(alias)
                Result.Success(alias)
            },
            onFailure = { Result.Failure(it) }
        )

    suspend fun saveCreatedAlias(alias: Alias) {
        database.withTransaction {
            database.cacheAlias(alias)
            val memberships = mutableListOf(
                filterMembership(alias.id.value, AliasFilterMode.ALL),
                filterMembership(
                    alias.id.value,
                    if (alias.enabled) AliasFilterMode.ENABLED else AliasFilterMode.DISABLED
                )
            )
            if (alias.pinned) memberships += filterMembership(alias.id.value, AliasFilterMode.PINNED)
            database.aliasDao().insertMemberships(memberships)
        }
    }

    suspend fun updateCachedAlias(alias: Alias) {
        database.withTransaction {
            database.cacheAlias(alias)
            updateFilterMembership(alias.id.value, AliasFilterMode.ENABLED, alias.enabled)
            updateFilterMembership(alias.id.value, AliasFilterMode.DISABLED, !alias.enabled)
            updateFilterMembership(alias.id.value, AliasFilterMode.PINNED, alias.pinned)
        }
    }

    suspend fun clear() = database.clearAll()

    private suspend fun updateFilterMembership(
        aliasId: Int,
        filterMode: AliasFilterMode,
        included: Boolean
    ) {
        val dao = database.aliasDao()
        if (included) {
            dao.insertMembership(filterMembership(aliasId, filterMode))
        } else {
            dao.deleteMembership(aliasId, filterMode.name)
        }
    }

    private fun filterMembership(
        aliasId: Int,
        filterMode: AliasFilterMode
    ) = AliasFilterMembershipEntity(alias_id = aliasId, filter_mode = filterMode.name)

    private fun String.toFtsMatchExpression(): String =
        trim()
            .split(Regex("\\s+"))
            .filter(String::isNotBlank)
            .joinToString(" OR ") { token -> "\"${token.replace("\"", "\"\"")}\"" }
}
