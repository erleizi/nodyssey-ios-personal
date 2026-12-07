package io.github.nodyssey.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Real preference transactions and restart, not a fake store echoing setter inputs. */
class PersonalCommentStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private fun entry(postId: Long = 42, floor: Int = 3, commentId: Long? = 103, time: Long = 100) =
        CommentBookmark(postId, floor, commentId, 1, "thread", "author", "body", time)

    @Test
    fun `concurrent thread writes survive restart and do not replace unrelated preferences`() =
        runTest {
            val file = File(temporary.root, "personal.preferences_pb")
            val scope = CoroutineScope(coroutineContext + Job())
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
            val sentinel = stringPreferencesKey("existing_post_collections")
            dataStore.edit { it[sentinel] = "untouched" }
            val store = PreferencesCommentBookmarkStore(dataStore)
            (1L..12L).map { id -> async { store.save(entry(postId = id, time = id)) } }.awaitAll()
            scope.coroutineContext[Job]!!.cancelAndJoin()

            val restored = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
            assertEquals((12L downTo 1L).toList(), PreferencesCommentBookmarkStore(restored).bookmarks.first().map { it.postId })
            assertEquals("untouched", restored.data.first()[sentinel])
        }

    @Test
    fun `floor fallback is promoted to id and later moved floor updates the same bookmark`() =
        runTest {
            val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(temporary.root, "personal.preferences_pb") }
            val store = PreferencesCommentBookmarkStore(dataStore)
            store.save(entry(commentId = null, time = 10))
            store.save(entry(commentId = 103, time = 20))
            store.save(entry(floor = 8, commentId = 103, time = 30).copy(excerpt = "edited"))
            // Another real comment now occupies the old floor; its different server id is distinct.
            store.save(entry(floor = 3, commentId = 104, time = 40))
            assertEquals(listOf(104L, 103L), store.bookmarks.first().map { it.commentId })
            val moved = store.bookmarks.first().single { it.commentId == 103L }
            assertEquals(8, moved.floor)
            assertEquals(10L, moved.savedAtMillis)
            store.remove(entry(floor = 3, commentId = 103))
            assertEquals(listOf(104L), store.bookmarks.first().map { it.commentId })
        }

    @Test
    fun `same numeric comment id on another post is neither deduplicated nor removed`() =
        runTest {
            val store = PreferencesCommentBookmarkStore(
                PreferenceDataStoreFactory.create(scope = backgroundScope) { File(temporary.root, "personal.preferences_pb") },
            )
            store.save(entry(postId = 42))
            store.save(entry(postId = 43))
            store.remove(entry(postId = 42))
            assertEquals(listOf(43L), store.bookmarks.first().map { it.postId })
        }

    @Test
    fun `future or corrupt library is never overwritten by a save or removal`() =
        runTest {
            val dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(temporary.root, "personal.preferences_pb") }
            val store = PreferencesCommentBookmarkStore(dataStore)
            val key = stringPreferencesKey("personal_comment_bookmarks_v1")
            for (payload in listOf("{\"version\":2,\"entries\":[]}", "{broken")) {
                dataStore.edit { it[key] = payload }
                assertTrue(store.bookmarks.first().isEmpty())
                var saved = false
                try {
                    store.save(entry())
                    saved = true
                } catch (_: IllegalArgumentException) {
                    // Serialization failure.
                } catch (_: IllegalStateException) {
                    // Unsupported version.
                }
                assertFalse(saved)
                var removed = false
                try {
                    store.remove(entry())
                    removed = true
                } catch (_: IllegalArgumentException) {
                    // Serialization failure.
                } catch (_: IllegalStateException) {
                    // Unsupported version.
                }
                assertFalse(removed)
                assertEquals(payload, dataStore.data.first()[key])
            }
        }

    @Test
    fun `excerpt is bounded and order is preserved across a fresh DataStore instance`() =
        runTest {
            val file = File(temporary.root, "personal.preferences_pb")
            val scope = CoroutineScope(coroutineContext + Job())
            val store = PreferencesCommentBookmarkStore(PreferenceDataStoreFactory.create(scope = scope) { file })
            store.save(entry().copy(excerpt = "  " + "x".repeat(1000) + "  "))
            scope.coroutineContext[Job]!!.cancelAndJoin()
            val restored = PreferencesCommentBookmarkStore(PreferenceDataStoreFactory.create(scope = backgroundScope) { file })
            assertEquals("x".repeat(360), restored.bookmarks.first().single().excerpt)
        }
}
