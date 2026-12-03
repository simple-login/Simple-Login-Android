package io.simplelogin.core.data

import androidx.paging.LoadType
import androidx.paging.ExperimentalPagingApi
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.InvalidationTracker
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import io.simplelogin.core.database.AliasFilterMembershipEntity
import io.simplelogin.core.database.SimpleLoginDatabase
import io.simplelogin.core.database.SyncMetaEntity
import io.simplelogin.core.database.toEntity
import io.simplelogin.core.model.Result
import io.simplelogin.core.model.api.Alias
import io.simplelogin.core.model.api.AliasId
import io.simplelogin.core.model.api.ApiError
import io.simplelogin.core.model.api.ApiKey
import io.simplelogin.core.model.api.BlockForward
import io.simplelogin.core.model.api.Contact
import io.simplelogin.core.model.api.Mailbox
import io.simplelogin.core.model.api.MailboxLite
import io.simplelogin.core.model.api.Mailboxes
import io.simplelogin.core.model.api.RandomMode
import io.simplelogin.core.model.api.Stats
import io.simplelogin.core.model.api.UpdateAliasOption
import io.simplelogin.core.model.api.UpdateMailboxOption
import io.simplelogin.core.model.ui.AliasFilterMode
import io.simplelogin.core.network.DeletedResponse
import io.simplelogin.core.network.EnabledResponse
import io.simplelogin.core.network.datasource.AliasDetailsRemoteDatasource
import io.simplelogin.core.network.datasource.AliasesRemoteDatasource
import io.simplelogin.core.network.datasource.MailboxesRemoteDatasource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalPagingApi::class)
class AliasRemoteMediatorTest {
    private lateinit var database: SimpleLoginDatabase
    private lateinit var datasource: FakeAliasesDatasource
    private val network = FakeNetworkStatus(true)
    private val mailboxDatasource = FakeMailboxesDatasource()
    private val pagingState = PagingState<Int, io.simplelogin.core.database.AliasWithMailboxes>(
        pages = emptyList(),
        anchorPosition = null,
        config = PagingConfig(pageSize = 20),
        leadingPlaceholderCount = 0
    )

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            SimpleLoginDatabase::class.java
        ).allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        datasource = FakeAliasesDatasource()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun refreshAndAppendReplaceTheServerSnapshotAndPruneDeletedAliases() = runTest {
        val stale = alias(50)
        database.aliasDao().insertAliases(listOf(stale.toEntity()))
        database.aliasDao().insertMemberships(
            listOf(AliasFilterMembershipEntity(stale.id.value, "ALL"))
        )
        database.syncMetaDao().upsert(SyncMetaEntity("ALL", 1, 1L, 10L))
        datasource.pages[0] = listOf(alias(1), alias(2))
        datasource.pages[1] = emptyList()

        val mediator = mediator()
        val refresh = mediator.load(LoadType.REFRESH, pagingState)
        assertTrue(refresh is androidx.paging.RemoteMediator.MediatorResult.Success)
        assertEquals(3, database.aliasDao().count())

        val append = mediator.load(LoadType.APPEND, pagingState)
        assertTrue(append is androidx.paging.RemoteMediator.MediatorResult.Success)
        assertEquals(2, database.aliasDao().count())
        assertEquals(2, database.aliasDao().countMembership("ALL"))
    }

    @Test
    fun failedRefreshLeavesExistingRowsUntouched() = runTest {
        val cached = alias(3)
        database.aliasDao().insertAliases(listOf(cached.toEntity()))
        database.aliasDao().insertMemberships(
            listOf(AliasFilterMembershipEntity(cached.id.value, "ALL"))
        )
        datasource.failAliases = true

        val result = mediator().load(LoadType.REFRESH, pagingState)

        assertTrue(result is androidx.paging.RemoteMediator.MediatorResult.Error)
        assertTrue(database.aliasDao().contains(cached.id.value))
        assertEquals(1, database.aliasDao().countMembership("ALL"))
    }

    @Test
    fun offlineInitializationKeepsCachedRowsAvailableWithoutFetching() = runTest {
        val cached = alias(7)
        database.aliasDao().insertAliases(listOf(cached.toEntity()))
        database.aliasDao().insertMemberships(
            listOf(AliasFilterMembershipEntity(cached.id.value, "ALL"))
        )
        network.online = false
        val mediator = mediator()

        assertEquals(
            androidx.paging.RemoteMediator.InitializeAction.SKIP_INITIAL_REFRESH,
            mediator.initialize()
        )
        val result = database.aliasDao().pagingSource("ALL").load(
            PagingSource.LoadParams.Refresh(null, 20, false)
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf(7), result.data.map { it.alias.id })
    }

    @Test
    fun identicalRefreshDoesNotInvalidateListTables() = runTest {
        serveSnapshot(listOf(alias(1, mailboxId = 10), alias(2, mailboxId = 10)))
        fullRefresh()

        val invalidated = observeTables()
        fullRefresh()

        assertEquals(emptySet<String>(), invalidated)
        assertEquals(2, database.aliasDao().countMembership("ALL"))
    }

    @Test
    fun changedAliasInvalidatesAliasesButNotUnchangedTables() = runTest {
        serveSnapshot(listOf(alias(1, mailboxId = 10), alias(2, mailboxId = 10)))
        fullRefresh()

        val invalidated = observeTables()
        serveSnapshot(listOf(alias(1, mailboxId = 10).copy(note = "changed"), alias(2, mailboxId = 10)))
        fullRefresh()

        assertEquals(setOf("aliases"), invalidated.intersect(LIST_TABLES.toSet()))
    }

    @Test
    fun changedMailboxLinkInvalidatesOnlyLinks() = runTest {
        mailboxDatasource.mailboxes = listOf(mailbox(10), mailbox(11))
        datasource.pages[0] = listOf(alias(1, mailboxId = 10))
        datasource.pages[1] = emptyList()
        fullRefresh()

        val invalidated = observeTables()
        datasource.pages[0] = listOf(alias(1, mailboxId = 11))
        fullRefresh()

        assertEquals(setOf("alias_mailbox"), invalidated.intersect(LIST_TABLES.toSet()))
    }

    @Test
    fun aliasMissingFromLaterRefreshIsStillPruned() = runTest {
        serveSnapshot(listOf(alias(1, mailboxId = 10), alias(2, mailboxId = 10)))
        fullRefresh()

        serveSnapshot(listOf(alias(2, mailboxId = 10)))
        fullRefresh()

        assertFalse(database.aliasDao().contains(1))
        assertTrue(database.aliasDao().contains(2))
        assertEquals(1, database.aliasDao().countMembership("ALL"))
    }

    private fun serveSnapshot(aliases: List<Alias>) {
        mailboxDatasource.mailboxes = aliases.flatMap { it.mailboxes }.distinct().map { mailbox(it.id) }
        datasource.pages[0] = aliases
        datasource.pages[1] = emptyList()
    }

    private suspend fun fullRefresh() {
        val mediator = mediator()
        assertTrue(mediator.load(LoadType.REFRESH, pagingState) is androidx.paging.RemoteMediator.MediatorResult.Success)
        assertTrue(mediator.load(LoadType.APPEND, pagingState) is androidx.paging.RemoteMediator.MediatorResult.Success)
    }

    private fun observeTables(): MutableSet<String> {
        val invalidated = mutableSetOf<String>()
        database.invalidationTracker.addObserver(
            object : InvalidationTracker.Observer(LIST_TABLES + "stats") {
                override fun onInvalidated(tables: Set<String>) {
                    invalidated += tables
                }
            }
        )
        return invalidated
    }

    private fun mailbox(id: Int) = Mailbox(
        id = id,
        email = "box$id@example.com",
        default = id == 10,
        creationTimestamp = 1.0,
        aliasCount = 1,
        verified = true
    )

    private fun mediator() = AliasRemoteMediator(
        apiKey = ApiKey("key"),
        filterMode = AliasFilterMode.ALL,
        database = database,
        aliasesDatasource = datasource,
        mailboxesDatasource = mailboxDatasource,
        connectivityObserver = network
    )

    private fun alias(id: Int, mailboxId: Int? = null) = Alias(
        id = AliasId(id),
        email = "alias$id@example.com",
        name = null,
        enabled = true,
        creationTimestamp = id.toDouble(),
        blockCount = 0,
        forwardCount = 0,
        replyCount = 0,
        note = null,
        pgpSupported = false,
        pgpDisabled = false,
        mailboxes = listOfNotNull(mailboxId?.let { MailboxLite(it, "box$it@example.com") }),
        latestActivity = null,
        pinned = false
    )

    private companion object {
        val LIST_TABLES = arrayOf("aliases", "alias_filter_membership", "alias_mailbox", "mailboxes")
    }

    private class FakeNetworkStatus(var online: Boolean) : NetworkStatus {
        override fun observe(): Flow<Boolean> = flowOf(online)
        override fun isOnline(): Boolean = online
    }

    private class FakeAliasesDatasource : AliasesRemoteDatasource {
        val pages = mutableMapOf<Int, List<Alias>>()
        var failAliases = false

        override suspend fun fetchStats(apiKey: ApiKey): Result<Stats, ApiError> =
            Result.Success(Stats(2, 0, 0, 0))

        override suspend fun fetchAliases(
            apiKey: ApiKey,
            filterMode: AliasFilterMode,
            pageId: Int
        ): Result<io.simplelogin.core.model.api.Aliases, ApiError> =
            if (failAliases) {
                Result.Failure(ApiError.NoConnection)
            } else {
                Result.Success(io.simplelogin.core.model.api.Aliases(pages[pageId].orEmpty()))
            }

        override suspend fun searchAliases(
            apiKey: ApiKey,
            query: String,
            pageId: Int
        ): Result<io.simplelogin.core.model.api.Aliases, ApiError> =
            Result.Success(io.simplelogin.core.model.api.Aliases(emptyList()))

        override suspend fun toggle(
            apiKey: ApiKey,
            aliasId: AliasId
        ): Result<EnabledResponse, ApiError> = Result.Success(EnabledResponse(true))

        override suspend fun delete(apiKey: ApiKey, aliasId: AliasId): Result<Unit, ApiError> =
            Result.Success(Unit)

        override suspend fun random(
            apiKey: ApiKey,
            mode: RandomMode,
            note: String?
        ): Result<Alias, ApiError> = Result.Failure(ApiError.NoConnection)
    }

    private class FakeMailboxesDatasource : MailboxesRemoteDatasource {
        var mailboxes = emptyList<Mailbox>()

        override suspend fun getMailboxes(apiKey: ApiKey): Result<Mailboxes, ApiError> =
            Result.Success(Mailboxes(mailboxes))

        override suspend fun createMailbox(
            apiKey: ApiKey,
            email: String
        ): Result<Mailbox, ApiError> = Result.Failure(ApiError.NoConnection)

        override suspend fun deleteMailbox(
            apiKey: ApiKey,
            mailbox: Mailbox,
            transferredMailbox: Mailbox?
        ): Result<Boolean, ApiError> = Result.Success(true)

        override suspend fun updateMailbox(
            apiKey: ApiKey,
            mailbox: Mailbox,
            options: UpdateMailboxOption
        ): Result<Boolean, ApiError> = Result.Success(true)
    }
}
