package io.github.plaza.designsys.richtext

import io.github.plaza.core.richtext.RichNode

/** A slice of the original tree; [startIndex] is also its stable lazy-item identity. */
data class RichContentGroup(
    val startIndex: Int,
    val endIndex: Int,
)

/**
 * Short posts keep their single selection/layout surface. Long posts may be rendered as these
 * slices in their parent's LazyColumn, never a nested vertical scroller. This is deliberately a
 * top-level planner: quotes, lists, tables, folds and code retain their own interaction/state.
 * Image runs stay together (RichContent renders them as one FlowRow), and a heading stays with
 * its following block. An indivisible large block/run can exceed [targetBlocks].
 *
 * Empty means use the original renderer, not omit the content. The thresholds bound the number
 * of top-level blocks laid out, not a claim about measured frame time or a character limit.
 */
fun planRichContentGroups(
    nodes: List<RichNode>,
    minimumBlocks: Int = 32,
    targetBlocks: Int = 8,
): List<RichContentGroup> {
    require(minimumBlocks > 0)
    require(targetBlocks > 0)
    if (nodes.size < minimumBlocks) return emptyList()
    val groups = mutableListOf<RichContentGroup>()
    var start = 0
    while (start < nodes.size) {
        var end = (start + targetBlocks).coerceAtMost(nodes.size)
        while (end < nodes.size &&
            (
                nodes[end - 1] is RichNode.Heading ||
                    (nodes[end - 1] is RichNode.BlockImage && nodes[end] is RichNode.BlockImage)
                )
        ) {
            end++
        }
        groups += RichContentGroup(start, end)
        start = end
    }
    // One indivisible run buys no laziness, so also keep its original selection surface.
    return groups.takeIf { it.size > 1 }.orEmpty()
}
