package io.github.nodyssey.data

import kotlin.test.Test
import kotlin.test.assertEquals

class ConversationOrganizationTest {
    private fun row(uid: Long, name: String = "member $uid", system: Boolean = false) = MessageConversation(
        uid = uid,
        userName = name,
        avatarUrl = null,
        snippet = emptyList(),
        isSnippetMine = false,
        updatedAtMillis = null,
        updatedAtText = null,
        unreadCount = 0,
        isSystem = system,
    )

    @Test
    fun `system pin stays first manual pins are stable and unpinned rows retain server order`() {
        val rows = listOf(row(8), row(5), row(1, system = true), row(3), row(7))
        val pins = listOf(PinnedConversation(3, "old name"), PinnedConversation(5, "old name"))
        assertEquals(listOf(1L, 3L, 5L, 8L, 7L), organizeConversations(rows, pins).map { it.uid })
        assertEquals(listOf(1L, 5L, 8L, 3L, 7L), organizeConversations(rows, pins.drop(1)).map { it.uid })
        assertEquals("member 3", organizeConversations(rows, pins)[1].userName)
        assertEquals(listOf(1L, 8L, 5L, 3L, 7L), organizeConversations(rows, listOf(PinnedConversation(1, "system"))).map { it.uid })
    }

    @Test
    fun `only explicit contact pins can create empty conversations after a successful list load`() {
        val pins = listOf(PinnedConversation(9, "contact🙂"))
        assertEquals(emptyList(), organizeConversations(emptyList(), pins, includeContacts = false))
        val result = organizeConversations(listOf(row(2)), pins)
        assertEquals(listOf(9L, 2L), result.map { it.uid })
        assertEquals(emptyList(), result.first().snippet)
        assertEquals(0, result.first().unreadCount)
    }

    @Test
    fun `filter matches nickname UID and existing notes literally without losing sort order`() {
        val rows = listOf(row(25, "ALICE🙂"), row(312, "bob"), row(9, "carol"))
        val notes = mapOf(312L to "交易 [VIP] 👩🏽‍💻", 9L to "alice old friend")
        assertEquals(listOf(25L, 9L), filterConversations(rows, " alice ", notes).map { it.uid })
        assertEquals(listOf(312L), filterConversations(rows, "12", notes).map { it.uid })
        assertEquals(listOf(312L), filterConversations(rows, "[vip]", notes).map { it.uid })
        assertEquals(listOf(312L), filterConversations(rows, "👩🏽‍💻", notes).map { it.uid })
        assertEquals(emptyList(), filterConversations(rows, "[missing]", notes))
        assertEquals(rows, filterConversations(rows, "  ", notes))
        assertEquals(3, rows.size)
    }
}
