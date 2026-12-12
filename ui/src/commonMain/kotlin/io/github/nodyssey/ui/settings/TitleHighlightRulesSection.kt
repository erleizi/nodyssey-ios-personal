package io.github.nodyssey.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import io.github.nodyssey.model.TitleHighlights
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.feed_highlight_footer
import io.github.nodyssey.ui.resources.feed_highlight_title
import io.github.nodyssey.ui.resources.keywords_add_action
import io.github.nodyssey.ui.resources.keywords_add_placeholder
import io.github.nodyssey.ui.resources.keywords_empty
import io.github.nodyssey.ui.resources.keywords_remove
import io.github.plaza.designsys.component.GroupedListItem
import io.github.plaza.designsys.component.PlazaFieldDefaults
import io.github.plaza.designsys.component.SectionLabel
import io.github.plaza.designsys.component.withNativeTextInputForDiagnostics
import org.jetbrains.compose.resources.stringResource
/** A separate opt-in list. Removing every word switches highlighting off without changing blocks. */
@Composable
fun TitleHighlightRulesSection(
    keywords: List<String>,
    input: String,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canAdd = input.isNotBlank() && keywords.size < TitleHighlights.MAX_RULES
    Column(modifier) {
        SectionLabel(text = stringResource(Res.string.feed_highlight_title))
        OutlinedTextField(
            value = input,
            onValueChange = { onInputChange(it.take(TitleHighlights.MAX_LITERAL_LENGTH + 1)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(stringResource(Res.string.keywords_add_placeholder)) },
            shape = PlazaFieldDefaults.shape,
            colors = PlazaFieldDefaults.colors(),
            keyboardOptions = (KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done)).withNativeTextInputForDiagnostics(),
            keyboardActions = KeyboardActions(onDone = { if (canAdd) onAdd() }),
            trailingIcon = {
                TextButton(onClick = onAdd, enabled = canAdd) { Text(stringResource(Res.string.keywords_add_action)) }
            },
        )
        if (keywords.isEmpty()) Text(stringResource(Res.string.keywords_empty))
        keywords.forEachIndexed { index, keyword ->
            GroupedListItem(
                first = index == 0,
                last = index == keywords.lastIndex,
                headlineContent = { Text(keyword) },
                trailingContent = {
                    IconButton(onClick = { onRemove(keyword) }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(Res.string.keywords_remove, keyword))
                    }
                },
            )
        }
        Text(
            stringResource(Res.string.feed_highlight_footer),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
