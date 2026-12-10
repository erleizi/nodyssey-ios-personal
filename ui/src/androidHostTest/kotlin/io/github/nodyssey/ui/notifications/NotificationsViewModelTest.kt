package io.github.nodyssey.ui.notifications

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.JsonApi
import io.github.nodyssey.data.ConversationOrganizerStore
import io.github.nodyssey.data.MessageConversation
import io.github.nodyssey.data.MessageRepository
import io.github.nodyssey.data.MessageThread
import io.github.nodyssey.data.NotificationRepository
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.data.PinnedConversation
import io.github.nodyssey.data.PreferencesConversationOrganizerStore
import io.github.nodyssey.data.SearchRepository
import io.github.nodyssey.data.UserNoteStore
import io.github.nodyssey.data.UserSearchResult
import io.github.nodyssey.data.contentPreview
import io.github.nodyssey.data.inMemoryDatabase
import io.github.nodyssey.data.session.FakeSessionCookieStore
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.file.Files

/**
 * The badge half of board 7d.
 *
 * Every case here is the same bug seen from a different side: acting on a notification used to move
 * the row and leave the number that pointed at it exactly where it was.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NotificationsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val cookies = FakeSessionCookieStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=test")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `opening a notification tells the server and drops the badge`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":2}""")
            val viewModel = viewModel(api)
            advanceUntilIdle()
            assertEquals(2, viewModel.uiState.value.counts.mentions)

            api.counts = """{"atMe":1}"""
            viewModel.markOpened("42")
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.items.single().isUnread)
            assertEquals(listOf("/api/notification/at-me/markViewed"), api.postedPaths)
            assertEquals(listOf("""{"atMe":[1]}"""), api.postedBodies)
            assertEquals(1, viewModel.uiState.value.counts.mentions)
        }

    /** Opening the same row twice must not post it twice, nor take the badge down twice. */
    @Test
    fun `opening a row that is already read posts nothing`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":2}""")
            val viewModel = viewModel(api, unread = false)
            advanceUntilIdle()

            viewModel.markOpened("42")
            advanceUntilIdle()

            assertEquals(emptyList<String>(), api.postedPaths)
            assertEquals(2, viewModel.uiState.value.counts.mentions)
        }

    /**
     * The merge, end to end: one comment that replied *and* @-ed is one row, and opening it has to
     * clear the row each group is holding. Clearing only one used to be the whole bug this screen
     * had twice over — the badge came back on the next refresh, pointing at something already read.
     */
    @Test
    fun `a comment in both groups is one row, and reading it clears both`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":1,"reply":1}""", replies = REPLY_LIST)
            val viewModel = viewModel(api)
            advanceUntilIdle()
            val item = viewModel.uiState.value.items.single()
            assertTrue(item.isReply && item.isMention)
            // Two groups, one thing to read: the badge says 1, not 2.
            assertEquals(1, viewModel.uiState.value.counts.interactions)

            api.counts = """{"atMe":0,"reply":0}"""
            viewModel.markOpened(item.id)
            advanceUntilIdle()

            assertEquals(
                listOf("/api/notification/reply-to-me/markViewed", "/api/notification/at-me/markViewed"),
                api.postedPaths,
            )
            assertEquals(listOf("""{"replys":[7]}""", """{"atMe":[1]}"""), api.postedBodies)
            assertEquals(0, viewModel.uiState.value.counts.interactions)
        }

    /** 全部已读 on 通知 used to zero every badge, 私信 included. */
    @Test
    fun `mark all read clears both notification groups but not 私信`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":2,"message":3}""")
            val viewModel = viewModel(api, messages = FakeMessages(unread = 3))
            advanceUntilIdle()

            api.counts = """{"atMe":0,"message":3}"""
            viewModel.markAllRead()
            advanceUntilIdle()

            assertEquals(
                listOf(
                    "/api/notification/reply-to-me/markViewed?all=true",
                    "/api/notification/at-me/markViewed?all=true",
                ),
                api.postedPaths,
            )
            assertEquals(0, viewModel.uiState.value.counts.mentions)
            assertEquals(3, viewModel.uiState.value.counts.messages)
            assertEquals(3, viewModel.uiState.value.conversations.single().unreadCount)
            assertFalse(viewModel.uiState.value.hasUnread)
            viewModel.markAllRead()
            advanceUntilIdle()
            assertEquals(2, api.postedPaths.size)
        }

    @Test
    fun `clearing unread private messages does not mark a reply or submit an interaction write`() = runTest(dispatcher) {
        val api = FakeApi(counts = """{"atMe":2,"message":3}""")
        val messages = FakeMessages(unread = 3)
        val model = viewModel(api, messages = messages)
        advanceUntilIdle()
        model.selectTab(NotificationTab.MESSAGES)
        advanceUntilIdle()
        api.counts = """{"atMe":2,"message":0}"""
        model.markAllRead()
        advanceUntilIdle()
        assertTrue(model.uiState.value.items.single().isUnread)
        assertEquals(0, model.uiState.value.conversations.single().unreadCount)
        assertFalse(model.uiState.value.hasUnread)
        assertEquals(2, model.uiState.value.counts.mentions)
        assertEquals(emptyList<String>(), api.postedPaths)
        assertEquals(1, messages.markedAll)
    }

    /**
     * Every return to the screen calls this, so the throttle carries the difference between "timely"
     * and "a request per tab tap": straight back is served from what is showing, a stale return
     * re-reads the server.
     */
    @Test
    fun `coming back into view refreshes only once the last load is stale`() =
        runTest(dispatcher) {
            var now = 1_785_000_000_000L
            val api = FakeApi(counts = """{"atMe":2}""")
            val viewModel = viewModel(api, clock = { now })
            advanceUntilIdle()
            assertEquals(2, viewModel.uiState.value.counts.mentions)

            api.counts = """{"atMe":5}"""
            viewModel.refreshIfStale()
            advanceUntilIdle()
            assertEquals(2, viewModel.uiState.value.counts.mentions)

            now += 30_000L
            viewModel.refreshIfStale()
            advanceUntilIdle()
            assertEquals(5, viewModel.uiState.value.counts.mentions)
        }

    /** One endpoint behind a wall must not put an error screen over the group that loaded fine. */
    @Test
    fun `a failure in one group leaves the other alone`() =
        runTest(dispatcher) {
            val messages = FakeMessages(fails = true)
            val viewModel = viewModel(FakeApi(counts = """{"atMe":2}"""), messages = messages)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.items.isNotEmpty())
            assertEquals(null, state.error)
            assertTrue(state.errors.containsKey(NotificationTab.MESSAGES))
        }

    @Test
    fun `rapid manual pin toggles use persisted state and never unpin the system conversation`() = runTest(dispatcher) {
        val directory = Files.createTempDirectory("notification-organization").toFile().apply { deleteOnExit() }
        val backing = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            directory.resolve("settings.preferences_pb")
        }
        val persistent = PreferencesConversationOrganizerStore(backing)
        val completedWrites = MutableStateFlow(0)
        val organizer = object : ConversationOrganizerStore by persistent {
            override suspend fun pin(contact: PinnedConversation) {
                persistent.pin(contact)
                completedWrites.value++
            }

            override suspend fun unpin(uid: Long) {
                persistent.unpin(uid)
                completedWrites.value++
            }
        }
        val model = viewModel(FakeApi(counts = "{}"), messages = FakeMessages(), organizer = organizer)
        advanceUntilIdle()
        val contact = model.uiState.value.conversations.single()
        model.toggleConversationPin(contact)
        model.toggleConversationPin(contact)
        // advanceUntilIdle alone may return while backgroundScope's DataStore write is suspended.
        completedWrites.first { it == 2 }
        advanceUntilIdle()
        assertEquals(emptyList<Long>(), model.uiState.value.pinnedConversations.map { it.uid })
        model.toggleConversationPin(contact)
        completedWrites.first { it == 3 }
        advanceUntilIdle()
        assertEquals(listOf(contact.uid), model.uiState.value.pinnedConversations.map { it.uid })
        model.toggleConversationPin(contact.copy(isSystem = true))
        advanceUntilIdle()
        assertEquals(listOf(contact.uid), model.uiState.value.pinnedConversations.map { it.uid })
    }

    @Test
    fun `editing the existing UID note immediately changes a live filter without a reload`() = runTest(dispatcher) {
        val database = inMemoryDatabase(dispatcher)
        try {
            val notes = UserNoteStore(database.userNoteDao(), AppClock { 1L })
            val model = viewModel(FakeApi(counts = "{}"), messages = FakeMessages(), notes = notes)
            advanceUntilIdle()
            model.updateConversationFilter("交易👩🏽‍💻")
            assertEquals(emptyList<Long>(), model.uiState.value.visibleConversations.map { it.uid })
            assertFalse(model.uiState.value.isEmptyOf(NotificationTab.MESSAGES))
            notes.setNote(7, "交易👩🏽‍💻")
            advanceUntilIdle()
            assertEquals(listOf(7L), model.uiState.value.visibleConversations.map { it.uid })
            notes.setNote(7, "changed")
            advanceUntilIdle()
            assertEquals(emptyList<Long>(), model.uiState.value.visibleConversations.map { it.uid })
            assertEquals(1, model.uiState.value.conversations.size)
        } finally {
            database.close()
        }
    }

    @Test
    fun `a new signed-in session with a failed refresh never falls back to the previous conversation list`() =
        runTest(dispatcher) {
            val access = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val messages = FakeMessages()
            val vm = viewModel(FakeApi("{}"), messages = messages, access = access)
            advanceUntilIdle()
            assertEquals("nssk", vm.uiState.value.conversations.single().userName)
            vm.updateConversationFilter("old contact")
            messages.fails = true
            cookies.setCookie(NodeSeekSite.BASE_URL, "session=second-test-context")
            access.sync()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isSignedIn)
            assertTrue(vm.uiState.value.conversations.isEmpty())
            assertTrue(vm.uiState.value.conversationFilter.isEmpty())
            assertEquals(SiteError.Network, vm.uiState.value.errors[NotificationTab.MESSAGES])
        }

    @Test
    fun `a tap from a previous account or the messages segment never reads a reused event id`() = runTest(dispatcher) {
        val access = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
        val api = FakeApi(counts = """{"atMe":1}""")
        val model = viewModel(api, access = access)
        advanceUntilIdle()
        val old = model.uiState.value
        val id = old.items.single().id
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=another-test-context")
        access.sync()
        advanceUntilIdle()
        val current = model.uiState.value
        val event = current.items.single()
        assertEquals(id, event.id)
        assertFalse(model.markOpened(old.items.single(), old.sessionGeneration))
        assertFalse(model.markOpened(event.copy(floor = "#99"), current.sessionGeneration))
        model.selectTab(NotificationTab.MESSAGES)
        advanceUntilIdle()
        assertFalse(model.markOpened(event, current.sessionGeneration))
        advanceUntilIdle()
        assertTrue(model.uiState.value.items.single().isUnread)
        assertTrue(api.postedPaths.isEmpty())
        model.selectTab(NotificationTab.INTERACTIONS)
        advanceUntilIdle()
        assertTrue(model.markOpened(event, current.sessionGeneration))
        advanceUntilIdle()
        assertFalse(model.uiState.value.items.single().isUnread)
        assertEquals(listOf("""{"atMe":[1]}"""), api.postedBodies)
    }

    @Test
    fun `switching accounts between folded read requests does not post the old mention in the new session`() = runTest(dispatcher) {
        val access = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
        val reply = "/api/notification/reply-to-me/markViewed"
        val mention = "/api/notification/at-me/markViewed"
        val release = CompletableDeferred<Unit>()
        val api = FakeApi(counts = """{"atMe":1,"reply":1}""", replies = REPLY_LIST, afterPost = { if (it == reply) release.await() })
        val model = viewModel(api, access = access)
        advanceUntilIdle()
        model.markOpened("42")
        advanceUntilIdle()
        assertEquals(listOf(reply), api.postedPaths)
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=next-test-context")
        access.sync()
        advanceUntilIdle()
        release.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(reply), api.postedPaths)
        assertTrue(model.uiState.value.items.single().isUnread)
        model.markOpened("42")
        advanceUntilIdle()
        assertEquals(listOf(reply, reply, mention), api.postedPaths)
    }

    private fun viewModel(
        api: FakeApi,
        unread: Boolean = true,
        clock: AppClock = AppClock { 1_785_000_000_000L },
        messages: MessageRepository = NoMessages,
        organizer: ConversationOrganizerStore? = null,
        notes: UserNoteStore? = null,
        access: SessionRepository = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
    ): NotificationsViewModel {
        val notifications = NotificationRepository(api)
        api.mentionUnread = unread
        return NotificationsViewModel(
            repository = notifications,
            messages = messages,
            search = NoSearch,
            session = access,
            clock = clock,
            conversationOrganizerStore = organizer,
            userNoteStore = notes,
        )
    }
}

