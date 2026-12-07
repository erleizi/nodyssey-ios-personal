package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.post_comment_blocked
import io.github.nodyssey.ui.resources.post_comment_blocked_show
import io.github.nodyssey.ui.resources.thread_context_close
import io.github.nodyssey.ui.resources.thread_quote_context
import io.github.nodyssey.ui.resources.thread_quote_jump
import io.github.nodyssey.ui.resources.thread_quote_loaded_only
import io.github.nodyssey.ui.resources.thread_quote_unavailable
import io.github.nodyssey.ui.richtext.PostRichContent
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource

/** No repository/fetch callback by design. Only the explicit jump can request an unloaded page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuoteContextSheet(
    floor: String,
    content: PostContent?,
    showBlockedContent: Boolean,
    onDismiss: () -> Unit,
    onJump: () -> Unit,
    onQuoteContext: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onImageClick: (String) -> Unit,
) {
    var revealed by remember(floor, content?.commentId) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(floor) { scroll.scrollTo(0) }
    PlazaSheet(
        onDismiss = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 600.dp).padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(stringResource(Res.string.thread_quote_context, floor), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(Res.string.thread_quote_loaded_only), style = MaterialTheme.typography.bodySmall)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                when {
                    content == null -> Text(stringResource(Res.string.thread_quote_unavailable))

                    content.isBlocked && !showBlockedContent && !revealed -> {
                        Text(stringResource(Res.string.post_comment_blocked))
                        TextButton(onClick = { revealed = true }) { Text(stringResource(Res.string.post_comment_blocked_show)) }
                    }

                    else -> {
                        Text("${content.authorName} · ${content.floor.orEmpty()}", style = MaterialTheme.typography.labelLarge)
                        // No vote/network slots in this cache-only overlay. The original floor retains
                        // all its normal interactive content and actions through the jump below.
                        PostRichContent(
                            nodes = content.nodes,
                            onLinkClick = onLinkClick,
                            onImageClick = onImageClick,
                            onQuoteRefClick = { onQuoteContext(it.floor) },
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextButton(onClick = onJump) { Text(stringResource(Res.string.thread_quote_jump)) }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.thread_context_close)) }
            }
        }
    }
}
