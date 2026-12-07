package io.github.nodyssey.ui.postdetail

/**
 * Mirrors ThreadList: permanent opening header, optional body slices/footer, comments header.
 * [commentIndices] maps visible comment slots back to ORIGINAL loaded indices. Null is unfiltered.
 * Never use a filtered row index to address commentPages, edit targets or reading positions.
 */
internal data class ThreadItemLayout(
    val bodyGroupCount: Int = 0,
    val commentIndices: List<Int>? = null,
) {
    init {
        require(bodyGroupCount >= 0)
        require(commentIndices == null || (commentIndices.zipWithNext().all { (a, b) -> a < b } && commentIndices.all { it >= 0 }))
    }

    val commentStartIndex: Int = 2 + if (bodyGroupCount > 0) bodyGroupCount + 1 else 0

    fun commentIndex(listIndex: Int): Int {
        val visibleIndex = listIndex - commentStartIndex
        return if (commentIndices == null) visibleIndex else commentIndices.getOrNull(visibleIndex) ?: -1
    }

    /** -1 means the source comment is hidden by the current filter. */
    fun listIndex(commentIndex: Int): Int {
        val visibleIndex = commentIndices?.indexOf(commentIndex) ?: commentIndex
        return if (visibleIndex < 0) -1 else commentStartIndex + visibleIndex
    }

    fun lastItemIndex(commentCount: Int): Int =
        (commentStartIndex + (commentIndices?.size ?: commentCount) - 1).coerceAtLeast(0)

    /** The next visible floor, or the last one, without requesting any missing pages. */
    fun nearestListIndex(sourceIndex: Int, commentCount: Int): Int {
        val source = commentIndices?.firstOrNull { it >= sourceIndex }
            ?: commentIndices?.lastOrNull()
            ?: if (commentIndices == null && commentCount > 0) sourceIndex.coerceIn(0, commentCount - 1) else null
        return source?.let(::listIndex) ?: (commentStartIndex - 1)
    }
}
