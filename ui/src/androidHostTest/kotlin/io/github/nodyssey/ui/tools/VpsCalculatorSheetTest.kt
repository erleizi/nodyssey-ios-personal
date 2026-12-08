package io.github.nodyssey.ui.tools

import android.content.ClipboardManager
import android.content.Context
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import io.github.nodyssey.data.tools.ReferenceExchangeRateRepository
import io.github.nodyssey.data.tools.VpsTradeSettlement
import io.github.nodyssey.data.tools.VpsValueCalculator
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.ui.postdetail.PostDetailScreen
import io.github.nodyssey.ui.postdetail.PostDetailUiState
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.UploadProgress
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.theme.LocalIosReadingCards
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        var failRefresh = false
        val http = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                val unavailable = synchronized(requests) {
                    requests += request
                    failRefresh
                }
                if (unavailable) return HttpResponse(503, request.url, emptyMap(), "")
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
            referenceQuoteVisible("USD", "7.000000")
        }
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextInput("365")
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextInput("2027-03-17")
        composeRule.onNodeWithText("交易价（不含费用，选填）").performScrollTo().performTextInput("840")
        composeRule.onNodeWithContentDescription("机器残值：700.00 CNY").assertExists()
        composeRule.onNodeWithContentDescription("到期日期：2027-03-17").assertExists()
        composeRule.onNodeWithContentDescription("剩余天数：100 天／365 天（27.4%）").assertExists()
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
            val rateVisible = referenceQuoteVisible("USD", "7.000000")
            synchronized(requests) { requests.size == 2 } && rateVisible
        }
        composeRule.onNodeWithText("USD（美元）").performScrollTo().performClick()
        composeRule.onNodeWithText("EUR（欧元）").performClick()
        composeRule.waitUntil(10_000) {
            referenceQuoteVisible("EUR", "8.000000")
        }
        composeRule.onNodeWithText("EUR（欧元）").performScrollTo().performClick()
        composeRule.onNodeWithText("USD（美元）").performClick()
        composeRule.waitUntil(10_000) {
            referenceQuoteVisible("USD", "7.000000")
        }
        assertTrue(referenceQuoteVisible("USD", "7.000000", " · 缓存"))
        composeRule.runOnIdle {
            synchronized(requests) {
                assertEquals(3, requests.size)
                failRefresh = true
            }
        }
        composeRule.onNodeWithText("刷新汇率").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.waitUntil(10_000) {
            val fallbackVisible = referenceQuoteVisible("USD", "7.000000", " · 旧缓存，刷新失败")
            synchronized(requests) { requests.size == 4 } && fallbackVisible
        }
        composeRule.onNodeWithContentDescription("机器残值：700.00 CNY").assertExists()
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
        composeRule.onNodeWithText("选择到期日期").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithText("确定").assertExists()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNodeWithText("2200-01-01").assertExists()
    }

    @Test
    fun `date and number edits preserve the suffix beyond the old limits and invalid text is harmless`() {
        showSheet()
        val date = composeRule.onNodeWithText("到期日期（YYYY-MM-DD）")
        date.performScrollTo().performTextInput("2026-12-31")
        date.performTextInputSelection(TextRange(4))
        date.performTextInput("中")
        date.assertTextContains("2026中-12-31")
        date.performTextReplacement("2026-12-31")
        date.performTextInputSelection(TextRange(10))
        date.performTextInput("😀")
        date.assertTextContains("2026-12-31😀")
        // Selection replacement must replace the whole surrogate pair, not leave a lone half.
        date.performTextInputSelection(TextRange(10, 12))
        date.performTextInput("x")
        date.assertTextContains("2026-12-31x")
        val price = composeRule.onNodeWithText("每周期续费价格")
        val original = "123456789012345678901234"
        price.performScrollTo().performTextInput(original)
        price.performTextInputSelection(TextRange(12))
        price.performTextInput("😀")
        price.assertTextContains(original.take(12) + "😀" + original.drop(12))
        price.performTextInputSelection(TextRange(12, 14))
        price.performTextInput("中")
        price.assertTextContains(original.take(12) + "中" + original.drop(12))
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        date.performScrollTo().performTextReplacement("2027-03-17")
        price.performScrollTo().performTextReplacement("365")
        composeRule.onNodeWithContentDescription("机器残值：700.00 CNY").assertExists()
        composeRule.onNodeWithContentDescription("到期日期：2027-03-17").assertExists()
        composeRule.onNodeWithContentDescription("剩余天数：100 天／365 天（27.4%）").assertExists()
        price.performTextReplacement("-")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        price.performTextReplacement("1e9999")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        price.performTextReplacement("365")
        val period = composeRule.onNodeWithText("付款周期（天，可修改）")
        period.performScrollTo().performTextReplacement("0")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        period.performTextReplacement("365")
        val asking = composeRule.onNodeWithText("交易价（不含费用，选填）")
        asking.performScrollTo().performTextInput("中")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        asking.performTextReplacement("")
        composeRule.onNodeWithContentDescription("自动获取参考汇率").performScrollTo().performClick()
        val manualRate = composeRule.onNodeWithText("手填汇率：1 USD = ? CNY")
        manualRate.performScrollTo().performTextInput(".")
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        manualRate.performTextReplacement("7")
        composeRule.onNodeWithContentDescription("机器残值：700.00 CNY").assertExists()
        composeRule.onNodeWithContentDescription("到期日期：2027-03-17").assertExists()
        composeRule.onNodeWithContentDescription("剩余天数：100 天／365 天（27.4%）").assertExists()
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
        composeRule.onNodeWithText("选择到期日期").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        try {
            // Material exposes the complete date on the day button; its numeric child clears semantics.
            // This exact text comes from the failing runner's unmerged tree (the host locale is English).
            composeRule.onNodeWithText("Thursday, March 18, 2027", useUnmergedTree = true).performClick()
        } catch (failure: AssertionError) {
            val roots = composeRule.onAllNodes(isRoot(), useUnmergedTree = true)
            roots.fetchSemanticsNodes().indices.forEach { index -> println(roots[index].printToString()) }
            throw failure
        }
        composeRule.onNodeWithText("确定").performClick()
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").assertTextContains("2027-03-18")
        composeRule.onNodeWithText("季付 · 90 天").performScrollTo().performClick()
        composeRule.onNodeWithText("付款周期（天，可修改）").assertTextContains("90")
        composeRule.onNodeWithText("交易价（不含费用，选填）").performScrollTo().performTextInput("840")
        composeRule.onNodeWithContentDescription("自动获取参考汇率").performScrollTo().performClick()
        composeRule.onNodeWithText("手填汇率：1 USD = ? CNY").performScrollTo().performTextInput("7.25")
        composeRule.runOnIdle { visible = false }
        composeRule.runOnIdle { visible = true }
        composeRule.onNodeWithText("每周期续费价格").assertTextContains("365")
        composeRule.onNodeWithText("付款周期（天，可修改）").assertTextContains("90")
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").assertTextContains("2027-03-18")
        composeRule.onNodeWithText("交易价（不含费用，选填）").assertTextContains("840")
        composeRule.onNodeWithText("手填汇率：1 USD = ? CNY").assertTextContains("7.25")
        composeRule.onNodeWithText("USD（美元）").performScrollTo().performClick()
        composeRule.onNodeWithText("EUR（欧元）").performClick()
        composeRule.onNodeWithText("手填汇率：1 EUR = ? CNY").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        composeRule.onNodeWithText("手填汇率：1 EUR = ? CNY").performScrollTo().performTextInput("8.1")
        composeRule.onNodeWithText("CNY（人民币）").performScrollTo().performClick()
        composeRule.onNodeWithText("TWD（新台币）").performClick()
        composeRule.onNodeWithText("手填汇率：1 EUR = ? TWD").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        // Returning to an old pair must not resurrect its previous manual quote.
        composeRule.onNodeWithText("EUR（欧元）").performScrollTo().performClick()
        composeRule.onNodeWithText("USD（美元）").performClick()
        composeRule.onNodeWithText("TWD（新台币）").performScrollTo().performClick()
        composeRule.onNodeWithText("CNY（人民币）").performClick()
        composeRule.onNodeWithText("手填汇率：1 USD = ? CNY").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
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
        val asking = composeRule.onNodeWithText("交易价（不含费用，选填）")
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

    private fun referenceQuoteVisible(base: String, rate: String, status: String = ""): Boolean =
        composeRule.onAllNodesWithText("参考汇率：1 $base = $rate CNY · 报价日期 2026-12-04$status", substring = status.isEmpty()).fetchSemanticsNodes().isNotEmpty()

    private fun copyResult(): String {
        composeRule.onNodeWithText("复制计算结果").performScrollTo().performClick()
        composeRule.waitForIdle()
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
    }

    private fun showSheet() {
        val repository = testRepository()
        val clock = testClock()
        composeRule.setContent {
            PlazaTheme { VpsCalculatorSheet(repository, onDismiss = {}, clock = clock) }
        }
        composeRule.waitUntil(10_000) {
            referenceQuoteVisible("USD", "7.000000")
        }
    }

    @Test
    fun `iOS collapsed fee settings never turn off active broker or lose an odd Push split`() {
        val repository = testRepository()
        val day = AppClock { java.time.LocalDate.of(2026, 12, 8).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        composeRule.setContent {
            CompositionLocalProvider(LocalIosReadingCards provides true) {
                PlazaTheme { VpsCalculatorSheet(repository, onDismiss = {}, clock = day) }
            }
        }
        composeRule.onNodeWithContentDescription("自动获取参考汇率").performScrollTo().performClick()
        composeRule.onNodeWithText("手填汇率：1 USD = ? CNY").performScrollTo().performTextReplacement("6.659300")
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextReplacement("60")
        composeRule.onNodeWithText("三年 · 1095 天").performScrollTo().performClick()
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextReplacement("2029-10-26")
        composeRule.onNodeWithText("交易价（不含费用，选填）").performScrollTo().performTextReplacement("450")
        val toggle = composeRule.onNodeWithTag("vps-fee-disclosure")
        val push = composeRule.onNode(hasText("Push 费用") and hasSetTextAction())
        push.assertDoesNotExist()
        composeRule.onNodeWithContentDescription("买家总支出：450.00 CNY").assertExists()
        composeRule.onNodeWithContentDescription("卖家净实收：450.00 CNY").assertExists()
        toggle.performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("中介费").performScrollTo().performClick()
        composeRule.onAllNodesWithText("卖家承担")[1].performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        toggle.performScrollTo().performClick()
        toggle.assertTextContains("中介费 5% · 卖家承担", substring = true)
        push.assertDoesNotExist()
        composeRule.onNodeWithContentDescription("卖家净实收：427.50 CNY").assertExists()
        toggle.performScrollTo().performClick()
        push.performScrollTo().performTextReplacement("5.01")
        composeRule.onNodeWithText("结果及出售价币种 CNY（人民币）").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onAllNodesWithText("AA 分摊")[0].performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        toggle.performScrollTo().performClick()
        toggle.assertTextContains("5.01 CNY · AA 分摊", substring = true)
        toggle.assertTextContains("中介费 5% · 卖家承担", substring = true)
        composeRule.onNodeWithContentDescription("买家总支出：452.51 CNY").assertExists()
        composeRule.onNodeWithContentDescription("卖家净实收：425.00 CNY").assertExists()
        val text = copyResult()
        assertTrue(text.contains("| 机器残值 | 384.23 CNY |"))
        assertTrue(text.contains("AA：买家 2.51／卖家 2.50 CNY"))
        assertFalse(text.contains("Frankfurter"))
        toggle.performScrollTo().performClick()
        push.assertTextContains("5.01")
        push.performScrollTo().performTextReplacement("x")
        toggle.performScrollTo().performClick()
        toggle.assertTextContains("费用输入无效，请展开检查。")
        composeRule.onNodeWithText("复制计算结果").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("买家总支出：452.51 CNY").assertDoesNotExist()
    }

    @Test
    fun `fees reuse the quote preserve original value and never copy a stale invalid settlement`() {
        showSheet()
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextInput("365")
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextInput("2027-03-17")
        val asking = composeRule.onNodeWithText("交易价（不含费用，选填）")
        asking.performScrollTo().performTextInput("840")
        val push = composeRule.onNode(hasText("Push 费用") and hasSetTextAction())
        push.performScrollTo().performTextReplacement("10")
        composeRule.onNodeWithContentDescription("买家总支出：910.00 CNY").assertExists()
        composeRule.onNodeWithContentDescription("卖家净实收：840.00 CNY").assertExists()
        composeRule.onNodeWithContentDescription("中介费").performScrollTo().performClick()
        composeRule.onNodeWithText("中介费数值（%）").assertTextContains("5")
        composeRule.onNodeWithContentDescription("买家总支出：952.00 CNY").assertExists()
        composeRule.onAllNodesWithText("AA 分摊")[1].performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithContentDescription("买家总支出：931.00 CNY").assertExists()
        composeRule.onNodeWithContentDescription("卖家净实收：819.00 CNY").assertExists()
        composeRule.onAllNodesWithText("AA 分摊")[0].performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithContentDescription("买家总支出：896.00 CNY").assertExists()
        composeRule.onNodeWithText("结果及出售价币种 CNY（人民币）").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithContentDescription("买家总支出：866.00 CNY").assertExists()
        composeRule.onNodeWithText("固定金额").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithContentDescription("买家总支出：847.50 CNY").assertExists()
        composeRule.onNodeWithContentDescription("卖家净实收：832.50 CNY").assertExists()
        composeRule.onNodeWithContentDescription("机器残值：700.00 CNY").assertExists()
        composeRule.onNodeWithContentDescription("到期日期：2027-03-17").assertExists()
        composeRule.onNodeWithContentDescription("剩余天数：100 天／365 天（27.4%）").assertExists()
        push.performScrollTo().performTextReplacement("x")
        composeRule.onNodeWithContentDescription("买家总支出：847.50 CNY").assertDoesNotExist()
        composeRule.onNodeWithText("复制计算结果").assertIsNotEnabled()
        asking.performScrollTo().performTextReplacement("")
        composeRule.onNodeWithText("填写交易价后计算费用；原始残值不含费用。").assertExists()
        composeRule.onNodeWithContentDescription("买家总支出：0.00 CNY").assertDoesNotExist()
    }

    @Test
    fun `live thread stays scrollable and composed while dock minimizes and restores all entered fees`() {
        val repository = testRepository()
        val clock = testClock()
        var minimized by mutableStateOf(false)
        var visible by mutableStateOf(true)
        var compositions = 0
        var disposals = 0
        var openedAuthor: Long? = null
        val comments = (1..30).map { number ->
            PostContent(
                commentId = number.toLong(), floor = "#$number", authorName = "member$number",
                authorUid = number.toLong(), avatarUrl = null, isOriginalPoster = false,
                badges = emptyList(), createdAtText = null, createdAtTitle = null, categoryTitle = null,
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text("live comment $number")))),
            )
        }
        composeRule.setContent {
            val holder = rememberSaveableStateHolder()
            PlazaTheme {
                ThreadCalculatorLayout(
                    visible = visible,
                    minimized = minimized,
                    postContent = {
                        DisposableEffect(Unit) {
                            compositions++
                            onDispose { disposals++ }
                        }
                        PostDetailScreen(
                            state = PostDetailUiState(postId = 42, comments = comments, commentPages = List(30) { 1 }),
                            postUrl = "https://www.nodeseek.com/post-42-1",
                            onBack = {}, onOpenBrowser = {}, onImageClick = {}, onRetry = {}, onLoadMore = {}, onVerify = {},
                            onAuthorClick = { openedAuthor = it },
                        )
                    },
                    calculatorContent = {
                        holder.SaveableStateProvider("vps-calculator") {
                            VpsCalculatorSheet(
                                repository,
                                onDismiss = { visible = false },
                                clock = clock,
                                minimized = minimized,
                                onMinimize = { minimized = true },
                                onExpand = { minimized = false },
                            )
                        }
                    },
                )
            }
        }
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextInput("365")
        composeRule.onNodeWithText("Push 费用").performScrollTo().performTextReplacement("12.5")
        // Real PostDetailScreen lazy content, not a fake background behind a modal scrim.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("live comment 20"))
        composeRule.onNodeWithText("live comment 20").assertIsDisplayed()
        composeRule.onNodeWithText("member20").performClick()
        composeRule.runOnIdle { assertEquals(20L, openedAuthor) }
        composeRule.onNodeWithText("收起").performClick()
        composeRule.onNodeWithText("每周期续费价格").assertDoesNotExist()
        composeRule.onNodeWithText("展开").performClick()
        composeRule.onNodeWithText("每周期续费价格").assertTextContains("365")
        composeRule.onNodeWithText("Push 费用").assertTextContains("12.5")
        composeRule.onNodeWithText("live comment 20").assertIsDisplayed()
        composeRule.onNodeWithText("关闭").performClick()
        composeRule.runOnIdle { visible = true }
        composeRule.onNodeWithText("Push 费用").assertTextContains("12.5")
        composeRule.runOnIdle {
            assertEquals(1, compositions)
            assertEquals(0, disposals)
        }
    }

    @Test
    fun `billing presets update estimates across restore but never overwrite a manual or partial expiry`() {
        val clock = AppClock { java.time.LocalDate.of(2026, 12, 8).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        val repository = testRepository()
        var visible by mutableStateOf(true)
        composeRule.setContent {
            val holder = rememberSaveableStateHolder()
            PlazaTheme {
                if (visible) {
                    holder.SaveableStateProvider("vps-cycle-estimate") {
                        VpsCalculatorSheet(repository, onDismiss = { visible = false }, clock = clock)
                    }
                }
            }
        }
        val date = composeRule.onNodeWithText("到期日期（YYYY-MM-DD）")
        val threeYears = composeRule.onNodeWithText("三年 · 1095 天")
        val oneYear = composeRule.onNodeWithText("年付 · 365 天")
        val twoYears = composeRule.onNodeWithText("两年 · 730 天")
        val fill = composeRule.onNodeWithText("按周期填入")
        date.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextInput("60")
        composeRule.onNodeWithText("交易价（不含费用，选填）").performScrollTo().performTextInput("450")
        composeRule.onNodeWithContentDescription("自动获取参考汇率").performScrollTo().performClick()
        composeRule.onNodeWithText("手填汇率：1 USD = ? CNY").performScrollTo().performTextInput("6.659300")
        threeYears.performScrollTo().performClick()
        date.assertTextContains("2029-12-07")
        composeRule.onNodeWithContentDescription("机器残值：399.56 CNY").assertExists()
        composeRule.onNodeWithContentDescription("到期日期：2029-12-07（估算）").assertExists()
        assertTrue(copyResult().contains("| 到期日期 | 2029-12-07（估算） |"))
        composeRule.runOnIdle { visible = false }
        composeRule.runOnIdle { visible = true }
        composeRule.onNodeWithContentDescription("到期日期：2029-12-07（估算）").assertExists()
        oneYear.performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("到期日期：2027-12-08（估算）").assertExists()
        threeYears.performScrollTo().performClick()
        date.performScrollTo().performTextReplacement("2029-")
        twoYears.performScrollTo().performClick()
        date.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("2029-")))
        composeRule.onNodeWithText("复制计算结果").assertDoesNotExist()
        date.performScrollTo().performTextReplacement("2029-12-07")
        oneYear.performScrollTo().performClick()
        // Typing the previous estimate by hand must not re-enable automatic replacement.
        composeRule.onNodeWithContentDescription("到期日期：2029-12-07").assertExists()
        date.performScrollTo().performTextReplacement("2029-10-26")
        threeYears.performScrollTo().performClick()
        date.assertTextContains("2029-10-26")
        composeRule.onNodeWithContentDescription("到期日期：2029-10-26").assertExists()
        composeRule.onNodeWithContentDescription("机器残值：384.23 CNY").assertExists()
        val manualResult = copyResult()
        assertTrue(manualResult.contains("| 到期日期 | 2029-10-26 |"))
        assertTrue(manualResult.contains("| 比残值高 | 65.77 CNY（17.12%） |"))
        assertFalse(manualResult.contains("2029-10-26（估算）"))
        val period = composeRule.onNodeWithText("付款周期（天，可修改）")
        period.performScrollTo().performTextReplacement("0")
        fill.assertIsNotEnabled()
        period.performScrollTo().performTextReplacement("1094")
        date.assertTextContains("2029-10-26")
        fill.performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("到期日期：2029-12-06（估算）").assertExists()
        date.performScrollTo().performTextReplacement("")
        threeYears.performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("到期日期：2029-12-07（估算）").assertExists()
    }

    @Test
    fun `copied estimate identifies renewal units and reflects live fee and currency edits`() {
        val clock = AppClock { java.time.LocalDate.of(2026, 12, 8).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        val repository = testRepository()
        composeRule.setContent {
            PlazaTheme { VpsCalculatorSheet(repository, onDismiss = {}, clock = clock) }
        }
        composeRule.waitUntil(10_000) {
            referenceQuoteVisible("USD", "7.000000")
        }
        composeRule.onNodeWithText("USD（美元）").performScrollTo().performClick()
        // The target-currency button is also CNY; the open dropdown is the second root.
        composeRule.onAllNodesWithText("CNY（人民币）")[1].performClick()
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextInput("299")
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextInput("2027-05-19")
        val asking = composeRule.onNodeWithText("交易价（不含费用，选填）")
        asking.performScrollTo().performTextInput("320")
        composeRule.onNodeWithContentDescription("中介费").performScrollTo().performClick()
        var text = copyResult()
        assertTrue(text.contains("299.00 CNY／365"))
        assertTrue(text.contains("2026-12-08"))
        assertTrue(text.contains("2027-05-19"))
        assertTrue(text.contains("162"))
        assertTrue(text.contains("132.71 CNY"))
        assertTrue(text.contains("320.00 CNY"))
        assertTrue(text.contains("| 比残值高 | 187.29 CNY（141.13%） |"))
        assertTrue(text.contains("| 买家总支出 | 336.00 CNY |"))
        assertTrue(text.contains("| 卖家净实收 | 320.00 CNY |"))
        assertTrue(text.contains("| 中介费 | 16.00 CNY（买家承担） · 5% |"))
        assertFalse(text.contains("Push"))
        assertFalse(text.contains("采用汇率"))
        composeRule.onNodeWithContentDescription("中介费").performScrollTo().performClick()
        text = copyResult()
        assertFalse(text.contains("无额外费用"))
        assertFalse(text.contains("| 额外费用 |"))
        assertFalse(text.contains("| 中介费 |"))
        assertFalse(text.contains("时间比例估算，非商家退款价。"))
        assertTrue(text.contains("| 买家总支出 | 320.00 CNY |"))
        assertFalse(text.contains("16.00 CNY"))
        asking.performScrollTo().performTextReplacement("")
        text = copyResult()
        assertFalse(text.contains("| 买家总支出 |"))
        assertFalse(text.contains("| 比残值高 |"))
        assertFalse(text.contains("| 比残值低 |"))
        composeRule.onAllNodesWithText("CNY（人民币）")[0].performScrollTo().performClick()
        composeRule.onNodeWithText("USD（美元）").performClick()
        composeRule.waitUntil(10_000) {
            referenceQuoteVisible("USD", "7.000000")
        }
        text = copyResult()
        assertTrue(text.contains("299.00 USD／365"))
        assertTrue(text.contains("| 参考汇率 | 1 USD = 7.000000 CNY |"))
        assertTrue(text.contains("928.95 CNY"))
        assertFalse(text.contains("Frankfurter"))
        assertFalse(text.contains("2026-12-04"))
        assertFalse(text.contains("132.71 CNY"))
        val details = composeRule.onNodeWithText("计算说明与汇率详情")
        val source = composeRule.onNodeWithText("来源：Frankfurter · 汇率日期：2026-12-04")
        source.assertDoesNotExist()
        details.performScrollTo().performClick()
        source.assertExists()
        assertEquals(text, copyResult())
        details.performScrollTo().performClick()
        composeRule.onNodeWithText("每周期续费价格").performScrollTo().performTextReplacement("19.90")
        composeRule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextReplacement("2027-08-20")
        asking.performScrollTo().performTextReplacement("120")
        composeRule.onNodeWithContentDescription("自动获取参考汇率").performScrollTo().performClick()
        composeRule.onNodeWithText("手填汇率：1 USD = ? CNY").performScrollTo().performTextInput("6.6594")
        text = copyResult()
        assertTrue(text.contains("| 项目 | 数值 |"))
        assertTrue(text.contains("| 机器残值 | 92.58 CNY |"))
        assertTrue(text.contains("| 比残值高 | 27.42 CNY（29.61%） |"))
        assertTrue(text.contains("| 剩余天数 | 255 天／365 天（69.9%） |"))
        assertTrue(text.contains("| 买家日均成本 | 0.471 CNY／天 |"))
        assertTrue(text.contains("| 参考汇率 | 1 USD = 6.659400 CNY |"))
        assertFalse(text.contains("· 手填"))
        assertFalse(text.contains("时间比例估算，非商家退款价。"))
        assertFalse(text.contains("周末"))
        assertFalse(text.contains("实际结算已包含"))
        assertFalse(text.contains("续费与期限"))
        composeRule.onNodeWithText("计算说明与汇率详情").performScrollTo().performClick()
        assertEquals(text, copyResult())
    }

    @Test
    fun `summary preserves actual AA allocations original push units cap and invalid settlement state`() {
        var scenario by mutableStateOf(0)
        lateinit var snapshot: VpsCalculationSummary
        composeRule.setContent {
            val expired = scenario == 2
            val invalid = scenario == 3
            val cap = scenario == 4
            val fixed = scenario == 1
            val value = VpsValueCalculator.calculate(
                renewalPrice = 100.0,
                cycleDays = 10,
                today = LocalDate(2026, 12, 8),
                expiry = if (expired) {
                    LocalDate(2026, 12, 7)
                } else if (cap) {
                    LocalDate(2027, 1, 8)
                } else {
                    LocalDate(2026, 12, 13)
                },
                exchangeRate = 2.0,
                sellingPrice = 80.0,
            )!!
            val settlement = if (invalid) {
                null
            } else {
                VpsTradeSettlement.calculate(
                    transactionPrice = 80.0,
                    pushFee = 0.03,
                    pushPayer = VpsTradeSettlement.FeePayer.SPLIT,
                    brokerEnabled = true,
                    brokerMode = if (fixed) VpsTradeSettlement.BrokerFeeMode.FIXED else VpsTradeSettlement.BrokerFeeMode.PERCENT,
                    brokerValue = if (fixed) 90.0 else 5.0,
                    brokerPayer = VpsTradeSettlement.FeePayer.SELLER,
                    currency = "CNY",
                )
            }
            snapshot = vpsCalculationSummary(
                value = value, renewal = "100.00", cycle = "10", today = "2026-12-08", expiry = "fixture",
                base = "USD", target = "CNY", asking = "80.00", rate = 2.0,
                provenance = "manual-source", cacheNote = "cached-refresh-failed",
                settlement = settlement, pushOriginal = "0.015000", pushCurrency = "USD",
                pushPayer = VpsTradeSettlement.FeePayer.SPLIT, brokerEnabled = true,
                brokerMode = if (fixed) VpsTradeSettlement.BrokerFeeMode.FIXED else VpsTradeSettlement.BrokerFeeMode.PERCENT,
                brokerValue = if (fixed) "90" else "5", brokerPayer = VpsTradeSettlement.FeePayer.SELLER,
            )
        }
        composeRule.runOnIdle {
            val text = snapshot.text
            assertTrue(snapshot.canCopy)
            assertTrue(text.contains("| 比残值低 | 20.00 CNY（20.00%） |"))
            assertTrue(text.contains("AA：买家 0.02／卖家 0.01 CNY"))
            assertTrue(text.contains("0.015000 USD → 0.03 CNY"))
            assertTrue(text.contains("| 买家总支出 | 80.02 CNY |"))
            assertTrue(text.contains("| 卖家净实收 | 75.99 CNY |"))
            assertTrue(snapshot.detailsText.contains("manual-source"))
            assertFalse(text.contains("manual-source"))
            assertTrue(snapshot.detailsText.contains("cached-refresh-failed"))
            scenario = 1
        }
        composeRule.runOnIdle {
            assertTrue(snapshot.text.contains("| 卖家净实收 | -10.01 CNY |"))
            assertTrue(snapshot.text.contains("费用超过交易价"))
            assertTrue(snapshot.text.contains("90.00 CNY（卖家承担） · 固定金额"))
            assertTrue(snapshot.detailsText.contains("固定 90.00 CNY"))
            assertFalse(snapshot.text.contains("× 90%"))
            scenario = 2
        }
        composeRule.runOnIdle {
            assertTrue(snapshot.text.contains("| 机器残值 | 0.00 CNY |"))
            assertTrue(snapshot.text.contains("不计算百分比"))
            assertFalse(snapshot.text.contains("Infinity"))
            assertFalse(snapshot.rows.any { it.label == "买家日均成本" })
            scenario = 3
        }
        composeRule.runOnIdle {
            assertFalse(snapshot.canCopy)
            assertFalse(snapshot.text.contains("| 买家总支出 |"))
            assertFalse(snapshot.text.contains("-10.01"))
            scenario = 4
        }
        composeRule.runOnIdle {
            assertTrue(snapshot.text.contains("| 机器残值 | 200.00 CNY |"))
            assertTrue(snapshot.text.contains("仅按一个周期"))
        }
    }
}
