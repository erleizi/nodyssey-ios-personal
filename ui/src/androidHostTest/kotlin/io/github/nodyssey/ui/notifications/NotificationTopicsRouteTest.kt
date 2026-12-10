package io.github.nodyssey.ui.notifications

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.JsonApi
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.data.ForumNotification
import io.github.nodyssey.data.MessageConversation
import io.github.nodyssey.data.NetworkMessageRepository
import io.github.nodyssey.data.NotificationRepository
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.data.SearchRepository
import io.github.nodyssey.data.UserSearchResult
import io.github.nodyssey.data.session.FakeSessionCookieStore
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SessionCookies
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

/** Real route + repository. The only stand-in for NodeSeek is the transport; nothing leaves the test. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w420dp-h900dp")
class NotificationTopicsRouteTest {
    @get:Rule val composeRule = createComposeRule()

    private val api = TopicApi()
    private val cookies = FakeSessionCookieStore().apply { setCookie(NodeSeekSite.BASE_URL, "session=test-topic-a") }
    private val access = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
    private val opened = mutableListOf<ForumNotification>()
    private val conversations = mutableListOf<Long>()
    private lateinit var model: NotificationsViewModel

    @Test
    fun `opening and timing a group read nothing but either floor uses its own read ids and destination`() {
        showRoute()
        // Recent remains the default. Date and recent are still reachable directly from each other.
        text("按日期分组").performClick()
        text("按最近排列").performClick()
        text("按帖子").performClick()
        val header = "#17 · 2 条通知 · 2 条未读"
        val other = "#82 · 2 条通知 · 1 条未读"
        text(header).performTouchInput { click() }
        text("楼层 #42").assertIsDisplayed()
        text("楼层 #3").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("查看通知时间：clock-42").performTouchInput { click() }
        text("站点原文：clock-42").assertIsDisplayed()
        text("关闭").performClick()
        text(header).performTouchInput { click() }
        text("楼层 #42").assertDoesNotExist()
        text(other).performTouchInput { click() }
        text("楼层 #3").assertIsDisplayed()
        text("楼层 #42").assertDoesNotExist()
        text(other).performTouchInput { click() }
        text("NoTarget 提到了你").assertIsNotEnabled().performTouchInput { click() }
        composeRule.runOnIdle {
            assertTrue(opened.isEmpty())
            assertTrue(api.posts.isEmpty())
            assertEquals(4, model.uiState.value.items.count(ForumNotification::isUnread))
            assertEquals(4, model.uiState.value.counts.interactions)
            assertEquals(1, model.uiState.value.counts.messages)
        }
        text(header).performClick()
        text("楼层 #42").performTouchInput { click() }
        text("#17 · 2 条通知 · 1 条未读").assertIsDisplayed()
        composeRule.runOnIdle {
            val event = opened.single()
            assertEquals(17L to "#42", event.postId to event.floor)
            assertTrue(event.isReply && event.isMention)
            assertEquals(listOf(TopicApi.READ_REPLY_42, TopicApi.READ_MENTION_42), api.posts)
            assertEquals(3, model.uiState.value.counts.interactions)
        }
        text("楼层 #105").performTouchInput { click() }
        text("#17 · 2 条通知 · 0 条未读").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(listOf(17L to "#42", 17L to "#105"), opened.map { it.postId to it.floor })
            assertEquals(listOf(TopicApi.READ_REPLY_42, TopicApi.READ_MENTION_42, TopicApi.READ_REPLY_105), api.posts)
            assertEquals(1, model.uiState.value.counts.messages)
            assertEquals(2, model.uiState.value.counts.interactions)
        }
    }

    @Test
    fun `messages keep their own tap target and a new session cannot inherit a disclosure or its clock`() {
        showRoute()
        text("按帖子").performClick()
        val header = "#17 · 2 条通知 · 2 条未读"
        text(header).performClick()
        text("私信").performClick()
        text(MessageConversation.SYSTEM_NAME).performTouchInput { click() }
        composeRule.runOnIdle {
            assertEquals(NotificationTab.MESSAGES, model.uiState.value.selectedTab)
            assertEquals(listOf(17L), conversations)
            assertTrue(opened.isEmpty())
            assertTrue(api.posts.isEmpty())
            assertEquals(0, model.uiState.value.conversations.single().unreadCount)
        }
        text("通知").performClick()
        text("楼层 #42").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("查看通知时间：clock-42").performClick()
        text("站点原文：clock-42").assertIsDisplayed()
        val before = model.uiState.value.sessionGeneration
        composeRule.runOnIdle {
            cookies.setCookie(NodeSeekSite.BASE_URL, "session=test-topic-b")
            access.sync()
        }
        composeRule.waitUntil(10_000) { model.uiState.value.let { it.sessionGeneration != before && it.items.size == 5 } }
        text("站点原文：clock-42").assertDoesNotExist()
        text("按帖子").performClick()
        text(header).assertIsDisplayed()
        text("楼层 #42").assertDoesNotExist()
        composeRule.runOnIdle {
            assertTrue(api.posts.isEmpty())
            assertTrue(opened.isEmpty())
        }
    }

    private fun text(value: String) = composeRule.onNodeWithText(value)

    private fun showRoute() {
        model = NotificationsViewModel(
            repository = NotificationRepository(api),
            messages = NetworkMessageRepository(api) { 999L },
            search = object : SearchRepository {
                override suspend fun searchUsers(query: String): List<UserSearchResult> = error("unexpected search")
                override suspend fun resolveMemberUid(name: String): Long? = error("unexpected search")
            },
            session = access,
            clock = AppClock { 1_785_060_000_000L },
        )
        composeRule.setContent {
            PlazaTheme {
                CompositionLocalProvider(LocalIosReadingCards provides true) {
                    NotificationsRoute(
                        viewModel = model,
                        onSignIn = {},
                        onVerify = {},
                        onNotificationClick = { opened += it },
                        onOpenThread = { uid, _ -> conversations += uid },
                        showOneHandTip = false,
                        onDismissOneHandTip = {},
                        onOpenSettings = {},
                    )
                }
            }
        }
        composeRule.waitUntil(10_000) { model.uiState.value.items.size == 5 }
    }
}

private class TopicApi : JsonApi {
    val posts = mutableListOf<Pair<String, String>>()

    override suspend fun getJson(path: String, referer: String): String {
        fun viewed(request: Pair<String, String>) = if (request in posts) 1 else 0
        return when (path) {
            NodeSeekJsonClient.PATH_UNREAD_COUNT ->
                """{"reply":${3 - viewed(READ_REPLY_42) - viewed(READ_REPLY_105)},"atMe":${2 - viewed(READ_MENTION_42)},"message":1}"""

            NodeSeekJsonClient.notificationListPath("reply-to-me") ->
                """{"replyList":[
                   {"id":7,"comment_id":121,"post_id":17,"floor_id":42,"title":"Same title","commenter_name":"Alpha","viewed":${viewed(READ_REPLY_42)},"created_at":"clock-42"},
                   {"id":8,"comment_id":122,"post_id":17,"floor_id":105,"title":"Same title","commenter_name":"Beta","viewed":${viewed(READ_REPLY_105)}},
                   {"id":9,"comment_id":123,"post_id":82,"floor_id":3,"title":"Same title","commenter_name":"Gamma","viewed":0},
                   {"id":10,"comment_id":124,"post_id":82,"floor_id":4,"title":"Same title","commenter_name":"Delta","viewed":1}]}"""

            NodeSeekJsonClient.notificationListPath("at-me") ->
                """{"atList":[
                   {"id":19,"comment_id":121,"post_id":17,"floor_id":42,"title":"Same title","commenter_name":"Alpha","viewed":${viewed(READ_MENTION_42)}},
                   {"id":20,"comment_id":125,"title":"Same title","commenter_name":"NoTarget","viewed":0}]}"""

            NodeSeekJsonClient.messageListPath() ->
                """{"msgArray":[{"receiver_id":999,"sender_id":17,"content":"Same title","viewed":0,"sender_name":"${MessageConversation.SYSTEM_NAME}","receiver_name":"Reader"}]}"""

            else -> error("Unexpected path: $path")
        }
    }

    override suspend fun postJson(path: String, body: String, referer: String): String {
        posts += path to body
        return """{"success":true}"""
    }

    companion object {
        val READ_REPLY_42 = "/api/notification/reply-to-me/markViewed" to """{"replys":[7]}"""
        val READ_MENTION_42 = "/api/notification/at-me/markViewed" to """{"atMe":[19]}"""
        val READ_REPLY_105 = "/api/notification/reply-to-me/markViewed" to """{"replys":[8]}"""
    }
}
