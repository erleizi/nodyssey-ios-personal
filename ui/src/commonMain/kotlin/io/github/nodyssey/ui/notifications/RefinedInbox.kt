package io.github.nodyssey.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.ForumNotification
import io.github.nodyssey.data.NotificationCounts
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_back
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_collapse
import io.github.nodyssey.ui.resources.action_expand
import io.github.nodyssey.ui.resources.history_section_yesterday
import io.github.nodyssey.ui.resources.inbox_by_date
import io.github.nodyssey.ui.resources.inbox_by_topic
import io.github.nodyssey.ui.resources.inbox_date_groups
import io.github.nodyssey.ui.resources.inbox_days_ago
import io.github.nodyssey.ui.resources.inbox_hours_ago
import io.github.nodyssey.ui.resources.inbox_just_now
import io.github.nodyssey.ui.resources.inbox_mention
import io.github.nodyssey.ui.resources.inbox_minutes_ago
import io.github.nodyssey.ui.resources.inbox_original_time
import io.github.nodyssey.ui.resources.inbox_recent_notifications
import io.github.nodyssey.ui.resources.inbox_recent_order
import io.github.nodyssey.ui.resources.inbox_reply
import io.github.nodyssey.ui.resources.inbox_reply_mention
import io.github.nodyssey.ui.resources.inbox_short_date
import io.github.nodyssey.ui.resources.inbox_time_details
import io.github.nodyssey.ui.resources.inbox_title
import io.github.nodyssey.ui.resources.inbox_topic_floor
import io.github.nodyssey.ui.resources.inbox_topic_groups
import io.github.nodyssey.ui.resources.inbox_topic_summary
import io.github.nodyssey.ui.resources.inbox_unread
import io.github.nodyssey.ui.resources.inbox_view_time
import io.github.nodyssey.ui.resources.notification_unknown_thread
import io.github.nodyssey.ui.resources.notifications_mark_all_read
import io.github.nodyssey.ui.resources.notifications_messages
import io.github.nodyssey.ui.resources.tab_notifications
import io.github.plaza.core.TimeFormat
import io.github.plaza.designsys.component.GroupedListItem
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.SectionLabel
import io.github.plaza.designsys.theme.IosReadingCardDefaults
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InboxToolbar(onBack: (() -> Unit)?, hasUnread: Boolean, onMarkAllRead: () -> Unit, showTitle: Boolean) {
    CenterAlignedTopAppBar(
        windowInsets = WindowInsets(0), // The one-hand host already accounts for the status bar.
        colors = TopAppBarDefaults.topAppBarColors(containerColor = LocalPlazaLayers.current.page),
        title = {
            if (showTitle) Text(stringResource(Res.string.inbox_title), style = MaterialTheme.typography.titleLarge, maxLines = 1)
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.action_back))
                }
            }
        },
        actions = {
            TextButton(onClick = onMarkAllRead, enabled = hasUnread) {
                Text(stringResource(Res.string.notifications_mark_all_read), style = MaterialTheme.typography.labelMedium)
            }
        },
    )
}

@Composable
internal fun InboxSegments(tabs: List<NotificationTab>, page: Int, counts: NotificationCounts, onSelect: (NotificationTab) -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = IosReadingCardDefaults.gutter), contentAlignment = Alignment.CenterStart) {
        SingleChoiceSegmentedButtonRow(Modifier.width(IntrinsicSize.Max)) {
            tabs.forEachIndexed { index, tab ->
                SegmentedButton(
                    selected = page == index,
                    onClick = { onSelect(tab) },
                    shape = SegmentedButtonDefaults.itemShape(index, tabs.size),
                    icon = {},
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Text(stringResource(if (tab == NotificationTab.INTERACTIONS) Res.string.tab_notifications else Res.string.notifications_messages))
                        val count = counts.forTab(tab)
                        if (count > 0) Badge { Text(unreadLabel(count, 99)) }
                    }
                }
            }
        }
    }
}

internal enum class InboxOrder(val heading: StringResource, val action: StringResource) {
    RECENT(Res.string.inbox_recent_notifications, Res.string.inbox_recent_order),
    DATE(Res.string.inbox_date_groups, Res.string.inbox_by_date),
    TOPIC(Res.string.inbox_topic_groups, Res.string.inbox_by_topic),
}

