package io.github.nodyssey.ui.composer

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange

/**
 * One programmatic edit, which Foundation 1.13 records as an independent undo entry. Never rebuild
 * the field with setTextAndPlaceCursorAtEnd: that loses the reader's selection and draft editing.
 */
internal fun insertQuickPhrase(state: TextFieldState, phrase: String) {
    if (phrase.isEmpty()) return
    state.edit {
        val text = asCharSequence()
        val low = selection.min.coerceIn(0, length)
        val high = selection.max.coerceIn(low, length)

        // A restored UTF-16 offset can fall between an emoji's surrogate pair. Do not leave half
        // an emoji behind: move a caret after it, or expand a selected range to include it whole.
        fun splitsPair(index: Int): Boolean = index > 0 && index < length &&
            text[index - 1].isHighSurrogate() && text[index].isLowSurrogate()
        val start = if (splitsPair(low)) low + if (low == high) 1 else -1 else low
        val end = if (splitsPair(high)) high + 1 else high
        replace(start, end, phrase)
        selection = TextRange(start + phrase.length)
    }
}
