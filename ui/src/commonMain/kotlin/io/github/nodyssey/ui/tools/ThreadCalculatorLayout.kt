package io.github.nodyssey.ui.tools

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** A real split, not a modal overlay: the same thread stays composed and interactive above it. */
@Composable
internal fun ThreadCalculatorLayout(
    visible: Boolean,
    minimized: Boolean,
    postContent: @Composable () -> Unit,
    calculatorContent: @Composable () -> Unit,
) {
    // Sole IME/bottom-safe-area owner while the dock is present. Consuming the union here
    // lets descendant Scaffolds observe the consumed insets instead of padding them twice.
    val modifier = if (visible) {
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)))
    } else {
        Modifier.fillMaxSize()
    }
    Column(modifier) {
        // Keep this call at the same composition position, including when the dock is closed.
        Box(Modifier.fillMaxWidth().weight(1f)) { postContent() }
        if (visible) {
            val dockModifier = if (minimized) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().weight(1f)
            Box(dockModifier) { calculatorContent() }
        }
    }
}
