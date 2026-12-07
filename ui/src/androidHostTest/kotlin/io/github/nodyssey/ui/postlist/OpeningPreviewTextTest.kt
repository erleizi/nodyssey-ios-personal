package io.github.nodyssey.ui.postlist

import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningPreviewTextTest {
    @Test
    fun `excerpt retains content and link labels without activating URLs or hidden disclosures`() {
        val excerpt = openingPreviewText(
            listOf(
                RichNode.Paragraph(listOf(InlineNode.Text("Opening "), InlineNode.Link("offer", "javascript:alert(1)"))),
                RichNode.BlockImage("https://untrusted.invalid/tracker.png", "benchmark image"),
                RichNode.Fold("spoiler", listOf(RichNode.CodeBlock("secret", null)), open = false),
                RichNode.Table(cells = listOf(listOf(listOf(InlineNode.Text("price")), listOf(InlineNode.Text("12"))))),
            ),
        )
        assertTrue(excerpt.contains("Opening offer"))
        assertTrue(excerpt.contains("benchmark image"))
        assertTrue(excerpt.contains("price | 12"))
        assertFalse(excerpt.contains("javascript:"))
        assertFalse(excerpt.contains("https://"))
        assertFalse(excerpt.contains("secret"))
    }

    @Test
    fun `excerpt stops at bounded text without cutting a surrogate pair`() {
        val excerpt = openingPreviewText(listOf(RichNode.CodeBlock("x".repeat(2399) + "😀more", null)))
        assertEquals("x".repeat(2399), excerpt)
    }

    @Test
    fun `deep or numerous empty nodes cannot bypass traversal bounds`() {
        var nodes: List<RichNode> = listOf(RichNode.Paragraph(listOf(InlineNode.Text("too deep"))))
        repeat(20) { nodes = listOf(RichNode.Quote(nodes)) }
        assertEquals("", openingPreviewText(nodes))
        val tooMany = List(600) { RichNode.Divider } + RichNode.CodeBlock("too late", null)
        assertFalse(openingPreviewText(tooMany).contains("too late"))
    }
}
