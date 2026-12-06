package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.ui.compare.ReportOriginFloor
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.post_full_selection
import io.github.nodyssey.ui.richtext.PostRichContent
import io.github.nodyssey.ui.sticker.ImageActionsFrom
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource

/** Explicit eager escape hatch: cross-group selection uses the original, single rich renderer. */
@Composable
internal fun FullPostSelectionDialog(
    body: PostContent,
    onDismiss: () -> Unit,
    onLinkClick: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onJumpToFloor: (String) -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // A dialog is another layout root. Do not inherit a registrar from a lazy slice below it.
        DisableSelection {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).systemBarsPadding()) {
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(Res.string.post_full_selection),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f).padding(Spacing.md),
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_close)) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Spacing.md)) {
                    ReportOriginFloor(body.floor) {
                        ImageActionsFrom(body.authorName, body.floor) {
                            PostRichContent(
                                nodes = body.nodes,
                                onLinkClick = onLinkClick,
                                onImageClick = onImageClick,
                                onQuoteRefClick = { onJumpToFloor(it.floor) },
                                textStyle = MaterialTheme.typography.bodyMedium,
                                voteContent = voteContent,
                                stardustContent = stardustContent,
                            )
                        }
                    }
                }
            }
        }
    }
}
