package io.github.nodyssey.ui.postdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.data.CommentBookmark
import io.github.nodyssey.data.CommentBookmarkStore
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Shared by the standalone Profile/Collections destination, independent of thread state. */
class CommentBookmarksViewModel(private val store: CommentBookmarkStore) : ViewModel() {
    private val _uiState = MutableStateFlow(CommentBookmarksUiState())
    val uiState = _uiState.asStateFlow()

    init {
        store.bookmarks.onEach { entries -> _uiState.update { it.copy(bookmarks = entries) } }.launchIn(viewModelScope)
    }

    fun remove(bookmark: CommentBookmark) {
        if (_uiState.value.pending) return
        _uiState.update { it.copy(pending = true, failed = false) }
        viewModelScope.launch {
            runCatchingExceptCancellation { store.remove(bookmark) }
                .onSuccess { _uiState.update { it.copy(pending = false) } }
                .onFailure { _uiState.update { it.copy(pending = false, failed = true) } }
        }
    }

    companion object {
        fun factory(store: CommentBookmarkStore): ViewModelProvider.Factory =
            viewModelFactory { initializer { CommentBookmarksViewModel(store) } }
    }
}

data class CommentBookmarksUiState(
    val bookmarks: List<CommentBookmark> = emptyList(),
    val pending: Boolean = false,
    val failed: Boolean = false,
)
