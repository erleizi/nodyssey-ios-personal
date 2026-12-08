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

    data class Item(val item: ForumNotification, val first: Boolean, val last: Boolean) : NotificationListRow {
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
