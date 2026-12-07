package io.github.nodyssey.ui.tools

import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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
        composeRule.setContent {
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
        // Invoke the refresh action directly; the wait below must also drain queued Main work.
        composeRule.onNodeWithText("刷新汇率").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.waitUntil(10_000) {
            // Always synchronize the Robolectric main queue before checking the IO request count.
            // Short-circuiting on that count starves the ViewModel's queued Main continuation.
            val rateVisible = composeRule.onAllNodesWithText("7.000000").fetchSemanticsNodes().isNotEmpty()
            synchronized(requests) { requests.size == 2 } && rateVisible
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

    @Test
    fun `date and number edits preserve the suffix beyond the old limits and invalid text is harmless`() {
        showSheet()
        val date = composeRule.onNodeWithText("到期日期（YYYY-MM-DD）")
        date.performScrollTo().performTextInput("2026-12-31")
        date.performTextInputSelection(TextRange(4)).performTextInput("中")
        date.assertTextContains("2026中-12-31")
        date.performTextReplacement("2026-12-31")
        date.performTextInputSelection(TextRange(10)).performTextInput("😀")
        date.assertTextContains("2026-12-31😀")
        // Selection replacement must replace the whole surrogate pair, not leave a lone half.
        date.performTextInputSelection(TextRange(10, 12)).performTextInput("x")
        date.assertTextContains("2026-12-31x")
        val price = composeRule.onNodeWithText("每周期续费价格")
        val original = "123456789012345678901234"
        price.performScrollTo().performTextInput(original)
        price.performTextInputSelection(TextRange(12)).performTextInput("😀")
        price.assertTextContains(original.take(12) + "😀" + original.drop(12))
        price.performTextInputSelection(TextRange(12, 14)).performTextInput("中")
        price.assertTextContains(original.take(12) + "中" + original.drop(12))
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        date.performScrollTo().performTextReplacement("2027-03-17")
        price.performScrollTo().performTextReplacement("365")
        composeRule.onNodeWithText("剩余 100 天 · 剩余价值 700.00 CNY").assertExists()
        price.performTextReplacement("-")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        price.performTextReplacement("1e9999")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        price.performTextReplacement("365")
        val period = composeRule.onNodeWithText("付款周期（天，可修改）")
        period.performScrollTo().performTextReplacement("0")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        period.performTextReplacement("365")
        val asking = composeRule.onNodeWithText("对方出售价（选填）")
        asking.performScrollTo().performTextInput("中")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        asking.performTextReplacement("")
        composeRule.onNode(isToggleable()).performScrollTo().performClick()
        val manualRate = composeRule.onNodeWithText("汇率：1 USD = ? CNY")
        manualRate.performScrollTo().performTextInput(".")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        manualRate.performTextReplacement("7")
        composeRule.onNodeWithText("剩余 100 天 · 剩余价值 700.00 CNY").assertExists()
    }

    @Test
    fun `picker shortcuts and saveable sheet restore text while switching either currency clears manual rate`() {
        val repository = testRepository()
        val clock = testClock()
        var visible by mutableStateOf(true)
        composeRule.setContent {
            val holder = rememberSaveableStateHolder()
            PlazaTheme {
                if (visible) {
                    holder.SaveableStateProvider("vps-calculator") {
                        VpsCalculatorSheet(repository, onDismiss = { visible = false }, clock = clock)
                    }
                }
            }
        }
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextInput("365")
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextInput("2027-03-17")
        composeRule.onNodeWithText("选择到期日期").performScrollTo().performClick()
        composeRule.onNodeWithText("18", useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("确定").performClick()
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").assertTextContains("2027-03-18")
        composeRule.onNodeWithText("90").performScrollTo().performClick()
        composeRule.onNodeWithText("付款周期（天，可修改）").assertTextContains("90")
        composeRule.onNodeWithText("对方出售价（选填）").performScrollTo().performTextInput("840")
        composeRule.onNode(isToggleable()).performScrollTo().performClick()
        composeRule.onNodeWithText("汇率：1 USD = ? CNY").performScrollTo().performTextInput("7.25")
        composeRule.runOnIdle { visible = false }
        composeRule.runOnIdle { visible = true }
        composeRule.onNodeWithText("每周期续费价格").assertTextContains("365")
        composeRule.onNodeWithText("付款周期（天，可修改）").assertTextContains("90")
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").assertTextContains("2027-03-18")
        composeRule.onNodeWithText("对方出售价（选填）").assertTextContains("840")
        composeRule.onNodeWithText("汇率：1 USD = ? CNY").assertTextContains("7.25")
        composeRule.onNodeWithText("USD").performScrollTo().performClick()
        composeRule.onNodeWithText("EUR").performClick()
        composeRule.onNodeWithText("汇率：1 EUR = ? CNY").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        composeRule.onNodeWithText("汇率：1 EUR = ? CNY").performScrollTo().performTextInput("8.1")
        composeRule.onNodeWithText("CNY").performScrollTo().performClick()
        composeRule.onNodeWithText("TWD").performClick()
        composeRule.onNodeWithText("汇率：1 EUR = ? TWD").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        // Returning to an old pair must not resurrect its previous manual quote.
        composeRule.onNodeWithText("EUR").performScrollTo().performClick()
        composeRule.onNodeWithText("USD").performClick()
        composeRule.onNodeWithText("TWD").performScrollTo().performClick()
        composeRule.onNodeWithText("CNY").performClick()
        composeRule.onNodeWithText("汇率：1 USD = ? CNY").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    }

    @Test
    fun `pinned hide keyboard action clears focus without dismissing or changing the form and editing can resume`() {
        var dismissals = 0
        val repository = testRepository()
        val clock = testClock()
        composeRule.setContent {
            PlazaTheme { VpsCalculatorSheet(repository, onDismiss = { dismissals++ }, clock = clock) }
        }
        val price = composeRule.onNodeWithText("每周期续费价格")
        price.performScrollTo().performTextInput("365")
        val asking = composeRule.onNodeWithText("对方出售价（选填）")
        asking.performScrollTo().performTextInput("100")
        asking.assertIsFocused()
        // No performScrollTo: this action is outside the form's scroll container.
        composeRule.onNodeWithText("收起键盘").assertIsDisplayed().performClick()
        asking.assertIsNotFocused().assertTextContains("100")
        price.assertTextContains("365")
        composeRule.runOnIdle { assertEquals(0, dismissals) }
        asking.performScrollTo().performTextInput("2")
        asking.assertIsFocused().assertTextContains("1002")
    }

    @Test
    fun `real Android input connection preserves Chinese composition emoji and selection across recomposition`() {
        // This exercises Compose's editable/IME API on the Android host, NOT UIKit or a device IME.
        val state = TextFieldState("123456789012345678901234")
        lateinit var view: View
        lateinit var connection: InputConnection
        var revision by mutableStateOf(0)
        composeRule.setContent {
            view = LocalView.current
            PlazaTheme {
                Column {
                    CalculatorNumber(state, "number")
                    Text(revision.toString())
                }
            }
        }
        composeRule.onNodeWithText("number").performClick()
        composeRule.runOnIdle {
            connection = checkNotNull(view.onCreateInputConnection(EditorInfo()))
            connection.setSelection(12, 12)
            connection.setComposingText("zhong", 1)
        }
        composeRule.runOnIdle {
            assertEquals("123456789012zhong345678901234", state.text.toString())
            assertEquals(TextRange(12, 17), state.composition)
            revision++
        }
        composeRule.runOnIdle {
            assertEquals(TextRange(12, 17), state.composition)
            assertEquals(TextRange(17), state.selection)
            connection.setComposingText("中文😀", 1)
        }
        composeRule.runOnIdle {
            assertEquals("123456789012中文😀345678901234", state.text.toString())
            assertEquals(TextRange(12, 16), state.composition)
            connection.finishComposingText()
            connection.setSelection(14, 16)
            connection.commitText("🚀", 1)
        }
        composeRule.runOnIdle {
            assertEquals("123456789012中文🚀345678901234", state.text.toString())
            assertEquals(null, state.composition)
            assertEquals(TextRange(16), state.selection)
        }
    }

    private fun testClock() = AppClock {
        java.time.LocalDate.of(2026, 12, 7).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun testRepository(): ReferenceExchangeRateRepository {
        val http = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse =
                HttpResponse(200, request.url, emptyMap(), """{"base":"USD","quote":"CNY","date":"2026-12-04","rate":7.0}""")
        }
        return ReferenceExchangeRateRepository(
            http,
            PreferenceDataStoreFactory.create(scope = scope) { File(directory, "extra.preferences_pb") },
            testClock(),
        )
    }

    private fun showSheet() {
        val repository = testRepository()
        val clock = testClock()
        composeRule.setContent {
            PlazaTheme { VpsCalculatorSheet(repository, onDismiss = {}, clock = clock) }
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("7.000000").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
