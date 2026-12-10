package io.github.nodyssey.data.attendance

import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.session.SessionState
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DailyAttendanceTest {
    @Test
    fun `cold launch is silent by default and enabling only takes effect on a real activation`() = runTest {
        val f = Fixture()
        val repo = f.repository()
        repo.foreground(true, this)
        advanceUntilIdle()
        assertEquals(0, f.resolves)
        assertTrue(repo.setMode(f.owner, AttendanceMode.RANDOM))
        repo.foreground(true, this)
        advanceUntilIdle()
        assertEquals(0, f.reads)
        assertTrue(f.posts.isEmpty())
        repo.foreground(false, this)
        repo.foreground(true, this)
        repo.foreground(true, this)
        advanceUntilIdle()
        assertEquals(listOf(AttendanceMode.RANDOM), f.posts)
        assertNull(repo.status.value?.answer?.gain)
    }

    @Test
    fun `website receipt prevents posting until Shanghai midnight and is not reused on the new day`() = runTest {
        val f = Fixture()
        f.store.setMode(A, AttendanceMode.FIXED_FIVE)
        f.read = { AttendanceAnswer(AttendanceOutcome.SIGNED, 3) }
        val repo = f.repository()
        repo.foreground(true, this)
        advanceUntilIdle()
        val yesterday = requireNotNull(repo.status.value)
        assertEquals(LocalDate(2025, 7, 28), yesterday.date)
        assertEquals(3, yesterday.answer.gain)
        repo.check(f.owner)
        assertEquals(1, f.reads)
        assertTrue(f.posts.isEmpty())
        repo.foreground(false, this)
        repo.foreground(true, this)
        advanceUntilIdle()
        assertEquals(1, f.resolves)
        assertEquals(1, f.reads)
        f.now += 1_000
        assertFalse(repo.isCurrent(yesterday))
        f.read = { unsigned }
        repo.foreground(false, this)
        repo.foreground(true, this)
        advanceUntilIdle()
        assertEquals(listOf(AttendanceMode.FIXED_FIVE), f.posts)
        assertEquals(LocalDate(2025, 7, 29), repo.status.value?.date)
    }

    @Test
    fun `a manual tap racing the foreground operation sees just one write and one account receipt`() = runTest {
        val f = Fixture()
        val gate = CompletableDeferred<Unit>()
        f.read = {
            gate.await()
            unsigned
        }
        f.store.setMode(A, AttendanceMode.FIXED_FIVE)
        val repo = f.repository()
        repo.foreground(true, this)
        runCurrent()
        assertEquals(1, f.reads)
        val manual = async { repo.manual(1, A, AttendanceMode.RANDOM) }
        runCurrent()
        gate.complete(Unit)
        assertEquals(signedWithoutGain, manual.await()?.answer)
        assertEquals(1, f.reads)
        assertEquals(listOf(AttendanceMode.FIXED_FIVE), f.posts)
    }

    @Test
    fun `expired login, stale self uid at login and unrelated opt in never authorize a write`() = runTest {
        val f = Fixture()
        f.store.setMode(A, AttendanceMode.FIXED_FIVE)
        f.stamp = null
        val repo = f.repository()
        repo.foreground(true, this)
        advanceUntilIdle()
        assertEquals(0, f.resolves)
        f.stamp = SessionState(isSignedIn = true, generation = 2)
        f.actual = B // ProfileRepository still remembers A. Only the fresh self response is B.
        repo.foreground(false, this)
        repo.foreground(true, this)
        advanceUntilIdle()
        assertEquals(B, f.remembered)
        assertEquals(0, f.reads)
        assertNull(repo.manual(1, A, AttendanceMode.RANDOM))
        assertNull(repo.manual(2, A, AttendanceMode.RANDOM))
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `resignation revocation change of owner generation or date during preflight never posts`() = runTest {
        for (event in listOf("resign", "disable-enable", "logout", "switch", "same-user-new-generation", "midnight")) {
            val f = Fixture()
            val gate = CompletableDeferred<Unit>()
            f.read = {
                gate.await()
                unsigned
            }
            f.store.setMode(A, AttendanceMode.RANDOM)
            val repo = f.repository()
            repo.foreground(true, this)
            runCurrent()
            assertEquals(event, 1, f.reads)
            when (event) {
                "resign" -> repo.foreground(false, this)

                "disable-enable" -> {
                    assertTrue(repo.setMode(f.owner, null))
                    assertTrue(repo.setMode(f.owner, AttendanceMode.RANDOM))
                }

                "logout" -> f.stamp = null

                "switch" -> {
                    f.actual = B
                    f.remembered = B
                }

                "same-user-new-generation" -> f.stamp = f.stamp?.copy(generation = 2)

                "midnight" -> f.now += 1_000
            }
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(event, emptyList<AttendanceMode>(), f.posts)
            assertNull(event, repo.status.value)
        }
    }

    @Test
    fun `switching account while the old POST is in flight discards its receipt`() = runTest {
        val f = Fixture()
        val gate = CompletableDeferred<Unit>()
        f.post = {
            gate.await()
            AttendanceAnswer(AttendanceOutcome.SIGNED, 15)
        }
        val repo = f.repository()
        repo.foreground(true, this)
        val manual = async { repo.manual(1, A, AttendanceMode.RANDOM) }
        runCurrent()
        assertEquals(1, f.posts.size)
        f.stamp = f.stamp?.copy(generation = 2)
        f.actual = B
        gate.complete(Unit)
        assertNull(manual.await())
        assertNull(repo.status.value)
        assertEquals(unsigned, repo.check(AttendanceOwner(B, 2))?.answer)
        assertEquals(B, repo.status.value?.owner?.uid)
        assertNull(repo.status.value?.answer?.gain)
    }

    @Test
    fun `uncertain POST only reads back and remains non repeatable after restart or manual tap`() = runTest {
        val f = Fixture()
        f.store.setMode(A, AttendanceMode.RANDOM)
        f.post = { throw SiteException(SiteError.Network) }
        val repo = f.repository()
        repo.foreground(true, this)
        advanceUntilIdle()
        assertEquals(unconfirmed, repo.status.value?.answer)
        assertEquals(2, f.reads)
        val restarted = f.repository()
        restarted.foreground(true, this)
        advanceUntilIdle()
        assertEquals(unconfirmed, restarted.manual(1, A, AttendanceMode.FIXED_FIVE)?.answer)
        f.read = { AttendanceAnswer(AttendanceOutcome.SIGNED, 0) }
        assertEquals(0, restarted.check(f.owner)?.answer?.gain)
        assertEquals(1, f.posts.size)
    }

    @Test
    fun `a transport timeout can be resolved immediately by a positive readback not another POST`() = runTest {
        val f = Fixture()
        f.post = {
            f.read = { AttendanceAnswer(AttendanceOutcome.SIGNED, 7) }
            throw SiteException(SiteError.Network)
        }
        val repo = f.repository()
        repo.foreground(true, this)
        assertEquals(7, repo.manual(1, A, AttendanceMode.RANDOM)?.answer?.gain)
        assertEquals(2, f.reads)
        assertEquals(1, f.posts.size)
    }

    @Test
    fun `a wall or denial during GET stops even when no POST has been attempted`() = runTest {
        for (answer in listOf(unknown, verification, loginRequired, refused)) {
            val f = Fixture()
            f.store.setMode(A, AttendanceMode.RANDOM)
            f.read = { if (answer == verification) throw SiteException(SiteError.Cloudflare("/board")) else answer }
            val repo = f.repository()
            repo.foreground(true, this)
            advanceUntilIdle()
            assertEquals(answer, repo.status.value?.answer)
            assertTrue(f.posts.isEmpty())
        }
    }

    @Test
    fun `an event arriving while durable reservation is suspended cannot start a new POST`() = runTest {
        val f = Fixture()
        val gate = CompletableDeferred<Unit>()
        f.store.afterReserve = { gate.await() }
        val repo = f.repository()
        repo.foreground(true, this)
        val manual = async { repo.manual(1, A, AttendanceMode.RANDOM) }
        runCurrent()
        assertEquals(AttendanceAttempt.RESERVED, f.store.attempt(A, LocalDate(2025, 7, 28)))
        repo.foreground(false, this)
        gate.complete(Unit)
        assertNull(manual.await())
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `only a new manual choice after a definite denial may retry on a freshly verified unsigned account`() = runTest {
        for (denial in listOf(refused, verification, loginRequired)) {
            val f = Fixture()
            val gate = CompletableDeferred<Unit>()
            f.store.setMode(A, AttendanceMode.RANDOM)
            f.post = {
                gate.await()
                denial
            }
            val repo = f.repository()
            repo.foreground(true, this)
            runCurrent()
            assertEquals(1, f.posts.size)
            val queuedBeforeDenial = async { repo.manual(1, A, AttendanceMode.FIXED_FIVE) }
            runCurrent()
            gate.complete(Unit)
            queuedBeforeDenial.await()
            assertEquals(1, f.posts.size)
            // Reopen as a resolved login, with the same uid but a different generation, and prove the
            // refusal survived the restart without becoming either another auto POST or an all-day ban.
            f.stamp = f.stamp?.copy(generation = 2)
            val reopened = f.repository()
            reopened.foreground(true, this)
            advanceUntilIdle()
            assertEquals(1, f.posts.size)
            val resolves = f.resolves
            f.read = { unknown }
            assertEquals(unknown, reopened.manual(2, A, AttendanceMode.FIXED_FIVE)?.answer)
            assertEquals(1, f.posts.size)
            f.read = { unsigned }
            f.post = { signedWithoutGain }
            assertEquals(signedWithoutGain, reopened.manual(2, A, AttendanceMode.FIXED_FIVE)?.answer)
            assertEquals(resolves + 2, f.resolves)
            assertEquals(listOf(AttendanceMode.RANDOM, AttendanceMode.FIXED_FIVE), f.posts)
        }
    }

    @Test
    fun `unsigned checks re-read the website until a same-day positive receipt is cached`() = runTest {
        val f = Fixture()
        val repo = f.repository()
        assertEquals(unsigned, repo.check(f.owner)?.answer)
        assertEquals(unsigned, repo.check(f.owner)?.answer)
        assertEquals(2, f.reads)
        f.read = { AttendanceAnswer(AttendanceOutcome.SIGNED, 4) }
        assertEquals(4, repo.check(f.owner)?.answer?.gain)
        assertEquals(4, repo.check(f.owner)?.answer?.gain)
        assertEquals(3, f.reads)
    }

    private class Fixture {
        val store = MemoryAttendanceStore()
        var now = Instant.parse("2025-07-28T15:59:59Z").toEpochMilliseconds()
        var stamp: SessionState? = SessionState(isSignedIn = true, generation = 1)
        var actual = A
        var remembered = A
        val owner get() = AttendanceOwner(actual, requireNotNull(stamp).generation)
        var resolves = 0
        var reads = 0
        val posts = mutableListOf<AttendanceMode>()
        var read: suspend () -> AttendanceAnswer = { unsigned }
        var post: suspend () -> AttendanceAnswer = { signedWithoutGain }

        fun repository() = DailyAttendance(
            store,
            object : AttendanceRemote {
                override suspend fun read(owner: AttendanceOwner, date: LocalDate, current: () -> Boolean): AttendanceAnswer {
                    reads++
                    return this@Fixture.read()
                }
                override suspend fun submit(mode: AttendanceMode, current: () -> Boolean): AttendanceAnswer {
                    posts += mode
                    return post()
                }
            },
            AppClock { now },
            { stamp },
            { remembered },
            {
                resolves++
                actual.also { remembered = it }
            },
            supportsAutomatic = true,
        )
    }

    private companion object {
        const val A = 101L
        const val B = 202L
    }
}

internal class MemoryAttendanceStore : AttendanceStore {
    private val modes = MutableStateFlow<Map<Long, AttendanceMode?>>(emptyMap())
    private val days = mutableMapOf<Long, LocalDate>()
    private val declined = mutableSetOf<Pair<Long, LocalDate>>()
    var afterReserve: suspend () -> Unit = {}
    override fun mode(uid: Long) = modes.map { it[uid] }
    override suspend fun anyEnabled() = modes.value.values.any { it != null }
    override suspend fun setMode(uid: Long, mode: AttendanceMode?) {
        modes.value = modes.value + (uid to mode)
    }
    override suspend fun attempt(uid: Long, date: LocalDate) = when {
        (uid to date) in declined -> AttendanceAttempt.DECLINED
        days[uid] == date -> AttendanceAttempt.RESERVED
        else -> AttendanceAttempt.NONE
    }
    override suspend fun declined(uid: Long, date: LocalDate) {
        declined += uid to date
    }
    override suspend fun reserve(uid: Long, date: LocalDate, automaticMode: AttendanceMode?, retryDeclined: Boolean): Boolean {
        if ((days[uid] == date && !(retryDeclined && automaticMode == null && (uid to date) in declined)) || (automaticMode != null && modes.value[uid] != automaticMode)) return false
        declined.remove(uid to date)
        days[uid] = date
        afterReserve()
        return true
    }
}
