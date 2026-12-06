package io.github.nodyssey.ui.postdetail

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import io.github.nodyssey.model.PostContent
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class LongPostReadingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val body = PostContent(
        commentId = 42,
        floor = "#0",
        authorName = "author",
        authorUid = 1,
        avatarUrl = null,
        isOriginalPoster = true,
        badges = emptyList(),
        createdAtText = null,
        createdAtTitle = null,
        categoryTitle = null,
        nodes = List(95) { RichNode.Paragraph(listOf(InlineNode.Text("block $it " + "reading ".repeat(12)))) } +
            RichNode.VotePlaceholder(7),
    )

    @Composable
    private fun Screen(
        state: PostDetailUiState = PostDetailUiState(title = "long thread", body = body),
        onReadingPositionChange: (Int, String?) -> Unit = { _, _ -> },
    ) {
        PlazaTheme {
            PostDetailScreen(
                state = state,
                postUrl = "https://www.nodeseek.com/post-1-1",
                onBack = {},
                onOpenBrowser = {},
                onImageClick = {},
                onRetry = {},
                onLoadMore = {},
                onVerify = {},
                onReadingPositionChange = onReadingPositionChange,
                voteContent = { Text("live poll $it") },
            )
        }
    }

    @Test
    fun `an offscreen last block is not eagerly composed but remains reachable`() {
        composeRule.setContent { Screen() }
        // The former single Column composed this vote even with the opening header onscreen.
        composeRule.onNodeWithText("live poll 7").assertDoesNotExist()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(12)
        composeRule.onNodeWithText("live poll 7").assertExists()
    }

    @Test
    fun `complete selection explicitly composes every block and closes without moving the list`() {
        composeRule.setContent { Screen() }
        composeRule.onNodeWithText("完整选择（跨段复制）").performClick()
        composeRule.onNodeWithText("live poll 7").assertExists()
        composeRule.onNodeWithText("关闭").performClick()
        composeRule.onNodeWithText("live poll 7").assertDoesNotExist()
        composeRule.onNodeWithText("long thread").assertIsDisplayed()
    }

    @Test
    fun `pending floor scroll and read marker include every main body group`() {
        val comments = (1..30).map { floor ->
            body.copy(
                commentId = 100L + floor,
                floor = "#$floor",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text("reply $floor " + "reading ".repeat(20))))),
            )
        }
        val state = PostDetailUiState(
            title = "long thread",
            body = body,
            comments = comments,
            commentPages = List(comments.size) { 1 },
            pendingScroll = PendingScroll(page = 1, floor = "#7"),
        )
        var recordedFloor: String? = null
        composeRule.setContent { Screen(state) { _, floor -> recordedFloor = floor } }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("reply 7 ", substring = true).assertIsDisplayed()
        composeRule.runOnIdle { org.junit.Assert.assertEquals("#7", recordedFloor) }
    }

    @Test
    fun `a bodyless notification restores to its exact floor not the previous one`() {
        val comments = (121..150).map { floor ->
            body.copy(
                commentId = 100L + floor,
                floor = "#$floor",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text("reply $floor " + "reading ".repeat(20))))),
            )
        }
        val state = PostDetailUiState(
            title = "notification thread",
            body = null,
            comments = comments,
            commentPages = List(comments.size) { 13 },
            firstLoadedPage = 13,
            lastLoadedPage = 13,
            totalPages = 13,
            pendingScroll = PendingScroll(page = 13, floor = "#127"),
        )
        var recordedFloor: String? = null
        composeRule.setContent { Screen(state) { _, floor -> recordedFloor = floor } }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("reply 127 ", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("reply 126 ", substring = true).assertIsNotDisplayed()
        composeRule.runOnIdle { org.junit.Assert.assertEquals("#127", recordedFloor) }
    }

    @Test
    fun `saved list position restores inside the same body group`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Screen() }
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        composeRule.onNodeWithText("block 48 ", substring = true).assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("block 48 ", substring = true).assertIsDisplayed()
    }
}
