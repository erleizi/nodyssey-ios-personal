package io.github.nodyssey.ui.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nodyssey.data.tools.ReferenceExchangeRateRepository
import io.github.nodyssey.data.tools.VpsTradeSettlement
import io.github.nodyssey.data.tools.VpsValueCalculator
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.vps_auto_rate
import io.github.nodyssey.ui.resources.vps_broker_enabled
import io.github.nodyssey.ui.resources.vps_broker_fixed
import io.github.nodyssey.ui.resources.vps_broker_payer
import io.github.nodyssey.ui.resources.vps_broker_percent
import io.github.nodyssey.ui.resources.vps_broker_value
import io.github.nodyssey.ui.resources.vps_calculator_privacy
import io.github.nodyssey.ui.resources.vps_cancel
import io.github.nodyssey.ui.resources.vps_close
import io.github.nodyssey.ui.resources.vps_compact_cached
import io.github.nodyssey.ui.resources.vps_compact_details
import io.github.nodyssey.ui.resources.vps_compact_stale
import io.github.nodyssey.ui.resources.vps_copy
import io.github.nodyssey.ui.resources.vps_currency_aud
import io.github.nodyssey.ui.resources.vps_currency_cad
import io.github.nodyssey.ui.resources.vps_currency_cny
import io.github.nodyssey.ui.resources.vps_currency_eur
import io.github.nodyssey.ui.resources.vps_currency_gbp
import io.github.nodyssey.ui.resources.vps_currency_hkd
import io.github.nodyssey.ui.resources.vps_currency_jpy
import io.github.nodyssey.ui.resources.vps_currency_sgd
import io.github.nodyssey.ui.resources.vps_currency_twd
import io.github.nodyssey.ui.resources.vps_currency_usd
import io.github.nodyssey.ui.resources.vps_cycle_days
import io.github.nodyssey.ui.resources.vps_cycle_note
import io.github.nodyssey.ui.resources.vps_cycle_preset_half_year
import io.github.nodyssey.ui.resources.vps_cycle_preset_month
import io.github.nodyssey.ui.resources.vps_cycle_preset_quarter
import io.github.nodyssey.ui.resources.vps_cycle_preset_three_years
import io.github.nodyssey.ui.resources.vps_cycle_preset_two_years
import io.github.nodyssey.ui.resources.vps_cycle_preset_year
import io.github.nodyssey.ui.resources.vps_done
import io.github.nodyssey.ui.resources.vps_expand
import io.github.nodyssey.ui.resources.vps_expiry
import io.github.nodyssey.ui.resources.vps_expiry_estimated_hint
import io.github.nodyssey.ui.resources.vps_expiry_estimated_value
import io.github.nodyssey.ui.resources.vps_expiry_fill
import io.github.nodyssey.ui.resources.vps_hide_keyboard
import io.github.nodyssey.ui.resources.vps_input_hint
import io.github.nodyssey.ui.resources.vps_loading
import io.github.nodyssey.ui.resources.vps_manual_label
import io.github.nodyssey.ui.resources.vps_manual_rate
import io.github.nodyssey.ui.resources.vps_minimize
import io.github.nodyssey.ui.resources.vps_panel_title
import io.github.nodyssey.ui.resources.vps_payer_buyer
import io.github.nodyssey.ui.resources.vps_payer_seller
import io.github.nodyssey.ui.resources.vps_payer_split
import io.github.nodyssey.ui.resources.vps_pick_date
import io.github.nodyssey.ui.resources.vps_push_currency
import io.github.nodyssey.ui.resources.vps_push_fee
import io.github.nodyssey.ui.resources.vps_push_payer
import io.github.nodyssey.ui.resources.vps_rate
import io.github.nodyssey.ui.resources.vps_rate_cached
import io.github.nodyssey.ui.resources.vps_rate_failed
import io.github.nodyssey.ui.resources.vps_rate_failed_cached
import io.github.nodyssey.ui.resources.vps_rate_source
import io.github.nodyssey.ui.resources.vps_reference_quote
import io.github.nodyssey.ui.resources.vps_refresh
import io.github.nodyssey.ui.resources.vps_renewal_price
import io.github.nodyssey.ui.resources.vps_same_currency
import io.github.nodyssey.ui.resources.vps_selling_price
import io.github.nodyssey.ui.resources.vps_source_currency
import io.github.nodyssey.ui.resources.vps_target_currency
import io.github.nodyssey.ui.resources.vps_today
import io.github.plaza.core.AppClock
import io.github.plaza.designsys.component.rememberClipboardCopy
import io.github.plaza.designsys.component.withNativeTextInputForDiagnostics
import io.github.plaza.designsys.theme.LocalIosReadingCards
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
private val vpsCyclePresets = listOf(
    30 to Res.string.vps_cycle_preset_month,
    90 to Res.string.vps_cycle_preset_quarter,
    180 to Res.string.vps_cycle_preset_half_year,
    365 to Res.string.vps_cycle_preset_year,
    730 to Res.string.vps_cycle_preset_two_years,
    1095 to Res.string.vps_cycle_preset_three_years,
)

