package io.github.nodyssey.model

/** A UTF-16 range suitable for Compose spans; both ends are Unicode code-point boundaries. */
data class TitleHighlightRange(val start: Int, val endExclusive: Int)

/**
 * Literal, case-insensitive title matching. Never lower-case the title: Unicode case conversion can
 * change its length (for example İ), making offsets into the original title unsafe. No regex runs.
 * Overlaps are unioned so overlapping rules cannot stack colours or hide part of another match.
 */
object TitleHighlights {
    const val MAX_RULES = 64
    const val MAX_LITERAL_LENGTH = 60

    fun normalize(literal: String): String? = literal.trim().takeCodePointsSafe(MAX_LITERAL_LENGTH).ifEmpty { null }

    fun ranges(title: String, literals: List<String>): List<TitleHighlightRange> {
        val matches = mutableListOf<TitleHighlightRange>()
        literals.asSequence().mapNotNull(::normalize).distinct().take(MAX_RULES).forEach { literal ->
            var from = 0
            while (from <= title.length - literal.length) {
                val start = title.indexOf(literal, startIndex = from, ignoreCase = true)
                if (start < 0) break
                val end = start + literal.length
                if (title.isCodePointBoundary(start) && title.isCodePointBoundary(end)) {
                    matches += TitleHighlightRange(start, end)
                }
                from = start + if (title[start].isHighSurrogate() && title.getOrNull(start + 1)?.isLowSurrogate() == true) 2 else 1
            }
        }
        val merged = mutableListOf<TitleHighlightRange>()
        matches.sortedWith(compareBy<TitleHighlightRange> { it.start }.thenBy { it.endExclusive }).forEach { range ->
            val previous = merged.lastOrNull()
            if (previous != null && range.start <= previous.endExclusive) {
                merged[merged.lastIndex] = previous.copy(endExclusive = maxOf(previous.endExclusive, range.endExclusive))
            } else {
                merged += range
            }
        }
        return merged
    }
}

private fun String.isCodePointBoundary(index: Int): Boolean =
    index == 0 || index == length || !(this[index - 1].isHighSurrogate() && this[index].isLowSurrogate())

internal fun String.takeCodePointsSafe(limit: Int): String {
    val end = minOf(length, limit)
    return substring(0, if (isCodePointBoundary(end)) end else end - 1)
}
