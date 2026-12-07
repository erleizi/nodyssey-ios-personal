package io.github.nodyssey.ui.postdetail

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.CommentBookmark
import io.github.nodyssey.model.PostContent

/** Stable across projections and prepend operations; floor is the fallback for id-less HTML. */
internal fun PostContent.readingKey(sourceIndex: Int = -1): String =
    commentId?.let { "comment:$it" } ?: floor?.takeIf { it.isNotBlank() }?.let { "floor:$it" } ?: "unidentified:$sourceIndex"

internal fun CommentBookmark.matches(postId: Long, content: PostContent): Boolean =
    this.postId == postId && if (commentId != null && content.commentId != null) {
        commentId == content.commentId
    } else {
        floor == NodeSeekSite.parseFloorNumber(content.floor)
    }

/** Server OP markers work even when page 1 has never been loaded. Never guess from display names. */
internal fun PostDetailUiState.originalPosterCommentIndices(): List<Int> =
    comments.indices.filter { index ->
        val comment = comments[index]
        comment.isOriginalPoster || (body?.authorUid?.takeIf { it > 0 }?.let { it == comment.authorUid } == true)
    }

/** Captured before changing a projection; stable server ids survive prepending pages and edits. */
internal data class ThreadReadingAnchor(
    val commentId: Long?,
    val floor: String?,
    val sourceIndex: Int,
    val listIndex: Int,
    val offset: Int,
) {
    fun resolve(comments: List<PostContent>, layout: ThreadItemLayout): Pair<Int, Int> {
        if (sourceIndex < 0) return listIndex.coerceAtMost(layout.commentStartIndex - 1) to offset
        val source = comments.indexOfFirst { comment ->
            if (commentId != null) comment.commentId == commentId else floor != null && comment.floor == floor
        }.takeIf { it >= 0 } ?: sourceIndex
        val exact = layout.listIndex(source)
        return if (exact >= 0 && source < comments.size) exact to offset else layout.nearestListIndex(source, comments.size) to 0
    }
}

internal fun PostDetailUiState.readingAnchor(layout: ThreadItemLayout, listIndex: Int, offset: Int): ThreadReadingAnchor {
    val source = layout.commentIndex(listIndex)
    val comment = comments.getOrNull(source)
    return ThreadReadingAnchor(comment?.commentId, comment?.floor, source, listIndex, offset)
}

/** Numeric matching also accepts a legacy anchor spelled without '#'. */
internal fun PostDetailUiState.loadedFloor(floor: String): PostContent? {
    val number = NodeSeekSite.parseFloorNumber(floor) ?: return null
    if (number == 0) return body
    return comments.firstOrNull { NodeSeekSite.parseFloorNumber(it.floor) == number }
}

internal fun PostDetailUiState.pendingTarget(target: PendingScroll): PostContent? =
    if (target.commentId != null) comments.firstOrNull { it.commentId == target.commentId } else target.floor?.let { loadedFloor(it) }

/** Only presentation is shortened; the PostContent sent to copy, quoting and editing is unchanged. */
internal data class ReplyCollapsePlan(val isLong: Boolean, val preview: String)

internal fun replyCollapsePlan(nodes: List<io.github.plaza.core.richtext.RichNode>): ReplyCollapsePlan {
    val text = nodes.copyableText()
    val long = text.length > 1200 || text.count { it == '\n' } >= 18 || nodes.size > 10 ||
        nodes.count { it is io.github.plaza.core.richtext.RichNode.BlockImage } >= 4
    return ReplyCollapsePlan(long, text.take(700))
}
