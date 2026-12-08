package io.github.nodyssey.ui.tools

import androidx.compose.runtime.Composable
import io.github.nodyssey.data.tools.VpsTradeSettlement
import io.github.nodyssey.data.tools.VpsValueCalculator
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.vps_broker_enabled
import io.github.nodyssey.ui.resources.vps_broker_fixed
import io.github.nodyssey.ui.resources.vps_buyer_total
import io.github.nodyssey.ui.resources.vps_capped
import io.github.nodyssey.ui.resources.vps_compact_buyer
import io.github.nodyssey.ui.resources.vps_compact_cycle
import io.github.nodyssey.ui.resources.vps_compact_daily
import io.github.nodyssey.ui.resources.vps_compact_days
import io.github.nodyssey.ui.resources.vps_compact_discount
import io.github.nodyssey.ui.resources.vps_compact_expiry
import io.github.nodyssey.ui.resources.vps_compact_fees
import io.github.nodyssey.ui.resources.vps_compact_item
import io.github.nodyssey.ui.resources.vps_compact_note
import io.github.nodyssey.ui.resources.vps_compact_par
import io.github.nodyssey.ui.resources.vps_compact_per_day
import io.github.nodyssey.ui.resources.vps_compact_premium
import io.github.nodyssey.ui.resources.vps_compact_price
import io.github.nodyssey.ui.resources.vps_compact_rate
import io.github.nodyssey.ui.resources.vps_compact_remaining
import io.github.nodyssey.ui.resources.vps_compact_renewal
import io.github.nodyssey.ui.resources.vps_compact_residual
import io.github.nodyssey.ui.resources.vps_compact_seller
import io.github.nodyssey.ui.resources.vps_compact_split
import io.github.nodyssey.ui.resources.vps_compact_title
import io.github.nodyssey.ui.resources.vps_compact_today
import io.github.nodyssey.ui.resources.vps_compact_value
import io.github.nodyssey.ui.resources.vps_fee_invalid
import io.github.nodyssey.ui.resources.vps_fee_missing_price
import io.github.nodyssey.ui.resources.vps_no_percent
import io.github.nodyssey.ui.resources.vps_payer_buyer
import io.github.nodyssey.ui.resources.vps_payer_seller
import io.github.nodyssey.ui.resources.vps_push_fee
import io.github.nodyssey.ui.resources.vps_rate_reference
import io.github.nodyssey.ui.resources.vps_seller_negative
import io.github.nodyssey.ui.resources.vps_seller_net
import io.github.nodyssey.ui.resources.vps_summary_discount
import io.github.nodyssey.ui.resources.vps_summary_expiry
import io.github.nodyssey.ui.resources.vps_summary_fee
import io.github.nodyssey.ui.resources.vps_summary_fees
import io.github.nodyssey.ui.resources.vps_summary_fixed
import io.github.nodyssey.ui.resources.vps_summary_included
import io.github.nodyssey.ui.resources.vps_summary_no_fees
import io.github.nodyssey.ui.resources.vps_summary_note
import io.github.nodyssey.ui.resources.vps_summary_par
import io.github.nodyssey.ui.resources.vps_summary_percent
import io.github.nodyssey.ui.resources.vps_summary_premium
import io.github.nodyssey.ui.resources.vps_summary_price
import io.github.nodyssey.ui.resources.vps_summary_push_original
import io.github.nodyssey.ui.resources.vps_summary_rate
import io.github.nodyssey.ui.resources.vps_summary_rate_heading
import io.github.nodyssey.ui.resources.vps_summary_renewal
import io.github.nodyssey.ui.resources.vps_summary_residual
import io.github.nodyssey.ui.resources.vps_summary_settlement
import io.github.nodyssey.ui.resources.vps_summary_split
import io.github.nodyssey.ui.resources.vps_summary_term
import io.github.nodyssey.ui.resources.vps_summary_today
import io.github.nodyssey.ui.resources.vps_summary_value
import org.jetbrains.compose.resources.stringResource

