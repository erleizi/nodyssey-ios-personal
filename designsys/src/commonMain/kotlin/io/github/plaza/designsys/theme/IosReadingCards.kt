package io.github.plaza.designsys.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Opt-in by the native iOS screen host, not a second preference or a different colour scheme. */
val LocalIosReadingCards = staticCompositionLocalOf { false }

/** Opaque reading surfaces. Only whitespace follows density; type, icons and touch targets do not. */
object IosReadingCardDefaults {
    val shape = RoundedCornerShape(24.dp)
    val actionShape = RoundedCornerShape(28.dp)
    val gutter = 16.dp

    val gap: Dp
        @Composable get() = LocalReadingPreferences.current.listSpacing(10.dp)

    val contentPadding: PaddingValues
        @Composable get() = PaddingValues(horizontal = 16.dp, vertical = LocalReadingPreferences.current.listSpacing(14.dp))
}
