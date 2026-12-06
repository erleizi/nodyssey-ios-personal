package io.github.nodyssey.data

import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.richtext.RichNode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ThreadSnapshotDispatcherTest {
    /** A CPU queue the test must explicitly run; Room and the collector use another dispatcher. */
    private class GatedDispatcher : CoroutineDispatcher() {
        private val pending = ArrayDeque<Runnable>()
        val hasWork: Boolean get() = pending.isNotEmpty()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            pending.addLast(block)
        }

        fun drain() {
            while (pending.isNotEmpty()) pending.removeFirst().run()
        }
    }

    @Test
    fun `thread snapshot cannot finish on the collector while CPU dispatcher is gated`() = runTest {
        val collector = StandardTestDispatcher(testScheduler)
        val cpu = GatedDispatcher()
        val database = inMemoryDatabase(collector)
        try {
            val remote = FakePostRemoteDataSource().apply {
                detailResult = { postId, page ->
                    FakePostRemoteDataSource.detail(postId, page, commentCount = 3, totalPages = 3)
                }
            }
            val repository = OfflineFirstPostRepository(
                database = database,
                remote = remote,
                clock = MutableClock(),
                dispatchers = AppDispatchers(io = collector, default = cpu),
            )
            // Insert out of page order, as when a reader pages backward through a cached slice.
            repository.refreshThread(42, 3)
            repository.extendThread(42, 2)
            repository.extendThread(42, 1)
            val result = async(collector) { requireNotNull(repository.thread(42).first()) }
            advanceUntilIdle()
            // Old map { it.toSnapshot() } has already completed here, without touching this queue.
            assertTrue("Snapshot must be sent to the injected CPU dispatcher", cpu.hasWork)
            assertFalse(result.isCompleted)
            cpu.drain()
            runCurrent()
            val snapshot = result.await()
            assertEquals(listOf(1, 1, 1, 2, 2, 2, 3, 3, 3), snapshot.commentPages)
            assertEquals(
                (1..3).flatMap { page -> (0..2).map { "page $page comment $it" } },
                snapshot.comments.map { (it.nodes.single() as RichNode.CodeBlock).code },
            )
            assertEquals(1, snapshot.firstLoadedPage)
            assertEquals(3, snapshot.lastLoadedPage)
        } finally {
            cpu.drain()
            database.close()
        }
    }

    @Test
    fun `absent thread is still emitted as null through the CPU context`() = runTest {
        val collector = StandardTestDispatcher(testScheduler)
        val cpu = GatedDispatcher()
        val database = inMemoryDatabase(collector)
        try {
            val repository = OfflineFirstPostRepository(
                database,
                FakePostRemoteDataSource(),
                MutableClock(),
                dispatchers = AppDispatchers(io = collector, default = cpu),
            )
            val result = async(collector) { repository.thread(999).first() }
            advanceUntilIdle()
            assertTrue(cpu.hasWork)
            assertFalse(result.isCompleted)
            cpu.drain()
            runCurrent()
            assertEquals(null, result.await())
        } finally {
            cpu.drain()
            database.close()
        }
    }
}
