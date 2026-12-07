package io.github.nodyssey.ui.postdetail

import io.github.nodyssey.data.CommentBookmark
import io.github.nodyssey.data.CommentBookmarkStore
import io.github.nodyssey.data.FakePostRemoteDataSource
import io.github.nodyssey.data.MutableClock
import io.github.nodyssey.data.OfflineFirstPostRepository
import io.github.nodyssey.data.inMemoryDatabase
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.plaza.core.AppDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
class CommentBookmarkViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val remote = FakePostRemoteDataSource()
    private val clock = MutableClock()
    private lateinit var database: NodeSeekDatabase
    private lateinit var repository: OfflineFirstPostRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        database = inMemoryDatabase(dispatcher)
        repository = OfflineFirstPostRepository(database, remote, clock, dispatchers = AppDispatchers(dispatcher, dispatcher))
        remote.detailResult = { postId, page ->
            val detail = FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 1)
            // The general-purpose fake has no floor and hash IDs; real saved comments require both.
            detail.copy(
                comments = detail.comments.mapIndexed { index, comment ->
                    comment.copy(commentId = (index + 1).toLong(), floor = "#${index + 1}")
                },
            )
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    @Test
    fun `local save failure is not optimistic and duplicate taps cannot issue duplicate writes`() =
        runTest(dispatcher) {
            val previous = CommentBookmark(9, 1, 91, 1, "other thread", "member", "saved", 0)
            val store = FailingBookmarks(previous)
            val vm = PostDetailViewModel(42, repository, clock = clock, commentBookmarkStore = store)
            advanceUntilIdle()
            val content = vm.uiState.value.comments.first()
            val networkRequests = remote.detailRequests.size
            val collected = vm.uiState.value.collected
            vm.toggleCommentBookmark(content)
            vm.toggleCommentBookmark(content)
            advanceUntilIdle()
            assertEquals(1, store.writes)
            assertTrue(vm.uiState.value.commentBookmarkPending)
            assertEquals(listOf(previous), vm.uiState.value.commentBookmarks)
            store.gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.commentBookmarkPending)
            assertTrue(vm.uiState.value.commentBookmarkFailed)
            assertEquals(listOf(previous), vm.uiState.value.commentBookmarks)
            assertEquals(collected, vm.uiState.value.collected)
            assertEquals(networkRequests, remote.detailRequests.size)
        }

    @Test
    fun `opening saved comment on loaded page prefers its current floor without a request`() =
        runTest(dispatcher) {
            val vm = PostDetailViewModel(42, repository)
            advanceUntilIdle()
            val target = vm.uiState.value.comments.last()
            val before = remote.detailRequests.size
            val saved = CommentBookmark(42, 77, checkNotNull(target.commentId), 1, "thread", "author", "old excerpt", 0)
            vm.openCommentBookmark(saved)
            advanceUntilIdle()
            assertEquals(target.floor, vm.uiState.value.pendingScroll?.floor)
            assertEquals(target.commentId, vm.uiState.value.pendingScroll?.commentId)
            assertEquals(before, remote.detailRequests.size)
        }

    private class FailingBookmarks(previous: CommentBookmark) : CommentBookmarkStore {
        override val bookmarks = MutableStateFlow(listOf(previous))
        val gate = CompletableDeferred<Unit>()
        var writes = 0

        override suspend fun save(bookmark: CommentBookmark) {
            writes++
            gate.await()
            error("device storage unavailable")
        }

        override suspend fun remove(bookmark: CommentBookmark) {
            error("not used")
        }
    }
}