/** A conversation list that answers, or refuses to. */
private class FakeMessages(var fails: Boolean = false, private val unread: Int = 0) : MessageRepository by NoMessages {
    var markedAll = 0
        private set

    override suspend fun markAllRead() {
        markedAll++
    }

    override suspend fun conversations(): List<MessageConversation> {
        if (fails) throw SiteException(SiteError.Network)
        return listOf(
            MessageConversation(
                uid = 7,
                userName = "nssk",
                avatarUrl = null,
                snippet = contentPreview("在的"),
                isSnippetMine = false,
                updatedAtMillis = 1_785_000_000_000L,
                updatedAtText = null,
                unreadCount = unread,
                isSystem = false,
            ),
        )
    }
}

private object NoSearch : SearchRepository {
    override suspend fun searchUsers(query: String) = emptyList<UserSearchResult>()

    override suspend fun resolveMemberUid(name: String): Long? = null
}

private object NoMessages : MessageRepository {
    override suspend fun conversations() = emptyList<MessageConversation>()

    override suspend fun thread(uid: Long) =
        MessageThread(uid = uid, userName = "", avatarUrl = null, level = null, messages = emptyList())

    override suspend fun send(
        uid: Long,
        content: String,
        markdown: Boolean,
    ) = null

    override suspend fun markRead(messageIds: List<Long>) = Unit

