package io.github.nodyssey.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.IOException

/** A device-local pointer and short snapshot, independent of the site's post collections. */
@Serializable
data class CommentBookmark(
    val postId: Long,
    val floor: Int,
    val commentId: Long? = null,
    val page: Int,
    val threadTitle: String,
    val authorName: String,
    val excerpt: String,
    val savedAtMillis: Long,
) {
    val key: String get() = "$postId:${commentId?.let { "id:$it" } ?: "floor:$floor"}"

    /** Prefer server identity. A floor-only legacy entry can be promoted once its id is known. */
    fun isSameComment(other: CommentBookmark): Boolean =
        postId == other.postId &&
            if (commentId != null && other.commentId != null) commentId == other.commentId else floor == other.floor

    internal fun normalized(): CommentBookmark {
        require(postId > 0 && floor > 0 && page > 0 && (commentId == null || commentId > 0))
        return copy(
            threadTitle = threadTitle.trim().take(300),
            authorName = authorName.trim().take(100),
            excerpt = excerpt.trim().take(360),
        )
    }
}

interface CommentBookmarkStore {
    val bookmarks: Flow<List<CommentBookmark>>

    suspend fun save(bookmark: CommentBookmark)

    suspend fun remove(bookmark: CommentBookmark)
}

/** Backward-compatible dependency for previews and shells which have not wired persistence yet. */
object NoCommentBookmarks : CommentBookmarkStore {
    override val bookmarks: Flow<List<CommentBookmark>> = flowOf(emptyList())

    override suspend fun save(bookmark: CommentBookmark) = Unit

    override suspend fun remove(bookmark: CommentBookmark) = Unit
}

/**
 * Use the shell's EXISTING preferences DataStore (never construct a second one for the same file).
 * DataStore.edit serializes read/modify/write, including writes from different thread destinations.
 * Only this key is changed; user notes, post collections and other preferences are untouched.
 */
class PreferencesCommentBookmarkStore(
    private val dataStore: DataStore<Preferences>,
) : CommentBookmarkStore {
    private val json = Json { ignoreUnknownKeys = true }

    override val bookmarks: Flow<List<CommentBookmark>> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { preferences ->
                // An unreadable/future payload must not take down offline thread reading. Writes
                // below deliberately do NOT use this fallback: never replace an unreadable library.
                try {
                    decode(preferences[KEY]).entries
                } catch (_: IllegalArgumentException) {
                    emptyList()
                } catch (_: IllegalStateException) {
                    emptyList()
                }
            }.distinctUntilChanged()

    override suspend fun save(bookmark: CommentBookmark) {
        val normalized = bookmark.normalized()
        dataStore.edit { preferences ->
            val current = decode(preferences[KEY])
            val previous = current.entries.firstOrNull { it.isSameComment(normalized) }
            val entry = normalized.copy(savedAtMillis = previous?.savedAtMillis ?: normalized.savedAtMillis)
            val entries = (current.entries.filterNot { it.isSameComment(entry) } + entry).sortedByDescending { it.savedAtMillis }
            preferences[KEY] = json.encodeToString(CommentBookmarkLibrary(entries = entries))
        }
    }

    override suspend fun remove(bookmark: CommentBookmark) {
        dataStore.edit { preferences ->
            val current = decode(preferences[KEY])
            preferences[KEY] = json.encodeToString(current.copy(entries = current.entries.filterNot { it.isSameComment(bookmark) }))
        }
    }

    private fun decode(encoded: String?): CommentBookmarkLibrary {
        if (encoded == null) return CommentBookmarkLibrary()
        val library = json.decodeFromString<CommentBookmarkLibrary>(encoded)
        check(library.version == 1) { "Unsupported comment bookmark library version" }
        library.entries.forEach { it.normalized() }
        return library
    }

    companion object {
        private val KEY = stringPreferencesKey("personal_comment_bookmarks_v1")
    }
}

@Serializable
private data class CommentBookmarkLibrary(
    val version: Int = 1,
    val entries: List<CommentBookmark> = emptyList(),
)
