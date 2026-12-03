package io.simplelogin.core.database

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import io.simplelogin.core.model.api.ActivityAction
import io.simplelogin.core.model.api.Alias
import io.simplelogin.core.model.api.AliasId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.first

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AliasDaoTest {
    private lateinit var database: SimpleLoginDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            SimpleLoginDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun listOrdersPinnedFirstThenLatestActivityAndCreation() = runTest {
        val aliases = listOf(
            alias(id = 3, created = 80.0).toEntity(),
            alias(id = 1, created = 1.0, activityAt = 100.0).toEntity(),
            alias(id = 2, created = 5.0, pinned = true).toEntity()
        )
        database.aliasDao().insertAliases(aliases)
        database.aliasDao().insertMemberships(
            aliases.map {
                AliasFilterMembershipEntity(
                    alias_id = it.id,
                    filter_mode = "ALL"
                )
            }
        )

        val result = database.aliasDao().pagingSource("ALL").load(
            PagingSource.LoadParams.Refresh(
                key = null,
                loadSize = 20,
                placeholdersEnabled = false
            )
        )
        val rows = (result as PagingSource.LoadResult.Page).data

        assertEquals(listOf(2, 1, 3), rows.map { it.alias.id })
        assertEquals(100.0, rows[1].alias.sort_timestamp, 0.0)
    }

    @Test
    fun fullTextIndexTracksAliasWritesAndDeletes() = runTest {
        val alias = alias(id = 4, created = 10.0, name = "Work Inbox", note = "receipts")
        database.aliasDao().insertAliases(listOf(alias.toEntity()))

        val match = database.aliasDao().search("\"receipts\"").load(
            PagingSource.LoadParams.Refresh(null, 20, false)
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf(4), match.data.map { it.alias.id })

        database.aliasDao().delete(4)
        val noMatch = database.aliasDao().search("\"receipts\"").load(
            PagingSource.LoadParams.Refresh(null, 20, false)
        ) as PagingSource.LoadResult.Page
        assertEquals(emptyList<Int>(), noMatch.data.map { it.alias.id })
    }

    @Test
    fun mapperRoundTripsLatestActivityAndMailboxLites() {
        val source = alias(id = 9, created = 12.0, activityAt = 20.0)
            .copy(mailboxes = listOf(io.simplelogin.core.model.api.MailboxLite(2, "box@example.com")))

        val mapped = AliasWithMailboxes(
            alias = source.toEntity(),
            mailboxes = source.mailboxes.map { it.toEntity() }
        ).toModel()

        assertEquals(source, mapped)
    }

    @Test
    fun partialMailboxRowsAreNotPresentedAsFullMailboxes() {
        val mailbox = io.simplelogin.core.model.api.MailboxLite(7, "box@example.com").toEntity()

        assertNull(mailbox.toModelOrNull())

        val complete = mailbox.copy(
            isDefault = true,
            creationTimestamp = 4.0,
            aliasCount = 2,
            verified = true
        ).toModelOrNull()
        assertNotNull(complete)
        assertEquals("box@example.com", complete?.email)
    }

    @Test
    fun mailboxRefreshRemovesMailboxesMissingFromServer() = runTest {
        val mailboxDao = database.mailboxDao()
        mailboxDao.upsertMailboxes(
            listOf(
                io.simplelogin.core.model.api.MailboxLite(1, "old@example.com").toEntity(),
                io.simplelogin.core.model.api.MailboxLite(2, "current@example.com").toEntity()
            )
        )

        mailboxDao.deleteMailboxesNotIn(listOf(2))

        assertEquals(listOf(2), mailboxDao.observeAll().first().map { it.id })
    }

    private fun alias(
        id: Int,
        created: Double,
        activityAt: Double? = null,
        pinned: Boolean = false,
        name: String? = null,
        note: String? = null
    ) = Alias(
        id = AliasId(id),
        email = "alias$id@example.com",
        name = name,
        enabled = true,
        creationTimestamp = created,
        blockCount = 0,
        forwardCount = 0,
        replyCount = 0,
        note = note,
        pgpSupported = false,
        pgpDisabled = false,
        mailboxes = emptyList(),
        latestActivity = activityAt?.let {
            Alias.LatestActivity(
                action = ActivityAction.FORWARD,
                contact = Alias.LatestActivity.Contact(
                    email = "contact@example.com",
                    name = null,
                    reverseAlias = "reverse@example.com"
                ),
                timestamp = it
            )
        },
        pinned = pinned
    )
}
