package io.github.nodyssey.data.attendance

import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.session.SessionState
import io.github.plaza.core.AppClock
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate

/** One submission lane for both buttons, the app shortcut and UIKit. No worker, timer or screen owns it. */
internal class DailyAttendance(
    private val store: AttendanceStore,
    private val remote: AttendanceRemote,
    private val clock: AppClock,
    /** Null for an anonymous jar or a jar that has changed ahead of SessionRepository.sync(). */
    private val session: () -> SessionState?,
    private val knownUid: () -> Long?,
    /** Must bypass the profile cache. selfUid alone may still name yesterday's login. */
    private val freshUid: suspend () -> Long,
    override val supportsAutomatic: Boolean,
) : AttendanceRepository {
    private val lane = Mutex()
    private val settingsLock = Mutex()
    private val consentRevision = MutableStateFlow(0L)
    private val refusalRevision = MutableStateFlow(0L)
    private val visible = MutableStateFlow(Visibility(active = !supportsAutomatic, revision = 0L))
    private var automaticJob: Job? = null
    private val verified = MutableStateFlow<Pair<SessionState, Long>?>(null)
    private val latest = MutableStateFlow<AttendanceStatus?>(null)
    override val status = latest.asStateFlow()
    private data class Visibility(val active: Boolean, val revision: Long)
    private data class Ticket(val stamp: SessionState, val date: LocalDate, val visibility: Visibility?, val consent: Long?, val refusal: Long)

    override fun activeGeneration() = session()?.takeIf { it.isSignedIn }?.generation

    override fun isCurrent(status: AttendanceStatus): Boolean =
        activeGeneration() == status.owner.generation && knownUid() == status.owner.uid && status.date == clock.attendanceDate()

    override fun mode(uid: Long) = store.mode(uid)

    override suspend fun setMode(owner: AttendanceOwner, mode: AttendanceMode?): Boolean {
        if (!supportsAutomatic || owner.uid <= 0 || owner.generation != activeGeneration() || knownUid() != owner.uid) return false
        // Invalidates an auto read/submit even if the reader turns OFF then back ON before it returns.
        consentRevision.update { it + 1 }
        return settingsLock.withLock {
            val ticket = ticket(owner.generation, write = true) ?: return@withLock false
            if (mode != null && resolveUid(ticket, force = false) != owner.uid) return@withLock false
            if (!current(ticket, owner.uid)) return@withLock false
            store.setMode(owner.uid, mode)
            current(ticket, owner.uid)
        }
    }

    /** Called synchronously by UIKit on activation *and* resignation. Captures identity before scheduling. */
    override fun foreground(active: Boolean, scope: CoroutineScope) {
        if (!supportsAutomatic || visible.value.active == active) return
        visible.update { Visibility(active, it.revision + 1) }
        automaticJob?.cancel()
        if (!active) return
        val ticket = ticket(activeGeneration(), write = true, automatic = true) ?: return
        automaticJob = scope.launch {
            // Preference/storage errors fail closed too; no automatic error UI while reading a thread.
            runCatchingExceptCancellation {
                if (store.anyEnabled()) run(ticket, expected = null, manualMode = null)
            }
        }
    }

    override suspend fun check(owner: AttendanceOwner): AttendanceStatus? {
        val ticket = ticket(owner.generation, write = false) ?: return null
        return run(ticket, owner.uid, manualMode = null)
    }

    override suspend fun manual(generation: Int, uid: Long?, mode: AttendanceMode): AttendanceStatus? {
        val ticket = ticket(generation, write = true) ?: return null
        return run(ticket, uid, mode)
    }

    private fun ticket(generation: Int?, write: Boolean, automatic: Boolean = false): Ticket? {
        val stamp = session()?.takeIf { it.isSignedIn && it.generation == generation } ?: return null
        val visibility = if (write) visible.value.takeIf { it.active } ?: return null else null
        return Ticket(stamp, clock.attendanceDate(), visibility, if (automatic) consentRevision.value else null, refusalRevision.value)
    }

    private fun current(ticket: Ticket, uid: Long? = null): Boolean =
        (ticket.visibility == null || visible.value == ticket.visibility) &&
            (ticket.consent == null || (consentRevision.value == ticket.consent && !settingsLock.isLocked)) &&
            session() == ticket.stamp && clock.attendanceDate() == ticket.date && (uid == null || knownUid() == uid)

    private suspend fun resolveUid(ticket: Ticket, force: Boolean): Long? {
        if (!current(ticket)) return null
        if (!force) verified.value?.let { (stamp, uid) -> if (stamp == ticket.stamp && knownUid() == uid) return uid }
        val uid = freshUid()
        if (uid <= 0 || !current(ticket, uid)) return null
        verified.value = ticket.stamp to uid
        return uid
    }

    private suspend fun run(ticket: Ticket, expected: Long?, manualMode: AttendanceMode?): AttendanceStatus? = lane.withLock {
        if (!current(ticket)) return@withLock null
        // Safe fast path: this can only *avoid* a write, and only for the freshly verified login
        // that produced the one-way receipt. Never use selfUid by itself to skip verification.
        latest.value?.takeIf { cached ->
            cached.hasSignedIn && cached.date == ticket.date && cached.owner.generation == ticket.stamp.generation &&
                (expected == null || expected == cached.owner.uid) && verified.value == (ticket.stamp to cached.owner.uid) && current(ticket, cached.owner.uid)
        }?.let { return@withLock it }
        val uid = try {
            resolveUid(ticket, force = ticket.visibility != null)
        } catch (failure: Exception) {
            // Only show the failure to the same page that asked. Never use a cached uid to authorize a POST.
            val answer = attendanceAnswer { throw failure }
            return@withLock expected?.takeIf { current(ticket, it) }?.let { publish(ticket, it, answer) }
        } ?: return@withLock null
        if (expected != null && uid != expected) return@withLock null
        val owner = AttendanceOwner(uid, ticket.stamp.generation)
        val valid = { current(ticket, uid) }
        val mode = if (ticket.consent != null) store.mode(uid).first() ?: return@withLock null else manualMode
        if (!valid()) return@withLock null
        val prior = latest.value?.takeIf { it.owner == owner && it.date == ticket.date }
        if (prior?.hasSignedIn == true) return@withLock prior

        val read = attendanceAnswer { remote.read(owner, ticket.date, valid) }
        if (!valid()) return@withLock null
        if (read.outcome == AttendanceOutcome.SIGNED) return@withLock publish(ticket, uid, read)
        val attempt = store.attempt(uid, ticket.date)
        // A tap queued before the refusal was known is not informed consent to retry it.
        val canRetry = manualMode != null && ticket.refusal == refusalRevision.value
        val answer = when {
            attempt == AttendanceAttempt.RESERVED -> pendingRead(read, prior?.answer)

            attempt == AttendanceAttempt.DECLINED && !canRetry -> if (read == unsigned && ticket.consent != null) refused else read

            read != unsigned || mode == null -> read

            !valid() -> return@withLock null

            !store.reserve(uid, ticket.date, if (ticket.consent != null) mode else null, retryDeclined = canRetry) -> unconfirmed

            else -> {
                // DataStore persistence suspended; a different account, day, app activation or choice
                // now means leave the marker alone and stop. Never move a late receipt to a new owner.
                if (ticket.consent != null && store.mode(uid).first() != mode) return@withLock null
                if (!valid()) return@withLock null
                val response = attendanceAnswer { remote.submit(mode, valid) }
                if (!valid()) return@withLock null
                if (response == unknown || response == unconfirmed) {
                    pendingRead(attendanceAnswer { remote.read(owner, ticket.date, valid) }, null)
                } else {
                    if (response == refused || response == verification || response == loginRequired) {
                        store.declined(uid, ticket.date)
                        refusalRevision.update { it + 1 }
                    }
                    response
                }
            }
        }
        publish(ticket, uid, answer)
    }

    private fun publish(ticket: Ticket, uid: Long, answer: AttendanceAnswer): AttendanceStatus? {
        if (!current(ticket, uid)) return null
        return AttendanceStatus(AttendanceOwner(uid, ticket.stamp.generation), ticket.date, answer).also { latest.value = it }
    }

    private fun pendingRead(read: AttendanceAnswer, prior: AttendanceAnswer?): AttendanceAnswer = when (read.outcome) {
        AttendanceOutcome.UNSIGNED, AttendanceOutcome.UNKNOWN -> prior?.takeIf { it == refused || it == verification || it == loginRequired } ?: unconfirmed
        else -> read
    }
}
