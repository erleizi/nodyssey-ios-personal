package io.github.nodyssey.ui.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.data.tools.ExchangeRateResult
import io.github.nodyssey.data.tools.ReferenceExchangeRateRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class CalculatorRateState(
    val base: String = "",
    val target: String = "",
    val loading: Boolean = false,
    val result: ExchangeRateResult? = null,
)

/** Cancelling an old pair prevents a late USD response from becoming the EUR conversion. */
internal class VpsCalculatorViewModel(private val repository: ReferenceExchangeRateRepository) : ViewModel() {
    private val mutableRate = MutableStateFlow(CalculatorRateState())
    val rate = mutableRate.asStateFlow()
    private var request: Job? = null

    fun load(base: String, target: String, enabled: Boolean, force: Boolean) {
        request?.cancel()
        mutableRate.value = CalculatorRateState(base, target, loading = enabled && base != target)
        if (!enabled || base == target) return
        request = viewModelScope.launch {
            val result = repository.latest(base, target, forceRefresh = force)
            mutableRate.value = CalculatorRateState(base, target, result = result)
        }
    }

    fun cancelRequest() {
        request?.cancel()
    }

    companion object {
        fun factory(repository: ReferenceExchangeRateRepository): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { VpsCalculatorViewModel(repository) }
            }
    }
}
