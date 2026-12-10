package io.github.nodyssey.ui.notifications

import io.github.nodyssey.data.ForumNotification
import io.github.nodyssey.data.NotificationCategory
import io.github.nodyssey.data.NotificationSource
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

/** 5a's day headings: which card each interaction lands in, and which slice of it it draws. */
class NotificationRowsTest {
    private val zone = TimeZone.UTC

    /** 2026-07-26 10:00 UTC. */
    private val now = 1_785_060_000_000L

    private fun item(
        id: String,
        millis: Long?,
    ) = ForumNotification(
        id = id,
        sources = listOf(NotificationSource(NotificationCategory.REPLIES, id.toLong(), isUnread = true)),
        commentId = null,
        postId = 1,
        floor = null,
        actorUid = 1,
        actorName = "a",
        avatarUrl = null,
        threadTitle = null,
        createdAtMillis = millis,
        createdAtText = null,
    )

    @Test
    fun `each day range gets a heading and one card`() {
        val rows =
            notificationRows(
                listOf(
                    item("1", now - 60_000L),
                    item("2", now - 2 * HOUR),
                    item("3", now - 30 * HOUR),
                    item("4", now - 3 * DAY),
                    item("5", now - 8 * DAY),
                ),
                now,
                zone,
            )

        assertEquals(
            listOf(
                NotificationListRow.Day(NotificationDay.TODAY),
                NotificationListRow.Item(item("1", now - 60_000L), first = true, last = false),
                NotificationListRow.Item(item("2", now - 2 * HOUR), first = false, last = true),
                NotificationListRow.Day(NotificationDay.YESTERDAY),
                NotificationListRow.Item(item("3", now - 30 * HOUR), first = true, last = true),
                NotificationListRow.Day(NotificationDay.WEEK),
                NotificationListRow.Item(item("4", now - 3 * DAY), first = true, last = true),
                NotificationListRow.Day(NotificationDay.EARLIER),
                NotificationListRow.Item(item("5", now - 8 * DAY), first = true, last = true),
            ),
            rows,
        )
    }

    /** Calendar days, not 24 hours: 00:30 today is 今天 even though it is nearly ten hours back. */
    @Test
    fun `just after midnight is still today`() {
        val rows = notificationRows(listOf(item("1", now - 9 * HOUR - 30 * 60_000L)), now, zone)

        assertEquals(NotificationListRow.Day(NotificationDay.TODAY), rows.first())
    }

    /** A row with no time has no day to claim, so it does not get to sit among the new ones. */
    @Test
    fun `a row with no parsable time goes to earlier`() {
        val rows = notificationRows(listOf(item("1", null)), now, zone)

        assertEquals(NotificationListRow.Day(NotificationDay.EARLIER), rows.first())
    }

    @Test
    fun `recent and day projections retain the exact destinations and folded unread row keys`() {
        val both = item("9", now).let {
            it.copy(
                postId = 42L,
                floor = "#17",
                sources = it.sources + NotificationSource(NotificationCategory.MENTIONS, 831L, isUnread = false),
            )
        }
        val missing = item("5", null).copy(postId = null, createdAtText = "server only")
        val input = listOf(both, missing)
        val recent = notificationRows(input, now, zone, groupByDate = false)
        val grouped = notificationRows(input, now, zone)
        assertEquals(listOf("9", "5"), recent.map { it.key })
        assertEquals(input, recent.filterIsInstance<NotificationListRow.Item>().map { it.item })
        assertEquals(input, grouped.filterIsInstance<NotificationListRow.Item>().map { it.item })
        assertEquals(emptyList<NotificationListRow>(), notificationRows(emptyList(), now, zone, groupByDate = false))
    }

