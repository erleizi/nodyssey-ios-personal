package io.github.nodyssey.ui.postlist

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import io.github.nodyssey.data.FakePostRemoteDataSource
import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.model.FeedSort
import io.github.plaza.designsys.theme.LocalIosReadingCards
import io.github.plaza.designsys.theme.LocalReadingPreferences
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.ReadingDensity
import io.github.plaza.designsys.theme.ReadingPreferences
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A real long press must not also click, and opening/dismissing a sheet must not recreate the feed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class PostPreviewInteractionTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `long press previews without navigation and closing preserves the exact feed position`() {
        exercisePreview(iosCards = false)
    }

    @Test
    fun `changing density on the iOS feed preserves the scroll anchor and a pinned card still previews instead of opening`() {
        exercisePreview(iosCards = true)
    }

    private fun exercisePreview(iosCards: Boolean) {
        var density by mutableStateOf(ReadingDensity.STANDARD)
        val holder = HomeFeedStates()
        val positions = holder.listState(null, FeedSort.LAST_REPLY)
        val rows = (1..50).map { id ->
            FeedPost(
                FakePostRemoteDataSource.summary(null, 1).copy(
                    postId = id.toLong(),
                    title = "post $id",
                    isPinned = iosCards && id == 21,
                ),
                false,
                0,
            )
        }
        val feed = flowOf(PagingData.from(rows, LoadStates(LoadState.NotLoading(true), LoadState.NotLoading(true), LoadState.NotLoading(true))))
        var preview by mutableStateOf<PostPreviewUiState?>(null)
        val opened = mutableListOf<Long>()
        composeRule.setContent {
            PlazaTheme(reducedMotion = true) {
                CompositionLocalProvider(
                    LocalIosReadingCards provides iosCards,
                    LocalReadingPreferences provides ReadingPreferences(density),
                ) {
                    PostListScreen(
                        state = PostListUiState(),
                        postsFor = { feed.collectAsLazyPagingItems() },
                        onPostClick = { opened += it.summary.postId },
                        onPostLongClick = { preview = PostPreviewUiState(it, text = "opening content") },
                        onBoardClick = {},
                        onSortChange = {},
                        onSignInClick = {},
                        onRecoverInBrowser = {},
                        feedStates = holder,
                    )
                    preview?.let { state ->
                        PostPreviewSheet(
                            state,
                            onDismiss = { preview = null },
                            onRetry = {},
                            onOpenFull = {
                                preview = null
                                opened += state.post.summary.postId
                            },
                        )
                    }
                }
            }
        }
        composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 1"))).onLast().performScrollToIndex(20)
        composeRule.waitForIdle()
        val before = positions.firstVisibleItemIndex to positions.firstVisibleItemScrollOffset
        if (iosCards) {
            composeRule.runOnIdle { density = ReadingDensity.RELAXED }
            composeRule.waitForIdle()
            assertEquals(before, positions.firstVisibleItemIndex to positions.firstVisibleItemScrollOffset)
        }
        composeRule.onNodeWithText("post 21").performTouchInput { longClick() }
        composeRule.runOnIdle {
            assertEquals(21L, preview?.post?.summary?.postId)
            assertEquals(emptyList<Long>(), opened)
        }
        composeRule.onNodeWithTag("post-preview-close").performClick()
        composeRule.runOnIdle {
            assertNull(preview)
            assertEquals(before, positions.firstVisibleItemIndex to positions.firstVisibleItemScrollOffset)
        }
        composeRule.onNodeWithText("post 21").performTouchInput { longClick() }
        composeRule.onNodeWithTag("post-preview-open").performClick()
        composeRule.runOnIdle {
            assertNull(preview)
            assertEquals(listOf(21L), opened)
            assertEquals(before, positions.firstVisibleItemIndex to positions.firstVisibleItemScrollOffset)
        }
        if (iosCards) {
            composeRule.onNodeWithText("post 22").performTouchInput { click() }
            composeRule.runOnIdle {
                assertNull(preview)
                assertEquals(listOf(21L, 22L), opened)
            }
        }
    }
}
