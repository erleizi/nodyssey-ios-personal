package io.github.nodyssey.data.tools

import io.github.nodyssey.data.tools.VpsTradeSettlement.BrokerFeeMode
import io.github.nodyssey.data.tools.VpsTradeSettlement.FeePayer
import io.github.nodyssey.data.tools.VpsTradeSettlement.Result
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VpsTradeSettlementTest {
    @Test
    fun bothBrokerModesCoverEveryIndependentPushAndBrokerPayerCombination() {
        val pushShares = mapOf(FeePayer.BUYER to 20.0, FeePayer.SELLER to 0.0, FeePayer.SPLIT to 10.0)
        val brokerShares = mapOf(FeePayer.BUYER to 50.0, FeePayer.SELLER to 0.0, FeePayer.SPLIT to 25.0)
        for (mode in BrokerFeeMode.entries) {
            for ((pushPayer, buyerPush) in pushShares) {
                for ((brokerPayer, buyerBroker) in brokerShares) {
                    val result = assertNotNull(
                        calculate(
                            pushPayer = pushPayer,
                            brokerMode = mode,
                            brokerValue = if (mode == BrokerFeeMode.PERCENT) 5.0 else 50.0,
                            brokerPayer = brokerPayer,
                        ),
                    )
                    assertEquals(1000.0, result.transactionPrice)
                    assertEquals(20.0, result.pushFee)
                    assertEquals(buyerPush, result.buyerPushFee)
                    assertEquals(20.0 - buyerPush, result.sellerPushFee)
                    assertEquals(50.0, result.brokerFee)
                    assertEquals(buyerBroker, result.buyerBrokerFee)
                    assertEquals(50.0 - buyerBroker, result.sellerBrokerFee)
                    assertEquals(buyerPush + buyerBroker, result.buyerExtra)
                    assertEquals(70.0 - buyerPush - buyerBroker, result.sellerFees)
                    assertEquals(1000.0 + buyerPush + buyerBroker, result.buyerTotal)
                    assertEquals(930.0 + buyerPush + buyerBroker, result.sellerNet)
                    assertFalse(result.sellerNetNegative)
                    assertConserved(result)
                }
            }
        }
    }

    @Test
    fun buyerSellerAndSplitExamplesHaveTheExpectedActualPaymentAndReceipt() {
        val examples = listOf(
            Triple(FeePayer.BUYER, 1070.0, 1000.0),
            Triple(FeePayer.SELLER, 1000.0, 930.0),
            Triple(FeePayer.SPLIT, 1035.0, 965.0),
        )
        for ((payer, total, net) in examples) {
            val result = assertNotNull(calculate(pushPayer = payer, brokerPayer = payer))
            assertEquals(total, result.buyerTotal)
            assertEquals(net, result.sellerNet)
            assertConserved(result)
        }
        val pushIncludedBySeller = assertNotNull(calculate(pushPayer = FeePayer.SELLER))
        assertEquals(1050.0, pushIncludedBySeller.buyerTotal)
        assertEquals(980.0, pushIncludedBySeller.sellerNet)
    }

    @Test
    fun fixedBrokerValueIsAlreadyInSettlementCurrencyAndNeverConvertedOrTreatedAsPercent() {
        val result = assertNotNull(calculate(brokerMode = BrokerFeeMode.FIXED, brokerValue = 5.0))
        assertEquals(5.0, result.brokerFee)
        assertEquals(1025.0, result.buyerTotal)
        assertConserved(result)
    }

    @Test
    fun percentageUsesQuantizedPriceNotRawPriceOrPricePlusPush() {
        val result = assertNotNull(calculate(transactionPrice = 1.005, pushFee = 100.0, brokerValue = 50.0))
        assertEquals(1.01, result.transactionPrice)
        assertEquals(0.51, result.brokerFee)
        assertEquals(101.52, result.buyerTotal)
        assertConserved(result)
        val yen = assertNotNull(calculate(transactionPrice = 1.5, pushFee = 100.0, brokerValue = 50.0, currency = "JPY"))
        assertEquals(2.0, yen.transactionPrice)
        assertEquals(1.0, yen.brokerFee)
        assertConserved(yen, "JPY")
    }

    @Test
    fun decimalHalfUpDoesNotUseBankersRoundingOrAnEpsilonThatChangesNearTies() {
        for ((input, expected) in listOf(1.005 to 1.01, 0.005 to 0.01, 0.004999999999999999 to 0.0, 0.004 to 0.0)) {
            val result = assertNotNull(calculate(transactionPrice = input, pushFee = input, brokerMode = BrokerFeeMode.FIXED, brokerValue = input))
            assertEquals(expected, result.transactionPrice)
            assertEquals(expected, result.pushFee)
            assertEquals(expected, result.brokerFee)
            assertConserved(result)
        }
        val percentTie = assertNotNull(calculate(transactionPrice = 0.29, pushFee = 0.0, brokerValue = 50.0))
        assertEquals(0.15, percentTie.brokerFee)
        val justBelowTie = assertNotNull(calculate(transactionPrice = 0.01, pushFee = 0.0, brokerValue = 49.99999999999999))
        assertEquals(0.0, justBelowTie.brokerFee)
    }

    @Test
    fun eachOddMinorUnitGoesToBuyerOnlyAfterTheTotalFeeIsRounded() {
        for ((currency, amount) in listOf("USD" to 0.01, "JPY" to 1.0)) {
            val result = assertNotNull(
                calculate(
                    transactionPrice = 10.0,
                    pushFee = amount,
                    pushPayer = FeePayer.SPLIT,
                    brokerMode = BrokerFeeMode.FIXED,
                    brokerValue = amount,
                    brokerPayer = FeePayer.SPLIT,
                    currency = currency,
                ),
            )
            assertEquals(amount, result.pushFee)
            assertEquals(amount, result.brokerFee)
            assertEquals(amount, result.buyerPushFee)
            assertEquals(amount, result.buyerBrokerFee)
            assertEquals(0.0, result.sellerPushFee)
            assertEquals(0.0, result.sellerBrokerFee)
            assertConserved(result, currency)
        }
        val roundedBeforeSplit = assertNotNull(calculate(pushFee = 0.014, pushPayer = FeePayer.SPLIT, brokerEnabled = false))
        assertEquals(0.01, roundedBeforeSplit.pushFee)
        assertEquals(0.01, roundedBeforeSplit.buyerPushFee)
        assertEquals(0.0, roundedBeforeSplit.sellerPushFee)
        val threeCents = assertNotNull(calculate(pushFee = 0.03, pushPayer = FeePayer.SPLIT, brokerEnabled = false))
        assertEquals(0.02, threeCents.buyerPushFee)
        assertEquals(0.01, threeCents.sellerPushFee)
    }

    @Test
    fun disabledBrokerIgnoresEvenMalformedValuesInBothModesButNotOtherInvalidMoney() {
        val ignored = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -5.0, Double.MAX_VALUE)
        for (mode in BrokerFeeMode.entries) {
            for (value in ignored) {
                val result = assertNotNull(calculate(brokerEnabled = false, brokerMode = mode, brokerValue = value))
                assertEquals(0.0, result.brokerFee)
                assertEquals(0.0, result.buyerBrokerFee)
                assertEquals(0.0, result.sellerBrokerFee)
                assertEquals(1020.0, result.buyerTotal)
                assertConserved(result)
            }
        }
        assertNull(calculate(transactionPrice = Double.NaN, brokerEnabled = false, brokerValue = Double.NaN))
        assertNull(calculate(pushFee = -0.01, brokerEnabled = false, brokerValue = Double.NaN))
    }

    @Test
    fun zeroPriceAndZeroFeesAreValidIncludingNegativeZeroAndSubnormalAmounts() {
        for (mode in BrokerFeeMode.entries) {
            val result = assertNotNull(calculate(transactionPrice = 0.0, pushFee = 0.0, brokerMode = mode, brokerValue = 0.0))
            assertEquals(0.0, result.buyerTotal)
            assertEquals(0.0, result.sellerNet)
            assertFalse(result.sellerNetNegative)
            assertConserved(result)
        }
        val negativeZero = assertNotNull(calculate(transactionPrice = -0.0, pushFee = -0.0, brokerValue = -0.0))
        assertEquals(0.0, negativeZero.transactionPrice)
        val tiny = assertNotNull(calculate(transactionPrice = Double.MIN_VALUE, pushFee = Double.MIN_VALUE, brokerMode = BrokerFeeMode.FIXED, brokerValue = Double.MIN_VALUE))
        assertEquals(0.0, tiny.buyerTotal)
        val freeTrade = assertNotNull(calculate(transactionPrice = 0.0, pushFee = 0.01, brokerValue = 100.0))
        assertEquals(0.0, freeTrade.brokerFee)
        assertEquals(0.01, freeTrade.buyerTotal)
    }

    @Test
    fun onlySupportedCurrencyCodesAreAcceptedAndJpyAloneHasNoFractionalMinorUnits() {
        for (currency in VpsValueCalculator.currencies) {
            val result = assertNotNull(calculate(transactionPrice = 12.345, pushFee = 0.5, brokerMode = BrokerFeeMode.FIXED, brokerValue = 0.5, currency = currency))
            assertEquals(if (currency == "JPY") 12.0 else 12.35, result.transactionPrice)
            assertEquals(if (currency == "JPY") 1.0 else 0.5, result.pushFee)
            assertEquals(if (currency == "JPY") 1.0 else 0.5, result.brokerFee)
            assertConserved(result, currency)
        }
        for (currency in listOf("", "BTC", "usd", " USD ")) assertNull(calculate(currency = currency))
    }

    @Test
    fun negativeAndNonFiniteActiveMoneyNeverProduceAValidLookingSettlement() {
        val invalid = listOf(-0.001, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
        for (value in invalid) {
            assertNull(calculate(transactionPrice = value))
            assertNull(calculate(pushFee = value))
            for (mode in BrokerFeeMode.entries) assertNull(calculate(brokerMode = mode, brokerValue = value))
        }
    }

    @Test
    fun percentIsInclusiveFromZeroToOneHundredButFixedFeesMayExceedOneHundred() {
        for ((rate, fee) in listOf(0.0 to 0.0, 0.125 to 1.25, 100.0 to 1000.0)) {
            val result = assertNotNull(calculate(brokerValue = rate))
            assertEquals(fee, result.brokerFee)
            assertConserved(result)
        }
        assertNull(calculate(brokerValue = -0.000001))
        assertNull(calculate(brokerValue = 100.00000000000001))
        val fixed = assertNotNull(calculate(brokerMode = BrokerFeeMode.FIXED, brokerValue = 150.0))
        assertEquals(150.0, fixed.brokerFee)
    }

    @Test
    fun hugeFiniteInputsAndCombinedOverflowAreRejectedBeforeScalingOrAdding() {
        val huge = listOf(Double.MAX_VALUE, 1e308, Long.MAX_VALUE.toDouble(), Long.MAX_VALUE.toDouble() / 100.0, 10_000_000_001.0)
        for (value in huge) {
            assertNull(calculate(transactionPrice = value))
            assertNull(calculate(pushFee = value))
            assertNull(calculate(brokerMode = BrokerFeeMode.FIXED, brokerValue = value))
        }
        assertNull(calculate(transactionPrice = 1_000_000_000_001.0, currency = "JPY"))
        assertNull(calculate(transactionPrice = 10_000_000_000.0, pushFee = 0.01, brokerEnabled = false))
        assertNull(calculate(transactionPrice = 0.0, pushFee = 6_000_000_000.0, brokerMode = BrokerFeeMode.FIXED, brokerValue = 6_000_000_000.0))
        assertNull(calculate(transactionPrice = 6_000_000_000.0, pushFee = 0.0, brokerValue = 100.0))
        assertNull(calculate(transactionPrice = 10_000_000_000.0, pushFee = 0.01, pushPayer = FeePayer.SELLER, brokerEnabled = false))
    }

    @Test
    fun conservativeBoundaryAndScientificNotationRemainFiniteAndConserveEveryMinorUnit() {
        val boundary = assertNotNull(calculate(transactionPrice = 9_999_999_999.98, pushFee = 0.01, brokerMode = BrokerFeeMode.FIXED, brokerValue = 0.01))
        assertEquals(10_000_000_000.0, boundary.buyerTotal)
        assertConserved(boundary)
        val yenBoundary = assertNotNull(calculate(transactionPrice = 1e12, pushFee = 0.0, brokerEnabled = false, currency = "JPY"))
        assertEquals(1e12, yenBoundary.buyerTotal)
        assertConserved(yenBoundary, "JPY")
        val percentBoundary = assertNotNull(calculate(transactionPrice = 5e9, pushFee = 0.0, brokerValue = 100.0))
        assertEquals(5e9, percentBoundary.brokerFee)
        assertConserved(percentBoundary)
        val tinyRate = assertNotNull(calculate(transactionPrice = 1e9, pushFee = 0.0, brokerValue = 1e-9))
        assertEquals(0.01, tinyRate.brokerFee)
        assertConserved(tinyRate)
    }

    @Test
    fun feesAbovePricePreserveNegativeSellerNetAndFlagOnlyStrictlyNegativeValues() {
        val result = assertNotNull(
            calculate(
                transactionPrice = 1.0,
                pushFee = 2.0,
                pushPayer = FeePayer.SELLER,
                brokerMode = BrokerFeeMode.FIXED,
                brokerValue = 3.0,
                brokerPayer = FeePayer.SELLER,
            ),
        )
        assertEquals(1.0, result.buyerTotal)
        assertEquals(5.0, result.sellerFees)
        assertEquals(-4.0, result.sellerNet)
        assertTrue(result.sellerNetNegative)
        assertConserved(result)
        val exactlyZero = assertNotNull(calculate(transactionPrice = 2.0, pushFee = 2.0, pushPayer = FeePayer.SELLER, brokerEnabled = false))
        assertEquals(0.0, exactlyZero.sellerNet)
        assertFalse(exactlyZero.sellerNetNegative)
        val freeButNotFeeFree = assertNotNull(calculate(transactionPrice = 0.0, pushFee = 1.0, pushPayer = FeePayer.SELLER, brokerEnabled = false))
        assertEquals(-1.0, freeButNotFeeFree.sellerNet)
        assertTrue(freeButNotFeeFree.sellerNetNegative)
    }

    @Test
    fun fractionalFeesConserveAcrossCurrenciesModesAndIndependentPayers() {
        for (currency in listOf("CNY", "JPY")) {
            for (mode in BrokerFeeMode.entries) {
                for (pushPayer in FeePayer.entries) {
                    for (brokerPayer in FeePayer.entries) {
                        for (price in listOf(0.0, 0.01, 1.005, 123.456, 99999.99)) {
                            val result = assertNotNull(
                                calculate(
                                    transactionPrice = price,
                                    pushFee = 1.015,
                                    pushPayer = pushPayer,
                                    brokerMode = mode,
                                    brokerValue = 12.345,
                                    brokerPayer = brokerPayer,
                                    currency = currency,
                                ),
                            )
                            assertConserved(result, currency)
                        }
                    }
                }
            }
        }
    }

    private fun assertConserved(result: Result, currency: String = "USD") {
        val scale = if (currency == "JPY") 1.0 else 100.0
        fun minor(value: Double): Long {
            assertTrue(value.isFinite())
            val rounded = (value * scale).roundToLong()
            assertEquals(rounded.toDouble(), value * scale, 0.001)
            return rounded
        }
        assertEquals(minor(result.pushFee), minor(result.buyerPushFee) + minor(result.sellerPushFee))
        assertEquals(minor(result.brokerFee), minor(result.buyerBrokerFee) + minor(result.sellerBrokerFee))
        assertEquals(minor(result.buyerExtra), minor(result.buyerPushFee) + minor(result.buyerBrokerFee))
        assertEquals(minor(result.sellerFees), minor(result.sellerPushFee) + minor(result.sellerBrokerFee))
        assertEquals(minor(result.buyerTotal), minor(result.transactionPrice) + minor(result.buyerExtra))
        assertEquals(minor(result.sellerNet), minor(result.transactionPrice) - minor(result.sellerFees))
        assertEquals(minor(result.pushFee) + minor(result.brokerFee), minor(result.buyerTotal) - minor(result.sellerNet))
        assertEquals(result.sellerNet < 0.0, result.sellerNetNegative)
    }

    private fun calculate(
        transactionPrice: Double = 1000.0,
        pushFee: Double = 20.0,
        pushPayer: FeePayer = FeePayer.BUYER,
        brokerEnabled: Boolean = true,
        brokerMode: BrokerFeeMode = BrokerFeeMode.PERCENT,
        brokerValue: Double = 5.0,
        brokerPayer: FeePayer = FeePayer.BUYER,
        currency: String = "USD",
    ): Result? = VpsTradeSettlement.calculate(transactionPrice, pushFee, pushPayer, brokerEnabled, brokerMode, brokerValue, brokerPayer, currency)
}