    @Test
    fun `topic projection groups only by positive post id and keeps singles in latest-activity order`() {
        val title = "Same title"
        fun event(id: Int, post: Long?, time: Long?) = item("$id", time).copy(postId = post, floor = "#$id", threadTitle = title)
        val older = event(1, 17, null)
        val joined = event(2, 43, 60).let {
            it.copy(sources = it.sources + NotificationSource(NotificationCategory.MENTIONS, 938, isUnread = true))
        }
        val latest = event(3, 17, 90).read()
        val noId = event(4, null, 80)
        val noIdAgain = event(5, null, null)
        val invalid = event(6, 0, 50)
        val invalidAgain = event(7, 0, 40)
        val negative = event(8, -17, 30)
        val postOnly = event(9, 43, 20).read().copy(floor = null)
        val singleton = event(10, 2, 10)
        val input = listOf(older, joined, postOnly, noIdAgain, invalid, negative, invalidAgain, noId, singleton, latest)
        val collapsed = notificationTopicRows(input, emptySet())

        assertEquals(listOf("topic-17", "4", "topic-43", "6", "7", "8", "10", "5"), collapsed.map { it.key })
        val topics = collapsed.filterIsInstance<NotificationListRow.Topic>()
        assertEquals(listOf(17L, 43L), topics.map { it.postId })
        assertEquals(listOf(title, title), topics.map { it.title })
        assertEquals(listOf(2 to 1, 2 to 1), topics.map { it.count to it.unread })
        assertEquals(listOf(noId, invalid, invalidAgain, negative, singleton, noIdAgain), collapsed.filterIsInstance<NotificationListRow.Item>().map { it.item })
        assertEquals(listOf(null, null, null, 2L), listOf(noId, invalid, negative, singleton).map { it.targetPostId })

        val opened = notificationTopicRows(input, setOf(43))
        assertEquals(collapsed.filterIsInstance<NotificationListRow.Topic>(), opened.filterIsInstance<NotificationListRow.Topic>())
        assertEquals(listOf(joined, postOnly), opened.filterIsInstance<NotificationListRow.Item>().filter { it.inTopic }.map { it.item })
        assertEquals(listOf("topic-17", "4", "topic-43", "2", "9", "6", "7", "8", "10", "5"), opened.map { it.key })
    }

    @Test
    fun `topic header follows newest known title while untimed tied events retain their source order`() {
        val a = item("8", null).copy(postId = 37, threadTitle = "Title")
        val b = item("1", null).copy(postId = 37, threadTitle = "Former title").read()
        val c = item("4", 100).copy(postId = 37, threadTitle = " ")
        val rows = notificationTopicRows(listOf(a, b, c), setOf(37))
        assertEquals(NotificationListRow.Topic(37, "Title", count = 3, unread = 2), rows.first())
        assertEquals(listOf(c, a, b), rows.filterIsInstance<NotificationListRow.Item>().map { it.item })
        val afterRead = notificationTopicRows(listOf(a, b, c.read()), emptySet())
        assertEquals(NotificationListRow.Topic(37, "Title", count = 3, unread = 1), afterRead.single())
    }

    @Test
    fun `short clock uses elapsed minutes then local calendar days and never calls a future event new`() {
        assertEquals(InboxAge.Now, inboxAge(now - 59_999L, now, zone))
        assertEquals(InboxAge.Minutes(8), inboxAge(now - 8 * 60_000L, now, zone))
        assertEquals(InboxAge.Hours(2), inboxAge(now - 2 * HOUR, now, zone))
        assertEquals(InboxAge.Yesterday, inboxAge(now - 12 * HOUR, now, zone))
        assertEquals(InboxAge.Days(3), inboxAge(now - 3 * DAY, now, zone))
        assertEquals(InboxAge.Date(7, 18), inboxAge(now - 8 * DAY, now, zone))
        assertEquals(InboxAge.Date(7, 27), inboxAge(now + DAY, now, zone))
    }

    private companion object {
        const val HOUR = 60 * 60_000L
        const val DAY = 24 * HOUR
    }
}
