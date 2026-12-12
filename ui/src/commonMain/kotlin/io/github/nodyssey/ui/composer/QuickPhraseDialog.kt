package io.github.nodyssey.ui.composer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.QuickPhraseStore
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.flow_phrases_add
import io.github.nodyssey.ui.resources.flow_phrases_body
import io.github.nodyssey.ui.resources.flow_phrases_delete
import io.github.nodyssey.ui.resources.flow_phrases_down
import io.github.nodyssey.ui.resources.flow_phrases_edit
import io.github.nodyssey.ui.resources.flow_phrases_empty
import io.github.nodyssey.ui.resources.flow_phrases_failed
import io.github.nodyssey.ui.resources.flow_phrases_insert
import io.github.nodyssey.ui.resources.flow_phrases_local
import io.github.nodyssey.ui.resources.flow_phrases_name
import io.github.nodyssey.ui.resources.flow_phrases_save
import io.github.nodyssey.ui.resources.flow_phrases_title
import io.github.nodyssey.ui.resources.flow_phrases_up
import io.github.plaza.designsys.component.withNativeTextInputForDiagnostics
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource
/** Sibling of ReplyEditorSheet, not a second bottom sheet nested inside its dialog window. */
@Composable
internal fun QuickPhraseDialog(
    phrases: QuickPhrases,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    val state = phrases.state
    val model = phrases.viewModel
    AlertDialog(
        onDismissRequest = { if (!state.saving) onDismiss() },
        title = { Text(stringResource(if (editing) Res.string.flow_phrases_edit else Res.string.flow_phrases_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(Res.string.flow_phrases_local), style = MaterialTheme.typography.bodySmall)
                if (editing) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= QuickPhraseStore.MAX_TITLE_LENGTH) title = it },
                        label = { Text(stringResource(Res.string.flow_phrases_name)) },
                        singleLine = true,
                        enabled = !state.saving,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions.Default.withNativeTextInputForDiagnostics(),
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { if (it.length <= QuickPhraseStore.MAX_BODY_LENGTH) body = it },
                        label = { Text(stringResource(Res.string.flow_phrases_body)) },
                        minLines = 3,
                        maxLines = 7,
                        enabled = !state.saving,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions.Default.withNativeTextInputForDiagnostics(),
                    )
                } else {
                    if (state.phrases.isEmpty()) Text(stringResource(Res.string.flow_phrases_empty))
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        itemsIndexed(state.phrases, key = { _, phrase -> phrase.id }) { index, phrase ->
                            Column {
                                Text(phrase.title, style = MaterialTheme.typography.titleSmall)
                                Text(phrase.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    TextButton(
                                        onClick = { onInsert(phrase.body) },
                                        modifier = Modifier.testTag("quick-phrase-insert-${phrase.id}"),
                                    ) { Text(stringResource(Res.string.flow_phrases_insert)) }
                                    IconButton(onClick = {
                                        editingId = phrase.id
                                        title = phrase.title
                                        body = phrase.body
                                        model.clearError()
                                        editing = true
                                    }) { Icon(Icons.Default.Edit, stringResource(Res.string.flow_phrases_edit)) }
                                    IconButton(onClick = { model.remove(phrase.id) }) {
                                        Icon(Icons.Default.Delete, stringResource(Res.string.flow_phrases_delete))
                                    }
                                    IconButton(enabled = index > 0, onClick = { model.move(phrase.id, -1) }) {
                                        Icon(Icons.Default.KeyboardArrowUp, stringResource(Res.string.flow_phrases_up))
                                    }
                                    IconButton(enabled = index < state.phrases.lastIndex, onClick = { model.move(phrase.id, 1) }) {
                                        Icon(Icons.Default.KeyboardArrowDown, stringResource(Res.string.flow_phrases_down))
                                    }
                                }
                            }
                        }
                    }
                    TextButton(
                        enabled = state.phrases.size < QuickPhraseStore.MAX_PHRASES,
                        onClick = {
                            editingId = null
                            title = ""
                            body = ""
                            model.clearError()
                            editing = true
                        },
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text(stringResource(Res.string.flow_phrases_add))
                    }
                }
                if (state.failed) Text(stringResource(Res.string.flow_phrases_failed), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            if (editing) {
                TextButton(
                    enabled = !state.saving && title.isNotBlank() && body.isNotBlank(),
                    onClick = { model.save(editingId, title, body) { editing = false } },
                ) { Text(stringResource(Res.string.flow_phrases_save)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_close)) }
            }
        },
        dismissButton = {
            if (editing) {
                TextButton(enabled = !state.saving, onClick = {
                    editing = false
                    model.clearError()
                }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            }
        },
    )
}
