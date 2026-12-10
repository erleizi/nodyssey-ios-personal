package io.github.nodyssey.ui.postdetail

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import io.github.nodyssey.model.PostContent
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.theme.LocalIosReadingCards
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h900dp", sdk = [27])
class PublishedReplyPositionTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun realFloorDoesNotMoveWhenAReceiptAppearsAndOnlyTheActionOpensTheNewReply() {
        val comments = (1L..60L).map { id ->
            PostContent(
                commentId = id, floor = "#$id", authorName = "Reader $id", authorUid = id, avatarUrl = null,
                isOriginalPoster = false, badges = emptyList(), createdAtText = null, createdAtTitle = null,
                categoryTitle = null, nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text("Comment $id")))),
            )
        }
        val state = PostDetailUiState(postId = 1, comments = comments, commentPages = List(60) { it / 10 + 1 }, totalPages = 6, lastLoadedPage = 6)
        var receipt by mutableStateOf<PublishedReplyReceipt?>(null)
        val views = mutableListOf<Int>()
        rule.setContent {
            PlazaTheme {
                CompositionLocalProvider(LocalIosReadingCards provides true) {
                    PostDetailScreen(
                        state = state.copy(publishedReply = receipt), postUrl = "https://example.invalid/post-1-1",
                        onBack = {}, onOpenBrowser = {}, onImageClick = {}, onRetry = {}, onLoadMore = {}, onVerify = {},
                        onReplyReceiptFinished = { shown, view ->
                            if (view) views += requireNotNull(shown.floor)
                            receipt = null
                        },
                    )
                }
            }
        }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("comment:40")
        val original = rule.onNodeWithText("#42").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        rule.runOnIdle { receipt = PublishedReplyReceipt(180, 1) }
        rule.onNodeWithText("已回复").assertIsDisplayed()
        val after = rule.onNodeWithText("#42").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        assertTrue(abs(original - after) <= 1f)
        rule.runOnIdle { assertTrue(views.isEmpty()) }
        rule.onNodeWithText("查看").performClick()
        rule.onNodeWithText("查看").assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(listOf(180), views)
            receipt = PublishedReplyReceipt(null, 1)
        }
        rule.onNodeWithText("已回复").assertIsDisplayed()
        rule.onNodeWithText("查看").assertDoesNotExist()
        rule.onNodeWithText("#42").assertIsDisplayed()
    }
}