/** Non-modal content docked below the live thread; created only after an explicit open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpsCalculatorSheet(
    repository: ReferenceExchangeRateRepository,
    onDismiss: () -> Unit,
    clock: AppClock = AppClock.System,
    modifier: Modifier = Modifier,
    minimized: Boolean = false,
    onMinimize: () -> Unit = {},
    onExpand: () -> Unit = {},
) {
    VpsCalculatorPanel(rememberVpsCalculatorForm(), repository, onDismiss, clock, modifier, minimized, onMinimize, onExpand)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VpsCalculatorPanel(
    form: VpsCalculatorForm,
    repository: ReferenceExchangeRateRepository,
    onDismiss: () -> Unit,
    clock: AppClock,
    modifier: Modifier = Modifier,
    minimized: Boolean,
    onMinimize: () -> Unit,
    onExpand: () -> Unit,
) {
    val priceState = form.price
    val periodState = form.period
    val expiryState = form.expiry
    var lastEstimatedExpiry by form.lastEstimate
    val askingState = form.asking
    var base by form.base
    var target by form.target
    var automatic by rememberSaveable { mutableStateOf(true) }
    val manualRateState = form.manualRate
    val pushState = form.push
    val brokerState = form.broker
    var pushInBase by form.pushInBase
    var pushPayer by rememberSaveable { mutableStateOf(VpsTradeSettlement.FeePayer.BUYER) }
    var brokerEnabled by rememberSaveable { mutableStateOf(false) }
    var brokerMode by form.brokerMode
    var brokerPayer by rememberSaveable { mutableStateOf(VpsTradeSettlement.FeePayer.BUYER) }
    val price = priceState.text.toString()
    val period = periodState.text.toString()
    val expiryText = expiryState.text.toString()
    val expiryIsEstimated = expiryText == lastEstimatedExpiry
    val asking = askingState.text.toString()
    val manualRate = manualRateState.text.toString()
    val rateViewModel: VpsCalculatorViewModel = viewModel(factory = VpsCalculatorViewModel.factory(repository))
    DisposableEffect(rateViewModel) { onDispose { rateViewModel.cancelRequest() } }
    val rateState by rateViewModel.rate.collectAsStateWithLifecycle()
    val fx = rateState.takeIf { it.base == base && it.target == target }?.result
    val quote = fx?.quote
    val loading = rateState.base == base && rateState.target == target && rateState.loading
    var showSummaryDetails by rememberSaveable { mutableStateOf(false) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    val today = Instant.fromEpochMilliseconds(clock.nowMillis()).toLocalDateTime(TimeZone.currentSystemDefault()).date
    val periodEstimate = period.toIntOrNull()?.let { VpsValueCalculator.estimateExpiry(today, it) }
    fun fillEstimatedExpiry(date: LocalDate) {
        val text = date.toString()
        expiryState.setTextAndPlaceCursorAtEnd(text)
        lastEstimatedExpiry = text
    }
    val sameCurrency = base == target
    LaunchedEffect(base, target, automatic) {
        rateViewModel.load(base, target, enabled = automatic, force = false)
    }
    val rate = if (sameCurrency) {
        1.0
    } else if (automatic) {
        quote?.rate
    } else {
        manualRate.toDoubleOrNull()
    }
    val date = runCatching { LocalDate.parse(expiryText.trim()) }.getOrNull()
    val value = if (date != null && rate != null && (asking.isBlank() || asking.toDoubleOrNull() != null)) {
        VpsValueCalculator.calculate(
            renewalPrice = price.toDoubleOrNull() ?: 0.0,
            cycleDays = period.toIntOrNull() ?: 0,
            today = today,
            expiry = date,
            exchangeRate = rate,
            sellingPrice = asking.takeIf { it.isNotBlank() }?.toDoubleOrNull(),
        )
    } else {
        null
    }
    val provenance = when {
        sameCurrency -> stringResource(Res.string.vps_same_currency)
        !automatic -> stringResource(Res.string.vps_manual_label, manualRate)
        quote != null -> stringResource(Res.string.vps_rate_source, ReferenceExchangeRateRepository.SOURCE, quote.date)
        else -> ""
    }
    val cacheNote = when {
        fx?.refreshFailed == true && quote != null -> stringResource(Res.string.vps_rate_failed_cached)
        fx?.refreshFailed == true -> stringResource(Res.string.vps_rate_failed)
        fx?.fromCache == true -> stringResource(Res.string.vps_rate_cached)
        else -> ""
    }
    val quoteStatus = when {
        fx?.refreshFailed == true -> stringResource(Res.string.vps_compact_stale)
        fx?.fromCache == true -> stringResource(Res.string.vps_compact_cached)
        else -> ""
    }
    val pushAmount = pushState.text.toString().toDoubleOrNull()
    val convertedPush = if (pushInBase && !sameCurrency) {
        if (pushAmount != null && rate != null) pushAmount * rate else null
    } else {
        pushAmount
    }
    val settlement = if (value != null && asking.isNotBlank() && convertedPush != null) {
        VpsTradeSettlement.calculate(
            transactionPrice = asking.toDoubleOrNull() ?: Double.NaN,
            pushFee = convertedPush,
            pushPayer = pushPayer,
            brokerEnabled = brokerEnabled,
            brokerMode = brokerMode,
            brokerValue = if (brokerEnabled) brokerState.text.toString().toDoubleOrNull() ?: Double.NaN else 0.0,
            brokerPayer = brokerPayer,
            currency = target,
        )
    } else {
        null
    }
    val summary = if (value != null && rate != null) {
        vpsCalculationSummary(
            value = value,
            renewal = VpsValueCalculator.decimal(price.toDouble()),
            cycle = period.toInt().toString(),
            today = today.toString(),
            expiry = if (expiryIsEstimated) stringResource(Res.string.vps_expiry_estimated_value, date.toString()) else date.toString(),
            base = base,
            target = target,
            asking = asking.toDoubleOrNull()?.let { VpsValueCalculator.decimal(it) }.orEmpty(),
            rate = rate,
            provenance = provenance,
            cacheNote = if (automatic) cacheNote else "",
            settlement = settlement,
            pushOriginal = pushAmount?.let { VpsValueCalculator.decimal(it, 6) }.orEmpty(),
            pushCurrency = if (pushInBase) base else target,
            pushPayer = pushPayer,
            brokerEnabled = brokerEnabled,
            brokerMode = brokerMode,
            brokerValue = brokerState.text.toString(),
            brokerPayer = brokerPayer,
        )
    } else {
        null
    }
    val copy = rememberClipboardCopy()
    val copyLabel = stringResource(Res.string.vps_copy)
    val automaticRateLabel = stringResource(Res.string.vps_auto_rate)
    val brokerFeeLabel = stringResource(Res.string.vps_broker_enabled)
    val iosCards = LocalIosReadingCards.current
    var feesExpanded by rememberSaveable { mutableStateOf(false) }
    val panelShape = when {
        !iosCards -> RectangleShape
        minimized -> RoundedCornerShape(50)
        else -> RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    }
    val panelModifier = when {
        !iosCards -> modifier
        minimized -> modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        else -> modifier.fillMaxSize()
    }
    Surface(modifier = panelModifier, shape = panelShape, tonalElevation = if (iosCards) 0.dp else 3.dp) {
        // Resolve the active content's focus owner; this panel does not create a modal dialog.
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val hideKeyboard = {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            Unit
        }
        Column(
            // ThreadCalculatorLayout owns bottom safeDrawing/IME once for both panes.
            // Only horizontal safe areas belong to the dock itself.
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 20.dp),
        ) {
            // Outside the bounded scroll area: decimal/third-party keyboards need not have Done.
            // Always available, without reserving an empty keyboard-sized spacer when hidden.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (iosCards && minimized) {
                    TextButton(modifier = Modifier.weight(1f), onClick = onExpand) {
                        Text(stringResource(Res.string.vps_panel_title), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(Res.string.vps_expand))
                    }
                } else {
                    Text(stringResource(Res.string.vps_panel_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                }
                if (!minimized) {
                    TextButton(onClick = hideKeyboard) { Text(stringResource(Res.string.vps_hide_keyboard)) }
                }
                if (!iosCards || !minimized) {
                    TextButton(onClick = {
                        hideKeyboard()
                        pickDate = false
                        if (minimized) onExpand() else onMinimize()
                    }) { Text(stringResource(if (minimized) Res.string.vps_expand else Res.string.vps_minimize)) }
                }
                TextButton(onClick = {
                    hideKeyboard()
                    onDismiss()
                }) { Text(stringResource(Res.string.vps_close)) }
            }
            if (!minimized) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(Res.string.vps_calculator_privacy), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(Res.string.vps_today, today.toString()), style = MaterialTheme.typography.bodySmall)
                    CurrencySelector(stringResource(Res.string.vps_source_currency), base) {
                        if (base != it) manualRateState.clearText()
                        base = it
                    }
                    CalculatorNumber(priceState, stringResource(Res.string.vps_renewal_price))
                    CalculatorNumber(periodState, stringResource(Res.string.vps_cycle_days), integer = true)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
                        vpsCyclePresets.forEach { (days, label) ->
                            FilterChip(
                                selected = period == days.toString(),
                                onClick = {
                                    val enteredExpiry = expiryState.text.toString()
                                    periodState.setTextAndPlaceCursorAtEnd(days.toString())
                                    if (enteredExpiry.isBlank() || enteredExpiry == lastEstimatedExpiry) {
                                        VpsValueCalculator.estimateExpiry(today, days)?.let(::fillEstimatedExpiry)
                                    }
                                },
                                label = { Text(stringResource(label, days.toString())) },
                            )
                        }
                    }
                    Text(stringResource(Res.string.vps_cycle_note), style = MaterialTheme.typography.bodySmall)
                    Column {
                        OutlinedTextField(
                            state = expiryState,
                            label = { Text(stringResource(Res.string.vps_expiry)) },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = (KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false, imeAction = ImeAction.Done)).withNativeTextInputForDiagnostics(),
                            onKeyboardAction = { hideKeyboard() },
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = { TextButton(onClick = { pickDate = true }) { Text(stringResource(Res.string.vps_pick_date)) } },
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                            if (expiryIsEstimated) {
                                Text(stringResource(Res.string.vps_expiry_estimated_hint), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(
                                enabled = periodEstimate != null,
                                onClick = {
                                    hideKeyboard()
                                    periodEstimate?.let(::fillEstimatedExpiry)
                                },
                            ) { Text(stringResource(Res.string.vps_expiry_fill)) }
                        }
                    }
                    CurrencySelector(stringResource(Res.string.vps_target_currency), target) {
                        if (target != it) manualRateState.clearText()
                        target = it
                    }
                    CalculatorNumber(askingState, stringResource(Res.string.vps_selling_price))
                    if (sameCurrency) {
                        Text(provenance)
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(Res.string.vps_auto_rate), modifier = Modifier.weight(1f))
                            Switch(checked = automatic, onCheckedChange = { automatic = it }, modifier = Modifier.semantics { contentDescription = automaticRateLabel })
                        }
                        if (automatic) {
                            val reference = if (quote != null) {
                                stringResource(Res.string.vps_reference_quote, base, VpsValueCalculator.decimal(quote.rate, 6), target, quote.date) +
                                    if (quoteStatus.isNotBlank()) " · $quoteStatus" else ""
                            } else if (loading || fx == null) {
                                stringResource(Res.string.vps_loading)
                            } else {
                                cacheNote
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(reference, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(
                                    onClick = { rateViewModel.load(base, target, enabled = automatic, force = true) },
                                    enabled = !loading,
                                ) { Text(stringResource(Res.string.vps_refresh)) }
                            }
                        } else {
                            CalculatorNumber(manualRateState, stringResource(Res.string.vps_rate, base, target))
                            Text(stringResource(Res.string.vps_manual_rate), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (iosCards) {
                        VpsFeeDisclosureHeader(
                            expanded = feesExpanded,
                            pushText = pushState.text.toString(),
                            pushCurrency = if (pushInBase) base else target,
                            pushPayer = pushPayer,
                            brokerEnabled = brokerEnabled,
                            brokerMode = brokerMode,
                            brokerText = brokerState.text.toString(),
                            brokerPayer = brokerPayer,
                            target = target,
                            onToggle = {
                                if (feesExpanded) hideKeyboard()
                                feesExpanded = !feesExpanded
                            },
                        )
                    }
                    if (!iosCards || feesExpanded) {
                        CalculatorNumber(pushState, stringResource(Res.string.vps_push_fee))
                        Text(stringResource(Res.string.vps_push_currency))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = pushInBase, onClick = { pushInBase = true }, label = { Text(stringResource(Res.string.vps_source_currency) + " " + calculatorCurrencyLabel(base)) })
                            FilterChip(selected = !pushInBase, onClick = { pushInBase = false }, label = { Text(stringResource(Res.string.vps_target_currency) + " " + calculatorCurrencyLabel(target)) })
                        }
                        FeePayerSelector(stringResource(Res.string.vps_push_payer), pushPayer) { pushPayer = it }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(Res.string.vps_broker_enabled), modifier = Modifier.weight(1f))
                            Switch(checked = brokerEnabled, onCheckedChange = { brokerEnabled = it }, modifier = Modifier.semantics { contentDescription = brokerFeeLabel })
                        }
                        if (brokerEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = brokerMode == VpsTradeSettlement.BrokerFeeMode.PERCENT, onClick = { brokerMode = VpsTradeSettlement.BrokerFeeMode.PERCENT }, label = { Text(stringResource(Res.string.vps_broker_percent)) })
                                FilterChip(selected = brokerMode == VpsTradeSettlement.BrokerFeeMode.FIXED, onClick = { brokerMode = VpsTradeSettlement.BrokerFeeMode.FIXED }, label = { Text(stringResource(Res.string.vps_broker_fixed)) })
                            }
                            CalculatorNumber(brokerState, stringResource(Res.string.vps_broker_value, if (brokerMode == VpsTradeSettlement.BrokerFeeMode.PERCENT) "%" else target))
                            FeePayerSelector(stringResource(Res.string.vps_broker_payer), brokerPayer) { brokerPayer = it }
                        }
                    }
                    if (summary == null) {
                        Text(stringResource(Res.string.vps_input_hint), style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(summary.title, style = MaterialTheme.typography.titleLarge)
                        summary.rows.forEach { row ->
                            Row(
                                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = row.accessibleText },
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(row.label, Modifier.weight(0.38f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(row.value, Modifier.weight(0.62f), style = MaterialTheme.typography.bodyLarge, fontWeight = if (row.emphasized) FontWeight.Bold else FontWeight.Medium, textAlign = if (iosCards) TextAlign.End else TextAlign.Start)
                            }
                        }
                        summary.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
                        TextButton(enabled = summary.canCopy, onClick = {
                            copy(summary.title, summary.text, copyLabel)
                        }) { Text(copyLabel) }
                        TextButton(onClick = { showSummaryDetails = !showSummaryDetails }) {
                            Text(stringResource(Res.string.vps_compact_details))
                        }
                        if (showSummaryDetails) {
                            summary.sections.forEach { section ->
                                Text(section.heading, style = MaterialTheme.typography.titleSmall)
                                section.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                            summary.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
    if (pickDate) {
        // A valid manually entered date may lie outside Material's picker range.
        // Keep the text usable, but do not pass it to a picker that would reject it.
        val yearRange = 1900..2100
        val initial = date?.takeIf { it.year in yearRange }?.toEpochDays()?.toLong()?.times(86_400_000L)
        val state = rememberDatePickerState(initialSelectedDateMillis = initial, yearRange = yearRange)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        lastEstimatedExpiry = null
                        expiryState.setTextAndPlaceCursorAtEnd(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date.toString())
                    }
                    pickDate = false
                }) { Text(stringResource(Res.string.vps_done)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(Res.string.vps_cancel)) } },
        ) { DatePicker(state = state) }
    }
}

@Composable
internal fun CalculatorNumber(state: TextFieldState, label: String, integer: Boolean = false) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        state = state,
        label = { Text(label) },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = (
            KeyboardOptions(
                keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            )
            ).withNativeTextInputForDiagnostics(),
        onKeyboardAction = {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CurrencySelector(label: String, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1f))
        Column {
            TextButton(onClick = { open = true }) { Text(calculatorCurrencyLabel(selected)) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                VpsValueCalculator.currencies.forEach { currency ->
                    DropdownMenuItem(text = { Text(calculatorCurrencyLabel(currency)) }, onClick = {
                        onSelect(currency)
                        open = false
                    })
                }
            }
        }
    }
}

@Composable
private fun FeePayerSelector(label: String, selected: VpsTradeSettlement.FeePayer, onSelect: (VpsTradeSettlement.FeePayer) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VpsTradeSettlement.FeePayer.entries.forEach { payer ->
            val resource = when (payer) {
                VpsTradeSettlement.FeePayer.BUYER -> Res.string.vps_payer_buyer
                VpsTradeSettlement.FeePayer.SELLER -> Res.string.vps_payer_seller
                VpsTradeSettlement.FeePayer.SPLIT -> Res.string.vps_payer_split
            }
            FilterChip(selected = selected == payer, onClick = { onSelect(payer) }, label = { Text(stringResource(resource)) })
        }
    }
}

@Composable
private fun calculatorCurrencyLabel(code: String): String {
    val resource = when (code) {
        "USD" -> Res.string.vps_currency_usd
        "CNY" -> Res.string.vps_currency_cny
        "EUR" -> Res.string.vps_currency_eur
        "HKD" -> Res.string.vps_currency_hkd
        "GBP" -> Res.string.vps_currency_gbp
        "JPY" -> Res.string.vps_currency_jpy
        "CAD" -> Res.string.vps_currency_cad
        "AUD" -> Res.string.vps_currency_aud
        "SGD" -> Res.string.vps_currency_sgd
        "TWD" -> Res.string.vps_currency_twd
        else -> return code
    }
    return stringResource(resource)
}
