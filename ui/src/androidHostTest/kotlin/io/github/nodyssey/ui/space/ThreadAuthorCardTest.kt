package io.github.nodyssey.ui.space

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.score.NsField
import io.github.nodyssey.data.score.NsPublicProfiles
import io.github.nodyssey.data.score.NsScalar
import io.github.nodyssey.data.score.NsScoreInput
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.ui.common.LocalUserNotes
import io.github.nodyssey.ui.common.UserNotes
import io.github.nodyssey.ui.postdetail.PostDetailScreen
import io.github.nodyssey.ui.postdetail.PostDetailUiState
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Uses actual pointer gestures on a thread, not callbacks invoked directly by the fixture. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h900dp")
class ThreadAuthorCardTest {
    @get:Rule val compose = createComposeRule()

    private val sessions = MutableStateFlow(SessionState(generation = 1))
    private val requests = mutableListOf<Long>()
    private val spaces = mutableListOf<Long>()
    private val messages = mutableListOf<Pair<Long, String>>()
    private val edits = mutableListOf<Long>()
    private var failing: Long? = null
    private val sample = NsScoreInput(fields = listOf(360, 4, 3000, 20, 418, 1600).mapIndexed { i, n -> NsField.entries[i] to NsScalar.Numeric(n.toDouble()) }.toMap())
    private val directory = NsPublicProfiles(AppClock { 1L }) { uid ->
        requests += uid
        if (uid == failing) throw SiteException(SiteError.Http(403), detail = "synthetic refusal")
        UserProfile(uid, "public-$uid", "", nsInput = sample)
    }

    private fun floor(uid: Long, n: Int) = PostContent(
        commentId = n + 100L, floor = "#$n", authorName = "byline-$uid", authorUid = uid,
        avatarUrl = null, isOriginalPoster = n == 0, badges = emptyList(), createdAtText = "", createdAtTitle = null,
        categoryTitle = if (n == 0) "交易" else null,
        nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text("synthetic floor $n")))),
    )

    private val ui = mutableStateOf(PostDetailUiState(postId = 4, title = "Synthetic thread", body = floor(17, 0), comments = listOf(floor(23, 1))))

    private fun render() = compose.setContent {
        PlazaTheme {
            CompositionLocalProvider(LocalUserNotes provides UserNotes(mapOf(17L to "synthetic note")) { uid, _ -> edits += uid }) {
                ThreadAuthorCards(directory, sessions, selfUid = null, foreground = true, onSpace = { spaces += it }, onMessage = { uid, name -> messages += uid to name }) {
                    PostDetailScreen(state = ui.value, postUrl = "https://example.invalid/post-4-1", onBack = {}, onOpenBrowser = {}, onImageClick = {}, onRetry = {}, onLoadMore = {}, onAuthorClick = { spaces += it }, onVerify = {})
                }
            }
        }
    }

    @Test
    fun `short tap navigates long press opens card and only a cached trade badge shows a number`() {
        render()
        compose.onNodeWithText("NS 评分").assertIsDisplayed()
        compose.onNodeWithText("byline-17").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(listOf(17L), spaces)
            assertEquals(emptyList<Long>(), requests)
        }
        compose.onNodeWithText("byline-17").performTouchInput { longClick() }
        compose.onNodeWithText("作者名片").assertIsDisplayed()
        compose.onNodeWithText("public-17").assertExists()
        compose.onNodeWithText("NS 参考分 78/100").assertExists()
        compose.onNodeWithText("NodeSeek Pro Max", substring = true).assertDoesNotExist()
        compose.onNodeWithText("为什么是 78？").performScrollTo().performClick()
        compose.onNodeWithText("NodeSeek Pro Max", substring = true).assertExists()
        compose.onNodeWithText("关闭").performClick()
        compose.onNodeWithText("NS 78").performClick()
        compose.onNodeWithText("备注").performScrollTo().performClick()
        compose.onNodeWithText("NS 78").performClick()
        compose.onNodeWithText("个人主页").performClick()
        compose.runOnIdle {
            assertEquals(listOf(17L), requests)
            assertEquals(listOf(17L, 17L), spaces)
            assertEquals(listOf(17L), edits)
        }
    }

    @Test
    fun `reply author uses its own uid and refusal retries without an old card or an automatic private message`() {
        render()
        compose.onNodeWithText("NS 评分").performClick()
        compose.onNodeWithText("public-17").assertExists()
        compose.onNodeWithText("关闭").performClick()
        compose.runOnIdle { failing = 23 }
        // The avatar deliberately has no separate accessibility node. Touch its center using the
        // actual header gutter and avatar size relative to the accessible byline (not a test tag).
        val replyName = compose.onNodeWithText("byline-23")
        replyName.performTouchInput { click(center.copy(x = -io.github.plaza.designsys.theme.Spacing.sm.toPx() - io.github.plaza.designsys.theme.Sizes.avatarComment.toPx() / 2)) }
        replyName.performTouchInput { longClick(center.copy(x = -io.github.plaza.designsys.theme.Spacing.sm.toPx() - io.github.plaza.designsys.theme.Sizes.avatarComment.toPx() / 2)) }
        compose.onNodeWithText("synthetic refusal").assertIsDisplayed()
        compose.onNodeWithText("public-17").assertDoesNotExist()
        compose.onNodeWithText("NS 参考分 78/100").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(23L), spaces)
            assertEquals(emptyList<Pair<Long, String>>(), messages)
            failing = null
        }
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithText("public-23").assertExists()
        compose.onNodeWithText("私信").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(23L to "public-23"), messages)
            assertEquals(listOf(17L, 23L, 23L), requests)
        }
    }

    @Test
    fun `switching sessions closes the card and discards the old numeric badge`() {
        render()
        compose.onNodeWithText("NS 评分").performClick()
        compose.onNodeWithText("public-17").assertExists()
        compose.runOnIdle { sessions.value = SessionState(generation = 2) }
        compose.onNodeWithText("作者名片").assertDoesNotExist()
        compose.onNodeWithText("NS 78").assertDoesNotExist()
        compose.onNodeWithText("NS 评分").performClick()
        compose.onNodeWithText("public-17").assertExists()
        compose.runOnIdle { assertEquals(listOf(17L, 17L), requests) }
    }

    @Test
    fun `unrevealed blocked authors cannot expose the badge or gesture target and nontrade has no badge`() {
        ui.value = ui.value.copy(body = floor(17, 0).copy(isBlocked = true), comments = listOf(floor(23, 1).copy(isBlocked = true)))
        render()
        compose.onNodeWithText("NS 评分").assertDoesNotExist()
        compose.onNodeWithText("byline-17").assertDoesNotExist()
        compose.onNodeWithText("byline-23").assertDoesNotExist()
        compose.runOnIdle { ui.value = ui.value.copy(showBlockedContent = true, body = floor(17, 0).copy(categoryTitle = "技术")) }
        compose.onNodeWithText("byline-17").assertIsDisplayed()
        compose.onNodeWithText("NS 评分").assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<Long>(), requests) }
    }
}
