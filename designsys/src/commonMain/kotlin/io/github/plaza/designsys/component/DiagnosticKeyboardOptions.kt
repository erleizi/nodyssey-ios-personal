package io.github.plaza.designsys.component

import androidx.compose.foundation.text.KeyboardOptions

/** Uses the alternate native iOS text-input connection in the diagnostic build. */
expect fun KeyboardOptions.withNativeTextInputForDiagnostics(): KeyboardOptions
