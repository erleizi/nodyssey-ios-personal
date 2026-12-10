package io.github.nodyssey.ui.notifications

import io.github.nodyssey.data.ForumNotification
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal enum class NotificationDay { TODAY, YESTERDAY, WEEK, EARLIER }

internal sealed interface NotificationListRow {
    val key: String

    data class Day(val bucket: NotificationDay) : NotificationListRow {
        override val key get() = "day-${bucket.name}"
    }

    /** A disclosure only. It deliberately has no event id, destination floor or read sources. */
    data class Topic(val postId: Long, val title: String?, val count: Int, val unread: Int) : NotificationListRow {
        override val key get() = "topic-$postId"
    }

    data class Item(val item: ForumNotification, val first: Boolean, val last: Boolean, val inTopic: Boolean = false) : NotificationListRow {
        override val key get() = item.id
    }
}

/** Both projections retain the repository's row identity, folded sources and destination. */
internal fun notificationRows(
    items: List<ForumNotification>,
    nowMillis: Long,
    zone: TimeZone = TimeZone.currentSystemDefault(),
    groupByDate: Boolean = true,
): List<NotificationListRow> {
    if (!groupByDate) return items.map { NotificationListRow.Item(it, first = true, last = true) }
    val today = Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(zone).date
    return items.groupBy { item ->
        val day = item.createdAtMillis?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date }
        when (day?.daysUntil(today)) {
            null -> NotificationDay.EARLIER
            1 -> NotificationDay.YESTERDAY
            in 2..6 -> NotificationDay.WEEK
            in 7..Int.MAX_VALUE -> NotificationDay.EARLIER
            else -> NotificationDay.TODAY
        }
    }.entries.sortedBy { it.key.ordinal }.flatMap { (bucket, rows) ->
        listOf(NotificationListRow.Day(bucket)) + rows.mapIndexed { index, item ->
            NotificationListRow.Item(item, first = index == 0, last = index == rows.lastIndex)
        }
    }
}

internal val ForumNotification.targetPostId: Long? get() = postId?.takeIf { it > 0 }

/**
 * A post is a disclosure, not another event. Keep the repository's folded events (and their keys,
 * sources and floors) intact. An absent/invalid target is a single row even if its title matches.
 * A stable newest-first pass orders both headers and children; untimed rows keep their source order.
 */
internal fun notificationTopicRows(items: List<ForumNotification>, expanded: Set<Long>): List<NotificationListRow> {
    val latestFirst = items.sortedByDescending(ForumNotification::createdAtMillis)
    val byPost = latestFirst.groupBy(ForumNotification::targetPostId)
    val shown = mutableSetOf<Long>()
    return buildList {
        for (event in latestFirst) {
            val postId = event.targetPostId
            if (postId == null || byPost.getValue(postId).size == 1) {
                add(NotificationListRow.Item(event, first = true, last = true))
                continue
            }
            if (!shown.add(postId)) continue
            val events = byPost.getValue(postId)
            add(
                NotificationListRow.Topic(
                    postId = postId,
                    title = events.firstNotNullOfOrNull { it.threadTitle?.takeIf(String::isNotBlank) },
                    count = events.size,
                    unread = events.count(ForumNotification::isUnread),
                ),
            )
            if (postId in expanded) {
                events.forEach { add(NotificationListRow.Item(it, first = true, last = true, inTopic = true)) }
            }
        }
    }
}

/** A short, localisable stamp. A clock that moved (or failed to load) must not invent an age. */
internal sealed interface InboxAge {
    data object Now : InboxAge
    data class Minutes(val count: Long) : InboxAge
    data class Hours(val count: Long) : InboxAge
    data object Yesterday : InboxAge
    data class Days(val count: Int) : InboxAge
    data class Date(val month: Int, val day: Int) : InboxAge
}

internal fun inboxAge(millis: Long, now: Long, zone: TimeZone = TimeZone.currentSystemDefault()): InboxAge {
    val date = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone).date
    val elapsed = now - millis
    val days = date.daysUntil(Instant.fromEpochMilliseconds(now).toLocalDateTime(zone).date)
    return when {
        now <= 0 || millis > now -> InboxAge.Date(date.month.number, date.day)
        elapsed < MINUTE -> InboxAge.Now
        elapsed < HOUR -> InboxAge.Minutes(elapsed / MINUTE)
        days == 0 -> InboxAge.Hours(elapsed / HOUR)
        days == 1 -> InboxAge.Yesterday
        days in 2..6 -> InboxAge.Days(days)
        else -> InboxAge.Date(date.month.number, date.day)
    }
}

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
