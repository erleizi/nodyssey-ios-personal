package io.github.nodyssey.data.score

import io.github.nodyssey.data.UserProfile
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class NsPublicProfilesTest {
    private fun profile(uid: Long) = UserProfile(uid, "synthetic-$uid", "")

    @Test
    fun `badge observes passively and expires without requesting any visible authors`() = runTest {
        val requests = mutableListOf<Long>()
        val cache = NsPublicProfiles(AppClock { testScheduler.currentTime }) { uid ->
            requests += uid
            profile(uid)
        }
        val seen = mutableListOf<Long?>()
        backgroundScope.launch {
            cache.observe(12L, 2).collect { answer: NsPublicProfile? -> seen.add(answer?.profile?.uid) }
        }
        runCurrent()
        assertEquals(1, seen.size)
        assertNull(seen.single())
        assertEquals(0, requests.size)
        cache.load(12, 2, { 2 })
        cache.load(12, 2, { 2 })
        runCurrent()
        assertEquals(listOf(null, 12L), seen)
        assertEquals(listOf(12L), requests)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(listOf(null, 12L, null), seen)
        assertEquals(listOf(12L), requests)
        cache.load(12, 2, { 2 })
        assertEquals(listOf(12L, 12L), requests)
    }

    @Test
    fun `subject generation and wall clock rollback cannot reuse another answer`() = runTest {
        var now = 9L
        val requests = mutableListOf<Long>()
        val cache = NsPublicProfiles(AppClock { now }) { uid ->
            requests += uid
            profile(uid)
        }
        cache.load(12, 7, { 7 })
        assertNull(cache.observe(13, 7).first())
        assertNull(cache.observe(12, 8).first())
        cache.load(12, 8, { 8 })
        cache.load(13, 8, { 8 })
        assertNull(cache.observe(12, 7).first())
        now = 8L
        assertNull(cache.observe(12, 8).first())
        cache.load(12, 8, { 8 })
        assertEquals(listOf(12L, 12L, 13L, 12L), requests)
    }

    @Test
    fun `a refused refresh or a returned wrong identity evicts even a previously valid result`() = runTest {
        var denied = false
        var wrong = false
        val cache = NsPublicProfiles(AppClock { 0L }) { uid ->
            if (denied) throw SiteException(SiteError.Http(403))
            profile(if (wrong) uid + 1 else uid)
        }
        cache.load(17, 0, { 0 })
        denied = true
        assertEquals(SiteError.Http(403), assertFailsWith<SiteException> { cache.load(17, 0, { 0 }, true) }.error)
        assertNull(cache.observe(17, 0).first())
        denied = false
        wrong = true
        assertEquals(SiteError.Unparsable, assertFailsWith<SiteException> { cache.load(17, 0, { 0 }) }.error)
        assertNull(cache.observe(18, 0).first())
        assertNull(cache.observe(17, 0).first())
        wrong = false
        assertEquals(17L, cache.load(17, 0, { 0 }, true).profile.uid)
    }

    @Test
    fun `A B A rotation during a suspended read discards its late result`() = runTest {
        var generation = 8
        val started = CompletableDeferred<Unit>()
        val response = CompletableDeferred<Unit>()
        val cache = NsPublicProfiles(AppClock { 0L }) { uid ->
            started.complete(Unit)
            response.await()
            profile(uid)
        }
        val old = async { cache.load(5, 8, { generation }) }
        started.await()
        generation += 2
        response.complete(Unit)
        assertFailsWith<CancellationException> { old.await() }
        assertNull(cache.observe(5, 8).first())
        assertNull(cache.observe(5, 10).first())
    }

    @Test
    fun `sign out clears without waiting for a late response even before generation publication`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val cache = NsPublicProfiles(AppClock { 0L }) { uid ->
            started.complete(Unit)
            release.await()
            profile(uid)
        }
        val pending = async { cache.load(9, 0, { 0 }) }
        started.await()
        cache.clear()
        release.complete(Unit)
        assertFailsWith<CancellationException> { pending.await() }
        assertNull(cache.observe(9, 0).first())
    }

    @Test
    fun `directory is memory bounded and sign out clears its records`() = runTest {
        val cache = NsPublicProfiles(AppClock { 1L }, ::profile)
        for (uid in 1L..33L) cache.load(uid, 0, { 0 })
        assertNull(cache.observe(1, 0).first())
        assertEquals(33L, cache.observe(33, 0).first()?.profile?.uid)
        cache.clear()
        assertNull(cache.observe(33, 0).first())
    }
}
