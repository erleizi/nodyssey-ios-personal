package io.github.nodyssey.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class QuickPhraseStoreTest {
    private val directory = Files.createTempDirectory("quick-phrases").toFile().apply { deleteOnExit() }

    private fun preferences(scope: CoroutineScope) = PreferenceDataStoreFactory.create(scope = scope) {
        File(directory, "personal.preferences_pb")
    }

    @Test
    fun `unicode bodies edits order and removal survive closing the real preferences file`() = runTest {
        val firstRun = CoroutineScope(coroutineContext + Job())
        val store = PreferencesQuickPhraseStore(preferences(firstRun))
        assertTrue(store.save(title = "问候👋", body = "  你好👩🏽‍💻\n第二行 e\u0301  "))
        assertTrue(store.save(title = "第二条", body = "保留前后空格 "))
        val ids = store.phrases.first().map { it.id }
        assertTrue(store.save(ids[0], "改名", "  你好👩🏽‍💻\n第二行 e\u0301  "))
        assertTrue(store.save(title = "第三条", body = "\n尾行🙂\n"))
        val removed = store.phrases.first().last().id
        store.move(ids[1], Int.MIN_VALUE)
        store.remove(removed)
        val expected = store.phrases.first()
        firstRun.coroutineContext[Job]!!.cancelAndJoin()

        val restored = PreferencesQuickPhraseStore(preferences(backgroundScope)).phrases.first()
        assertEquals(expected, restored)
        assertEquals(listOf("第二条", "改名"), restored.map { it.title })
        assertEquals("  你好👩🏽‍💻\n第二行 e\u0301  ", restored.last().body)
    }

    @Test
    fun `one invalid stored row does not hide valid phrases or duplicate their ids`() = runTest {
        val backing = preferences(backgroundScope)
        backing.edit {
            it[PreferencesQuickPhraseStore.KEY] = """{"version":1,"entries":[
                {"id":4,"title":"yes","body":"🙂\n"},
                {"id":"wrong","title":"broken","body":"bad"},
                {"id":4,"title":"duplicate","body":"bad"},
                {"id":-1,"title":"negative","body":"bad"},
                {"id":5,"title":"empty","body":" "}
            ]}"""
        }
        val store = PreferencesQuickPhraseStore(backing)
        assertEquals(listOf(QuickPhrase(4, "yes", "🙂\n")), store.phrases.first())
        backing.edit { it[PreferencesQuickPhraseStore.KEY] = "not json" }
        assertEquals(emptyList<QuickPhrase>(), store.phrases.first())
        assertTrue(store.save(title = "recovered", body = "text"))
        assertEquals(listOf("recovered"), store.phrases.first().map { it.title })
    }

    @Test
    fun `deleting newest phrase never reuses its id after sorting and restart`() = runTest {
        val firstRun = CoroutineScope(coroutineContext + Job())
        val store = PreferencesQuickPhraseStore(preferences(firstRun))
        assertTrue(store.save(title = "one", body = "first"))
        assertTrue(store.save(title = "two", body = "second"))
        val removedId = store.phrases.first().last().id
        store.remove(removedId)
        store.move(store.phrases.first().first().id, 1)
        firstRun.coroutineContext[Job]!!.cancelAndJoin()
        val restored = PreferencesQuickPhraseStore(preferences(backgroundScope))
        assertTrue(restored.save(title = "new", body = "do not overwrite"))
        val before = restored.phrases.first()
        assertTrue(before.last().id > removedId)
        assertFalse(restored.save(removedId, "stale editor", "wrong replacement"))
        assertEquals(before, restored.phrases.first())
    }

    @Test
    fun `simultaneous saves are atomic and missing edits never resurrect a deleted phrase`() = runTest {
        val store = PreferencesQuickPhraseStore(preferences(backgroundScope))
        val jobs = (1..20).map { index -> launch { assertTrue(store.save(title = "$index", body = "body $index")) } }
        jobs.forEach { it.join() }
        val all = store.phrases.first()
        assertEquals(20, all.map { it.id }.distinct().size)
        val removed = all.first().id
        store.remove(removed)
        assertFalse(store.save(removed, "stale editor", "do not restore"))
        store.move(removed, 1)
        assertEquals(19, store.phrases.first().size)
        assertFalse(store.save(title = "invalid", body = " "))
        assertFalse(store.save(title = "too long", body = "🙂".repeat(QuickPhraseStore.MAX_BODY_LENGTH)))
    }
}
