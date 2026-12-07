package io.github.nodyssey.ui.tools

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nodyssey.data.tools.ReferenceExchangeRateRepository
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.UploadProgress
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1200dp")
class VpsCalculatorSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val directory = Files.createTempDirectory("nodyssey-calculator-sheet").toFile().apply { deleteOnExit() }
    private val requests = mutableListOf<HttpRequest>()

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `actual sheet calculates in target currency without sending prices or post content`() {
        val http = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                synchronized(requests) { requests += request }
                val base = if (request.url.contains("/eur/")) "EUR" else "USD"
                val rate = if (base == "EUR") 8.0 else 7.0
                return HttpResponse(200, request.url, emptyMap(), """{"base":"$base","quote":"CNY","date":"2026-12-04","rate":$rate}""")
            }
        }
        val clock = AppClock { java.time.LocalDate.of(2026, 12, 7).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        val repository = ReferenceExchangeRateRepository(
            http,
            PreferenceDataStoreFactory.create(scope = scope) { File(directory, "rates.preferences_pb") },
            clock,
        )
        lateinit var observedModel: VpsCalculatorViewModel
        composeRule.setContent {
            observedModel = viewModel(factory = VpsCalculatorViewModel.factory(repository))
            PlazaTheme { VpsCalculatorSheet(repository, onDismiss = {}, clock = clock) }
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("7.000000").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextInput("365")
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextInput("2027-03-17")
        composeRule.onNodeWithText("对方出售价（选填）").performScrollTo().performTextInput("840")
        composeRule.onNodeWithText("剩余 100 天 · 剩余价值 700.00 CNY").assertExists()
        composeRule.runOnIdle {
            val sent = synchronized(requests) { requests.toList() }
            assertEquals(1, sent.size)
            assertEquals("https://api.frankfurter.dev/v2/rate/usd/cny", sent.single().url)
            assertEquals(mapOf("Accept" to "application/json"), sent.single().headers)
            assertEquals(null, sent.single().body)
        }
        // One explicit refresh must not disable the cache for later currency switches.
        // Test refresh/cache semantics, independently of IME touch occlusion after price entry.
        composeRule.onNodeWithText("刷新汇率").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        try {
            composeRule.waitUntil(10_000) {
                synchronized(requests) { requests.size == 2 } &&
                    composeRule.onAllNodesWithText("7.000000").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (failure: Throwable) {
            val beforeIdle = synchronized(requests) { requests.map { it.url } }
            val beforeState = observedModel.rate.value
            System.err.println("Refresh diagnostics before synchronization: requests=$beforeIdle; state=$beforeState")
            val tree = runCatching { composeRule.onAllNodes(isRoot(), useUnmergedTree = true).printToString() }.getOrElse { it.toString() }
            val afterIdle = synchronized(requests) { requests.map { it.url } }
            throw AssertionError(
                "Refresh diagnostics: requestsBeforeIdle=$beforeIdle; stateBeforeIdle=$beforeState; " +
                    "requestsAfterIdle=$afterIdle; stateAfterIdle=${observedModel.rate.value}\n$tree",
                failure,
            )
        }
        composeRule.onNodeWithText("USD").performScrollTo().performClick()
        composeRule.onNodeWithText("EUR").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("8.000000").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("EUR").performScrollTo().performClick()
        composeRule.onNodeWithText("USD").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("7.000000").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnIdle { assertEquals(3, synchronized(requests) { requests.size }) }
    }

    @Test
    fun `a manually entered date outside the picker year range does not crash the dialog`() {
        val http = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse =
                HttpResponse(503, request.url, emptyMap(), "")
        }
        val repository = ReferenceExchangeRateRepository(
            http,
            PreferenceDataStoreFactory.create(scope = scope) { File(directory, "dates.preferences_pb") },
        )
        composeRule.setContent {
            PlazaTheme { VpsCalculatorSheet(repository, onDismiss = {}) }
        }
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextInput("2200-01-01")
        composeRule.onNodeWithText("选择到期日期").performScrollTo().performClick()
        composeRule.onNodeWithText("确定").assertExists()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNodeWithText("2200-01-01").assertExists()
    }
}
