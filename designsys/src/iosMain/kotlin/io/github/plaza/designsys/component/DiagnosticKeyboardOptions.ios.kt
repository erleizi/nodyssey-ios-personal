package io.github.plaza.designsys.component

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.input.usingNativeTextInput

@OptIn(ExperimentalComposeUiApi::class)
actual fun KeyboardOptions.withNativeTextInputForDiagnostics(): KeyboardOptions =
    copy(
        platformImeOptions = PlatformImeOptions {
            usingNativeTextInput(true)
        },
    )
