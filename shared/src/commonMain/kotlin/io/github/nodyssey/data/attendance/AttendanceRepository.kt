package io.github.nodyssey.data.attendance

import io.github.nodyssey.data.AttendanceMode
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** A chooser, read or receipt belongs to the cookie generation that opened it, not just a uid. */
data class AttendanceOwner(val uid: Long, val generation: Int)

enum class AttendanceOutcome {
    SIGNED,
    UNSIGNED,
    UNKNOWN,

    /** A POST may already have landed. Only read-back is permitted for this account/day. */
    UNCONFIRMED,
    REFUSED,
    VERIFICATION_REQUIRED,
    LOGIN_REQUIRED,
}

data class AttendanceAnswer(val outcome: AttendanceOutcome, val gain: Int? = null)

data class AttendanceStatus(val owner: AttendanceOwner, val date: LocalDate, val answer: AttendanceAnswer) {
    val hasSignedIn: Boolean get() = answer.outcome == AttendanceOutcome.SIGNED
}

interface AttendanceRepository {
    val status: StateFlow<AttendanceStatus?>
    val supportsAutomatic: Boolean
    fun activeGeneration(): Int?
    fun isCurrent(status: AttendanceStatus): Boolean
    fun mode(uid: Long): Flow<AttendanceMode?>
    suspend fun setMode(owner: AttendanceOwner, mode: AttendanceMode?): Boolean
    suspend fun check(owner: AttendanceOwner): AttendanceStatus?

    /** A uid-less request is only for an explicit app shortcut launched before a profile loaded. */
    suspend fun manual(generation: Int, uid: Long?, mode: AttendanceMode): AttendanceStatus?
    fun foreground(active: Boolean, scope: CoroutineScope)
}

internal interface AttendanceRemote {
    suspend fun read(owner: AttendanceOwner, date: LocalDate, current: () -> Boolean): AttendanceAnswer
    suspend fun submit(mode: AttendanceMode, current: () -> Boolean): AttendanceAnswer
}

internal val signedWithoutGain = AttendanceAnswer(AttendanceOutcome.SIGNED)
internal val unsigned = AttendanceAnswer(AttendanceOutcome.UNSIGNED)
internal val unknown = AttendanceAnswer(AttendanceOutcome.UNKNOWN)
internal val unconfirmed = AttendanceAnswer(AttendanceOutcome.UNCONFIRMED)
internal val refused = AttendanceAnswer(AttendanceOutcome.REFUSED)
internal val verification = AttendanceAnswer(AttendanceOutcome.VERIFICATION_REQUIRED)
internal val loginRequired = AttendanceAnswer(AttendanceOutcome.LOGIN_REQUIRED)

internal suspend fun attendanceAnswer(block: suspend () -> AttendanceAnswer): AttendanceAnswer =
    runCatchingExceptCancellation { block() }.getOrElse { throwable ->
        when (val reason = (throwable as? SiteException)?.error) {
            is SiteError.Cloudflare -> verification
            SiteError.LoginRequired, SiteError.SessionUnrecognised -> loginRequired
            is SiteError.Http -> if (reason.statusCode == 401 || reason.statusCode == 403) loginRequired else unknown
            SiteError.RateLimited -> refused
            else -> unknown
        }
    }

private val siteZone = TimeZone.of("Asia/Shanghai")
internal fun Instant.attendanceDate(): LocalDate = toLocalDateTime(siteZone).date
internal fun AppClock.attendanceDate(): LocalDate = Instant.fromEpochMilliseconds(nowMillis()).attendanceDate()
