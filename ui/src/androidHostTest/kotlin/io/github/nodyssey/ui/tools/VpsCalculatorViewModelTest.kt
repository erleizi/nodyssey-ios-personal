package io.github.nodyssey.ui.tools

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.nodyssey.data.tools.ReferenceExchangeRateRepository
import io.github.nodyssey.ui.ViewModels
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.UploadProgress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class VpsCalculatorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val viewModels = ViewModels()
    private val oldRate = CompletableDeferred<Unit>()
    private val oldStarted = CompletableDeferred<Unit>()
    private val newFinished = CompletableDeferred<Unit>()
    private val directory = Files.createTempDirectory("nodyssey-calculator").toFile().apply { deleteOnExit() }
    private var calls = 0
    private val http = object : HttpTransport {
        override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
            calls++
            val usd = request.url.contains("/usd/")
            if (usd) {
                oldStarted.complete(Unit)
                oldRate.await()
            } else {
                newFinished.complete(Unit)
            }
            val base = if (usd) "USD" else "EUR"
            val value = if (usd) 7.0 else 8.0
            return HttpResponse(200, request.url, emptyMap(), """{"base":"$base","quote":"CNY","date":"2026-12-04","rate":$value}""")
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        viewModels.clear(dispatcher.scheduler)
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): VpsCalculatorViewModel {
        val repository = ReferenceExchangeRateRepository(
            http,
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(directory, "fx.preferences_pb") },
            AppClock { 1_800_000_000_000L },
            AppDispatchers(dispatcher, dispatcher),
        )
        return viewModels.track(VpsCalculatorViewModel(repository))
    }

    @Test
    fun `changing currencies cancels the old request and cannot apply its late rate`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.load("USD", "CNY", enabled = true, force = false)
        oldStarted.await()
        vm.load("EUR", "CNY", enabled = true, force = false)
        newFinished.await()
        vm.rate.first { it.base == "EUR" && !it.loading }
        assertEquals("EUR", vm.rate.value.base)
        assertEquals(8.0, vm.rate.value.result!!.quote!!.rate, 0.0)
        oldRate.complete(Unit)
        advanceUntilIdle()
        assertEquals("EUR", vm.rate.value.base)
        assertEquals(8.0, vm.rate.value.result!!.quote!!.rate, 0.0)
    }

    @Test
    fun `manual mode cancels automatic work and never silently overwrites the manual amount`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.load("USD", "CNY", enabled = true, force = false)
        oldStarted.await()
        vm.load("USD", "CNY", enabled = false, force = false)
        oldRate.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.rate.value.result)
        assertFalse(vm.rate.value.loading)
        assertEquals(1, calls)
    }
}