internal data class VpsSummarySection(val heading: String, val lines: List<String>)

internal data class VpsSummaryRow(val label: String, val value: String, val emphasized: Boolean = false) {
    val accessibleText: String get() = "$label：$value"
}

internal data class VpsCalculationSummary(
    val title: String,
    val rows: List<VpsSummaryRow>,
    val itemHeading: String,
    val valueHeading: String,
    val warnings: List<String>,
    val briefNote: String,
    val sections: List<VpsSummarySection>,
    val notes: List<String>,
    val canCopy: Boolean,
) {
    // Markdown tables render as two columns in the forum; labels and values are shared with the UI.
    val text: String
        get() = buildString {
            append(title).append("\n\n")
            append("| ").append(cell(itemHeading)).append(" | ").append(cell(valueHeading)).append(" |\n")
            append("| --- | --- |\n")
            rows.forEach { append("| ").append(cell(it.label)).append(" | ").append(cell(it.value)).append(" |\n") }
            warnings.forEach { append("\n").append(it).append("\n") }
            append("\n").append(briefNote)
        }

    val detailsText: String
        get() = (sections.map { it.heading + "\n" + it.lines.joinToString("\n") } + notes).joinToString("\n\n")

    private fun cell(value: String): String = value.replace("\\", "\\\\").replace("|", "\\|").replace("\r", " ").replace("\n", " ")
}

