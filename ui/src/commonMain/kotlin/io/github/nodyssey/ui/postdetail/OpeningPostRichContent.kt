package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import io.github.nodyssey.ui.richtext.PostRichContent
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.richtext.RichSelectionAction
import io.github.plaza.designsys.richtext.RichSelectionContainer

/** Only the opening body gets the optional action. Replies, the author's signature and previews don't. */
@Composable
internal fun OpeningPostRichContent(
    nodes: List<RichNode>,
    onLinkClick: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    textStyle: TextStyle,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
    action: RichSelectionAction?,
    precedingNode: RichNode? = null,
    // Foundation's rememberSelectionState saves selectedTexts. These are transient post excerpts.
    selection: SelectionState = remember(nodes) { SelectionState() },
) {
    RichSelectionContainer(state = selection, action = action) {
        PostRichContent(
            nodes = nodes,
            onLinkClick = onLinkClick,
            onImageClick = onImageClick,
            onQuoteRefClick = onQuoteRefClick,
            textStyle = textStyle,
            voteContent = voteContent,
            stardustContent = stardustContent,
            precedingNode = precedingNode,
            // One registrar owns these text nodes, whether this is one short post, a slice or the dialog.
            selectable = false,
        )
    }
}
