package io.github.nodyssey.data.score

import io.github.nodyssey.data.UserProfile
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class NsPublicProfile(val profile: UserProfile, val reference: NsReferenceScore)

/** A bounded, memory-only directory for explicit visits to a card or space. Never reads the self-profile DB. */
class NsPublicProfiles(private val clock: AppClock, private val fetch: suspend (Long) -> UserProfile) {
    private data class Entry(val generation: Int, val at: Long, val value: NsPublicProfile)

    // A new directory identity invalidates in-flight work even when clear() precedes the session
    // generation bump. It must never wait for network I/O to finish before allowing logout.
    private class Directory(val entries: Map<Long, Entry> = emptyMap())

    private val state = MutableStateFlow(Directory())
    private val lock = Mutex()

    private fun Entry.remaining(generation: Int): Long {
        val age = clock.nowMillis() - at
        return if (this.generation == generation && age in 0 until TTL) TTL - age else 0
    }

    /** Passive: drawing a badge neither makes nor schedules a request. Its number also disappears at expiry. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(uid: Long, generation: Int): Flow<NsPublicProfile?> = state.map { it.entries[uid] }.distinctUntilChanged().transformLatest { entry ->
        val remaining = entry?.remaining(generation) ?: 0
        if (entry != null && remaining > 0) {
            emit(entry.value)
            delay(remaining)
        }
        emit(null)
    }

    suspend fun load(uid: Long, generation: Int, activeGeneration: () -> Int, refresh: Boolean = false): NsPublicProfile = lock.withLock {
        fun checkSession() {
            if (activeGeneration() != generation) throw CancellationException("Public profile session changed")
        }
        checkSession()
        if (uid <= 0) throw SiteException(SiteError.Unparsable)
        val before = state.value
        val fresh = before.entries.filterValues { it.remaining(generation) > 0 }
        if (!refresh) fresh[uid]?.let { return@withLock it.value }
        // A refused refresh must remove the previous answer, including from other visible badges.
        val ticket = Directory(fresh - uid)
        if (!state.compareAndSet(before, ticket)) throw CancellationException("Directory cleared")
        val profile = fetch(uid)
        currentCoroutineContext().ensureActive()
        checkSession() // Includes an A -> B -> A switch with an identical cookie fingerprint.
        if (profile.uid != uid) throw SiteException(SiteError.Unparsable)
        val now = clock.nowMillis()
        val value = NsPublicProfile(profile, NsScoreModel.evaluate(profile.nsInput, now))
        val kept = ticket.entries.let { if (it.size < LIMIT) it else it - it.keys.first() }
        if (!state.compareAndSet(ticket, Directory(kept + (uid to Entry(generation, now, value))))) {
            throw CancellationException("Directory cleared")
        }
        value
    }

    fun clear() {
        state.value = Directory()
    }

    private companion object {
        const val TTL = 60_000L
        const val LIMIT = 32
    }
}
