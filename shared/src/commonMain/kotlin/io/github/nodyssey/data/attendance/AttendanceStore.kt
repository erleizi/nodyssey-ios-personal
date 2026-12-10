package io.github.nodyssey.data.attendance

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.nodyssey.data.AttendanceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

internal enum class AttendanceAttempt { NONE, RESERVED, DECLINED }

/** No cookie, response body, fingerprint or gain on disk. Keys are scoped to a site and uid. */
internal interface AttendanceStore {
    fun mode(uid: Long): Flow<AttendanceMode?>
    suspend fun anyEnabled(): Boolean
    suspend fun setMode(uid: Long, mode: AttendanceMode?)
    suspend fun attempt(uid: Long, date: LocalDate): AttendanceAttempt

    /** Persist before POST. Only a new explicit manual request can replace a definite refusal. */
    suspend fun reserve(uid: Long, date: LocalDate, automaticMode: AttendanceMode?, retryDeclined: Boolean = false): Boolean
    suspend fun declined(uid: Long, date: LocalDate)
}

internal class PreferencesAttendanceStore(
    private val preferences: DataStore<Preferences>,
    private val site: String,
) : AttendanceStore {
    private val modePrefix = "attendance_auto_${site}_mode_"
    private fun modeKey(uid: Long) = stringPreferencesKey("$modePrefix$uid")
    private fun dayKey(uid: Long) = stringPreferencesKey("attendance_${site}_attempt_day_$uid")
    private fun declinedKey(uid: Long) = stringPreferencesKey("attendance_${site}_declined_day_$uid")
    private fun decode(value: Any?) = AttendanceMode.entries.firstOrNull { it.name == value }

    override fun mode(uid: Long): Flow<AttendanceMode?> = preferences.data.map { decode(it[modeKey(uid)]) }.distinctUntilChanged()

    override suspend fun anyEnabled(): Boolean = preferences.data.first().asMap().any { (key, value) ->
        key.name.startsWith(modePrefix) && decode(value) != null
    }

    override suspend fun setMode(uid: Long, mode: AttendanceMode?) {
        require(uid > 0)
        preferences.edit { prefs ->
            if (mode == null) prefs.remove(modeKey(uid)) else prefs[modeKey(uid)] = mode.name
        }
    }

    private fun Preferences.attemptFor(uid: Long, date: LocalDate): AttendanceAttempt {
        val last = this[dayKey(uid)] ?: return AttendanceAttempt.NONE
        val lastDay = runCatching { LocalDate.parse(last) }.getOrNull() ?: return AttendanceAttempt.RESERVED
        return when {
            lastDay < date -> AttendanceAttempt.NONE
            lastDay == date && this[declinedKey(uid)] == last -> AttendanceAttempt.DECLINED
            else -> AttendanceAttempt.RESERVED // including a clock moved backwards
        }
    }

    override suspend fun attempt(uid: Long, date: LocalDate) = preferences.data.first().attemptFor(uid, date)

    override suspend fun reserve(uid: Long, date: LocalDate, automaticMode: AttendanceMode?, retryDeclined: Boolean): Boolean {
        var reserved = false
        preferences.edit { prefs ->
            val attempt = prefs.attemptFor(uid, date)
            if ((attempt == AttendanceAttempt.NONE || (attempt == AttendanceAttempt.DECLINED && automaticMode == null && retryDeclined)) &&
                (automaticMode == null || decode(prefs[modeKey(uid)]) == automaticMode)
            ) {
                prefs[dayKey(uid)] = date.toString()
                prefs.remove(declinedKey(uid))
                reserved = true
            }
        }
        return reserved
    }

    override suspend fun declined(uid: Long, date: LocalDate) {
        preferences.edit { prefs -> if (prefs[dayKey(uid)] == date.toString()) prefs[declinedKey(uid)] = date.toString() }
    }
}
