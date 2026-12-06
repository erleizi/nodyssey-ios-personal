package io.github.nodyssey.ui.postdetail

/** Mirrors ThreadList: permanent opening header, optional body slices/footer, comments header. */
internal data class ThreadItemLayout(val bodyGroupCount: Int = 0) {
    init {
        require(bodyGroupCount >= 0)
    }

    val commentStartIndex: Int = 2 + if (bodyGroupCount > 0) bodyGroupCount + 1 else 0

    fun commentIndex(listIndex: Int): Int = listIndex - commentStartIndex

    fun listIndex(commentIndex: Int): Int = commentStartIndex + commentIndex

    fun lastItemIndex(commentCount: Int): Int = (commentStartIndex + commentCount - 1).coerceAtLeast(0)
}
