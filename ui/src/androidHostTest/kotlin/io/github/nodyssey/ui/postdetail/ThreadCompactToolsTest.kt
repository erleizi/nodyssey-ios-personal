package io.github.nodyssey.ui.postdetail

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.ui.composer.FloorReference
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.theme.LocalIosReadingCards
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp", sdk = [27])
class ThreadCompactToolsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun floor(index: Int, text: String, op: Boolean = false) = PostContent(
        commentId = 100L + index,
        floor = "#$index",
        authorName = if (op) "original poster" else "reader $index",
        authorUid = if (op) 1L else 2L,
        avatarUrl = null,
        isOriginalPoster = op,
        badges = emptyList(),
        createdAtText = null,
        createdAtTitle = null,
        categoryTitle = null,
        nodes = listOf(paragraph(text)),
    )

    private val body = floor(0, BODY, op = true)
    private var screen by mutableStateOf(
        PostDetailUiState(
            postId = 7,
            title = "Offer",
            body = body,
            comments = listOf(floor(1, OTHER), floor(2, AUTHOR, op = true)),
            commentPages = listOf(1, 1),
            tracked = false,
            commentBookmarksAvailable = true,
        ),
    )
    private var calculations = 0
    private var tracks = 0
    private var loads = 0
    private val replies = mutableListOf<FloorReference?>()
    private val imports = mutableListOf<String>()
    private var readFloor: String? = null

    private fun show(fontScale: Float = 1f) {
        compose.setContent {
            PlazaTheme(fontScale = fontScale) {
                CompositionLocalProvider(LocalIosReadingCards provides true) {
                    PostDetailScreen(
                        state = screen,
                        postUrl = "https://example.invalid/post-7-1",
                        onBack = {},
                        onOpenBrowser = {},
                        onImageClick = {},
                        onRetry = {},
                        onLoadMore = { loads++ },
                        onVerify = {},
                        onReply = replies::add,
                        onToggleTrack = { tracks++ },
                        onCalculateVps = { calculations++ },
                        onVpsSelection = imports::add,
                        onReadingPositionChange = { _, floor -> readFloor = floor },
                    )
                }
            }
        }
    }

    private fun inlineButton(label: String) = compose.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(hasScrollToIndexAction()))

    private fun popup(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isPopup()))

    private fun more() = compose.onNodeWithContentDescription("更多").performClick()

    @Test
    fun `reader encounters each inline action once after the original and before replies and can tap their separate targets`() {
        show()
        val sequence = listOf(BODY, CALCULATE, SELECT, WRITE, OP, "评论 · 2", OTHER)
        val list = compose.onNode(hasScrollToIndexAction(), useUnmergedTree = true).fetchSemanticsNode()

        // Walk the list's ordered children, not the order of a global matcher result (which also
        // searches popup roots). This catches both duplicate entries and actions on the first reply.
        fun labels(node: SemanticsNode): List<String> =
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.children.flatMap(::labels)
        assertEquals(sequence, compose.runOnIdle { labels(list).filter { it in sequence } })
        // Press outside the painted pill near the top of its button, not a direct OnClick call.
        inlineButton(CALCULATE).performTouchInput { click(Offset(centerX, 1f)) }
        inlineButton(WRITE).performTouchInput { click(Offset(centerX, 1f)) }
        compose.runOnIdle {
            assertEquals(1, calculations)
            assertEquals(listOf<FloorReference?>(null), replies)
            assertEquals(emptyList<String>(), imports)
        }
        compose.onNodeWithText(OLD_OP).assertDoesNotExist()
        more()
        for (label in listOf(CALCULATE, SELECT, WRITE, OP, OLD_CALCULATE, OLD_SELECT, OLD_OP)) popup(label).assertDoesNotExist()
        for (label in listOf("刷新", "复制链接", "分享", "评论收藏")) popup(label).assertExists()
        popup("追踪新回复").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, tracks) }
    }

    @Config(qualifiers = "w300dp-h960dp")
    @Test
    fun `narrow large type filter does not fetch or renumber and the wrapped floor actions stay independent`() {
        screen = screen.copy(hasNextPage = true, totalPages = 5)
        show(fontScale = 1.5f)
        val before = compose.runOnIdle { loads }
        inlineButton(OP).performTouchInput { click() }
        compose.onNodeWithText(OTHER).assertDoesNotExist()
        compose.onNodeWithText(AUTHOR).assertIsDisplayed()
        inlineButton("回复").performScrollTo().performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(before, loads)
            assertEquals(FloorReference(2, "original poster", AUTHOR), replies.single())
        }
        inlineButton(ALL).performTouchInput { click() }
        compose.onNodeWithText(OTHER).assertIsDisplayed()
    }

    @Test
    fun `hidden and missing originals keep calculator fallback but neither exposes an import path`() {
        screen = screen.copy(body = body.copy(isBlocked = true))
        show()
        compose.onNodeWithText(BODY).assertDoesNotExist()
        inlineButton(SELECT).assertDoesNotExist()
        more()
        popup(OLD_SELECT).assertDoesNotExist()
        popup(OLD_OP).assertExists()
        popup(OLD_CALCULATE).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, calculations) }
        // Only an explicit reveal restores the body tool, not opening the overflow or calculator.
        compose.onNodeWithText("显示").performTouchInput { click() }
        inlineButton(SELECT).assertIsDisplayed()
        compose.runOnIdle { screen = screen.copy(body = null) }
        inlineButton(SELECT).assertDoesNotExist()
        more()
        popup(OLD_SELECT).assertDoesNotExist()
        popup(OLD_CALCULATE).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(2, calculations)
            assertEquals(emptyList<String>(), imports)
        }
    }

    @Test
    fun `tools come after lazy slices and a pending jump still lands on the requested visible floor`() {
        val comments = (1..32).map { floor(it, "reply $it " + "reading ".repeat(20)) }
        screen = screen.copy(
            body = body.copy(nodes = List(95) { paragraph("section $it " + "reading ".repeat(12)) }),
            comments = comments,
            commentPages = List(comments.size) { 1 },
        )
        show()
        inlineButton(CALCULATE).assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("comments-header")
        inlineButton(CALCULATE).performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, calculations)
            screen = screen.copy(pendingScroll = PendingScroll(page = 1, floor = "#7"))
        }
        // A newly inserted lazy item with unchanged index arithmetic could *report* #7 but show #6.
        compose.onNodeWithText("#6").assertIsNotDisplayed()
        compose.onNodeWithText("#7").assertIsDisplayed()
        compose.runOnIdle { assertEquals("#7", readFloor) }
        compose.onNodeWithContentDescription("回复").performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf<FloorReference?>(null), replies) }
    }

    private companion object {
        const val BODY = "Original offer"
        const val OTHER = "From another reader"
        const val AUTHOR = "An update from the original poster"
        const val CALCULATE = "VPS计算器"
        const val SELECT = "选文带入"
        const val WRITE = "写回复"
        const val OP = "只看楼主"
        const val ALL = "全部回复"
        const val OLD_CALCULATE = "VPS 剩余价值计算"
        const val OLD_SELECT = "选取原文带入"
        const val OLD_OP = "只看楼主（已加载）"

        fun paragraph(text: String) = RichNode.Paragraph(listOf(InlineNode.Text(text)))
    }
}
