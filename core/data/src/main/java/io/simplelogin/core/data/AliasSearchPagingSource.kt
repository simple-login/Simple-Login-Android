package io.simplelogin.core.data

import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.withTransaction
import io.simplelogin.core.common.PAGE_SIZE
import io.simplelogin.core.database.AliasFilterMembershipEntity
import io.simplelogin.core.database.AliasWithMailboxes
import io.simplelogin.core.database.SimpleLoginDatabase
import io.simplelogin.core.database.cacheAlias
import io.simplelogin.core.database.toEntity
import io.simplelogin.core.model.Result
import io.simplelogin.core.model.api.ApiKey
import io.simplelogin.core.network.datasource.AliasesRemoteDatasource

class AliasSearchPagingSource(
    private val apiKey: ApiKey,
    private val query: String,
    private val database: SimpleLoginDatabase,
    private val datasource: AliasesRemoteDatasource
) : PagingSource<Int, AliasWithMailboxes>() {
    override fun getRefreshKey(state: PagingState<Int, AliasWithMailboxes>): Int? =
        state.anchorPosition?.let { anchor ->
            state.closestPageToPosition(anchor)?.prevKey?.plus(1)
                ?: state.closestPageToPosition(anchor)?.nextKey?.minus(1)
        }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, AliasWithMailboxes> {
        val page = params.key ?: 0
        return when (
            val result = datasource.searchAliases(
                apiKey = apiKey,
                query = query,
                pageId = page
            )
        ) {
            is Result.Failure -> LoadResult.Error(PagingApiException(result.error))
            is Result.Success -> {
                val aliases = result.value.aliases
                database.withTransaction {
                    aliases.forEach { alias -> database.cacheAlias(alias) }
                    database.aliasDao().insertMemberships(
                        aliases.map { alias ->
                            AliasFilterMembershipEntity(alias_id = alias.id.value, filter_mode = "ALL")
                        }
                    )
                }
                LoadResult.Page(
                    data = aliases.map { alias ->
                        AliasWithMailboxes(
                            alias = alias.toEntity(),
                            mailboxes = alias.mailboxes.map { it.toEntity() }
                        )
                    },
                    prevKey = if (page == 0) null else page - 1,
                    nextKey = if (aliases.size < PAGE_SIZE) null else page + 1
                )
            }
        }
    }
}
