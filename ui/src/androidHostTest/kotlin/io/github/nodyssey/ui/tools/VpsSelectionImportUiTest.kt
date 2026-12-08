package io.github.nodyssey.ui.tools

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import io.github.nodyssey.data.tools.ReferenceExchangeRateRepository
import io.github.nodyssey.data.tools.VpsSelectionParser.Candidates
import io.github.nodyssey.data.tools.VpsSelectionParser.Price
import io.github.nodyssey.data.tools.VpsTradeSettlement.BrokerFeeMode
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.UploadProgress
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1200dp")
class VpsSelectionImportUiTest {
    @get:Rule
    val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requests = mutableListOf<HttpRequest>()
    private val clock = AppClock { java.time.LocalDate.of(2026, 12, 8).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    private val repository = ReferenceExchangeRateRepository(
        object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                synchronized(requests) { requests += request }
                return HttpResponse(200, request.url, emptyMap(), """{"base":"USD","quote":"CNY","date":"2026-12-08","rate":6.659300}""")
            }
        },
        PreferenceDataStoreFactory.create(scope = scope) { File(Files.createTempDirectory("vps-import").toFile(), "rates.preferences_pb") },
        clock,
    )
    private var repositoryOpens = 0
    private var threadId by mutableStateOf(31L)
    private val sample = "续费60 USD/三年，到期2029-10-26，450元出"

    @After
    fun close() = scope.cancel()

    private fun start() {
        rule.setContent {
            CompositionLocalProvider(LocalIosReadingCards provides true) {
                PlazaTheme {
                    ThreadVpsCalculatorHost(threadId, foreground = true, repository = {
                        repositoryOpens++
                        repository
                    }, clock = clock) { open, selection ->
                        Column {
                            TextButton(onClick = open) { Text("open-form") }
                            TextButton(onClick = { selection(sample) }) { Text("select-sample") }
                            TextButton(onClick = { selection("没有币种与字段的文本") }) { Text("select-unknown") }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `review cancel and thread change do not open a form send text or replay a selection`() {
        start()
        rule.onNodeWithText("select-unknown").performClick()
        rule.onNodeWithTag("vps-import-confirm").assertIsNotEnabled()
        rule.onNodeWithText("取消").performClick()
        rule.onNodeWithText("select-sample").performClick()
        rule.onNodeWithText("2029-10-26").assertExists()
        rule.onNodeWithText("每周期续费价格").assertDoesNotExist()
        rule.onNodeWithText("取消").performClick()
        rule.onNodeWithText("每周期续费价格").assertDoesNotExist()
        rule.onNodeWithText("select-sample").performClick()
        rule.runOnIdle { threadId = 32L }
        rule.onNodeWithTag("vps-import-confirm").assertDoesNotExist()
        rule.onNodeWithText("每周期续费价格").assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(0, repositoryOpens)
            assertTrue(synchronized(requests) { requests.isEmpty() })
        }
        rule.onNodeWithText("select-sample").performClick()
        rule.onNodeWithTag("vps-import-confirm").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("机器残值：384.23 CNY").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("到期日期：2029-10-26").assertExists()
        rule.onNodeWithContentDescription("比残值高：65.77 CNY（17.12%）").assertExists()
        rule.onNodeWithContentDescription("买家总支出：450.00 CNY").assertExists()
        rule.onNodeWithText("复制计算结果").performScrollTo().performClick()
        rule.runOnIdle {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val text = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
            assertTrue(text.contains("| 机器残值 | 384.23 CNY |"))
            assertTrue(text.contains("| 参考汇率 | 1 USD = 6.659300 CNY |"))
            assertFalse(text.contains(sample))
            assertFalse(text.contains("Frankfurter"))
            val sent = synchronized(requests) { requests.single() }
            assertEquals("https://api.frankfurter.dev/v2/rate/usd/cny", sent.url)
            assertEquals(mapOf("Accept" to "application/json"), sent.headers)
            assertNull(sent.body)
        }
    }

    @Test
    fun `confirmed import never replaces a manual date and unchecked prices stay unchanged on reopen`() {
        start()
        rule.onNodeWithText("open-form").performClick()
        rule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextReplacement("2029-10-")
        rule.onNodeWithText("交易价（不含费用，选填）").performScrollTo().performTextReplacement("333")
        rule.onNodeWithText("关闭").performClick()
        rule.onNodeWithText("select-sample").performClick()
        rule.onNodeWithTag("vps-import-expiry").assertIsNotEnabled()
        rule.onNodeWithTag("vps-import-asking").assertIsOff()
        rule.onNodeWithText("当前：2029-10-").assertExists()
        rule.onNodeWithTag("vps-import-confirm").performClick()
        rule.onNodeWithText("到期日期（YYYY-MM-DD）").assertTextContains("2029-10-")
        rule.onNodeWithText("交易价（不含费用，选填）").assertTextContains("333")
        rule.onNodeWithText("付款周期（天，可修改）").assertTextContains("1095")
        rule.onNodeWithText("复制计算结果").assertDoesNotExist()
        rule.onNodeWithText("到期日期（YYYY-MM-DD）").performScrollTo().performTextReplacement("")
        rule.onNodeWithText("三年 · 1095 天").performScrollTo().performClick()
        rule.onNodeWithText("到期日期（YYYY-MM-DD）").assertTextContains("2029-12-07")
        rule.onNodeWithText("select-sample").performClick()
        rule.onNodeWithTag("vps-import-asking").performScrollTo().performClick()
        rule.onNodeWithTag("vps-import-confirm").performClick()
        rule.onNodeWithText("年付 · 365 天").performScrollTo().performClick()
        rule.onNodeWithText("到期日期（YYYY-MM-DD）").assertTextContains("2029-10-26")
        rule.onNodeWithText("交易价（不含费用，选填）").assertTextContains("450")
        rule.onNodeWithText("收起").performClick()
        rule.onNodeWithText("每周期续费价格").assertDoesNotExist()
        rule.onNodeWithText("select-sample").performClick()
        rule.onNodeWithText("取消").performClick()
        rule.onNodeWithText("每周期续费价格").assertDoesNotExist()
        rule.onNodeWithText("展开").performClick()
        rule.onNodeWithText("到期日期（YYYY-MM-DD）").assertTextContains("2029-10-26")
        rule.onNodeWithText("交易价（不含费用，选填）").assertTextContains("450")
    }

    @Test
    fun `changing rates or fees cannot implicitly relabel existing money during confirmation`() {
        lateinit var form: VpsCalculatorForm
        rule.setContent { form = rememberVpsCalculatorForm() }
        val c = Candidates(renewal = Price("15", "EUR"), expiry = LocalDate(2029, 10, 26), asking = Price("700", "HKD"))
        rule.runOnIdle {
            form.push.setTextAndPlaceCursorAtEnd("5")
            form.pushInBase.value = true
            form.brokerMode.value = BrokerFeeMode.FIXED
            form.broker.setTextAndPlaceCursorAtEnd("6")
            form.manualRate.setTextAndPlaceCursorAtEnd("6.7")
            form.expiry.setTextAndPlaceCursorAtEnd("2028-03-17")
            val all = VpsImportField.entries.toSet()
            assertTrue(form.initiallySelected(c).isEmpty())
            assertFalse(form.applyConfirmed(c, all))
            assertEquals("USD", form.base.value)
            assertEquals("CNY", form.target.value)
            assertEquals("5", form.push.text.toString())
            assertEquals("6", form.broker.text.toString())
            assertEquals("6.7", form.manualRate.text.toString())
            assertEquals("2028-03-17", form.expiry.text.toString())
            form.push.setTextAndPlaceCursorAtEnd("0")
            assertTrue(form.applyConfirmed(c, setOf(VpsImportField.RENEWAL)))
            assertEquals("EUR", form.base.value)
            assertEquals("15", form.price.text.toString())
            assertEquals("", form.manualRate.text.toString())
            assertEquals("", form.asking.text.toString())
            assertEquals("CNY", form.target.value)
            form.manualRate.setTextAndPlaceCursorAtEnd("7.25")
            assertTrue(form.applyConfirmed(c, setOf(VpsImportField.RENEWAL)))
            assertEquals("7.25", form.manualRate.text.toString())
        }
    }
}
