package io.github.nodyssey.ui.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.Site
import io.github.nodyssey.data.score.NsField
import io.github.nodyssey.data.score.NsPublicProfile
import io.github.nodyssey.data.score.NsPublicProfiles
import io.github.nodyssey.data.score.NsReferenceScore
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.ui.common.LocalUserNotes
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.common.UserNoteTag
import io.github.nodyssey.ui.common.shortMessage
import io.github.nodyssey.ui.postlist.toSiteError
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.assets_level
import io.github.nodyssey.ui.resources.ns_author_card
import io.github.nodyssey.ui.resources.ns_badge
import io.github.nodyssey.ui.resources.ns_badge_value
import io.github.nodyssey.ui.resources.ns_home
import io.github.nodyssey.ui.resources.ns_joined
import io.github.nodyssey.ui.resources.space_message
import io.github.nodyssey.ui.resources.space_uid
import io.github.nodyssey.ui.resources.user_note_action
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.runCatchingExceptCancellation
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.UserAvatar
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

internal class NsCardActions(val directory: NsPublicProfiles, val generation: Int, val open: (Long) -> Unit)

internal val LocalNsCards = staticCompositionLocalOf<NsCardActions?> { null }

/** No per-floor effects or requests. The displayed badge observes only the opening author's existing record. */
@Composable
internal fun ThreadAuthorCards(
    directory: NsPublicProfiles,
    sessions: StateFlow<SessionState>,
    selfUid: Long?,
    foreground: Boolean,
    onSpace: (Long) -> Unit,
    onMessage: (Long, String) -> Unit,
    content: @Composable () -> Unit,
) {
    // These are NodeSeek baselines, not an assessment for a different community with a similar API.
    if (ActiveSite.current != Site.NODESEEK) {
        content()
        return
    }
    val session by sessions.collectAsStateWithLifecycle()
    val generation = session.generation
    var selected by remember(generation, foreground) { mutableStateOf<Long?>(null) }
    val actions = remember(directory, generation, foreground, sessions) {
        NsCardActions(directory, generation) { uid ->
            if (foreground && uid > 0 && sessions.value.generation == generation) selected = uid
        }
    }
    CompositionLocalProvider(LocalNsCards provides actions, content = content)
    selected?.let { uid ->
        key(uid, generation) {
            val dismiss = { selected = null }
            AuthorSheet(
                uid,
                directory,
                generation,
                { sessions.value.generation },
                selfUid == uid,
                onDismiss = dismiss,
                onSpace = {
                    dismiss()
                    onSpace(uid)
                },
                onMessage = { name ->
                    dismiss()
                    onMessage(uid, name)
                },
            )
        }
    }
}

@Composable
internal fun NsTradeBadge(uid: Long) {
    val actions = LocalNsCards.current ?: return
    key(actions, uid) {
        val existing by remember(actions, uid) { actions.directory.observe(uid, actions.generation) }.collectAsStateWithLifecycle(initialValue = null)
        val score = (existing?.reference as? NsReferenceScore.Calculated)?.s
        Text(
            if (score == null) stringResource(Res.string.ns_badge) else stringResource(Res.string.ns_badge_value, score),
            modifier = Modifier.clickable(role = Role.Button) { actions.open(uid) }.padding(horizontal = 6.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AuthorSheet(
    uid: Long,
    directory: NsPublicProfiles,
    generation: Int,
    activeGeneration: () -> Int,
    isSelf: Boolean,
    onDismiss: () -> Unit,
    onSpace: () -> Unit,
    onMessage: (String) -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var outcome by remember { mutableStateOf<Result<NsPublicProfile>?>(null) }
    val retry: () -> Unit = {
        outcome = null
        attempt++
    }
    LaunchedEffect(directory, uid, generation, attempt) {
        outcome = runCatchingExceptCancellation { directory.load(uid, generation, activeGeneration, refresh = attempt > 0) }
    }
    PlazaSheet(
        onDismiss = onDismiss,
        title = stringResource(Res.string.ns_author_card),
        action = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_close)) } },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val answer = outcome?.getOrNull()
            val failure = outcome?.exceptionOrNull()
            when {
                failure != null -> {
                    Text((failure as? SiteException)?.detail ?: failure.toSiteError().shortMessage())
                    TextButton(onClick = retry) { Text(stringResource(Res.string.action_retry)) }
                }

                answer == null -> PlazaSpinner(size = 24.dp)

                else -> {
                    val profile = answer.profile
                    val numbers = answer.reference.readings.values
                    val notes = LocalUserNotes.current
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        UserAvatar(url = profile.avatarUrl, name = profile.name, size = 44.dp)
                        Column {
                            Text(profile.name, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(Res.string.space_uid, uid), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        numbers[NsField.LEVEL]?.let { Text(stringResource(Res.string.assets_level, it.toInt())) }
                        numbers[NsField.DAYS]?.let { Text(stringResource(Res.string.ns_joined, nsNumber(it, raw = true))) }
                        UserNoteTag(uid)
                    }
                    profile.bio?.takeIf(String::isNotBlank)?.let { Text(it, maxLines = 4) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onSpace) { Text(stringResource(Res.string.ns_home)) }
                        if (!isSelf) TextButton(onClick = { onMessage(profile.name) }) { Text(stringResource(Res.string.space_message)) }
                        TextButton(onClick = {
                            onDismiss()
                            notes.edit(uid, profile.name)
                        }) { Text(stringResource(Res.string.user_note_action)) }
                    }
                    NsReferenceCard(answer.reference, onRetry = retry)
                }
            }
        }
    }
}
