package io.simplelogin.core.network.datasource

import io.simplelogin.core.model.Result
import io.simplelogin.core.model.api.ApiError
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseRemoteDatasourceTest {
    @Test
    fun ioFailuresMapToNoConnection() = runTest {
        val result = BaseRemoteDatasource().safeApiCall<String> {
            throw IOException("offline")
        }

        assertEquals(Result.Failure(ApiError.NoConnection), result)
    }

    @Test
    fun coroutineCancellationIsNotConvertedToAnApiError() = runTest {
        var wasCancelled = false
        try {
            BaseRemoteDatasource().safeApiCall<String> {
                throw CancellationException("cancelled")
            }
        } catch (_: CancellationException) {
            wasCancelled = true
        }
        assertTrue(wasCancelled)
    }
}
