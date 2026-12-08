package io.github.plaza.designsys.richtext

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RichSelectionActionTest {
    @Test
    fun `multiblock selections keep copy order and exact edge whitespace`() {
        val events = mutableListOf<String>()
        val action = RichSelectionAction("import", 16, events::add)
        action.submit(listOf(" 19 ", "", " / month ")) { events += "closed" }
        assertEquals(listOf("closed", " 19 \n\n / month "), events)
    }

    @Test
    fun `cleared and too-long selections never close or send a truncated quote`() {
        val events = mutableListOf<String>()
        val action = RichSelectionAction("import", 4096, events::add)
        val first = "a".repeat(4094)
        for (invalid in listOf(emptyList(), listOf(" \t", "\n"), listOf(first, "yz"))) {
            assertFalse(action.accepts(invalid))
            action.submit(invalid) { events += "closed" }
        }
        assertTrue(events.isEmpty())
        action.submit(listOf(first, "z")) { events += "closed" }
        assertEquals(listOf("closed", "$first\nz"), events)
    }
}
