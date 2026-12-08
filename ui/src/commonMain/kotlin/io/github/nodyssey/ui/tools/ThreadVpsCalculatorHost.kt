package io.github.nodyssey.ui.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import io.github.nodyssey.data.tools.ReferenceExchangeRateRepository
import io.github.nodyssey.data.tools.VpsSelectionParser
import io.github.plaza.core.AppClock

/** One thread, one form. A review alone never opens the dock, instantiates its FX repository or requests a rate. */
@Composable
internal fun ThreadVpsCalculatorHost(
    threadId: Long,
    foreground: Boolean,
    repository: () -> ReferenceExchangeRateRepository,
    clock: AppClock,
    postContent: @Composable (open: () -> Unit, reviewSelection: (String) -> Unit) -> Unit,
) {
    key(threadId) {
        var used by rememberSaveable { mutableStateOf(false) }
        var visible by rememberSaveable { mutableStateOf(false) }
        var minimized by rememberSaveable { mutableStateOf(false) }
        // Candidates last only for the lifetime of this review. Never put the selected post text in saved state.
        var pending by remember { mutableStateOf<VpsSelectionParser.Candidates?>(null) }
        val form = if (used || visible || pending != null) rememberVpsCalculatorForm() else null
        val panelState = rememberSaveableStateHolder()
        LaunchedEffect(foreground) { if (!foreground) pending = null }
        ThreadCalculatorLayout(
            visible = foreground && visible,
            minimized = minimized,
            postContent = {
                postContent(
                    {
                        if (foreground) {
                            used = true
                            visible = true
                            minimized = false
                        }
                    },
                    { selected ->
                        if (foreground && selected.isNotEmpty()) pending = VpsSelectionParser.parse(selected)
                    },
                )
            },
            calculatorContent = {
                if (form != null) {
                    panelState.SaveableStateProvider("vps-calculator") {
                        VpsCalculatorPanel(
                            form = form,
                            repository = repository(),
                            clock = clock,
                            onDismiss = { visible = false },
                            minimized = minimized,
                            onMinimize = { minimized = true },
                            onExpand = { minimized = false },
                        )
                    }
                }
            },
        )
        val offer = pending
        if (foreground && offer != null && form != null) {
            VpsSelectionReviewDialog(
                candidates = offer,
                form = form,
                onConfirm = { fields ->
                    if (pending === offer && form.applyConfirmed(offer, fields)) {
                        used = true
                        visible = true
                        minimized = false
                        pending = null
                    }
                },
                onDismiss = { pending = null },
            )
        }
    }
}
