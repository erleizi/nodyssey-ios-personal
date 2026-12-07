package io.github.nodyssey.ui.postdetail

import io.github.nodyssey.data.CommentBookmark
import io.github.nodyssey.model.PostContent
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadReadingFeaturesTest {
    private fun comment(id: Long, floor: Int, op: Boolean = false, uid: Long? = null, name: String = "member") =
        PostContent(
            commentId = id,
            floor = "#$floor",
            authorName = name,
            authorUid = uid,
            avatarUrl = null,
            isOriginalPoster = op,
            badges = emptyList(),
            createdAtText = null,
            createdAtTitle = null,
            categoryTitle = null,
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text("reply $floor")))),
        )

    @Test
    fun `OP filter uses server markers without page one and never infers identity from names`() {
        val state = PostDetailUiState(
            firstLoadedPage = 13,
            lastLoadedPage = 14,
            comments = listOf(comment(1, 121, name = "same"), comment(2, 127, op = true, name = "same"), comment(3, 132, name = "same")),
            commentPages = listOf(13, 13, 14),
        )
        assertEquals(listOf(1), state.originalPosterCommentIndices())
        val filtered = ThreadItemLayout(bodyGroupCount = 7, commentIndices = state.originalPosterCommentIndices())
        val source = filtered.commentIndex(filtered.commentStartIndex)
        assertEquals("#127", state.comments[source].floor)
        assertEquals(13, state.commentPages[source])
        assertEquals(-1, filtered.listIndex(0))
        assertEquals(filtered.commentStartIndex, filtered.lastItemIndex(state.comments.size))
    }

    @Test
    fun `OP uid can identify unmarked replies but a missing uid does not match another missing uid`() {
        val replies = listOf(comment(1, 1, uid = null), comment(2, 2, uid = 88), comment(3, 3, uid = 99))
        assertEquals(listOf(1), PostDetailUiState(body = comment(0, 0, uid = 88), comments = replies).originalPosterCommentIndices())
        assertEquals(emptyList<Int>(), PostDetailUiState(body = comment(0, 0), comments = replies).originalPosterCommentIndices())
    }

    @Test
    fun `filter restoration follows id through prepending and body grouping instead of stale row index`() {
        val state = PostDetailUiState(comments = (121..130).map { comment(it.toLong(), it, op = it == 128) })
        val original = ThreadItemLayout(bodyGroupCount = 5)
        val anchor = state.readingAnchor(original, original.listIndex(6), 37)
        val filtered = ThreadItemLayout(bodyGroupCount = 5, commentIndices = listOf(7))
        assertEquals(filtered.listIndex(7) to 0, anchor.resolve(state.comments, filtered))

        val prepended = (111..120).map { comment(it.toLong(), it) } + state.comments
        val regrouped = ThreadItemLayout(bodyGroupCount = 11)
        assertEquals(regrouped.listIndex(16) to 37, anchor.resolve(prepended, regrouped))
    }

    @Test
    fun `an empty filtered page restores to its header rather than an out of range floor`() {
        val comments = (1..10).map { comment(it.toLong(), it) }
        val anchor = ThreadReadingAnchor(7, "#7", 6, 12, 90)
        val layout = ThreadItemLayout(bodyGroupCount = 8, commentIndices = emptyList())
        assertEquals(layout.commentStartIndex - 1 to 0, anchor.resolve(comments, layout))
        assertEquals(layout.commentStartIndex - 1, layout.lastItemIndex(comments.size))
    }

    @Test
    fun `bookmark navigation prefers server id and never selects the replacement at a stale floor`() {
        val moved = comment(103, 8)
        val replacement = comment(104, 3)
        val state = PostDetailUiState(comments = listOf(replacement, moved))
        assertEquals(moved, state.pendingTarget(PendingScroll(page = 1, floor = "#3", commentId = 103)))
        assertNull(state.copy(comments = listOf(replacement)).pendingTarget(PendingScroll(page = 1, floor = "#3", commentId = 103)))
        assertEquals(replacement, state.pendingTarget(PendingScroll(page = 1, floor = "3")))
        val bookmark = CommentBookmark(42, 3, 103, 1, "thread", "author", "excerpt", 0)
        assertTrue(bookmark.matches(42, moved))
        assertFalse(bookmark.matches(42, replacement))
        assertFalse(bookmark.matches(43, moved))
    }

    @Test
    fun `collapse bounds rendering but leaves nested code list table and ending available to copy`() {
        val nodes = listOf(
            RichNode.CodeBlock((1..30).joinToString("\n") { "line $it" }, "text"),
            RichNode.ListBlock(false, listOf(listOf(RichNode.Paragraph(listOf(InlineNode.Text("list item")))))),
            RichNode.Table(legacyRows = listOf(listOf("table cell"))),
            RichNode.Quote(listOf(RichNode.Paragraph(listOf(InlineNode.Text("ending"))))),
        )
        val plan = replyCollapsePlan(nodes)
        assertTrue(plan.isLong)
        val full = nodes.copyableText()
        assertTrue(full.contains("line 30"))
        assertTrue(full.contains("- list item"))
        assertTrue(full.contains("table cell"))
        assertTrue(full.endsWith("> ending"))
        assertFalse(replyCollapsePlan(listOf(RichNode.Paragraph(listOf(InlineNode.Text("short reply"))))).isLong)
    }

    @Test
    fun `long single paragraph preview cannot truncate the data used for quoting or copy`() {
        val text = "x".repeat(1500) + "ORIGINAL_END"
        val nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text(text))))
        val plan = replyCollapsePlan(nodes)
        assertTrue(plan.isLong)
        assertFalse(plan.preview.contains("ORIGINAL_END"))
        assertEquals(text, nodes.copyableText())
    }
}
