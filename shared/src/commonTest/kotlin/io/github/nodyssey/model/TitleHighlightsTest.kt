package io.github.nodyssey.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TitleHighlightsTest {
    @Test
    fun `regex punctuation stays literal and empty rules never match`() {
        assertEquals(listOf(TitleHighlightRange(2, 6)), TitleHighlights.ranges("a (a+)+ b", listOf("", "  ", "(a+)", "[", ".*")))
        assertEquals(emptyList(), TitleHighlights.ranges("ordinary title", listOf("(a+)+$", ".*", "^")))
    }

    @Test
    fun `overlapping and repeated words merge every occurrence`() {
        assertEquals(
            listOf(TitleHighlightRange(0, 5), TitleHighlightRange(6, 9)),
            TitleHighlights.ranges("ababa ABA", listOf("aba", "bab", "ABA", "aba")),
        )
    }

    @Test
    fun `Unicode case changes never shift offsets into the original title`() {
        val title = "İ😀中文 VPS"
        assertEquals(
            listOf(TitleHighlightRange(1, 5), TitleHighlightRange(6, 9)),
            TitleHighlights.ranges(title, listOf("😀中", "中文", "vps")),
        )
        // A low-surrogate rule must not select half the emoji.
        assertEquals(emptyList(), TitleHighlights.ranges("😀", listOf("\uDE00")))
    }

    @Test
    fun `normalization rejects empty and truncates without splitting an emoji`() {
        assertNull(TitleHighlights.normalize(" \n "))
        assertEquals("a".repeat(59), TitleHighlights.normalize("a".repeat(59) + "😀"))
        assertEquals("İ😀", TitleHighlights.normalize("  İ😀  "))
    }
}
