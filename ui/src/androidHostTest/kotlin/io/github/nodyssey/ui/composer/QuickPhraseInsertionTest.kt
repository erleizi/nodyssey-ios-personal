package io.github.nodyssey.ui.composer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalFoundationApi::class)
class QuickPhraseInsertionTest {
    @Test
    fun `insertion replaces a reversed selection and collapses cursor immediately after the phrase`() {
        val state = TextFieldState("before OLD after", TextRange(10, 7))
        insertQuickPhrase(state, "新🙂\n")
        assertEquals("before 新🙂\n after", state.text.toString())
        assertEquals(TextRange(11), state.selection)
    }

    @Test
    fun `inserting inside an emoji never splits the surrogate pair or drops adjacent text`() {
        val caret = TextFieldState("a🙂b", TextRange(2))
        insertQuickPhrase(caret, "中")
        assertEquals("a🙂中b", caret.text.toString())
        assertEquals(TextRange(4), caret.selection)
        val selected = TextFieldState("a🙂b", TextRange(2, 3))
        insertQuickPhrase(selected, "中")
        assertEquals("a中b", selected.text.toString())
        assertEquals(TextRange(2), selected.selection)
    }

    @Test
    fun `phrase insertion keeps previous undo history and can itself be undone and redone`() {
        val state = TextFieldState("base", TextRange(4))
        state.edit { append(" draft") }
        insertQuickPhrase(state, "👩🏽‍💻\nreply")
        assertEquals("base draft👩🏽‍💻\nreply", state.text.toString())
        state.undoState.undo()
        assertEquals("base draft", state.text.toString())
        state.undoState.undo()
        assertEquals("base", state.text.toString())
        state.undoState.redo()
        state.undoState.redo()
        assertEquals("base draft👩🏽‍💻\nreply", state.text.toString())
    }

    @Test
    fun `empty phrase is a no op and boundary cursors insert without changing the rest`() {
        val state = TextFieldState("尾", TextRange(0))
        insertQuickPhrase(state, "")
        assertFalse(state.undoState.canUndo)
        insertQuickPhrase(state, "头")
        assertEquals("头尾", state.text.toString())
        state.edit { selection = TextRange(length) }
        insertQuickPhrase(state, "终")
        assertEquals("头尾终", state.text.toString())
    }
}
