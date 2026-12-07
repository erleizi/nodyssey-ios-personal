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
import kotlinx.serialization.json.decodeFromJsonElement
import okio.IOException

/** Only contact identity, never messages or a second copy of the reader's user notes. */
@Serializable
data class PinnedConversation(val uid: Long, val userName: String, val avatarUrl: String? = null)

/** Manual device-local pins. The site's system conversation is independent and cannot be unpinned. */
interface ConversationOrganizerStore {
    val pins: Flow<List<PinnedConversation>>

    /** Can pin a searched contact before the first message; repeat pin refreshes identity in place. */
    suspend fun pin(contact: PinnedConversation)

    suspend fun unpin(uid: Long)
}

/** Use the same preferences instance as settings, not another DataStore over the same file. */
class PreferencesConversationOrganizerStore(private val dataStore: DataStore<Preferences>) : ConversationOrganizerStore {
    private val json = Json { ignoreUnknownKeys = true }

    override val pins: Flow<List<PinnedConversation>> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { decode(it[KEY]) }
        .distinctUntilChanged()

    override suspend fun pin(contact: PinnedConversation) {
        if (!valid(contact)) return
        dataStore.edit { preferences ->
            val current = decode(preferences[KEY]).toMutableList()
            val index = current.indexOfFirst { it.uid == contact.uid }
            if (index < 0) current.add(contact) else current[index] = contact
            preferences[KEY] = json.encodeToString(ConversationOrganizerRecord(entries = current))
        }
    }

    override suspend fun unpin(uid: Long) {
        dataStore.edit { preferences ->
            preferences[KEY] = json.encodeToString(ConversationOrganizerRecord(entries = decode(preferences[KEY]).filterNot { it.uid == uid }))
        }
    }

    private fun decode(encoded: String?): List<PinnedConversation> {
        if (encoded.isNullOrBlank()) return emptyList()
        val entries = runCatching { (json.parseToJsonElement(encoded) as? JsonObject)?.get("entries") as? JsonArray }
            .getOrNull() ?: return emptyList()
        return entries.mapNotNull { element -> runCatching { json.decodeFromJsonElement<PinnedConversation>(element) }.getOrNull() }
            .filter(::valid)
            .distinctBy { it.uid }
    }

    private fun valid(contact: PinnedConversation): Boolean = contact.uid > 0 && contact.userName.isNotBlank()

    companion object {
        internal val KEY = stringPreferencesKey("personal_conversation_pins_v1")
    }
}

@Serializable
private data class ConversationOrganizerRecord(val version: Int = 1, val entries: List<PinnedConversation>)

/**
 * System rows first, then manual pins in pin order, then the server's remaining order unchanged.
 * Only explicit pins may produce a contact-only row: no private message is saved or recovered.
 */
fun organizeConversations(
    conversations: List<MessageConversation>,
    pins: List<PinnedConversation>,
    includeContacts: Boolean = true,
): List<MessageConversation> {
    val unique = conversations.distinctBy { it.uid }
    val byUid = unique.associateBy { it.uid }
    val system = unique.filter { it.isSystem }
    val pinned = pins.distinctBy { it.uid }.mapNotNull { contact ->
        val row = byUid[contact.uid]
        when {
            row?.isSystem == true -> null

            row != null -> row

            !includeContacts -> null

            else -> MessageConversation(
                uid = contact.uid,
                userName = contact.userName,
                avatarUrl = contact.avatarUrl,
                snippet = emptyList(),
                isSnippetMine = false,
                updatedAtMillis = null,
                updatedAtText = null,
                unreadCount = 0,
                isSystem = false,
            )
        }
    }
    val pinnedUids = pinned.mapTo(mutableSetOf()) { it.uid }
    return system + pinned + unique.filter { !it.isSystem && it.uid !in pinnedUids }
}

/** Literal, case-insensitive matching: symbols in a nickname or note are never regex syntax. */
fun filterConversations(
    conversations: List<MessageConversation>,
    query: String,
    notes: Map<Long, String>,
): List<MessageConversation> {
    val needle = query.trim()
    if (needle.isEmpty()) return conversations
    return conversations.filter {
        it.userName.contains(needle, ignoreCase = true) || it.uid.toString().contains(needle) ||
            notes[it.uid]?.contains(needle, ignoreCase = true) == true
    }
}
