package io.github.nodyssey.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.longOrNull
import okio.IOException

/** Local reply templates. Body whitespace and Unicode are preserved verbatim. */
@Serializable
data class QuickPhrase(val id: Long, val title: String, val body: String)

/** Repository-facing contract; UI never opens a preferences file. */
interface QuickPhraseStore {
    val phrases: Flow<List<QuickPhrase>>

    /** Null [id] creates; an existing id edits in place. False means invalid, missing or full. */
    suspend fun save(id: Long? = null, title: String, body: String): Boolean

    suspend fun remove(id: Long)

    /** Moves one entry by [delta], clamped to the list's ends. */
    suspend fun move(id: Long, delta: Int)

    companion object {
        const val MAX_PHRASES = 100
        const val MAX_TITLE_LENGTH = 80
        const val MAX_BODY_LENGTH = 10_000
    }
}

/** Shares the application's existing preferences DataStore; do not open a second one for its file. */
class PreferencesQuickPhraseStore(private val dataStore: DataStore<Preferences>) : QuickPhraseStore {
    private val json = Json { ignoreUnknownKeys = true }

    override val phrases: Flow<List<QuickPhrase>> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { decode(it[KEY]) }
        .distinctUntilChanged()

    override suspend fun save(id: Long?, title: String, body: String): Boolean {
        val name = title.trim()
        if (!valid(name, body)) return false
        var saved = false
        dataStore.edit { preferences ->
            val current = decode(preferences[KEY]).toMutableList()
            val index = id?.let { target -> current.indexOfFirst { it.id == target } }
            if (index != null && index < 0) return@edit
            if (index == null && current.size >= QuickPhraseStore.MAX_PHRASES) return@edit
            val nextId = nextId(preferences[KEY], current)
            val phraseId = id ?: nextId
            if (phraseId <= 0 || (id == null && phraseId == Long.MAX_VALUE)) return@edit
            val phrase = QuickPhrase(phraseId, name, body)
            if (index == null) current.add(phrase) else current[index] = phrase
            preferences[KEY] = json.encodeToString(QuickPhraseRecord(entries = current, nextId = if (id == null) nextId + 1 else nextId))
            saved = true
        }
        return saved
    }

    override suspend fun remove(id: Long) {
        dataStore.edit { preferences ->
            val current = decode(preferences[KEY])
            preferences[KEY] = json.encodeToString(
                QuickPhraseRecord(
                    entries = current.filterNot { it.id == id },
                    nextId = nextId(preferences[KEY], current),
                ),
            )
        }
    }

    override suspend fun move(id: Long, delta: Int) {
        dataStore.edit { preferences ->
            val current = decode(preferences[KEY]).toMutableList()
            val from = current.indexOfFirst { it.id == id }
            if (from < 0) return@edit
            val to = (from.toLong() + delta).coerceIn(0L, current.lastIndex.toLong()).toInt()
            current.add(to, current.removeAt(from))
            preferences[KEY] = json.encodeToString(QuickPhraseRecord(entries = current, nextId = nextId(preferences[KEY], current)))
        }
    }

    /** Persist a monotonic id so a stale editor can never edit a newly-created replacement. */
    private fun nextId(encoded: String?, current: List<QuickPhrase>): Long {
        val largest = current.maxOfOrNull { it.id } ?: 0L
        val minimum = if (largest == Long.MAX_VALUE) Long.MAX_VALUE else largest + 1L
        val stored = encoded?.let { value ->
            runCatching {
                val record = json.parseToJsonElement(value) as? JsonObject
                (record?.get("nextId") as? JsonPrimitive)?.longOrNull
            }.getOrNull()
        }
        return maxOf(minimum, stored?.takeIf { it > 0L } ?: 1L)
    }

    private fun decode(encoded: String?): List<QuickPhrase> {
        if (encoded.isNullOrBlank()) return emptyList()
        // Decode rows independently: one malformed record must not hide every other template.
        val entries = runCatching { (json.parseToJsonElement(encoded) as? JsonObject)?.get("entries") as? JsonArray }
            .getOrNull() ?: return emptyList()
        return entries.mapNotNull { element -> runCatching { json.decodeFromJsonElement<QuickPhrase>(element) }.getOrNull() }
            .filter { it.id > 0 && valid(it.title, it.body) }
            .distinctBy { it.id }
            .take(QuickPhraseStore.MAX_PHRASES)
    }

    private fun valid(title: String, body: String): Boolean =
        title.isNotBlank() && title.length <= QuickPhraseStore.MAX_TITLE_LENGTH &&
            body.isNotBlank() && body.length <= QuickPhraseStore.MAX_BODY_LENGTH

    companion object {
        internal val KEY = stringPreferencesKey("personal_quick_phrases_v1")
    }
}

@Serializable
private data class QuickPhraseRecord(
    val version: Int = 1,
    val entries: List<QuickPhrase>,
    val nextId: Long = 1L,
)