@Composable
internal fun NotificationOrder(order: InboxOrder, onSelect: (InboxOrder) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionLabel(
            text = stringResource(order.heading),
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            contentPadding = PaddingValues(horizontal = Spacing.sm),
        )
        // Keep the old recent/date shortcuts one tap apart in either direction.
        InboxOrder.entries.filterNot { it == order }.forEach { target ->
            TextButton(onClick = { onSelect(target) }) {
                Text(stringResource(target.action), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
internal fun NotificationTopicHeader(topic: NotificationListRow.Topic, expanded: Boolean, onToggle: () -> Unit) {
    GroupedListItem(
        first = true,
        last = true,
        standaloneShape = IosReadingCardDefaults.shape,
        contentPadding = IosReadingCardDefaults.contentPadding,
        onClick = onToggle,
        headlineContent = {
            Text(
                topic.title ?: stringResource(Res.string.notification_unknown_thread),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(stringResource(Res.string.inbox_topic_summary, topic.postId, topic.count, topic.unread))
        },
        trailingContent = {
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                stringResource(if (expanded) Res.string.action_collapse else Res.string.action_expand),
            )
        },
    )
}

@Composable
internal fun RefinedNotificationRow(item: ForumNotification, nowMillis: Long, inTopic: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val kind = when {
        item.isReply && item.isMention -> InboxInteraction.ReplyMention
        item.isReply -> InboxInteraction.Reply
        else -> InboxInteraction.Mention
    }
    val unread = stringResource(Res.string.inbox_unread)
    val (tile, ink) = when (kind) {
        InboxInteraction.Mention -> colors.primaryContainer to colors.onPrimaryContainer
        InboxInteraction.Reply -> colors.secondaryContainer to colors.onSecondaryContainer
        InboxInteraction.ReplyMention -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    val stamp = shortInboxTime(item.createdAtMillis, item.createdAtText, nowMillis)
    GroupedListItem(
        first = true,
        last = true,
        enabled = item.targetPostId != null,
        onClick = onClick,
        modifier = Modifier.padding(start = if (inTopic) Spacing.md else 0.dp).semantics { if (item.isUnread) stateDescription = unread },
        standaloneShape = IosReadingCardDefaults.shape,
        contentPadding = IosReadingCardDefaults.contentPadding,
        leadingContent = {
            Box(Modifier.size(32.dp).clip(MaterialTheme.shapes.small).background(tile), contentAlignment = Alignment.Center) {
                Icon(kind.icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            }
        },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (item.isUnread) Box(Modifier.size(6.dp).clip(CircleShape).background(colors.primary))
                Text(
                    text = stringResource(kind.action, item.actorName),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                    fontWeight = if (item.isUnread) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        },
        supportingContent = {
            val floor = item.floor?.takeIf { inTopic && it.isNotBlank() }
            Text(
                text = if (floor != null) {
                    stringResource(Res.string.inbox_topic_floor, floor)
                } else {
                    item.threadTitle?.takeIf(String::isNotBlank) ?: stringResource(Res.string.notification_unknown_thread)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        },
        trailingContent = if (stamp != null) {
            { NotificationTime(stamp, item) }
        } else {
            null
        },
    )
}

private enum class InboxInteraction(
    val action: StringResource,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Mention(Res.string.inbox_mention, PlazaIcons.AlternateEmail),
    Reply(Res.string.inbox_reply, PlazaIcons.Reply),
    ReplyMention(Res.string.inbox_reply_mention, PlazaIcons.Forum),
}

@Composable
internal fun shortInboxTime(millis: Long?, fallback: String?, now: Long): String? {
    if (millis == null) return fallback?.takeIf(String::isNotBlank)
    return when (val age = inboxAge(millis, now)) {
        InboxAge.Now -> stringResource(Res.string.inbox_just_now)
        is InboxAge.Minutes -> stringResource(Res.string.inbox_minutes_ago, age.count)
        is InboxAge.Hours -> stringResource(Res.string.inbox_hours_ago, age.count)
        InboxAge.Yesterday -> stringResource(Res.string.history_section_yesterday)
        is InboxAge.Days -> stringResource(Res.string.inbox_days_ago, age.count)
        is InboxAge.Date -> stringResource(Res.string.inbox_short_date, age.month, age.day)
    }
}

/** Only the clock is an info action. Neither opening nor dismissing it reads a row or opens a post. */
@Composable
private fun NotificationTime(stamp: String, item: ForumNotification) {
    var open by remember(item.id) { mutableStateOf(false) }
    val description = stringResource(Res.string.inbox_view_time, stamp)
    TextButton(
        onClick = { open = true },
        modifier = Modifier.widthIn(max = 98.dp).semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = Spacing.xs),
    ) {
        Text(
            stamp,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (open) {
        val absolute = item.createdAtMillis?.let { TimeFormat.absolute(it) }
        val raw = item.createdAtText?.takeIf(String::isNotBlank)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(Res.string.inbox_time_details)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (absolute != null) Text(absolute)
                    if (raw != null && raw != absolute) Text(stringResource(Res.string.inbox_original_time, raw))
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(Res.string.action_close)) } },
        )
    }
}
