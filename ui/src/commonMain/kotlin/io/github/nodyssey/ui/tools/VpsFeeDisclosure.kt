package io.github.nodyssey.ui.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.tools.VpsTradeSettlement.BrokerFeeMode
import io.github.nodyssey.data.tools.VpsTradeSettlement.FeePayer
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.vps_broker_enabled
import io.github.nodyssey.ui.resources.vps_fee_add
import io.github.nodyssey.ui.resources.vps_fee_collapse
import io.github.nodyssey.ui.resources.vps_fee_edit
import io.github.nodyssey.ui.resources.vps_fee_review_inputs
import io.github.nodyssey.ui.resources.vps_payer_buyer
import io.github.nodyssey.ui.resources.vps_payer_seller
import io.github.nodyssey.ui.resources.vps_payer_split
import io.github.nodyssey.ui.resources.vps_push_fee
import org.jetbrains.compose.resources.stringResource

/** Only a disclosure: the panel owns fee state, and computes settlement independently of this section. */
@Composable
internal fun VpsFeeDisclosureHeader(
    expanded: Boolean,
    pushText: String,
    pushCurrency: String,
    pushPayer: FeePayer,
    brokerEnabled: Boolean,
    brokerMode: BrokerFeeMode,
    brokerText: String,
    brokerPayer: FeePayer,
    target: String,
    onToggle: () -> Unit,
) {
    val push = pushText.toDoubleOrNull()
    val broker = brokerText.toDoubleOrNull()
    val invalid = push == null || !push.isFinite() || push < 0.0 ||
        (brokerEnabled && (broker == null || !broker.isFinite() || broker < 0.0 || (brokerMode == BrokerFeeMode.PERCENT && broker > 100.0)))
    val pushLine = if (push != null && push.isFinite() && push > 0) {
        "${stringResource(Res.string.vps_push_fee)} $pushText $pushCurrency · ${feePayerLabel(pushPayer)}"
    } else {
        null
    }
    val brokerLine = if (brokerEnabled && broker != null && broker.isFinite() && broker >= 0) {
        val amount = if (brokerMode == BrokerFeeMode.PERCENT) "$brokerText%" else "$brokerText $target"
        "${stringResource(Res.string.vps_broker_enabled)} $amount · ${feePayerLabel(brokerPayer)}"
    } else {
        null
    }
    val detail = listOfNotNull(pushLine, brokerLine).joinToString("\n")
    val label = stringResource(
        when {
            expanded -> Res.string.vps_fee_collapse
            detail.isEmpty() && !invalid -> Res.string.vps_fee_add
            else -> Res.string.vps_fee_edit
        },
    )
    TextButton(onClick = onToggle, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("vps-fee-disclosure")) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (!expanded) {
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                if (invalid) Text(stringResource(Res.string.vps_fee_review_inputs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun feePayerLabel(payer: FeePayer): String = stringResource(
    when (payer) {
        FeePayer.BUYER -> Res.string.vps_payer_buyer
        FeePayer.SELLER -> Res.string.vps_payer_seller
        FeePayer.SPLIT -> Res.string.vps_payer_split
    },
)
