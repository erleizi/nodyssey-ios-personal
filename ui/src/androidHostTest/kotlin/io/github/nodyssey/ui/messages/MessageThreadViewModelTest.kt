package io.github.nodyssey.ui.messages

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.JsonApi
import io.github.nodyssey.data.DirectMessage
import io.github.nodyssey.data.MessageConversation
import io.github.nodyssey.data.MessageRepository
import io.github.nodyssey.data.MessageThread
import io.github.nodyssey.data.NotificationRepository
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.composer.ImageUploader
import io.github.nodyssey.data.composer.PickedImage
import io.github.nodyssey.data.session.FakeSessionCookieStore
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MessageThreadViewModelTest {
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
    fun `the header has the avatar before the history arrives`() =
        runTest(dispatcher) {
            val viewModel = viewModel(FakeMessageRepository())

            // Nothing has been fetched yet: the header would otherwise draw the initial and swap the
            // picture in when the thread loads.
            assertEquals(NodeSeekSite.avatarUrl(4471), viewModel.uiState.value.avatarUrl)

            advanceUntilIdle()
            assertEquals(NodeSeekSite.avatarUrl(4471), viewModel.uiState.value.avatarUrl)
        }

    @Test
    fun `falls back to the public profile for joined days when the thread omits createdAt`() =
        runTest(dispatcher) {
            val profiles =
                object : ProfileRepository {
                    override suspend fun profile(refresh: Boolean): UserProfile = error("unused")

                    override suspend fun profile(uid: Long): UserProfile =
                        UserProfile(
                            uid = uid,
                            name = "iwil",
                            avatarUrl = "",
                            rank = 1,
                            createdAt = "2026-07-15T00:00:00.000Z",
                        )
                }
            val viewModel =
                viewModel(
                    FakeMessageRepository(level = null),
                    profiles = profiles,
                    clock = AppClock { 1_784_980_800_000L },
                )
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.level)
            assertEquals(10, viewModel.uiState.value.joinedDays)
        }

    @Test
    fun `a sent message appears immediately and settles once accepted`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.draftState.setTextAndPlaceCursorAtEnd("行，我发个投票试试")
            viewModel.send()
            viewModel.send()

            // The bubble is on screen before the network answers, and the field is already clear.
            assertEquals(SendStatus.SENDING, viewModel.uiState.value.messages.last().status)
            assertEquals("", viewModel.draftState.text.toString())

            advanceUntilIdle()
            assertEquals(SendStatus.SENT, viewModel.uiState.value.messages.last().status)
            assertEquals(1, repository.sendCount)
        }

    @Test
    fun `a refused send keeps the server reason and only an explicit retry sends again`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository(sendError = SiteException(SiteError.Unknown, detail = "对方已屏蔽你"))
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.draftState.setTextAndPlaceCursorAtEnd("顺便问下星辰能转账吗")
            viewModel.send()
            advanceUntilIdle()

            val failed = viewModel.uiState.value.messages.last()
            assertEquals(SendStatus.FAILED, failed.status)
            assertEquals("顺便问下星辰能转账吗", failed.content)

            assertEquals("对方已屏蔽你", failed.failureReason)
            assertEquals(1, repository.sendCount)
            repository.sendError = null
            viewModel.retry(failed.id)
            viewModel.retry(failed.id)
            advanceUntilIdle()

            assertEquals(SendStatus.SENT, viewModel.uiState.value.messages.last().status)
            assertEquals(2, repository.sendCount)
        }

    @Test
    fun `a timeout and a failed history check never repeat the write or lose its quote`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository(sendError = SiteException(SiteError.Network, detail = "timed out"))
            val vm = viewModel(repository)
            advanceUntilIdle()
            vm.quote(vm.uiState.value.messages.single())
            vm.draftState.setTextAndPlaceCursorAtEnd("reply")
            vm.send()
            vm.send()
            advanceUntilIdle()

            val pending = vm.uiState.value.messages.last()
            assertEquals(SendStatus.UNCONFIRMED, pending.status)
            assertEquals("> 改名的事我问过管理\n\nreply", pending.content)
            assertTrue(pending.isMine)
            assertEquals(1, repository.sendCount)

            repository.threadError = SiteException(SiteError.Network)
            vm.pendingAction(pending.id, PendingMessageAction.CHECK)
            vm.pendingAction(pending.id, PendingMessageAction.CHECK)
            vm.pendingAction(pending.id, PendingMessageAction.RESEND)
            advanceUntilIdle()
            vm.retry(pending.id)
            vm.pendingAction(pending.id, PendingMessageAction.RESEND)
            vm.pendingAction(pending.id, PendingMessageAction.CLEAR)
            advanceUntilIdle()
            assertEquals(pending.copy(status = SendStatus.CHECK_FAILED), vm.uiState.value.messages.last())
            assertEquals(2, repository.readCount) // initial history + one check
            assertEquals(1, repository.sendCount)

            repository.threadError = null
            vm.pendingAction(pending.id, PendingMessageAction.CHECK)
            advanceUntilIdle()
            assertEquals(SendStatus.CHECKED, vm.uiState.value.messages.last().status)
            assertEquals(1, repository.sendCount)
            vm.pendingAction(pending.id, PendingMessageAction.RESEND)
            vm.pendingAction(pending.id, PendingMessageAction.RESEND)
            advanceUntilIdle()
            // A second lost ack starts over; the old permission to send again is consumed.
            vm.pendingAction(pending.id, PendingMessageAction.RESEND)
            advanceUntilIdle()
            assertEquals(pending, vm.uiState.value.messages.last())
            assertEquals(pending.content, repository.lastContent)
            assertEquals(2, repository.sendCount)
        }

    @Test
    fun `checking identical messages neither merges attempts nor clears any server history`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository(sendError = SiteException(SiteError.Network))
            val vm = viewModel(repository)
            advanceUntilIdle()
            repeat(2) {
                vm.draftState.setTextAndPlaceCursorAtEnd("same")
                vm.send()
            }
            advanceUntilIdle()
            val (one, two) = vm.uiState.value.messages.filter { it.status == SendStatus.UNCONFIRMED }
            assertTrue(one.id != two.id)
            repository.history = listOf(DirectMessage("17", true, "same", true, NOW, null))
            vm.refresh() // an ordinary load is not an explicit check of either write
            advanceUntilIdle()
            vm.pendingAction(one.id, PendingMessageAction.RESEND)
            vm.pendingAction(one.id, PendingMessageAction.CHECK)
            advanceUntilIdle()
            assertEquals(listOf(SendStatus.SENT, SendStatus.CHECKED, SendStatus.UNCONFIRMED), vm.uiState.value.messages.map { it.status })
            vm.pendingAction(one.id, PendingMessageAction.CLEAR)
            vm.pendingAction(one.id, PendingMessageAction.RESEND)
            advanceUntilIdle()
            assertEquals(listOf("17", two.id), vm.uiState.value.messages.map { it.id })
            assertEquals(2, repository.sendCount)
        }

    @Test
    fun `system threads cannot send and an enqueued upload holds its draft immediately`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository()
            val system = viewModel(repository, userName = MessageConversation.SYSTEM_NAME)
            advanceUntilIdle()
            system.draftState.setTextAndPlaceCursorAtEnd("system draft")
            system.quote(system.uiState.value.messages.single())
            system.send()
            advanceUntilIdle()
            assertEquals("system draft", system.draftState.text.toString())
            assertTrue(system.uiState.value.quotes.isEmpty())
            assertEquals(0, repository.sendCount)

            val vm = viewModel(repository)
            advanceUntilIdle()
            vm.draftState.setTextAndPlaceCursorAtEnd("attachment draft")
            vm.addImages(listOf(PickedImage("fixture://a", "a.png")))
            vm.send() // before the UiState attachment collector has had a turn
            advanceUntilIdle()
            assertEquals(0, repository.sendCount)
            assertTrue(vm.draftState.text.toString().startsWith("attachment draft"))
        }

    /**
     * Bug: fetching a conversation is not what clears it — the ids have to go back — so the 私信
     * badge survived reading the message that put it there.
     */
    @Test
    fun `opening a conversation clears its unread messages and the badge`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository(unreadIds = listOf(11L, 12L))
            val counts = FakeCountsApi(unread = """{"message":0}""")
            val notifications = NotificationRepository(counts)
            notifications.refreshCounts()
            advanceUntilIdle()

            viewModel(repository, notifications)
            advanceUntilIdle()

            assertEquals(listOf(11L, 12L), repository.markedRead)
            assertEquals(0, notifications.counts.value.messages)
        }

    /** 引用. The message waits over the bar as a card (3e) and goes out as a blockquote ahead of the reply. */
    @Test
    fun `引用 sends the message as a blockquote ahead of the reply`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.quote(viewModel.uiState.value.messages.single())
            // The draft is left alone: the quotation is the card's, not the field's.
            assertEquals("", viewModel.draftState.text.toString())

            viewModel.draftState.setTextAndPlaceCursorAtEnd("问到了吗")
            viewModel.send()
            advanceUntilIdle()

            assertEquals("> 改名的事我问过管理\n\n问到了吗", repository.lastContent)
            assertTrue(viewModel.uiState.value.quotes.isEmpty())
        }

    /** Every line takes a `>`, or a blank line inside the message would end the quotation early. */
    @Test
    fun `a multi-line message is quoted line by line`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.quote(bubble("第一行\n\n第三行"))
            viewModel.draftState.setTextAndPlaceCursorAtEnd("好")
            viewModel.send()
            advanceUntilIdle()

            assertEquals("> 第一行\n> \n> 第三行\n\n好", repository.lastContent)
        }

    /** Cumulative, like the reply editor's: quoting a second message must not eat the first. */
    @Test
    fun `每引用一条就多一段，互不覆盖`() =
        runTest(dispatcher) {
            val repository = FakeMessageRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            viewModel.quote(bubble("在的", id = "a"))
            viewModel.quote(bubble("那明天见", id = "b"))
            viewModel.draftState.setTextAndPlaceCursorAtEnd("看到了")
            viewModel.send()
            advanceUntilIdle()

            assertEquals("> 在的\n\n> 那明天见\n\n看到了", repository.lastContent)
        }

    @Test
    fun `a pending private write cannot be resent after the authenticated access context changes`() =
        runTest(dispatcher) {
            val access = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val repo = FakeMessageRepository(sendError = SiteException(SiteError.Network))
            val old = viewModel(repo, access = access)
            advanceUntilIdle()
            old.draftState.setTextAndPlaceCursorAtEnd("private A")
            old.send()
            advanceUntilIdle()
            val pending = old.uiState.value.messages.last()
            old.pendingAction(pending.id, PendingMessageAction.CHECK)
            advanceUntilIdle()
            assertEquals(SendStatus.CHECKED, old.uiState.value.messages.last().status)
            // Synthetic test cookie only: signed in both times, but not the same access context.
            cookies.setCookie(NodeSeekSite.BASE_URL, "session=second-test-context")
            access.sync()
            old.pendingAction(pending.id, PendingMessageAction.RESEND)
            old.retry(pending.id)
            old.refresh()
            old.draftState.setTextAndPlaceCursorAtEnd("old view")
            old.send()
            advanceUntilIdle()
            assertEquals(1, repo.sendCount)
            assertTrue(old.uiState.value.messages.isEmpty())
            assertEquals(SiteError.LoginRequired, old.uiState.value.error)
            // A fresh view reads the new history; it cannot present the old unconfirmed bubble.
            repo.history = emptyList()
            val current = viewModel(repo, access = access)
            advanceUntilIdle()
            assertTrue(current.uiState.value.messages.isEmpty())
            assertEquals(1, repo.sendCount)
        }

    @Test
    fun `private history denied by the server stays gated across a later timeout until a successful read`() =
        runTest(dispatcher) {
            val repo = FakeMessageRepository(sendError = SiteException(SiteError.Network))
            val vm = viewModel(repo)
            advanceUntilIdle()
            vm.draftState.setTextAndPlaceCursorAtEnd("keep pending locally")
            vm.send()
            advanceUntilIdle()
            repo.threadError = SiteException(SiteError.Http(403))
            vm.refresh()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.historyWithheld)
            assertFalse(vm.uiState.value.allowsReplies)
            assertEquals(listOf("keep pending locally"), vm.uiState.value.messages.map { it.content })
            repo.threadError = SiteException(SiteError.Network)
            vm.refresh()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.historyWithheld)
            repo.threadError = null
            vm.refresh()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.historyWithheld)
            assertTrue(vm.uiState.value.allowsReplies)
            assertEquals(1, repo.sendCount)
        }

    private fun bubble(
        content: String,
        id: String = "b",
    ) = MessageBubble(
        id = id,
        isMine = false,
        content = content,
        isMarkdown = true,
        sentAtMillis = NOW,
        sentAtText = null,
        status = SendStatus.SENT,
    )

    private fun viewModel(
        repository: MessageRepository,
        notifications: NotificationRepository = NotificationRepository(FakeCountsApi()),
        profiles: ProfileRepository? = null,
        clock: AppClock = AppClock { NOW },
        userName: String = "iwil",
        access: SessionRepository = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
    ) = MessageThreadViewModel(
        repository = repository,
        notifications = notifications,
        session = access,
        clock = clock,
        uploader = ImageUploader { _, _ -> "https://cdn.nodeimage.com/i/x.webp" },
        uid = 4471,
        userName = userName,
        profiles = profiles,
    )

    private companion object {
        const val NOW = 1_785_000_000_000L
    }
}

