package io.github.nodyssey.ui.history

/** Local, literal search of the three fields the history entry already keeps. No remote lookup. */
internal class LocalHistoryQuery(raw: String) {
    private val terms = raw.trim().split(WHITESPACE).filter(String::isNotEmpty)
    val isEmpty: Boolean get() = terms.isEmpty()

    fun matches(title: String?, author: String?, board: String?): Boolean = terms.all { term ->
        title?.contains(term, ignoreCase = true) == true ||
            author?.contains(term, ignoreCase = true) == true ||
            board?.contains(term, ignoreCase = true) == true
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
