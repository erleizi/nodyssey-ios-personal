package io.github.nodyssey.ui.composer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.data.QuickPhrase
import io.github.nodyssey.data.QuickPhraseStore
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class QuickPhraseUiState(
    val phrases: List<QuickPhrase> = emptyList(),
    val saving: Boolean = false,
    val failed: Boolean = false,
)

class QuickPhraseViewModel(private val store: QuickPhraseStore) : ViewModel() {
    private val stateFlow = MutableStateFlow(QuickPhraseUiState())
    internal val uiState = stateFlow.asStateFlow()

    init {
        store.phrases.onEach { phrases -> stateFlow.update { it.copy(phrases = phrases) } }.launchIn(viewModelScope)
    }

    internal fun save(id: Long?, title: String, body: String, onSaved: () -> Unit) {
        if (stateFlow.value.saving) return
        stateFlow.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            val saved = runCatchingExceptCancellation { store.save(id, title, body) }.getOrDefault(false)
            stateFlow.update { it.copy(saving = false, failed = !saved) }
            if (saved) onSaved()
        }
    }

    internal fun remove(id: Long) = mutate { store.remove(id) }

    internal fun move(id: Long, delta: Int) = mutate { store.move(id, delta) }

    internal fun clearError() {
        stateFlow.update { it.copy(failed = false) }
    }

    private fun mutate(action: suspend () -> Unit) {
        viewModelScope.launch {
            val result = runCatchingExceptCancellation { action() }
            stateFlow.update { it.copy(failed = result.isFailure) }
        }
    }

    companion object {
        fun factory(store: QuickPhraseStore): ViewModelProvider.Factory = viewModelFactory {
            initializer { QuickPhraseViewModel(store) }
        }
    }
}

internal class QuickPhrases(val state: QuickPhraseUiState, val viewModel: QuickPhraseViewModel)

internal val LocalQuickPhrases = staticCompositionLocalOf<QuickPhrases?> { null }

/** Root hook: wrap the navigation content, inside its ViewModelStoreOwner, once per app graph. */
@Composable
fun ProvideQuickPhrases(store: QuickPhraseStore, content: @Composable () -> Unit) {
    val model: QuickPhraseViewModel = viewModel(factory = QuickPhraseViewModel.factory(store))
    val state by model.uiState.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalQuickPhrases provides QuickPhrases(state, model), content = content)
}
