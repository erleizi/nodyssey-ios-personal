package io.github.nodyssey.ui.tools

import androidx.compose.runtime.Composable
import io.github.nodyssey.data.tools.VpsTradeSettlement
import io.github.nodyssey.data.tools.VpsValueCalculator
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.vps_broker_enabled
import io.github.nodyssey.ui.resources.vps_buyer_total
import io.github.nodyssey.ui.resources.vps_capped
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
import io.github.nodyssey.ui.resources.vps_summary_title
import io.github.nodyssey.ui.resources.vps_summary_today
import io.github.nodyssey.ui.resources.vps_summary_value
import org.jetbrains.compose.resources.stringResource

internal data class VpsSummarySection(val heading: String, val lines: List<String>)

internal data class VpsCalculationSummary(
    val title: String,
    val sections: List<VpsSummarySection>,
    val notes: List<String>,
    val canCopy: Boolean,
) {
    val text: String
        get() = (listOf(title) + sections.map { it.heading + "\n" + it.lines.joinToString("\n") } + notes)
            .joinToString("\n\n")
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
    return VpsCalculationSummary(
        stringResource(Res.string.vps_summary_title),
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