private class FakeCountsApi(
    private val unread: String = """{"message":0}""",
) : JsonApi {
    override suspend fun getJson(path: String, referer: String): String = unread

    override suspend fun postJson(path: String, body: String, referer: String): String =
        """{"success":true}"""
}

private class FakeMessageRepository(
    var sendError: Throwable? = null,
    private val unreadIds: List<Long> = emptyList(),
    private val level: Int? = 4,
) : MessageRepository {
    var sendCount = 0
    var readCount = 0
    var threadError: Throwable? = null
    var lastContent: String? = null
    val markedRead = mutableListOf<Long>()

    override suspend fun conversations() = emptyList<MessageConversation>()

    override suspend fun markAllRead() = Unit

    override suspend fun markRead(messageIds: List<Long>) {
        markedRead += messageIds
    }

    var history = listOf(DirectMessage("1", false, "改名的事我问过管理", true, 1_784_999_000_000L, null))

    override suspend fun thread(uid: Long): MessageThread {
        readCount++
        threadError?.let { throw it }
        return MessageThread(uid, "iwil", null, level, history, unreadIds)
    }

    override suspend fun send(
        uid: Long,
        content: String,
        markdown: Boolean,
    ): DirectMessage? {
        sendCount++
        lastContent = content
        sendError?.let { throw it }
        return DirectMessage(
            id = "sent-$sendCount",
            isMine = true,
            content = content,
            isMarkdown = markdown,
            sentAtMillis = 1_785_000_000_000L,
            sentAtText = null,
        )
    }
}
