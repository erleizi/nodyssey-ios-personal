package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.thread_compact_all_replies
import io.github.nodyssey.ui.resources.thread_compact_calculate
import io.github.nodyssey.ui.resources.thread_compact_op_only
import io.github.nodyssey.ui.resources.thread_compact_reply
import io.github.nodyssey.ui.resources.thread_compact_select
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Sizes
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.cardBorderStroke
import org.jetbrains.compose.resources.stringResource

/** Prefer two intact pairs. Even a pair can wrap when its natural width exceeds a whole line. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThreadCompactTools(
    onCalculateVps: (() -> Unit)?,
    onSelectOriginal: (() -> Unit)?,
    onReply: () -> Unit,
    onlyOriginalPoster: Boolean,
    onToggleOriginalPoster: () -> Unit,
) {
    val gap = Arrangement.spacedBy(Spacing.xs)
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xs),
        horizontalArrangement = gap,
        verticalArrangement = gap,
    ) {
        if (onCalculateVps != null || onSelectOriginal != null) {
            FlowRow(horizontalArrangement = gap, verticalArrangement = gap) {
                onCalculateVps?.let { CompactTool(stringResource(Res.string.thread_compact_calculate), it) }
                onSelectOriginal?.let { CompactTool(stringResource(Res.string.thread_compact_select), it) }
            }
        }
        FlowRow(horizontalArrangement = gap, verticalArrangement = gap) {
            CompactTool(stringResource(Res.string.thread_compact_reply), onReply)
            CompactTool(
                stringResource(if (onlyOriginalPoster) Res.string.thread_compact_all_replies else Res.string.thread_compact_op_only),
                onToggleOriginalPoster,
                active = onlyOriginalPoster,
            )
        }
    }
}

@Composable
private fun CompactTool(label: String, onClick: () -> Unit, active: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    // The button owns an actual, unshared 48dp layout slot, not just an expanded hit slop.
    // Paint the smaller pill inside it: a fixed height on the button would clip large type.
    TextButton(
        onClick = onClick,
        modifier = Modifier.sizeIn(minWidth = Sizes.minTouchTarget, minHeight = Sizes.minTouchTarget),
        contentPadding = PaddingValues(0.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = if (active) scheme.primaryContainer else layers.card,
            contentColor = if (active) scheme.onPrimaryContainer else scheme.onSurface,
            border = layers.cardBorderStroke,
        ) {
            Box(
                Modifier.heightIn(min = 35.dp).padding(horizontal = Spacing.sm, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