    override suspend fun markAllRead() = Unit
}

/** The reply row for the same comment 42 the mention row names, as the site sends it. */
private const val REPLY_LIST =
    """{"replyList":[{"id":7,"comment_id":42,"post_id":703863,"floor_id":12,"commenter_name":"nssk",
       "content":"@me [#3](/post-703863-1#3) 还没有这个功能","post_title":"求教如何改用户名","viewed":0}]}"""

private class FakeApi(
    var counts: String,
    /** Empty by default: most cases here are about one group, and an empty list is a valid answer. */
    private val replies: String = """{"replyList":[]}""",
    private val afterPost: suspend (String) -> Unit = {},
) : JsonApi {
    var mentionUnread = true
    val postedPaths = mutableListOf<String>()
    val postedBodies = mutableListOf<String>()

    override suspend fun getJson(path: String, referer: String): String =
        when {
            path.startsWith("/api/notification/unread-count") -> counts

            path.startsWith("/api/notification/reply-to-me") -> replies

            else ->
                """{"atList":[{"id":1,"comment_id":42,"post_id":703863,"member_id":12,"username":"nssk",
                   "post_title":"求教如何改用户名","viewed":${if (mentionUnread) 0 else 1}}]}"""
        }

    override suspend fun postJson(path: String, body: String, referer: String): String {
        postedPaths += path
        postedBodies += body
        afterPost(path)
        return """{"success":true}"""
    }
}
