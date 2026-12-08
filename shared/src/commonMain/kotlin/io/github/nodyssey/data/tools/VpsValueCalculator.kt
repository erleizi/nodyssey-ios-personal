package io.github.nodyssey.data.tools

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.math.round

/** Fixed-day proration, deliberately independent of a seller's promotional first invoice. */
object VpsValueCalculator {
    val currencies: List<String> = listOf("CNY", "USD", "EUR", "HKD", "GBP", "JPY", "CAD", "AUD", "SGD", "TWD")
    private val supportedCycleDays = 1..36500

    /** A full fixed-day period from the local calculation date, not a merchant due date. */
    fun estimateExpiry(today: LocalDate, cycleDays: Int): LocalDate? =
        cycleDays.takeIf { it in supportedCycleDays }?.let { today.plus(it, DateTimeUnit.DAY) }

    data class Value(
        val daysRemaining: Int,
        val countedDays: Int,
        val remainingValue: Double,
        val premium: Double?,
        val premiumPercent: Double?,
    )

    /** [sellingPrice] is already expressed in the target currency. Null means no comparison. */
    fun calculate(
        renewalPrice: Double,
        cycleDays: Int,
        today: LocalDate,
        expiry: LocalDate,
        exchangeRate: Double,
        sellingPrice: Double? = null,
    ): Value? {
        if (!renewalPrice.isFinite() || renewalPrice <= 0.0 || cycleDays !in supportedCycleDays) return null
        if (!exchangeRate.isFinite() || exchangeRate <= 0.0) return null
        if (sellingPrice != null && (!sellingPrice.isFinite() || sellingPrice < 0.0)) return null
        val days = (expiry.toEpochDays() - today.toEpochDays()).coerceAtLeast(0).toInt()
        val counted = days.coerceAtMost(cycleDays)
        val remaining = renewalPrice * exchangeRate * (counted.toDouble() / cycleDays)
        if (!remaining.isFinite()) return null
        val premium = sellingPrice?.minus(remaining)
        val premiumPercent = premium?.takeIf { remaining > 0 }?.div(remaining)?.times(100)
        if (premiumPercent != null && !premiumPercent.isFinite()) return null
        return Value(days, counted, remaining, premium, premiumPercent)
    }

    /** Stable decimal text on every target; calculations themselves retain their unrounded value. */
    fun decimal(value: Double, places: Int = 2): String {
        require(places in 0..6)
        if (!value.isFinite()) return "—"
        val factor = when (places) {
            0 -> 1L
            1 -> 10L
            2 -> 100L
            3 -> 1000L
            4 -> 10000L
            5 -> 100000L
            else -> 1000000L
        }
        if (kotlin.math.abs(value) > Long.MAX_VALUE.toDouble() / factor) return value.toString()
        val scaled = round(kotlin.math.abs(value) * factor).toLong()
        val sign = if (value < 0 && scaled != 0L) "-" else ""
        return sign + (scaled / factor).toString() + if (places == 0) "" else "." + (scaled % factor).toString().padStart(places, '0')
    }
}
