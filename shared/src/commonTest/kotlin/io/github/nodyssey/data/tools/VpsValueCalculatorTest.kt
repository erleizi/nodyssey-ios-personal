package io.github.nodyssey.data.tools

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class VpsValueCalculatorTest {
    private val today = LocalDate(2026, 12, 7)

    @Test
    fun annualPriceIsProratedBeforeComparingAnAskingPriceInTheTargetCurrency() {
        val result = assertNotNull(VpsValueCalculator.calculate(365.0, 365, today, LocalDate(2027, 3, 17), 7.0, 840.0))
        assertEquals(100, result.daysRemaining)
        assertEquals(700.0, result.remainingValue, 0.000001)
        assertEquals(140.0, result.premium!!, 0.000001)
        assertEquals(20.0, result.premiumPercent!!, 0.000001)
    }

    @Test
    fun expiredAndExpiringTodayNeverProduceANegativeValueOrAnInfinitePremium() {
        listOf(LocalDate(2026, 1, 1), today).forEach { expiry ->
            val result = assertNotNull(VpsValueCalculator.calculate(30.0, 30, today, expiry, 1.0, 20.0))
            assertEquals(0, result.daysRemaining)
            assertEquals(0.0, result.remainingValue)
            assertEquals(20.0, result.premium)
            assertNull(result.premiumPercent)
        }
    }

    @Test
    fun futureInvoicesCannotExceedOneCycleWithoutExplicitlyChangingTheCycle() {
        val result = assertNotNull(VpsValueCalculator.calculate(10.0, 30, today, LocalDate(2027, 12, 7), 2.0))
        assertEquals(365, result.daysRemaining)
        assertEquals(30, result.countedDays)
        assertEquals(20.0, result.remainingValue)
    }

    @Test
    fun calendarDaysIncludeLeapDayAndNotTwentyFourHourDstIntervals() {
        val result = assertNotNull(VpsValueCalculator.calculate(29.0, 29, LocalDate(2028, 2, 1), LocalDate(2028, 3, 1), 1.0))
        assertEquals(29, result.daysRemaining)
        assertEquals(29.0, result.remainingValue)
    }

    @Test
    fun fixedThreeYearPresetUses1095DaysAcrossLeapYearAndDoesNotChangeProration() {
        val tradeDate = LocalDate(2026, 12, 8)
        val estimate = assertNotNull(VpsValueCalculator.estimateExpiry(tradeDate, 1095))
        assertEquals(LocalDate(2029, 12, 7), estimate)
        val full = assertNotNull(VpsValueCalculator.calculate(60.0, 1095, tradeDate, estimate, 6.659300, 450.0))
        val actual = assertNotNull(VpsValueCalculator.calculate(60.0, 1095, tradeDate, LocalDate(2029, 10, 26), 6.659300, 450.0))
        assertEquals(1095, full.daysRemaining)
        assertEquals("399.56", VpsValueCalculator.decimal(full.remainingValue))
        assertEquals(1053, actual.daysRemaining)
        assertEquals("384.23", VpsValueCalculator.decimal(actual.remainingValue))
        assertEquals("65.77", VpsValueCalculator.decimal(actual.premium!!))
        assertEquals("17.12", VpsValueCalculator.decimal(actual.premiumPercent!!))
        assertEquals(LocalDate(2028, 2, 29), VpsValueCalculator.estimateExpiry(LocalDate(2028, 2, 28), 1))
        assertNull(VpsValueCalculator.estimateExpiry(tradeDate, 0))
        assertNull(VpsValueCalculator.estimateExpiry(tradeDate, -1))
        assertNull(VpsValueCalculator.estimateExpiry(tradeDate, 36501))
    }

    @Test
    fun malformedMoneyOrAnUnusableRateCannotProduceAValidLookingResult() {
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            assertNull(VpsValueCalculator.calculate(it, 365, today, LocalDate(2027, 1, 1), 1.0))
            assertNull(VpsValueCalculator.calculate(10.0, 365, today, LocalDate(2027, 1, 1), it))
        }
        assertNull(VpsValueCalculator.calculate(10.0, 0, today, today, 1.0))
        assertNull(VpsValueCalculator.calculate(10.0, 365, today, today, 1.0, -10.0))
    }

    @Test
    fun finiteMoneyCannotProduceAnInfinitePremiumPercentage() {
        assertNull(VpsValueCalculator.calculate(1e-300, 1, today, LocalDate(2026, 12, 8), 1.0, 1e300))
    }

    @Test
    fun copiedMoneyUsesFixedDecimalsRatherThanFloatingPointTails() {
        assertEquals("1.20", VpsValueCalculator.decimal(1.2))
        assertEquals("-20.00", VpsValueCalculator.decimal(-20.0))
        assertEquals("0.000001", VpsValueCalculator.decimal(0.000001, 6))
    }
}
