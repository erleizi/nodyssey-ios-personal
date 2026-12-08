package io.github.nodyssey.ui.tools

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import io.github.nodyssey.data.tools.VpsSelectionParser.Candidates
import io.github.nodyssey.data.tools.VpsTradeSettlement.BrokerFeeMode

internal enum class VpsImportField { RENEWAL, PERIOD, EXPIRY, ASKING }

internal enum class VpsImportBlock { ENTERED_EXPIRY, FEE_CURRENCY }

/** Form buffers, never the source selection. The same instance backs the review and this thread's dock. */
@Stable
internal class VpsCalculatorForm(
    val price: TextFieldState,
    val period: TextFieldState,
    val expiry: TextFieldState,
    val asking: TextFieldState,
    val manualRate: TextFieldState,
    val push: TextFieldState,
    val broker: TextFieldState,
    val base: MutableState<String>,
    val target: MutableState<String>,
    val lastEstimate: MutableState<String?>,
    val pushInBase: MutableState<Boolean>,
    val brokerMode: MutableState<BrokerFeeMode>,
) {
    fun block(field: VpsImportField, c: Candidates): VpsImportBlock? {
        val source = c.renewal?.currency
        val result = c.asking?.currency
        return when {
            field == VpsImportField.EXPIRY && expiry.text.isNotBlank() && expiry.text.toString() != lastEstimate.value -> VpsImportBlock.ENTERED_EXPIRY

            field == VpsImportField.RENEWAL && source != null && source != base.value && pushInBase.value && push.hasFee() -> VpsImportBlock.FEE_CURRENCY

            field == VpsImportField.ASKING && result != null && result != target.value &&
                ((!pushInBase.value && push.hasFee()) || (brokerMode.value == BrokerFeeMode.FIXED && broker.hasFee())) -> VpsImportBlock.FEE_CURRENCY

            else -> null
        }
    }

    fun initiallySelected(c: Candidates): Set<VpsImportField> = buildSet {
        if (c.renewal != null && price.text.isBlank()) add(VpsImportField.RENEWAL)
        if (c.cycleDays != null && (period.text.isBlank() || period.text.toString() == "365")) add(VpsImportField.PERIOD)
        if (c.expiry != null) add(VpsImportField.EXPIRY)
        if (c.asking != null && asking.text.isBlank()) add(VpsImportField.ASKING)
    }.filterTo(mutableSetOf()) { block(it, c) == null }

    fun changesPair(c: Candidates, fields: Set<VpsImportField>): Boolean =
        (VpsImportField.RENEWAL in fields && c.renewal?.let { it.currency != base.value } == true && block(VpsImportField.RENEWAL, c) == null) ||
            (VpsImportField.ASKING in fields && c.asking?.let { it.currency != target.value } == true && block(VpsImportField.ASKING, c) == null)

    /** Called only by explicit confirmation. Re-check guards at the point of mutation as well. */
    fun applyConfirmed(c: Candidates, fields: Set<VpsImportField>): Boolean {
        val allowed = fields.filterTo(mutableSetOf()) { block(it, c) == null }
        val resetRate = changesPair(c, allowed)
        var applied = false
        c.renewal?.takeIf { VpsImportField.RENEWAL in allowed }?.let {
            price.setTextAndPlaceCursorAtEnd(it.amount)
            base.value = it.currency
            applied = true
        }
        c.cycleDays?.takeIf { VpsImportField.PERIOD in allowed }?.let {
            period.setTextAndPlaceCursorAtEnd(it.toString())
            applied = true
        }
        c.expiry?.takeIf { VpsImportField.EXPIRY in allowed }?.let {
            lastEstimate.value = null
            expiry.setTextAndPlaceCursorAtEnd(it.toString())
            applied = true
        }
        c.asking?.takeIf { VpsImportField.ASKING in allowed }?.let {
            asking.setTextAndPlaceCursorAtEnd(it.amount)
            target.value = it.currency
            applied = true
        }
        if (resetRate) manualRate.clearText()
        return applied
    }

    // A malformed non-empty fee is still user input, not permission to change its units.
    private fun TextFieldState.hasFee(): Boolean = text.isNotBlank() && text.toString().toDoubleOrNull() != 0.0
}

@Composable
internal fun rememberVpsCalculatorForm(): VpsCalculatorForm {
    val price = rememberTextFieldState()
    val period = rememberTextFieldState("365")
    val expiry = rememberTextFieldState()
    val asking = rememberTextFieldState()
    val manualRate = rememberTextFieldState()
    val push = rememberTextFieldState("0")
    val broker = rememberTextFieldState("5")
    val base = rememberSaveable { mutableStateOf("USD") }
    val target = rememberSaveable { mutableStateOf("CNY") }
    val estimate = rememberSaveable { mutableStateOf<String?>(null) }
    val pushInBase = rememberSaveable { mutableStateOf(true) }
    val brokerMode = rememberSaveable { mutableStateOf(BrokerFeeMode.PERCENT) }
    // Keep partial manual edits intact and preserve selection/IME composition. Picking a date in
    // the calendar explicitly clears the marker even when the chosen day equals the estimate.
    LaunchedEffect(expiry) {
        snapshotFlow { expiry.text.toString() }.collect { text ->
            if (text != estimate.value && text == expiry.text.toString()) estimate.value = null
        }
    }
    return remember { VpsCalculatorForm(price, period, expiry, asking, manualRate, push, broker, base, target, estimate, pushInBase, brokerMode) }
}
