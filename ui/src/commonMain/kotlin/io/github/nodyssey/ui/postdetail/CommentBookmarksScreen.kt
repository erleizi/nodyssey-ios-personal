package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.data.CommentBookmark
import io.github.nodyssey.data.CommentBookmarkStore
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_back
import io.github.nodyssey.ui.resources.thread_comment_bookmark_failed
import io.github.nodyssey.ui.resources.thread_comment_bookmark_open
import io.github.nodyssey.ui.resources.thread_comment_bookmark_open_named
import io.github.nodyssey.ui.resources.thread_comment_bookmark_remove
import io.github.nodyssey.ui.resources.thread_comment_bookmark_remove_named
import io.github.nodyssey.ui.resources.thread_comment_bookmarks
import io.github.nodyssey.ui.resources.thread_comment_bookmarks_empty
import io.github.nodyssey.ui.resources.thread_comment_bookmarks_local
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource

/** Standalone entry for Profile/Collections. [onOpenComment] should open postId + floor + page. */
@Composable
fun CommentBookmarksRoute(
    store: CommentBookmarkStore,
    onBack: () -> Unit,
    onOpenComment: (CommentBookmark) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<CommentBookmarksViewModel>(
        factory = remember(store) { CommentBookmarksViewModel.factory(store) },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CommentBookmarksScreen(
        bookmarks = state.bookmarks,
        onBack = onBack,
        onOpenComment = onOpenComment,
        onRemove = viewModel::remove,
        pending = state.pending,
        failed = state.failed,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentBookmarksScreen(
    bookmarks: List<CommentBookmark>,
    onBack: () -> Unit,
    onOpenComment: (CommentBookmark) -> Unit,
    onRemove: (CommentBookmark) -> Unit,
    modifier: Modifier = Modifier,
    pending: Boolean = false,
    failed: Boolean = false,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.thread_comment_bookmarks)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        CommentBookmarksContent(
            bookmarks = bookmarks,
            onOpenComment = onOpenComment,
            onRemove = onRemove,
            pending = pending,
            failed = failed,
            modifier = Modifier.padding(padding).fillMaxSize(),
        )
    }
}

@Composable
internal fun CommentBookmarksContent(
    bookmarks: List<CommentBookmark>,
    onOpenComment: (CommentBookmark) -> Unit,
    onRemove: (CommentBookmark) -> Unit,
    modifier: Modifier = Modifier,
    pending: Boolean = false,
    failed: Boolean = false,
) {
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        item(key = "notice") {
            Text(
                stringResource(Res.string.thread_comment_bookmarks_local),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = Spacing.md),
            )
        }
        if (failed) {
            item(key = "failure") {
                Text(
                    stringResource(Res.string.thread_comment_bookmark_failed),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = Spacing.md),
                )
            }
        }
        if (bookmarks.isEmpty()) {
            item(key = "empty") {
                Text(stringResource(Res.string.thread_comment_bookmarks_empty), Modifier.padding(Spacing.md))
            }
        }
        items(bookmarks, key = { it.key }) { bookmark ->
            LayerCard(modifier = Modifier.padding(horizontal = Spacing.md).fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(bookmark.threadTitle, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${bookmark.authorName} · #${bookmark.floor}", style = MaterialTheme.typography.labelMedium)
                    if (bookmark.excerpt.isNotBlank()) {
                        Text(bookmark.excerpt, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        val openDescription = stringResource(Res.string.thread_comment_bookmark_open_named, bookmark.authorName, bookmark.floor, bookmark.threadTitle)
                        TextButton(
                            onClick = { onOpenComment(bookmark) },
                            modifier = Modifier.semantics { contentDescription = openDescription },
                        ) {
                            Text(stringResource(Res.string.thread_comment_bookmark_open))
                        }
                        val removeDescription = stringResource(Res.string.thread_comment_bookmark_remove_named, bookmark.authorName, bookmark.floor)
                        TextButton(
                            onClick = { onRemove(bookmark) },
                            enabled = !pending,
                            modifier = Modifier.semantics { contentDescription = removeDescription },
                        ) {
                            Text(stringResource(Res.string.thread_comment_bookmark_remove))
                        }
                    }
                }
            }
        }
    }
}
