package io.github.nodyssey.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.tools.VpsSelectionParser.Candidates
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.vps_compact_cycle
import io.github.nodyssey.ui.resources.vps_compact_expiry
import io.github.nodyssey.ui.resources.vps_compact_price
import io.github.nodyssey.ui.resources.vps_compact_renewal
import io.github.nodyssey.ui.resources.vps_import_apply
import io.github.nodyssey.ui.resources.vps_import_clear_quote
import io.github.nodyssey.ui.resources.vps_import_current
import io.github.nodyssey.ui.resources.vps_import_date_locked
import io.github.nodyssey.ui.resources.vps_import_empty
import io.github.nodyssey.ui.resources.vps_import_fee_locked
import io.github.nodyssey.ui.resources.vps_import_intro
import io.github.nodyssey.ui.resources.vps_import_missing
import io.github.nodyssey.ui.resources.vps_import_period
import io.github.nodyssey.ui.resources.vps_import_title
import org.jetbrains.compose.resources.stringResource

/** Transient review. Neither displaying it nor selecting a row edits any form or starts a request. */
@Composable
internal fun VpsSelectionReviewDialog(
    candidates: Candidates,
    form: VpsCalculatorForm,
    onConfirm: (Set<VpsImportField>) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = candidates
    var checked by remember(c, form) { mutableStateOf(form.initiallySelected(c)) }
    fun toggle(field: VpsImportField) {
        checked = if (field in checked) checked - field else checked + field
    }
    val none = c.renewal == null && c.cycleDays == null && c.expiry == null && c.asking == null
    val effective = checked.filterTo(mutableSetOf()) { form.block(it, c) == null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.vps_import_title)) },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(if (none) Res.string.vps_import_empty else Res.string.vps_import_intro), style = MaterialTheme.typography.bodyMedium)
                VpsImportField.entries.forEach { field ->
                    val (label, proposed, current) = when (field) {
                        VpsImportField.RENEWAL -> Triple(stringResource(Res.string.vps_compact_renewal), c.renewal?.let { "${it.amount} ${it.currency}" }, form.price.text.takeIf { it.isNotBlank() }?.let { "$it ${form.base.value}" })
                        VpsImportField.PERIOD -> Triple(stringResource(Res.string.vps_import_period), c.cycleDays?.let { stringResource(Res.string.vps_compact_cycle, it.toString()) }, form.period.text.takeIf { it.isNotBlank() }?.let { stringResource(Res.string.vps_compact_cycle, it.toString()) })
                        VpsImportField.EXPIRY -> Triple(stringResource(Res.string.vps_compact_expiry), c.expiry?.toString(), form.expiry.text.toString().ifBlank { null })
                        VpsImportField.ASKING -> Triple(stringResource(Res.string.vps_compact_price), c.asking?.let { "${it.amount} ${it.currency}" }, form.asking.text.takeIf { it.isNotBlank() }?.let { "$it ${form.target.value}" })
                    }
                    val reason = form.block(field, c)
                    val enabled = proposed != null && reason == null
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("vps-import-${field.name.lowercase()}")
                            .toggleable(value = field in effective, role = Role.Checkbox, enabled = enabled, onValueChange = { toggle(field) }).padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(checked = field in effective, onCheckedChange = null, enabled = enabled)
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                            Text(proposed ?: stringResource(Res.string.vps_import_missing), style = MaterialTheme.typography.bodyLarge)
                            if (current != null && (current != proposed || reason != null)) {
                                Text(stringResource(Res.string.vps_import_current, current), style = MaterialTheme.typography.bodySmall)
                            }
                            if (proposed != null && reason != null) {
                                Text(stringResource(if (reason == VpsImportBlock.ENTERED_EXPIRY) Res.string.vps_import_date_locked else Res.string.vps_import_fee_locked), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (form.manualRate.text.isNotBlank() && form.changesPair(c, effective)) {
                    Text(stringResource(Res.string.vps_import_clear_quote), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(modifier = Modifier.testTag("vps-import-confirm"), enabled = effective.isNotEmpty(), onClick = { onConfirm(effective) }) {
                Text(stringResource(Res.string.vps_import_apply))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
