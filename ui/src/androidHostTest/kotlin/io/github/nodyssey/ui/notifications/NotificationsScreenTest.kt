package io.github.nodyssey.ui.notifications

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import io.github.nodyssey.data.ForumNotification
import io.github.nodyssey.data.MessageConversation
import io.github.nodyssey.data.NotificationCategory
import io.github.nodyssey.data.NotificationCounts
import io.github.nodyssey.data.NotificationSource
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.data.contentPreview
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class NotificationsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `notification page has a working back arrow instead of an isolated tab root`() {
        var popped = false
        setContent(state(), onBack = { popped = true })
        composeRule.onNodeWithContentDescription("返回").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(popped) }
    }

    @Test
    fun `an unread conversation counts towards mark all read`() {
        var markedAllRead = false
        composeRule.setContent {
            PlazaTheme {
                NotificationsScreen(
                    state =
                    state(
                        tab = NotificationTab.MESSAGES,
                        conversations = listOf(systemConversation()),
                    ),
                    onSignIn = {},
                    onVerify = {},
                    onTabChange = {},
                    onRetry = {},
                    onMarkAllRead = { markedAllRead = true },
                    onNotificationClick = {},
                    onConversationClick = {},
                    onNewConversation = {},
                    onNewConversationQueryChange = {},
                    onNewConversationSearch = {},
                    onNewConversationDismiss = {},
                    onRecipientClick = {},
                    showOneHandTip = false,
                    onDismissOneHandTip = {},
                    onOpenSettings = {},
                )
            }
        }

        composeRule.onNodeWithText("全部已读").performClick()

        assertEquals(true, markedAllRead)
    }

    /**
     * Tapping 通知 while already on 通知 is the same "back to the top" the 首页 tab answers, and the
     * screen hears about it as a counter rather than a call — see the note on it in `Navigation`.
     */
    @Test
    fun `re-tapping the tab brings the list back to the top`() {
        var requests by mutableIntStateOf(0)
        val items = List(40) { mention(id = "$it", threadTitle = "第${it}帖") }
        composeRule.setContent {
            PlazaTheme {
                NotificationsScreen(
                    state = state(items = items),
                    onSignIn = {},
                    onVerify = {},
                    onTabChange = {},
                    onRetry = {},
                    onMarkAllRead = {},
                    onNotificationClick = {},
                    onConversationClick = {},
                    onNewConversation = {},
                    onNewConversationQueryChange = {},
                    onNewConversationSearch = {},
                    onNewConversationDismiss = {},
                    onRecipientClick = {},
                    showOneHandTip = false,
                    onDismissOneHandTip = {},
                    onOpenSettings = {},
                    scrollToTopRequests = requests,
                )
            }
        }
        // The last of the two lazy lists on screen: the group chips are the other one.
        composeRule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(35)
        composeRule.onNodeWithText(sentence("第0帖")).assertIsNotDisplayed()

        composeRule.runOnIdle { requests++ }

        composeRule.onNodeWithText(sentence("第0帖")).assertIsDisplayed()
    }

    /**
     * 左右滑动切换分组, over the list rather than over the chips: the chip row is a sideways scroll of
     * its own, and the swipe is for the finger that is already on the notifications.
     */
    @Test
    fun `swiping the list sideways selects the next group`() {
        var picked: NotificationTab? = null
        setContent(
            state(items = List(20) { mention(id = "$it", threadTitle = "第${it}帖") }),
            onTabChange = { picked = it },
        )

        composeRule.onAllNodes(hasScrollToIndexAction()).onLast().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertEquals(NotificationTab.MESSAGES, picked)
    }

    /** 私信 is the last group, so a swipe on past it has nowhere to go. */
    @Test
    fun `swiping past the last group stays put`() {
        var picked: NotificationTab? = null
        setContent(
            state(
                conversations = List(20) { conversation(uid = it.toLong(), name = "用户$it", stamp = NOW) },
                tab = NotificationTab.MESSAGES,
            ),
            onTabChange = { picked = it },
        )

        composeRule.onAllNodes(hasScrollToIndexAction()).onLast().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertEquals(null, picked)
    }

    /**
     * 私信 is a short list — a handful of conversations, often fewer than fill a phone — and the page
     * below its last row is still part of the gesture that works 单手模式: fold the title away, pull
     * down anywhere on the page, and it comes back.
     *
     * It did not. The list was only as tall as its own rows, so everything under the last one was a
     * strip that dispatched no scroll at all: the title folded on the way up and then could not be
     * pulled back, because the finger was landing outside the only thing on the page that reports a
     * drag. 通知 hid it by always having rows enough to reach the bottom of the screen.
     */
    @Test
    fun `pulling below a short 私信 list brings the one-hand title back`() {
        setContent(
            state(
                conversations = List(3) { conversation(uid = it.toLong(), name = "用户$it", stamp = NOW) },
                tab = NotificationTab.MESSAGES,
            ),
        )
        // Where the rows start stands in for how far the title is open: the blank above the toolbar
        // pushes the whole page down by exactly its own height.
        val rowTop = { composeRule.onNodeWithText("用户0").fetchSemanticsNode().positionInRoot.y }
        val expanded = rowTop()

        composeRule.onAllNodes(hasScrollToIndexAction()).onLast().performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue("the title should fold away on the way up", rowTop() < expanded)

        // Low on the screen, which for three rows is past the last of them.
        composeRule.onRoot().performTouchInput {
            swipeDown(startY = height * 0.75f, endY = height * 0.95f)
        }
        composeRule.waitForIdle()

        assertEquals(expanded, rowTop(), 1f)
    }

    /**
     * Signed out, the page is a status card rather than the pager, and the bar's scroll connection
     * sat only on the pager's pages — so nothing on the page reached it and the one-hand title could
     * not be folded away at all.
     */
    @Test
    fun `swiping up while signed out folds the one-hand title`() {
        setContent(state().copy(isSignedIn = false))
        // The group tabs sit under the toolbar, so how far down they are is how far the title is open.
        // Not the card: that scrolls in its own right on a short screen, title or no title.
        val tabsTop = {
            composeRule.onNodeWithText("私信", substring = true).fetchSemanticsNode().positionInRoot.y
        }
        val expanded = tabsTop()

        composeRule.onRoot().performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        assertTrue("the title should fold away on the way up", tabsTop() < expanded)
    }

    @Test
    fun `a disabled iOS notification cannot consume an open action and its enabled neighbour opens the right thread`() {
        val missing = mention(id = "11", threadTitle = "missing").copy(postId = null)
        val valid = mention(id = "22", threadTitle = "destination").copy(postId = 420L, floor = "3")
        val opened = mutableListOf<ForumNotification>()
        setContent(state(items = listOf(missing, valid)), iosCards = true, onNotificationClick = { opened += it })
        composeRule.onNodeWithText("missing").assertIsNotEnabled().performTouchInput { click() }
        composeRule.onNodeWithText("destination").performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(listOf(valid), opened) }
    }

    @Test
    fun `time and date controls never open or mark a post and dismissal restores the row destination`() {
        val source = "2026-07-26T09:56:03+08:00"
        val item = mention("54", "Target").copy(postId = 82L, floor = "#13", createdAtText = source)
        val serverOnly = mention("99", "Unlinked").copy(postId = null, createdAtMillis = null, createdAtText = "just published")
        val opened = mutableListOf<ForumNotification>()
        setContent(state(items = listOf(item, serverOnly)), iosCards = true, onNotificationClick = { opened += it })
        val absolute = io.github.plaza.core.TimeFormat.absolute(checkNotNull(item.createdAtMillis))
        composeRule.onNodeWithText(absolute).assertDoesNotExist()
        composeRule.onNodeWithText("今天").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("查看通知时间：26 分钟前").performTouchInput { click() }
        composeRule.onNodeWithText(absolute).assertIsDisplayed()
        composeRule.onNodeWithText("站点原文：$source").assertIsDisplayed()
        composeRule.onNodeWithText("关闭").performClick()
        composeRule.onNodeWithText(absolute).assertDoesNotExist()
        composeRule.onNodeWithText("按日期分组").performClick()
        composeRule.onNodeWithText("今天").assertIsDisplayed()
        composeRule.onNodeWithText("按最近排列").performClick()
        composeRule.onNodeWithText("今天").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("查看通知时间：just published").performTouchInput { click() }
        composeRule.onNodeWithText("站点原文：just published").assertIsDisplayed()
        composeRule.onNodeWithText("关闭").performClick()
        composeRule.runOnIdle { assertEquals(emptyList<ForumNotification>(), opened) }
        composeRule.onNodeWithText("Target").performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(listOf(item), opened) }
    }

    @Test
    fun `empty inbox retries instead of clearing private messages and only the unread segment can be cleared`() {
        var inbox by mutableStateOf(state(conversations = listOf(systemConversation()), counts = NotificationCounts(messages = 1)))
        var retries = 0
        val clears = mutableListOf<NotificationTab>()
        composeRule.setContent {
            InboxFixture(
                inbox,
                iosCards = true,
                onTabChange = { inbox = inbox.copy(selectedTab = it) },
                onRetry = { retries++ },
                onMarkAllRead = {
                    clears += inbox.selectedTab
                    inbox = inbox.copy(counts = NotificationCounts(), conversations = inbox.conversations.map { it.copy(unreadCount = 0) })
                },
            )
        }
        composeRule.onNodeWithText("全部已读").assertIsNotEnabled().performTouchInput { click() }
        composeRule.onNodeWithText("重试").performClick()
        composeRule.onNodeWithText("私信").performClick()
        composeRule.onNodeWithText("全部已读").performClick()
        composeRule.onNodeWithText("全部已读").assertIsNotEnabled().performTouchInput { click() }
        composeRule.runOnIdle {
            assertEquals(1, retries)
            assertEquals(listOf(NotificationTab.MESSAGES), clears)
        }
    }

    @Test
    fun `return from a conversation restores its segment and both independent scroll anchors before opening a floor`() {
        val notes = List(40) { mention("$it", "Post $it").copy(postId = 19L, floor = "#$it") }
        val chats = List(40) { conversation(it.toLong() + 1, "Peer $it", NOW - it * 60_000L) }
        var inbox by mutableStateOf(state(items = notes, conversations = chats, counts = NotificationCounts()))
        var visible by mutableStateOf(true)
        val opened = mutableListOf<Long>()
        val posts = mutableListOf<ForumNotification>()
        composeRule.setContent {
            val holder = rememberSaveableStateHolder()
            if (visible) {
                holder.SaveableStateProvider("inbox") {
                    InboxFixture(
                        inbox,
                        iosCards = true,
                        onTabChange = { inbox = inbox.copy(selectedTab = it) },
                        onNotificationClick = {
                            posts += it
                            visible = false
                        },
                        onConversationClick = {
                            opened += it.uid
                            visible = false
                        },
                    )
                }
            } else {
                TextButton(onClick = { visible = true }) { Text("Return to inbox") }
            }
        }
        // Index one in the recent projection is Post 0 (the order control is index zero).
        composeRule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(22)
        composeRule.onNodeWithText("Post 21").assertIsDisplayed()
        composeRule.onNodeWithText("私信").performClick()
        composeRule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(26)
        composeRule.onNodeWithText("Peer 24").performTouchInput { click() }
        composeRule.onNodeWithText("Return to inbox").performClick()
        composeRule.onNodeWithText("Peer 24").assertIsDisplayed()
        composeRule.onNodeWithText("通知").performClick()
        composeRule.onNodeWithText("Post 21").performTouchInput { click() }
        composeRule.onNodeWithText("Return to inbox").performClick()
        composeRule.onNodeWithText("Post 21").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(listOf(25L), opened)
            assertEquals(listOf(notes[21]), posts)
        }
    }

    private fun sentence(threadTitle: String) = "nssk 在帖子 $threadTitle 中@了我"

    private fun setContent(
        state: NotificationsUiState,
        onTabChange: (NotificationTab) -> Unit = {},
        onBack: (() -> Unit)? = null,
        iosCards: Boolean = false,
        onNotificationClick: (ForumNotification) -> Unit = {},
    ) {
        composeRule.setContent {
            InboxFixture(state, iosCards, onTabChange = onTabChange, onBack = onBack, onNotificationClick = onNotificationClick)
        }
    }

    @Composable
    private fun InboxFixture(
        state: NotificationsUiState,
        iosCards: Boolean,
        onTabChange: (NotificationTab) -> Unit = {},
        onBack: (() -> Unit)? = null,
        onNotificationClick: (ForumNotification) -> Unit = {},
        onConversationClick: (MessageConversation) -> Unit = {},
        onMarkAllRead: () -> Unit = {},
        onRetry: () -> Unit = {},
    ) {
        PlazaTheme {
            CompositionLocalProvider(LocalIosReadingCards provides iosCards) {
                NotificationsScreen(
                    state = state,
                    onSignIn = {},
                    onVerify = {},
                    onTabChange = onTabChange,
                    onBack = onBack,
                    onRetry = onRetry,
                    onMarkAllRead = onMarkAllRead,
                    onNotificationClick = onNotificationClick,
                    onConversationClick = onConversationClick,
                    onNewConversation = {},
                    onNewConversationQueryChange = {},
                    onNewConversationSearch = {},
                    onNewConversationDismiss = {},
                    onRecipientClick = {},
                    showOneHandTip = false,
                    onDismissOneHandTip = {},
                    onOpenSettings = {},
                )
            }
        }
    }

    private fun state(
        tab: NotificationTab = NotificationTab.INTERACTIONS,
        items: List<ForumNotification> = emptyList(),
        conversations: List<MessageConversation> = emptyList(),
        counts: NotificationCounts = NotificationCounts(replies = 5, mentions = 2, messages = 3),
    ) = NotificationsUiState(
        isSignedIn = true,
        selectedTab = tab,
        counts = counts,
        items = items,
        conversations = conversations,
        nowMillis = NOW,
    )

    private fun mention(
        id: String = "1",
        threadTitle: String = "求教如何改用户名",
        sources: List<NotificationSource> = listOf(mentionSource()),
    ) = ForumNotification(
        id = id,
        sources = sources,
        commentId = id.toLongOrNull(),
        postId = 1,
        floor = null,
        actorUid = 12,
        actorName = "nssk",
        avatarUrl = null,
        threadTitle = threadTitle,
        createdAtMillis = NOW - 26 * 60_000L,
        createdAtText = null,
    )

    private fun mentionSource() = NotificationSource(NotificationCategory.MENTIONS, 1L, isUnread = true)

    private fun conversation(
        uid: Long,
        name: String,
        stamp: Long,
    ) = MessageConversation(
        uid = uid,
        userName = name,
        avatarUrl = null,
        snippet = contentPreview("摘要"),
        isSnippetMine = false,
        updatedAtMillis = stamp,
        updatedAtText = null,
        unreadCount = 0,
        isSystem = false,
    )

    private fun systemConversation() =
        MessageConversation(
            uid = 1,
            userName = MessageConversation.SYSTEM_NAME,
            avatarUrl = null,
            snippet = contentPreview("您的[评论](/post-1-1)被用户[iwil](/space/4471)投喂鸡腿"),
            isSnippetMine = false,
            updatedAtMillis = NOW - 70 * 60_000L,
            updatedAtText = null,
            unreadCount = 1,
            isSystem = true,
        )

    private companion object {
        /** 2026-07-26 10:22:03 in the JVM default zone the test runs in. */
        val NOW = io.github.plaza.core.TimeFormat.parseTimestamp("2026-07-26 10:22:03")!!
    }
}
