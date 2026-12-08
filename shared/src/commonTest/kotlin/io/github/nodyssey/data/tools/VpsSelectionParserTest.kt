package io.github.nodyssey.data.tools

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VpsSelectionParserTest {
    private fun parse(text: String) = VpsSelectionParser.parse(text)
    private fun p(amount: String, currency: String) = VpsSelectionParser.Price(amount, currency)

    @Test
    fun realSelectionKeepsTheRenewalSeparateFromTheAskingPrice() {
        val expected = VpsSelectionParser.Candidates(p("60", "USD"), 1095, LocalDate(2029, 10, 26), p("450", "CNY"))
        assertEquals(expected, parse("续费60 USD/三年，到期2029-10-26，450元出"))
        assertEquals(expected, parse("６０ ＵＳＤ／三年，到期：２０２９－１０－２６，４５０元出"))
        assertEquals(expected, parse("续费60美元，三年一付，到期日是2029年10月26日。想按450元转让"))
    }

    @Test
    fun taggedMarkdownAndEnglishPreserveCentsAndTheCorrectPair() {
        val t = "| 项目 | 数值 |\n| --- | --- |\n| 续费金额 | 19.90 USD／365 天 |\n| 交易价格 | 120.00 CNY |\n| 到期日期 | 2027-08-20 |\n| 参考汇率 | 1 USD = 6.659400 CNY |"
        assertEquals(VpsSelectionParser.Candidates(p("19.90", "USD"), 365, LocalDate(2027, 8, 20), p("120.00", "CNY")), parse(t))
        val f = parse("Renewal: EUR 19.90 / monthly; Expires on 2028-02-29; Asking price: 105 HKD")
        assertEquals(p("19.90", "EUR"), f.renewal)
        assertEquals(30, f.cycleDays)
        assertEquals(LocalDate(2028, 2, 29), f.expiry)
        assertEquals(p("105", "HKD"), f.asking)
    }

    @Test
    fun noGuessForCurrencyRoleOrUncertainAskingPrice() {
        listOf("450 出", "售价 450", "售价 ￥450", "续费 $60", "60 刀/月", "续费60 CAD或USD", "EUR 25", "配置 1 USD", "预算450元出", "不是450元出", "不按450元出").forEach {
            val c = parse(it)
            assertNull(c.renewal, it)
            assertNull(c.asking, it)
        }
        val v = parse("续费60/三年，售价450 CNY")
        assertNull(v.renewal)
        assertEquals(1095, v.cycleDays)
        assertEquals(p("450", "CNY"), v.asking)
    }

    @Test
    fun independentConflictsDoNotChooseTheFirstLastOrCheapest() {
        val c = parse("续费60 USD/月，续费50 USD/月，售价450 CNY，到期2029-10-26，到期2029-11-26")
        assertNull(c.renewal)
        assertNull(c.expiry)
        assertEquals(30, c.cycleDays)
        assertEquals(p("450", "CNY"), c.asking)
        assertNull(parse("60 USD/月；60 EUR/年").cycleDays)
        assertNull(parse("售价 450 CNY；售价 60").asking)
        assertEquals(p("60.00", "USD"), parse("续费60.00 USD；续费60 USD").renewal)
    }

    @Test
    fun onlyExplicitActualExpiryIsOffered() {
        listOf("到期2029-02-29", "到期2029-13-01", "到期99-10-26", "计算日期：2029-10-26", "到期2029/10-26", "到期2029-10-26（估算）", "可能到期2029-10-26").forEach { assertNull(parse(it).expiry, it) }
        assertEquals(LocalDate(2029, 10, 6), parse("到期日：2029/10/6").expiry)
        assertNull(parse("到期2029-10-26；到期不详").expiry)
    }

    @Test
    fun hardwareRatesFeesAndInvalidNumbersAreNeverTradePrices() {
        listOf("2核 / 4G；流量 1000 GB；IP 192.0.2.1", "Push 60 USD/月；中介费 50 CNY；参考汇率 1 USD = 6.7 CNY", "续费-60 USD", "续费1e3 USD", "续费-0.1 CNY/年", "续费0 USD", "续费10,055.60 USD/月", "续费12.1234567 USD", "地址 https://example.invalid/60USD/月").forEach { s ->
            val c = parse(s)
            assertNull(c.renewal, s)
            assertNull(c.asking, s)
        }
        assertNull(parse("已用100天；剩余20天").cycleDays)
        assertNull(parse("付款周期：36501 天").cycleDays)
        assertEquals(180, parse("付款周期：半年").cycleDays)
    }

    @Test
    fun fieldConflictsDoNotSurviveAnotherInvocationAndOverlongInputIsNotTruncated() {
        assertNull(parse("续费2 AUD；续费3 SGD").renewal)
        assertEquals(p("2", "AUD"), parse("续费2 AUD").renewal)
        assertEquals(VpsSelectionParser.Candidates(), parse("续费2 AUD；" + "x".repeat(VpsSelectionParser.MAX_SELECTION_LENGTH)))
        assertEquals(VpsSelectionParser.Candidates(), parse("\n\t "))
    }
}
