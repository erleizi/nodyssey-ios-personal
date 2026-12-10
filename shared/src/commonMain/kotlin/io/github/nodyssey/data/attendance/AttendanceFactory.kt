package io.github.nodyssey.data.attendance

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.net.JsonSource
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers

fun createAttendanceRepository(
    session: SessionRepository,
    profiles: ProfileRepository,
    preferences: DataStore<Preferences>,
    source: JsonSource,
    dispatchers: AppDispatchers,
    clock: AppClock,
    supportsAutomatic: Boolean,
): AttendanceRepository = DailyAttendance(
    store = PreferencesAttendanceStore(preferences, ActiveSite.current.storedValue),
    remote = NetworkAttendanceRemote(source, dispatchers),
    clock = clock,
    session = {
        // peek is deliberately non-publishing: a WebView may have changed the jar before sync().
        session.state.value.takeIf { it.isSignedIn && session.peek() == it }
    },
    knownUid = { profiles.selfUid.value },
    freshUid = { profiles.profile(refresh = true).uid },
    supportsAutomatic = supportsAutomatic,
)
