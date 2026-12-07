package io.github.nodyssey.data.tools

/** Pure settlement in the selected currency; Push has already been converted by the caller. */
object VpsTradeSettlement {
    enum class FeePayer { BUYER, SELLER, SPLIT }

    enum class BrokerFeeMode { PERCENT, FIXED }

    data class Result(
        val transactionPrice: Double,
        val pushFee: Double,
        val buyerPushFee: Double,
        val sellerPushFee: Double,
        val brokerFee: Double,
        val buyerBrokerFee: Double,
        val sellerBrokerFee: Double,
        val buyerExtra: Double,
        val sellerFees: Double,
        val buyerTotal: Double,
        val sellerNet: Double,
        val sellerNetNegative: Boolean,
    )

    // Deliberately below both Long overflow and Double's loss of individual minor units.
    // The combined transaction price + Push + broker fee must also fit this envelope.
    private const val MAX_MINOR = 1_000_000_000_000L

    /**
     * Returns null for unsupported currencies, invalid active inputs or amounts outside the envelope.
     * JPY uses whole yen; every other [VpsValueCalculator.currencies] entry uses two decimal places.
     * Money is rounded half up, interpreting each Double's decimal text (so 1.005 becomes 1.01).
     * The percentage base is the already-quantized transaction price, excluding Push and other fees;
     * brokerValue 5 means 5 percent, or 5 units of the settlement currency in FIXED mode.
     * Disabled brokerage ignores brokerValue entirely, including NaN, infinity and negative values.
     *
     * Each total fee is quantized before allocation. SPLIT gives an odd minor unit to the buyer;
     * the seller gets the remainder. All settlement arithmetic then uses integer minor units:
     * buyerTotal - sellerNet == pushFee + brokerFee. A negative seller net is preserved and flagged.
     * The conservative limit is 1,000,000,000,000 minor units for price + both total fees together,
     * independent of who pays. Results expose Double values only at the API boundary.
     */
    fun calculate(
        transactionPrice: Double,
        pushFee: Double,
        pushPayer: FeePayer,
        brokerEnabled: Boolean,
        brokerMode: BrokerFeeMode,
        brokerValue: Double,
        brokerPayer: FeePayer,
        currency: String,
    ): Result? {
        if (currency !in VpsValueCalculator.currencies) return null
        if (!validMoney(transactionPrice) || !validMoney(pushFee)) return null
        if (brokerEnabled && (!validMoney(brokerValue) || (brokerMode == BrokerFeeMode.PERCENT && brokerValue > 100.0))) return null
        val places = if (currency == "JPY") 0 else 2
        val scale = if (places == 0) 1.0 else 100.0
        val price = quantize(transactionPrice, 1L, places) ?: return null
        val push = quantize(pushFee, 1L, places) ?: return null
        val broker = when {
            !brokerEnabled -> 0L
            brokerMode == BrokerFeeMode.FIXED -> quantize(brokerValue, 1L, places) ?: return null
            else -> quantize(brokerValue, price, -2) ?: return null
        }
        val totalFees = boundedAdd(push, broker) ?: return null
        boundedAdd(price, totalFees) ?: return null
        val buyerPush = buyerShare(push, pushPayer)
        val sellerPush = push - buyerPush
        val buyerBroker = buyerShare(broker, brokerPayer)
        val sellerBroker = broker - buyerBroker
        val buyerExtra = buyerPush + buyerBroker
        val sellerFees = sellerPush + sellerBroker
        val buyerTotal = price + buyerExtra
        val sellerNet = price - sellerFees
        return Result(
            transactionPrice = price / scale,
            pushFee = push / scale,
            buyerPushFee = buyerPush / scale,
            sellerPushFee = sellerPush / scale,
            brokerFee = broker / scale,
            buyerBrokerFee = buyerBroker / scale,
            sellerBrokerFee = sellerBroker / scale,
            buyerExtra = buyerExtra / scale,
            sellerFees = sellerFees / scale,
            buyerTotal = buyerTotal / scale,
            sellerNet = sellerNet / scale,
            sellerNetNegative = sellerNet < 0L,
        )
    }

    private fun validMoney(value: Double): Boolean = value.isFinite() && value >= 0.0

    private fun boundedAdd(a: Long, b: Long): Long? = if (a > MAX_MINOR - b) null else a + b

    private fun buyerShare(total: Long, payer: FeePayer): Long = when (payer) {
        FeePayer.BUYER -> total
        FeePayer.SELLER -> 0L
        FeePayer.SPLIT -> total / 2L + total % 2L
    }

    /**
     * Decimal digit arithmetic avoids binary tie errors, overflow on value * scale, and premature
     * rounding of a percentage. multiplier is bounded by MAX_MINOR; each carry fits in 10 * MAX_MINOR.
     * This also handles scientific notation and subnormal inputs without platform decimal classes.
     */
    private fun quantize(value: Double, multiplier: Long, places: Int): Long? {
        if (value == 0.0 || multiplier == 0L) return 0L
        val text = value.toString().lowercase()
        val mantissa = text.substringBefore('e')
        val exponent = text.substringAfter('e', "0").toInt()
        val fractionDigits = mantissa.substringAfter('.', "").length
        val digits = mantissa.filter { it in '0'..'9' }
        val product = StringBuilder()
        var carry = 0L
        for (digit in digits.reversed()) {
            val next = (digit - '0') * multiplier + carry
            product.append(('0'.code + (next % 10L).toInt()).toChar())
            carry = next / 10L
        }
        while (carry > 0L) {
            product.append(('0'.code + (carry % 10L).toInt()).toChar())
            carry /= 10L
        }
        val significant = product.reverse().toString().trimStart('0')
        if (significant.isEmpty()) return 0L
        val wholeDigits = significant.length + exponent - fractionDigits + places
        if (wholeDigits > MAX_MINOR.toString().length) return null
        if (wholeDigits < 0) return 0L
        if (wholeDigits == 0) return if (significant.first() >= '5') 1L else 0L
        val whole = significant.take(wholeDigits).padEnd(wholeDigits, '0').toLong()
        val roundUp = wholeDigits < significant.length && significant[wholeDigits] >= '5'
        if (whole > MAX_MINOR || (whole == MAX_MINOR && roundUp)) return null
        return whole + if (roundUp) 1L else 0L
    }
}
