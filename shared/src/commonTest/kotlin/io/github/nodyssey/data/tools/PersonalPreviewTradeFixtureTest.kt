package io.github.nodyssey.data.tools

import io.github.nodyssey.data.tools.VpsTradeSettlement.BrokerFeeMode
import io.github.nodyssey.data.tools.VpsTradeSettlement.FeePayer
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PersonalPreviewTradeFixtureTest {
    @Test
    fun oneTradeKeepsTheSameResidualAsOnlyTheFeeAllocationChanges() {
        val today = LocalDate(2026, 12, 8)
        val actual = LocalDate(2029, 10, 26)
        val estimated = assertNotNull(VpsValueCalculator.estimateExpiry(today, 1095))
        assertEquals(LocalDate(2029, 12, 7), estimated)
        fun value(day: LocalDate) = assertNotNull(VpsValueCalculator.calculate(60.0, 1095, today, day, 6.659300, 450.0))
        assertEquals("399.56", VpsValueCalculator.decimal(value(estimated).remainingValue))
        val form = value(actual)
        assertEquals(1053, form.daysRemaining)
        assertEquals("384.23", VpsValueCalculator.decimal(form.remainingValue))
        assertEquals("65.77", VpsValueCalculator.decimal(assertNotNull(form.premium)))
        fun fees(push: Double, broker: Boolean) = assertNotNull(VpsTradeSettlement.calculate(450.0, push, FeePayer.SPLIT, broker, BrokerFeeMode.PERCENT, 5.0, FeePayer.SELLER, "CNY"))
        val none = fees(0.0, false)
        assertEquals(450.0, none.buyerTotal)
        assertEquals(450.0, none.sellerNet)
        val broker = fees(0.0, true)
        assertEquals(22.50, broker.brokerFee)
        assertEquals(450.0, broker.buyerTotal)
        assertEquals(427.50, broker.sellerNet)
        val both = fees(5.01, true)
        assertEquals(2.51, both.buyerPushFee)
        assertEquals(2.50, both.sellerPushFee)
        assertEquals(452.51, both.buyerTotal)
        assertEquals(425.00, both.sellerNet)
        assertEquals(27.51, both.buyerTotal - both.sellerNet, 1e-9)
    }
}
