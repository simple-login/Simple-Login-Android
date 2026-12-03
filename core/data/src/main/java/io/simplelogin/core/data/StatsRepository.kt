package io.simplelogin.core.data

import io.simplelogin.core.database.SimpleLoginDatabase
import io.simplelogin.core.model.api.Stats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StatsRepository @Inject constructor(private val database: SimpleLoginDatabase) {
    fun observe(): Flow<Stats?> = database.statsDao().observe().map { row ->
        row?.let {
            Stats(
                aliasCount = it.aliasCount,
                blockCount = it.blockCount,
                forwardCount = it.forwardCount,
                replyCount = it.replyCount
            )
        }
    }
}
