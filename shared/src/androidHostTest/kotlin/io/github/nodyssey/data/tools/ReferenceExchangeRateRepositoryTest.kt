package io.github.nodyssey.data.tools

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.UploadProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ReferenceExchangeRateRepositoryTest {
    private val directory = Files.createTempDirectory("nodyssey-fx").toFile().apply { deleteOnExit() }
    private var now = 1_800_000_000_000L
    private val requests = mutableListOf<HttpRequest>()
    private var reply: String = """{"base":"USD","quote":"CNY","date":"2026-12-04","rate":7.0}"""
    private var failure: Exception? = null
    private val http = object : HttpTransport {
        override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
            requests += request
            failure?.let { throw it }
            return HttpResponse(200, request.url, emptyMap(), reply)
        }
    }

    private fun TestScope.repository(scope: CoroutineScope = backgroundScope): ReferenceExchangeRateRepository {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return ReferenceExchangeRateRepository(
            http,
            PreferenceDataStoreFactory.create(scope = scope) { File(directory, "fx.preferences_pb") },
            AppClock { now },
            AppDispatchers(dispatcher, dispatcher),
        )
    }

    @Test
    fun `only currency pair leaves device and a fresh cache avoids a second request`() = runTest {
        val repository = repository()
        val first = repository.latest("USD", "CNY")
        assertEquals(7.0, first.quote!!.rate, 0.0)
        assertFalse(first.fromCache)
        val cached = repository.latest("USD", "CNY")
        assertTrue(cached.fromCache)
        assertEquals(1, requests.size)
        assertEquals("https://api.frankfurter.dev/v2/rate/usd/cny", requests.single().url)
        assertEquals(mapOf("Accept" to "application/json"), requests.single().headers)
        assertNull(requests.single().body)
    }

    @Test
    fun `expired persisted rates survive restart but failed refresh is never labelled fresh`() = runTest {
        val firstScope = CoroutineScope(coroutineContext + Job())
        repository(firstScope).latest("USD", "CNY")
        firstScope.coroutineContext[Job]!!.cancelAndJoin()
        now += 7 * 60 * 60 * 1000L
        failure = IllegalStateException("offline")
        val restored = repository().latest("USD", "CNY")
        assertTrue(restored.fromCache)
        assertTrue(restored.refreshFailed)
        assertEquals("2026-12-04", restored.quote!!.date)
        assertEquals(7.0, restored.quote!!.rate, 0.0)
        assertEquals(2, requests.size)
    }

    @Test
    fun `same currency never asks the service`() = runTest {
        val result = repository().latest("CNY", "CNY")
        assertEquals(1.0, result.quote!!.rate, 0.0)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `a mismatched currency response cannot replace the correct cached rate`() = runTest {
        val repository = repository()
        repository.latest("USD", "CNY")
        reply = """{"base":"EUR","quote":"CNY","date":"2026-12-07","rate":8.0}"""
        val result = repository.latest("USD", "CNY", forceRefresh = true)
        assertTrue(result.refreshFailed)
        assertEquals(7.0, result.quote!!.rate, 0.0)
    }

    @Test
    fun `invalid and missing rates show failure instead of a one to one conversion`() = runTest {
        reply = """{"base":"USD","quote":"CNY","date":"bad-date","rate":-1.0}"""
        val result = repository().latest("USD", "CNY")
        assertTrue(result.refreshFailed)
        assertNull(result.quote)
    }

    @Test
    fun `cancelling a calculator is not converted into an offline cache result`() = runTest {
        failure = CancellationException("sheet dismissed")
        var cancelled = false
        try {
            repository().latest("USD", "CNY")
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }
}
