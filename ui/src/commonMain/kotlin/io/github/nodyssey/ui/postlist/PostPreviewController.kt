package io.github.nodyssey.ui.postlist

import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.data.PostRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Preview owns neither a feed nor its scroll state, and never marks a thread read. */
internal class PostPreviewController(
    private val repository: PostRepository,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow<PostPreviewUiState?>(null)
    val state: StateFlow<PostPreviewUiState?> = mutableState.asStateFlow()
    private var request: Job? = null
    private var generation = 0L

    /** The only read/fetch entry point; constructing or drawing a feed does no preview work. */
    fun show(post: FeedPost) {
        request?.cancel()
        val token = ++generation
        mutableState.value = PostPreviewUiState(post = post, isLoading = true)
        request = scope.launch {
            try {
                val cached = repository.thread(post.summary.postId).first()?.body
                val body = if (cached != null) {
                    cached
                } else {
                    repository.refreshThread(post.summary.postId, page = 1)
                    repository.thread(post.summary.postId).first()?.body
                }
                if (token == generation) {
                    mutableState.value = PostPreviewUiState(
                        post = post,
                        text = body?.takeUnless { it.isBlocked }?.let { openingPreviewText(it.nodes) }?.takeIf { it.isNotBlank() },
                        fromCache = cached != null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token == generation) mutableState.value = PostPreviewUiState(post = post, failed = true)
            }
        }
    }

    fun dismiss() {
        ++generation
        request?.cancel()
        request = null
        mutableState.value = null
    }

    fun retry() {
        mutableState.value?.post?.let(::show)
    }

    fun openFull(onOpen: (FeedPost) -> Unit) {
        val post = mutableState.value?.post ?: return
        dismiss()
        onOpen(post)
    }
}

internal data class PostPreviewUiState(
    val post: FeedPost,
    val isLoading: Boolean = false,
    val text: String? = null,
    val fromCache: Boolean = false,
    val failed: Boolean = false,
)
