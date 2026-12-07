package io.github.nodyssey.ui.postlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.feed_preview_cached
import io.github.nodyssey.ui.resources.feed_preview_close
import io.github.nodyssey.ui.resources.feed_preview_empty
import io.github.nodyssey.ui.resources.feed_preview_failed
import io.github.nodyssey.ui.resources.feed_preview_footer
import io.github.nodyssey.ui.resources.feed_preview_open
import io.github.nodyssey.ui.resources.feed_preview_retry
import io.github.nodyssey.ui.resources.feed_preview_title
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource

/**
 * A bounded opening-post excerpt over the still-mounted feed. PlazaSheet uses Material's motion
 * scheme, which the app snaps when reduced motion is enabled. No thread screen or WebView is built.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostPreviewSheet(
    state: PostPreviewUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenFull: () -> Unit,
) {
    PlazaSheet(
        onDismiss = onDismiss,
        title = stringResource(Res.string.feed_preview_title),
        action = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("post-preview-close")) {
                Text(stringResource(Res.string.feed_preview_close))
            }
        },
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(state.post.summary.title, style = MaterialTheme.typography.titleMedium)
            when {
                state.isLoading -> CircularProgressIndicator()

                state.failed -> {
                    Text(stringResource(Res.string.feed_preview_failed))
                    TextButton(onClick = onRetry) { Text(stringResource(Res.string.feed_preview_retry)) }
                }

                else -> {
                    if (state.fromCache) {
                        Text(
                            stringResource(Res.string.feed_preview_cached),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        state.text ?: stringResource(Res.string.feed_preview_empty),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            Text(
                stringResource(Res.string.feed_preview_footer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.sm), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onOpenFull, modifier = Modifier.testTag("post-preview-open")) {
                Text(stringResource(Res.string.feed_preview_open))
            }
        }
    }
}
