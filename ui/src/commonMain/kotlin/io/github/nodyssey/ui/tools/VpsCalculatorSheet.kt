package io.github.nodyssey.ui.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nodyssey.data.tools.ReferenceExchangeRateRepository
import io.github.nodyssey.data.tools.VpsValueCalculator
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.vps_auto_rate
import io.github.nodyssey.ui.resources.vps_calculator_privacy
import io.github.nodyssey.ui.resources.vps_calculator_title
import io.github.nodyssey.ui.resources.vps_cancel
import io.github.nodyssey.ui.resources.vps_capped
import io.github.nodyssey.ui.resources.vps_copy
import io.github.nodyssey.ui.resources.vps_cycle_days
import io.github.nodyssey.ui.resources.vps_cycle_note
import io.github.nodyssey.ui.resources.vps_done
import io.github.nodyssey.ui.resources.vps_expiry
import io.github.nodyssey.ui.resources.vps_formula
import io.github.nodyssey.ui.resources.vps_hide_keyboard
import io.github.nodyssey.ui.resources.vps_input_hint
import io.github.nodyssey.ui.resources.vps_loading
import io.github.nodyssey.ui.resources.vps_manual_label
import io.github.nodyssey.ui.resources.vps_manual_rate
import io.github.nodyssey.ui.resources.vps_no_percent
import io.github.nodyssey.ui.resources.vps_pick_date
import io.github.nodyssey.ui.resources.vps_premium
import io.github.nodyssey.ui.resources.vps_rate
import io.github.nodyssey.ui.resources.vps_rate_cached
import io.github.nodyssey.ui.resources.vps_rate_failed
import io.github.nodyssey.ui.resources.vps_rate_failed_cached
import io.github.nodyssey.ui.resources.vps_rate_reference
import io.github.nodyssey.ui.resources.vps_rate_source
import io.github.nodyssey.ui.resources.vps_refresh
import io.github.nodyssey.ui.resources.vps_renewal_price
import io.github.nodyssey.ui.resources.vps_result
import io.github.nodyssey.ui.resources.vps_same_currency
import io.github.nodyssey.ui.resources.vps_selling_price
import io.github.nodyssey.ui.resources.vps_source_currency
import io.github.nodyssey.ui.resources.vps_target_currency
import io.github.nodyssey.ui.resources.vps_today
import io.github.plaza.core.AppClock
import io.github.plaza.designsys.component.rememberClipboardCopy
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/** This sheet exists only after the reader opens its button, so no background FX requests occur. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpsCalculatorSheet(
    repository: ReferenceExchangeRateRepository,
    onDismiss: () -> Unit,
    clock: AppClock = AppClock.System,
) {
    // Keep the editable buffer (selection and IME composition included) in the same saveable
    // state used by sign-in/editor fields. Parse snapshots below; never rewrite text per key.
    val priceState = rememberTextFieldState()
    val periodState = rememberTextFieldState("365")
    val expiryState = rememberTextFieldState()
    val askingState = rememberTextFieldState()
    var base by rememberSaveable { mutableStateOf("USD") }
    var target by rememberSaveable { mutableStateOf("CNY") }
    var automatic by rememberSaveable { mutableStateOf(true) }
    val manualRateState = rememberTextFieldState()
    val price = priceState.text.toString()
    val period = periodState.text.toString()
    val expiryText = expiryState.text.toString()
    val asking = askingState.text.toString()
    val manualRate = manualRateState.text.toString()
    val rateViewModel: VpsCalculatorViewModel = viewModel(factory = VpsCalculatorViewModel.factory(repository))
    DisposableEffect(rateViewModel) { onDispose { rateViewModel.cancelRequest() } }
    val rateState by rateViewModel.rate.collectAsStateWithLifecycle()
    val fx = rateState.takeIf { it.base == base && it.target == target }?.result
    val loading = rateState.base == base && rateState.target == target && rateState.loading
    var pickDate by rememberSaveable { mutableStateOf(false) }
    val today = Instant.fromEpochMilliseconds(clock.nowMillis()).toLocalDateTime(TimeZone.currentSystemDefault()).date
    val sameCurrency = base == target
    LaunchedEffect(base, target, automatic) {
        rateViewModel.load(base, target, enabled = automatic, force = false)
    }
    val rate = if (sameCurrency) {
        1.0
    } else if (automatic) {
        fx?.quote?.rate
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
    val title = stringResource(Res.string.vps_calculator_title)
    val resultText = value?.let {
        stringResource(Res.string.vps_result, it.daysRemaining, VpsValueCalculator.decimal(it.remainingValue), target)
    }
    val premiumText = value?.premium?.let { premium ->
        stringResource(
            Res.string.vps_premium,
            VpsValueCalculator.decimal(premium),
            target,
            value.premiumPercent?.let { VpsValueCalculator.decimal(it) + "%" } ?: stringResource(Res.string.vps_no_percent),
        )
    }
    val provenance = when {
        sameCurrency -> stringResource(Res.string.vps_same_currency)
        !automatic -> stringResource(Res.string.vps_manual_label, manualRate)
        fx?.quote != null -> stringResource(Res.string.vps_rate_source, ReferenceExchangeRateRepository.SOURCE, fx!!.quote!!.date)
        else -> ""
    }
    val formula = stringResource(Res.string.vps_formula)
    val referenceNote = stringResource(Res.string.vps_rate_reference)
    val cacheNote = when {
        fx?.refreshFailed == true && fx?.quote != null -> stringResource(Res.string.vps_rate_failed_cached)
        fx?.refreshFailed == true -> stringResource(Res.string.vps_rate_failed)
        fx?.fromCache == true -> stringResource(Res.string.vps_rate_cached)
        else -> ""
    }
    val copy = rememberClipboardCopy()
    val copyLabel = stringResource(Res.string.vps_copy)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        // Resolve these inside the sheet's own dialog/focus owner, not the parent window.
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val hideKeyboard = {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            Unit
        }
        Column(
            // The sheet owns top/bottom safeDrawing (including IME). Add only horizontal
            // safe areas here for landscape; do not clear or duplicate its default insets.
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 20.dp),
        ) {
            // Outside the bounded scroll area: decimal/third-party keyboards need not have Done.
            // Always available, without reserving an empty keyboard-sized spacer when hidden.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = hideKeyboard) { Text(stringResource(Res.string.vps_hide_keyboard)) }
            }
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
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30, 90, 180, 365, 730, 1095).forEach { days ->
                        FilterChip(selected = period == days.toString(), onClick = { periodState.setTextAndPlaceCursorAtEnd(days.toString()) }, label = { Text(days.toString()) })
                    }
                }
                Text(stringResource(Res.string.vps_cycle_note), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    state = expiryState,
                    label = { Text(stringResource(Res.string.vps_expiry)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    onKeyboardAction = { hideKeyboard() },
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { TextButton(onClick = { pickDate = true }) { Text(stringResource(Res.string.vps_pick_date)) } },
                )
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
                        Switch(checked = automatic, onCheckedChange = { automatic = it })
                    }
                    if (automatic) {
                        Text(stringResource(Res.string.vps_rate, base, target))
                        if (loading) Text(stringResource(Res.string.vps_loading))
                        fx?.quote?.let { Text(VpsValueCalculator.decimal(it.rate, 6)) }
                        if (provenance.isNotEmpty()) Text(provenance, style = MaterialTheme.typography.bodySmall)
                        if (cacheNote.isNotEmpty()) Text(cacheNote, style = MaterialTheme.typography.bodySmall)
                        TextButton(
                            onClick = { rateViewModel.load(base, target, enabled = automatic, force = true) },
                            enabled = !loading,
                        ) { Text(stringResource(Res.string.vps_refresh)) }
                    } else {
                        CalculatorNumber(manualRateState, stringResource(Res.string.vps_rate, base, target))
                        Text(stringResource(Res.string.vps_manual_rate), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(referenceNote, style = MaterialTheme.typography.bodySmall)
                }
                if (value == null) {
                    Text(stringResource(Res.string.vps_input_hint), style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(resultText.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    premiumText?.let { Text(it) }
                    if (value.daysRemaining > value.countedDays) Text(stringResource(Res.string.vps_capped))
                    TextButton(onClick = {
                        val text = listOfNotNull(
                            title,
                            resultText,
                            premiumText,
                            provenance,
                            cacheNote.takeIf { automatic && !sameCurrency && it.isNotEmpty() },
                            formula,
                            referenceNote.takeIf { !sameCurrency },
                        ).joinToString("\n")
                        copy(title, text, copyLabel)
                    }) { Text(copyLabel) }
                }
                Text(formula, style = MaterialTheme.typography.bodySmall)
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
        keyboardOptions = KeyboardOptions(
            keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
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
            TextButton(onClick = { open = true }) { Text(selected) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                VpsValueCalculator.currencies.forEach { currency ->
                    DropdownMenuItem(text = { Text(currency) }, onClick = {
                        onSelect(currency)
                        open = false
                    })
                }
            }
        }
    }
}
