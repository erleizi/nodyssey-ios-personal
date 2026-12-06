package io.github.nodyssey.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PersonalReadingSettingsTest {
    @Test
    fun `old preferences keep the original reading layout and motion`() = runTest {
        val store = store(backgroundScope)
        // A populated pre-feature store, not just a fresh installation.
        store.edit {
            it[floatPreferencesKey("font_scale")] = 1.25f
            it[booleanPreferencesKey("eink_mode")] = true
        }

        val settings = SettingsRepository(store).settings.first()
        assertEquals(ReadingDensity.STANDARD, settings.readingDensity)
        assertEquals(1f, settings.bodyLineHeight)
        assertFalse(settings.reduceMotion)
        assertEquals(1.25f, settings.fontScale)
        assertTrue(settings.einkMode)
    }

    @Test
    fun `all reading preferences survive closing and reopening the store`() = runTest {
        val file = settingsFile()
        val writerScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val writer = SettingsRepository(store(writerScope, file))
        try {
            writer.setReadingDensity(ReadingDensity.RELAXED)
            writer.setBodyLineHeight(1.15f)
            writer.setReduceMotion(true)
        } finally {
            writerScope.coroutineContext[Job]!!.cancelAndJoin()
        }

        val restored = SettingsRepository(store(backgroundScope, file)).settings.first()
        assertEquals(ReadingDensity.RELAXED, restored.readingDensity)
        assertEquals(1.15f, restored.bodyLineHeight)
        assertTrue(restored.reduceMotion)
    }

    @Test
    fun `unknown stored densities fall back rather than changing the reading layout`() = runTest {
        val store = store(backgroundScope)
        val repository = SettingsRepository(store)
        listOf("future_density", "", "compact").forEach { invalid ->
            store.edit { it[stringPreferencesKey("reading_density")] = invalid }
            assertEquals(ReadingDensity.STANDARD, repository.settings.first().readingDensity)
        }
    }

    @Test
    fun `line height clamps writes and reads and preserves in-range values`() = runTest {
        val store = store(backgroundScope)
        val repository = SettingsRepository(store)
        val cases = listOf(
            -2f to SettingsRepository.MIN_BODY_LINE_HEIGHT,
            5f to SettingsRepository.MAX_BODY_LINE_HEIGHT,
            SettingsRepository.MIN_BODY_LINE_HEIGHT to SettingsRepository.MIN_BODY_LINE_HEIGHT,
            SettingsRepository.MAX_BODY_LINE_HEIGHT to SettingsRepository.MAX_BODY_LINE_HEIGHT,
            1.13f to 1.13f,
        )
        cases.forEach { (input, expected) ->
            repository.setBodyLineHeight(input)
            assertEquals(expected, repository.settings.first().bodyLineHeight)
            store.edit { it[floatPreferencesKey("body_line_height")] = input }
            assertEquals(expected, repository.settings.first().bodyLineHeight)
        }
    }

    @Test
    fun `non-finite line heights fall back on both write and read`() = runTest {
        val store = store(backgroundScope)
        val repository = SettingsRepository(store)
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { invalid ->
            repository.setBodyLineHeight(invalid)
            assertEquals(1f, repository.settings.first().bodyLineHeight)
            store.edit { it[floatPreferencesKey("body_line_height")] = invalid }
            assertEquals(1f, repository.settings.first().bodyLineHeight)
        }
    }

    @Test
    fun `reading changes never overwrite font size theme or e-ink`() = runTest {
        val repository = SettingsRepository(store(backgroundScope))
        repository.setFontScale(1.25f)
        repository.setThemeMode(ThemeMode.DARK)
        repository.setEinkMode(true)
        repository.setReadingDensity(ReadingDensity.COMPACT)
        repository.setBodyLineHeight(1.2f)
        repository.setReduceMotion(true)
        repository.setReduceMotion(false)

        val settings = repository.settings.first()
        assertEquals(1.25f, settings.fontScale)
        assertEquals(ThemeMode.DARK, settings.themeMode)
        assertTrue(settings.einkMode)
        assertFalse(settings.reduceMotion)
        assertEquals(ReadingDensity.COMPACT, settings.readingDensity)
        assertEquals(1.2f, settings.bodyLineHeight)
    }

    private fun store(scope: CoroutineScope, file: File = settingsFile()): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) { file }

    private fun settingsFile(): File =
        File(Files.createTempDirectory("nodyssey-reading-settings").toFile().apply { deleteOnExit() }, "settings.preferences_pb")
}
