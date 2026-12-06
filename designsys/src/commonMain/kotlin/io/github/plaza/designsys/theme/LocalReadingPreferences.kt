package io.github.plaza.designsys.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified

/** Reading whitespace, not font scaling and never the size of an interactive control. */
enum class ReadingDensity(val spacingScale: Float) {
    COMPACT(0.75f),
    STANDARD(1f),
    RELAXED(1.25f),
}

/**
 * Site-independent presentation values, supplied by the app's settings SSOT at its root.
 *
 * Apply [proseStyle] once at the rich-text display seam, before recursive rendering; never to code
 * styles, sticker sizing or image dimensions. [paragraphSpacing] and [listSpacing] only change
 * whitespace: callers must keep their existing minimum interactive sizes.
 */
@Immutable
class ReadingPreferences(
    val density: ReadingDensity = ReadingDensity.STANDARD,
    bodyLineHeight: Float = 1f,
) {
    // Defensive at the UI boundary as previews and other hosts need not use the app's repository.
    val bodyLineHeight: Float =
        if (bodyLineHeight.isFinite()) bodyLineHeight.coerceIn(0.85f, 1.3f) else 1f

    fun proseStyle(style: TextStyle): TextStyle =
        if (style.lineHeight.isSpecified) style.copy(lineHeight = style.lineHeight * bodyLineHeight) else style

    fun paragraphSpacing(spacing: Dp): Dp = spacing * density.spacingScale

    fun listSpacing(spacing: Dp): Dp = spacing * density.spacingScale
}

val LocalReadingPreferences = staticCompositionLocalOf { ReadingPreferences() }

/** The same resolved answer the host passes to PlazaTheme's motion scheme. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** Turning off the in-app request must never undo an OS accessibility request (or e-ink). */
fun resolveReducedMotion(system: Boolean, app: Boolean, eink: Boolean = false): Boolean = system || app || eink
