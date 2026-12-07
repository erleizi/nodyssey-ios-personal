package io.github.nodyssey.ui.postlist

import io.github.nodyssey.data.FakePostRemoteDataSource
import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.data.MutableClock
import io.github.nodyssey.data.OfflineFirstPostRepository
import io.github.nodyssey.data.ReadingPosition
import io.github.nodyssey.data.RoomReadingPositionStore
import io.github.nodyssey.data.inMemoryDatabase
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.plaza.core.AppDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PostPreviewControllerTest {
    private val dispatcher = StandardTestDispatcher()
    private val remote = FakePostRemoteDataSource()
    private val clock = MutableClock()
    private lateinit var database: NodeSeekDatabase
    private lateinit var repository: OfflineFirstPostRepository
    private fun post(id: Long) = FeedPost(FakePostRemoteDataSource.summary(null, 1).copy(postId = id), false, 0)

    @Before
    fun setUp() {
        database = inMemoryDatabase(dispatcher)
        repository = OfflineFirstPostRepository(database, remote, clock, dispatchers = AppDispatchers(dispatcher, dispatcher))
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun `only an explicit action requests opening content and cached reopening needs no request`() = runTest(dispatcher) {
        val preview = PostPreviewController(repository, this)
        advanceUntilIdle()
        assertEquals(emptyList<Pair<Long, Int>>(), remote.detailRequests)
        preview.show(post(42))
        advanceUntilIdle()
        assertEquals(listOf(42L to 1), remote.detailRequests)
        assertEquals("body of 42", preview.state.value?.text)
        assertFalse(preview.state.value!!.fromCache)
        assertEquals(emptyList<Any>(), repository.readHistory().first())
        preview.dismiss()
        assertNull(preview.state.value)
        preview.show(post(42))
        advanceUntilIdle()
        assertTrue(preview.state.value!!.fromCache)
        assertEquals("body of 42", preview.state.value?.text)
        assertEquals(listOf(42L to 1), remote.detailRequests)
    }

    @Test
    fun `dismissing an in flight preview cannot resurrect it or move the saved reading position`() = runTest(dispatcher) {
        val positions = RoomReadingPositionStore(database.readingPositionDao(), clock)
        val saved = ReadingPosition(page = 8, floor = "#73")
        positions.setReadingPosition(42, saved)
        remote.gate = CompletableDeferred()
        val preview = PostPreviewController(repository, this)
        preview.show(post(42))
        runCurrent()
        assertEquals(listOf(42L to 1), remote.detailRequests)
        preview.dismiss()
        remote.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(preview.state.value)
        assertEquals(saved, positions.readingPosition(42))
    }

    @Test
    fun `opening full thread consumes preview before navigation and cannot navigate twice`() = runTest(dispatcher) {
        val preview = PostPreviewController(repository, this)
        preview.show(post(42))
        advanceUntilIdle()
        val opened = mutableListOf<Long>()
        val navigate: (FeedPost) -> Unit = {
            assertNull(preview.state.value)
            opened += it.summary.postId
        }
        preview.openFull(navigate)
        preview.openFull(navigate)
        assertEquals(listOf(42L), opened)
    }

    @Test
    fun `server blocked opening content is not exposed by the excerpt`() = runTest(dispatcher) {
        remote.detailResult = { id, page ->
            FakePostRemoteDataSource.detail(id, page, body = FakePostRemoteDataSource.content("private blocked content").copy(isBlocked = true))
        }
        val preview = PostPreviewController(repository, this)
        preview.show(post(42))
        advanceUntilIdle()
        assertFalse(preview.state.value!!.failed)
        assertNull(preview.state.value!!.text)
    }

    @Test
    fun `failure retries only on action and changing posts cancels the old preview`() = runTest(dispatcher) {
        remote.detailError = IllegalStateException("offline")
        val preview = PostPreviewController(repository, this)
        preview.show(post(42))
        advanceUntilIdle()
        assertTrue(preview.state.value!!.failed)
        assertEquals(listOf(42L to 1), remote.detailRequests)
        remote.detailError = null
        preview.retry()
        advanceUntilIdle()
        assertEquals("body of 42", preview.state.value?.text)
        remote.gate = CompletableDeferred()
        preview.show(post(43))
        runCurrent()
        preview.show(post(44))
        runCurrent()
        remote.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(44L, preview.state.value?.post?.summary?.postId)
        assertEquals("body of 44", preview.state.value?.text)
    }
}
