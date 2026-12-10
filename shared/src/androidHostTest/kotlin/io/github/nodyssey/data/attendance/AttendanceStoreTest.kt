package io.github.nodyssey.data.attendance

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.nodyssey.data.AttendanceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AttendanceStoreTest {
    @Test
    fun `unrecognised or absent preferences can never opt an account in`() = runTest {
        val file = Files.createTempDirectory("attendance-off").resolve("test.preferences_pb").toFile()
        val ds = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
        val prefs = PreferencesAttendanceStore(ds, "A")
        ds.edit { it[stringPreferencesKey("attendance_auto_A_mode_11")] = "true" }
        assertFalse(prefs.anyEnabled())
        assertNull(prefs.mode(11).first())
        assertFalse(prefs.reserve(11, today, AttendanceMode.FIXED_FIVE))
        prefs.setMode(22, AttendanceMode.FIXED_FIVE)
        assertFalse(PreferencesAttendanceStore(ds, "B").anyEnabled())
        assertNull(PreferencesAttendanceStore(ds, "B").mode(22).first())
        assertTrue(prefs.anyEnabled())
        assertNull(prefs.mode(11).first())
        assertFalse(prefs.reserve(22, today, AttendanceMode.RANDOM))
    }

    @Test
    fun `reopening preferences preserves owner mode and uncertain attempt without locking another uid or tomorrow`() = runTest {
        val file = Files.createTempDirectory("attendance-restart").resolve("test.preferences_pb").toFile()
        val writerScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val writer = PreferencesAttendanceStore(PreferenceDataStoreFactory.create(scope = writerScope) { file }, "A")
        try {
            writer.setMode(11, AttendanceMode.RANDOM)
            assertTrue(writer.reserve(11, today, AttendanceMode.RANDOM))
            writer.setMode(11, null)
            writer.setMode(11, AttendanceMode.FIXED_FIVE)
        } finally {
            writerScope.coroutineContext[Job]!!.cancelAndJoin()
        }
        val restored = PreferencesAttendanceStore(PreferenceDataStoreFactory.create(scope = backgroundScope) { file }, "A")
        assertEquals(AttendanceMode.FIXED_FIVE, restored.mode(11).first())
        assertNull(restored.mode(22).first())
        assertFalse(restored.reserve(11, today, AttendanceMode.FIXED_FIVE))
        assertFalse(restored.reserve(11, today, null))
        assertTrue(restored.reserve(22, today, null))
        restored.declined(22, today)
        assertEquals(AttendanceAttempt.DECLINED, restored.attempt(22, today))
        assertFalse(restored.reserve(22, today, null))
        assertTrue(restored.reserve(22, today, null, retryDeclined = true))
        assertFalse(restored.reserve(22, today, null, retryDeclined = true))
        assertTrue(restored.reserve(11, LocalDate(2025, 7, 30), AttendanceMode.FIXED_FIVE))
    }

    private val today = LocalDate(2025, 7, 29)
}