/** A single presentation snapshot for the dock and clipboard, with no recalculation or I/O. */
@Composable
internal fun vpsCalculationSummary(
    value: VpsValueCalculator.Value,
    renewal: String,
    cycle: String,
    today: String,
    expiry: String,
    base: String,
    target: String,
    asking: String,
    rate: Double,
    provenance: String,
    cacheNote: String,
    settlement: VpsTradeSettlement.Result?,
    pushOriginal: String,
    pushCurrency: String,
    pushPayer: VpsTradeSettlement.FeePayer,
    brokerEnabled: Boolean,
    brokerMode: VpsTradeSettlement.BrokerFeeMode,
    brokerValue: String,
    brokerPayer: VpsTradeSettlement.FeePayer,
    rateSource: String = "",
): VpsCalculationSummary {
    fun money(amount: Double) = VpsValueCalculator.decimal(amount)
    fun signed(amount: Double): String = (if (amount > 0.0) "+" else "") + money(amount)
    val sections = mutableListOf<VpsSummarySection>()
    sections += VpsSummarySection(
        stringResource(Res.string.vps_summary_term),
        listOf(
            stringResource(Res.string.vps_summary_renewal, renewal, base, cycle),
            stringResource(Res.string.vps_summary_today, today),
            stringResource(Res.string.vps_summary_expiry, expiry, value.daysRemaining.toString()),
        ),
    )
    val valueLines = mutableListOf(stringResource(Res.string.vps_summary_residual, money(value.remainingValue), target))
    if (asking.isNotBlank()) {
        valueLines += stringResource(Res.string.vps_summary_price, asking, target)
        value.premium?.let { premium ->
            valueLines += if (premium == 0.0) {
                stringResource(Res.string.vps_summary_par)
            } else {
                stringResource(
                    if (premium > 0) Res.string.vps_summary_premium else Res.string.vps_summary_discount,
                    signed(premium),
                    target,
                    value.premiumPercent?.let { signed(it) + "%" } ?: stringResource(Res.string.vps_no_percent),
                )
            }
        }
    }
    if (value.daysRemaining > value.countedDays) valueLines += stringResource(Res.string.vps_capped)
    sections += VpsSummarySection(stringResource(Res.string.vps_summary_value), valueLines)
    if (settlement != null) {
        val totals = mutableListOf(
            stringResource(Res.string.vps_buyer_total, money(settlement.buyerTotal), target),
            stringResource(Res.string.vps_seller_net, money(settlement.sellerNet), target),
        )
        if (settlement.sellerNetNegative) totals += stringResource(Res.string.vps_seller_negative)
        sections += VpsSummarySection(stringResource(Res.string.vps_summary_settlement), totals)
        val fees = mutableListOf<String>()
        if (settlement.pushFee > 0) {
            fees += summaryFeeLine(stringResource(Res.string.vps_push_fee), settlement.pushFee, settlement.buyerPushFee, settlement.sellerPushFee, pushPayer, target)
            if (pushCurrency != target) fees += stringResource(Res.string.vps_summary_push_original, pushOriginal, pushCurrency, money(settlement.pushFee), target)
        }
        if (brokerEnabled && settlement.brokerFee > 0) {
            fees += summaryFeeLine(stringResource(Res.string.vps_broker_enabled), settlement.brokerFee, settlement.buyerBrokerFee, settlement.sellerBrokerFee, brokerPayer, target)
            fees += if (brokerMode == VpsTradeSettlement.BrokerFeeMode.PERCENT) {
                stringResource(Res.string.vps_summary_percent, money(settlement.transactionPrice), target, brokerValue + "%")
            } else {
                stringResource(Res.string.vps_summary_fixed, money(settlement.brokerFee), target)
            }
        }
        if (fees.isEmpty()) fees += stringResource(Res.string.vps_summary_no_fees)
        sections += VpsSummarySection(stringResource(Res.string.vps_summary_fees), fees)
    } else {
        sections += VpsSummarySection(
            stringResource(Res.string.vps_summary_settlement),
            listOf(stringResource(if (asking.isBlank()) Res.string.vps_fee_missing_price else Res.string.vps_fee_invalid)),
        )
    }
    if (base != target) {
        sections += VpsSummarySection(
            stringResource(Res.string.vps_summary_rate_heading),
            listOfNotNull(
                stringResource(Res.string.vps_summary_rate, base, VpsValueCalculator.decimal(rate, 6), target),
                provenance.takeIf { it.isNotBlank() },
                cacheNote.takeIf { it.isNotBlank() },
            ),
        )
    }
    val rows = mutableListOf<VpsSummaryRow>()
    fun row(label: String, amount: String, emphasized: Boolean = false) {
        rows += VpsSummaryRow(label, amount, emphasized)
    }
    row(stringResource(Res.string.vps_compact_renewal), "$renewal $base／" + stringResource(Res.string.vps_compact_cycle, cycle))
    row(stringResource(Res.string.vps_compact_today), today)
    row(stringResource(Res.string.vps_compact_expiry), expiry)
    val fraction = cycle.toDoubleOrNull()?.takeIf { it > 0 }?.let { value.daysRemaining.toDouble() / it * 100.0 }
    row(stringResource(Res.string.vps_compact_remaining), stringResource(Res.string.vps_compact_days, value.daysRemaining.toString(), cycle, fraction?.let { VpsValueCalculator.decimal(it, 1) + "%" }.orEmpty()))
    row(stringResource(Res.string.vps_compact_residual), "${money(value.remainingValue)} $target", true)
    if (asking.isNotBlank()) {
        row(stringResource(Res.string.vps_compact_price), "$asking $target", true)
        value.premium?.let { premium ->
            val label = stringResource(
                if (premium > 0) {
                    Res.string.vps_compact_premium
                } else if (premium < 0) {
                    Res.string.vps_compact_discount
                } else {
                    Res.string.vps_compact_par
                },
            )
            val percent = value.premiumPercent?.let { signed(it) + "%" } ?: stringResource(Res.string.vps_no_percent)
            row(label, "${signed(premium)} $target（$percent）", true)
        }
    }
    if (settlement != null) {
        if (settlement.pushFee > 0) {
            var fee = compactFeeValue(settlement.pushFee, settlement.buyerPushFee, settlement.sellerPushFee, pushPayer, target)
            if (pushCurrency != target) fee += " · " + stringResource(Res.string.vps_summary_push_original, pushOriginal, pushCurrency, money(settlement.pushFee), target)
            row(stringResource(Res.string.vps_push_fee), fee)
        }
        if (brokerEnabled && settlement.brokerFee > 0) {
            val rule = if (brokerMode == VpsTradeSettlement.BrokerFeeMode.PERCENT) "$brokerValue%" else stringResource(Res.string.vps_broker_fixed)
            row(stringResource(Res.string.vps_broker_enabled), compactFeeValue(settlement.brokerFee, settlement.buyerBrokerFee, settlement.sellerBrokerFee, brokerPayer, target) + " · " + rule)
        }
        if (settlement.pushFee == 0.0 && settlement.brokerFee == 0.0) row(stringResource(Res.string.vps_compact_fees), stringResource(Res.string.vps_summary_no_fees))
        row(stringResource(Res.string.vps_compact_buyer), "${money(settlement.buyerTotal)} $target", true)
        row(stringResource(Res.string.vps_compact_seller), "${money(settlement.sellerNet)} $target", true)
        if (value.daysRemaining > 0) {
            row(stringResource(Res.string.vps_compact_daily), stringResource(Res.string.vps_compact_per_day, VpsValueCalculator.decimal(settlement.buyerTotal / value.daysRemaining, 3), target))
        }
    }
    if (base != target) row(stringResource(Res.string.vps_compact_rate), "1 $base = ${VpsValueCalculator.decimal(rate, 6)} $target" + rateSource.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
    val warnings = listOfNotNull(
        if (value.daysRemaining > value.countedDays) stringResource(Res.string.vps_capped) else null,
        if (settlement?.sellerNetNegative == true) stringResource(Res.string.vps_seller_negative) else null,
        if (settlement == null) stringResource(if (asking.isBlank()) Res.string.vps_fee_missing_price else Res.string.vps_fee_invalid) else null,
    )
    return VpsCalculationSummary(
        stringResource(Res.string.vps_compact_title),
        rows,
        stringResource(Res.string.vps_compact_item),
        stringResource(Res.string.vps_compact_value),
        warnings,
        stringResource(Res.string.vps_compact_note),
        sections,
        listOfNotNull(
            stringResource(Res.string.vps_summary_note),
            if (settlement != null) stringResource(Res.string.vps_summary_included) else null,
            if (base != target) stringResource(Res.string.vps_rate_reference) else null,
        ),
        canCopy = asking.isBlank() || settlement != null,
    )
}

@Composable
private fun summaryFeeLine(
    name: String,
    total: Double,
    buyer: Double,
    seller: Double,
    payer: VpsTradeSettlement.FeePayer,
    currency: String,
): String {
    val allocation = when (payer) {
        VpsTradeSettlement.FeePayer.BUYER -> stringResource(Res.string.vps_payer_buyer)
        VpsTradeSettlement.FeePayer.SELLER -> stringResource(Res.string.vps_payer_seller)
        VpsTradeSettlement.FeePayer.SPLIT -> stringResource(Res.string.vps_summary_split, VpsValueCalculator.decimal(buyer), VpsValueCalculator.decimal(seller), currency)
    }
    return stringResource(Res.string.vps_summary_fee, name, VpsValueCalculator.decimal(total), currency, allocation)
}

@Composable
private fun compactFeeValue(total: Double, buyer: Double, seller: Double, payer: VpsTradeSettlement.FeePayer, currency: String): String {
    val allocation = when (payer) {
        VpsTradeSettlement.FeePayer.BUYER -> stringResource(Res.string.vps_payer_buyer)
        VpsTradeSettlement.FeePayer.SELLER -> stringResource(Res.string.vps_payer_seller)
        VpsTradeSettlement.FeePayer.SPLIT -> stringResource(Res.string.vps_compact_split, VpsValueCalculator.decimal(buyer), VpsValueCalculator.decimal(seller), currency)
    }
    return "${VpsValueCalculator.decimal(total)} $currency（$allocation）"
}
