package io.github.nodyssey.ui.history

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.history_search_close
import io.github.nodyssey.ui.resources.history_search_hint
import io.github.nodyssey.ui.resources.search_clear_query
import io.github.plaza.designsys.component.withNativeTextInputForDiagnostics
import io.github.plaza.designsys.theme.LocalPlazaLayers
import org.jetbrains.compose.resources.stringResource
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistorySearchBar(field: TextFieldState, focusOnOpen: Boolean, onFocused: () -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = LocalPlazaLayers.current.page),
        title = {
            OutlinedTextField(
                state = field,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text(stringResource(Res.string.history_search_hint)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = (KeyboardOptions(imeAction = ImeAction.Search)).withNativeTextInputForDiagnostics(),
                onKeyboardAction = {
                    manager.clearFocus()
                    keyboard?.hide()
                },
                trailingIcon = {
                    if (field.text.isNotEmpty()) {
                        IconButton(onClick = field::clearText) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(Res.string.search_clear_query))
                        }
                    }
                },
            )
        },
        navigationIcon = {
            IconButton(onClick = {
                manager.clearFocus()
                keyboard?.hide()
                onClose()
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.history_search_close))
            }
        },
    )
    // Only an explicit tap on the magnifier opens the keyboard. A navigation return restores text
    // and scroll, not a surprise keyboard that can displace the selected row.
    LaunchedEffect(focusOnOpen) {
        if (focusOnOpen) {
            focus.requestFocus()
            onFocused()
        }
    }
}
