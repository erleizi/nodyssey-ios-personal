package io.github.plaza.designsys.richtext

import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RichContentGroupsTest {
    private fun paragraph(index: Int): RichNode = RichNode.Paragraph(listOf(InlineNode.Text("block $index")))

    @Test
    fun shortPostsKeepTheOriginalSurface() {
        assertTrue(planRichContentGroups(List(31, ::paragraph)).isEmpty())
    }

    @Test
    fun longPostSlicesAreBoundedCompleteAndContiguous() {
        val nodes = List(105, ::paragraph)
        val groups = planRichContentGroups(nodes)
        assertEquals((0..104).toList(), groups.flatMap { (it.startIndex until it.endIndex).toList() })
        assertTrue(groups.all { it.endIndex - it.startIndex <= 8 })
        assertEquals(nodes, groups.flatMap { nodes.subList(it.startIndex, it.endIndex) })
    }

    @Test
    fun imageFlowRunIsNeverSplitAtTheTargetBoundary() {
        val nodes = List(40, ::paragraph).toMutableList()
        (7..11).forEach { nodes[it] = RichNode.BlockImage("https://example.test/$it.png", null) }
        val groups = planRichContentGroups(nodes)
        assertEquals(12, groups.first().endIndex)
        assertTrue(groups.none { it.startIndex in 8..11 })
    }

    @Test
    fun headingIsKeptWithItsFollowingBlock() {
        val nodes = List(40, ::paragraph).toMutableList()
        nodes[7] = RichNode.Heading(2, listOf(InlineNode.Text("section")))
        nodes[8] = RichNode.Heading(3, listOf(InlineNode.Text("subsection")))
        assertEquals(10, planRichContentGroups(nodes).first().endIndex)
    }

    @Test
    fun anIndivisibleRunKeepsTheOriginalRendererRatherThanPretendingToBeLazy() {
        val nodes = List(40) { RichNode.BlockImage("https://example.test/$it.png", null) }
        assertTrue(planRichContentGroups(nodes).isEmpty())
    }

    @Test
    fun reactionOnlyUpdatesDoNotMoveTheKeys() {
        val nodes = List(64, ::paragraph)
        assertEquals(planRichContentGroups(nodes), planRichContentGroups(nodes.toList()))
        assertEquals(listOf(0, 8, 16, 24, 32, 40, 48, 56), planRichContentGroups(nodes).map { it.startIndex })
    }

    @Test
    fun nestedInteractiveBlocksArePassedThroughUnchanged() {
        val quote = RichNode.Quote(listOf(RichNode.VotePlaceholder(42), RichNode.CodeBlock("code", null)))
        val nodes = List(40, ::paragraph).toMutableList().apply { this[8] = quote }
        val rendered = planRichContentGroups(nodes).flatMap { nodes.subList(it.startIndex, it.endIndex) }
        assertTrue(rendered[8] === quote)
    }
}
