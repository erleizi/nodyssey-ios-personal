package io.github.nodyssey.ui.postlist

import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode

/**
 * Bounded native excerpt, not HTML. Links are labels only, images are alt text only, and polls,
 * payments and closed disclosures do not run or expand. The sheet explicitly offers the full post.
 */
internal fun openingPreviewText(nodes: List<RichNode>): String = OpeningExcerpt().apply { blocks(nodes) }.text()

private class OpeningExcerpt {
    private val result = StringBuilder()
    private var remainingNodes = 512
    private val full: Boolean get() = result.length >= LIMIT || remainingNodes <= 0

    private fun append(value: String) {
        if (!full) result.append(value.take(LIMIT - result.length))
    }

    fun blocks(nodes: List<RichNode>, depth: Int = 0) {
        if (depth > 12) return
        for (node in nodes) {
            if (full) break
            remainingNodes--
            when (node) {
                is RichNode.Paragraph -> inlines(node.inlines)

                is RichNode.Heading -> inlines(node.inlines)

                is RichNode.CodeBlock -> append(node.code)

                is RichNode.BlockImage -> append(node.alt.orEmpty())

                is RichNode.Quote -> blocks(node.children, depth + 1)

                is RichNode.Fold -> {
                    append(node.title)
                    if (node.open) blocks(node.children, depth + 1)
                }

                is RichNode.Tabs -> {
                    for (tab in node.tabs) {
                        if (full) break
                        remainingNodes--
                        append(tab.title)
                        append("\n")
                        blocks(tab.children, depth + 1)
                    }
                }

                is RichNode.ListBlock -> {
                    for (item in node.items) {
                        if (full) break
                        remainingNodes--
                        blocks(item, depth + 1)
                    }
                }

                is RichNode.Table -> {
                    for (row in node.content) {
                        if (full) break
                        remainingNodes--
                        for (cell in row) {
                            if (full) break
                            remainingNodes--
                            inlines(cell)
                            append(" | ")
                        }
                        append("\n")
                    }
                }

                is RichNode.StardustReceive -> append(node.description)

                is RichNode.VotePlaceholder, RichNode.Divider -> Unit
            }
            append("\n")
        }
    }

    private fun inlines(nodes: List<InlineNode>) {
        for (node in nodes) {
            if (full) break
            remainingNodes--
            when (node) {
                is InlineNode.Text -> append(node.text)
                is InlineNode.Link -> append(node.text)
                is InlineNode.Image -> append(node.alt.orEmpty())
                is InlineNode.Sticker -> append(node.alt.orEmpty())
                is InlineNode.QuoteRef -> append("${node.name} ${node.floor}")
                InlineNode.LineBreak -> append("\n")
            }
        }
    }

    fun text(): String {
        // A UTF-16 limit must not leave a dangling half of an emoji at the end of the excerpt.
        val text = result.toString().trimEnd()
        return if (text.lastOrNull()?.isHighSurrogate() == true) text.dropLast(1) else text
    }

    companion object {
        const val LIMIT = 2400
    }
}
