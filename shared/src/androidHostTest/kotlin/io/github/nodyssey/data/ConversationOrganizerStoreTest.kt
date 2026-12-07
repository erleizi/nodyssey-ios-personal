package io.github.nodyssey.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ConversationOrganizerStoreTest {
    private val directory = Files.createTempDirectory("conversation-pins").toFile().apply { deleteOnExit() }

    private fun preferences(scope: CoroutineScope) = PreferenceDataStoreFactory.create(scope = scope) {
        File(directory, "personal.preferences_pb")
    }

    @Test
    fun `pinning arbitrary contacts survives restart and unpin is durable`() = runTest {
        val firstRun = CoroutineScope(coroutineContext + Job())
        val store = PreferencesConversationOrganizerStore(preferences(firstRun))
        store.pin(PinnedConversation(7, "尚无私信👋"))
        store.pin(PinnedConversation(9, "other"))
        store.pin(PinnedConversation(7, "新昵称👩🏽‍💻"))
        store.unpin(9)
        firstRun.coroutineContext[Job]!!.cancelAndJoin()

        val secondRun = CoroutineScope(coroutineContext + Job())
        val restored = PreferencesConversationOrganizerStore(preferences(secondRun))
        assertEquals(listOf(PinnedConversation(7, "新昵称👩🏽‍💻")), restored.pins.first())
        restored.unpin(7)
        secondRun.coroutineContext[Job]!!.cancelAndJoin()
        assertEquals(emptyList<PinnedConversation>(), PreferencesConversationOrganizerStore(preferences(backgroundScope)).pins.first())
    }

    @Test
    fun `corrupt duplicate and invalid uid pins cannot hide a valid contact`() = runTest {
        val backing = preferences(backgroundScope)
        backing.edit {
            it[PreferencesConversationOrganizerStore.KEY] = """{"version":1,"entries":[
                {"uid":3,"userName":"有效🙂"}, {"uid":"bad","userName":"bad"},
                {"uid":3,"userName":"duplicate"}, {"uid":0,"userName":"invalid"}
            ]}"""
        }
        val store = PreferencesConversationOrganizerStore(backing)
        assertEquals(listOf(PinnedConversation(3, "有效🙂")), store.pins.first())
        backing.edit { it[PreferencesConversationOrganizerStore.KEY] = "{" }
        assertEquals(emptyList<PinnedConversation>(), store.pins.first())
        store.pin(PinnedConversation(8, "recovered"))
        assertEquals(listOf(8L), store.pins.first().map { it.uid })
    }
}
