package io.github.nodyssey.ui.postdetail

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.ui.composer.FloorReference
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Branches with a consequence: no implicit page fetch, preserved quote payload, target expansion. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class ThreadReadingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun comment(id: Long, floor: Int, text: String, op: Boolean = false) =
        PostContent(
            commentId = id,
            floor = "#$floor",
            authorName = "member$id",
            authorUid = id,
            avatarUrl = null,
            isOriginalPoster = op,
            badges = emptyList(),
            createdAtText = null,
            createdAtTitle = null,
            categoryTitle = null,
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text(text)))),
        )

    private fun render(
        state: PostDetailUiState,
        onLoadMore: () -> Unit = {},
        onJumpToFloor: (String) -> Unit = {},
        onQuote: (FloorReference) -> Unit = {},
    ) {
        composeRule.setContent {
            PlazaTheme {
                PostDetailScreen(
                    state = state,
                    postUrl = "https://www.nodeseek.com/post-42-1",
                    onBack = {},
                    onOpenBrowser = {},
                    onImageClick = {},
                    onRetry = {},
                    onLoadMore = onLoadMore,
                    onJumpToFloor = onJumpToFloor,
                    onQuote = onQuote,
                    onVerify = {},
                )
            }
        }
    }

    @Test
    fun `narrow OP filter does not auto load pages just to fill the viewport`() {
        var requests = 0
        render(
            PostDetailUiState(
                postId = 42,
                comments = listOf(comment(1, 121, "other reply"), comment(2, 127, "OP reply", op = true)),
                commentPages = listOf(13, 13),
                firstLoadedPage = 13,
                lastLoadedPage = 13,
                totalPages = 40,
                hasNextPage = true,
            ),
            onLoadMore = { requests++ },
        )
        composeRule.waitForIdle()
        val before = requests
        composeRule.onNodeWithText("只看楼主（已加载）").performClick()
        composeRule.waitForIdle()
        assertEquals(before, requests)
        composeRule.onNodeWithText("other reply").assertDoesNotExist()
        composeRule.onNodeWithText("#127").assertExists()
        composeRule.onNodeWithText("显示全部已加载回复").performClick()
        composeRule.onNodeWithText("other reply").assertExists()
    }

    @Test
    fun `collapsed reply quotes the complete original including its code ending`() {
        val ending = "CODE_END"
        val nodes = listOf(
            RichNode.Paragraph(listOf(InlineNode.Text("x".repeat(1500)))),
            RichNode.CodeBlock("the original code $ending", "text"),
        )
        var quoted: FloorReference? = null
        render(
            PostDetailUiState(postId = 42, isSignedIn = true, comments = listOf(comment(1, 1, "").copy(nodes = nodes)), commentPages = listOf(1)),
            onQuote = { quoted = it },
        )
        composeRule.onNodeWithText("展开完整回复").assertExists()
        // This checks the quote payload, not whether a tall reply's header is inside the touch viewport.
        composeRule.onNodeWithContentDescription("楼层操作").performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.onNodeWithText("引用这一楼").performScrollTo().performClick()
        composeRule.runOnIdle {
            assertTrue(checkNotNull(quoted).excerpt.endsWith(ending))
            assertTrue(checkNotNull(quoted).excerpt.contains("x".repeat(1500)))
        }
    }

    @Test
    fun `deep linked long reply is expanded before its pending scroll is consumed`() {
        val original = "x".repeat(1500) + "ORIGINAL_END"
        render(
            PostDetailUiState(
                postId = 42,
                comments = listOf(comment(1, 1, original)),
                commentPages = listOf(1),
                pendingScroll = PendingScroll(1, "#1"),
            ),
        )
        composeRule.onNodeWithText(original, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("展开完整回复").assertDoesNotExist()
    }

    @Test
    fun `unloaded quote opens context without request and only explicit jump navigates`() {
        var requested: String? = null
        val ref = InlineNode.QuoteRef("remote", "#127", "/post-42-13#127")
        render(
            PostDetailUiState(
                postId = 42,
                comments = listOf(comment(1, 1, "").copy(nodes = listOf(RichNode.Paragraph(listOf(ref))))),
                commentPages = listOf(1),
                totalPages = 20,
            ),
            onJumpToFloor = { requested = it },
        )
        // RichContent pads quote chips with NBSP and joins graphemes to keep them on one line.
        val quoteLabel = "\u00A0\u00A0" + "@remote\u00A0#127".toList().joinToString("\u2060") + "\u00A0\u00A0"
        composeRule.onNodeWithText(quoteLabel, useUnmergedTree = true).performTouchInput { click() }
        composeRule.onNodeWithText("跳转到原楼层").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(null, requested) }
        composeRule.onNodeWithText("跳转到原楼层").performClick()
        composeRule.runOnIdle { assertEquals("#127", requested) }
    }
}
