package io.github.nodyssey

import androidx.navigation3.runtime.NavKey
import io.github.nodyssey.ui.navigation.TopLevelDestination
import io.github.nodyssey.ui.navigation.notificationBadgeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Exercises the same stack operations used by both MainNavigation and NativeShell. */
class PersonalNavigationTest {
    @Test
    fun `only home and profile own visible root tabs`() {
        assertEquals(
            listOf(TopLevelDestination.HOME, TopLevelDestination.PROFILE),
            TopLevelDestination.visibleTabs,
        )
        assertNull(TopLevelDestination.forKey(NotificationsKey))
        assertEquals(TopLevelDestination.HOME, TopLevelDestination.tabFor(TopLevelDestination.NOTIFICATIONS))
        assertEquals(TopLevelDestination.PROFILE, TopLevelDestination.tabFor(TopLevelDestination.PROFILE))
    }

    @Test
    fun `bell preserves the home entry and back returns to it without clearing the stack`() {
        val feed: NavKey = PostListKey
        val stack = mutableListOf(feed)
        stack.openNotifications()
        assertEquals(listOf(PostListKey, NotificationsKey), stack)
        stack.openNotifications()
        assertEquals(2, stack.size)
        assertEquals(NotificationsKey, stack.removeAt(stack.lastIndex))
        assertSame(feed, stack.single())
    }

    @Test
    fun `external message has a notification page behind it and repeated links do not duplicate it`() {
        val stack = mutableListOf<NavKey>(PostListKey)
        stack.openNotificationMessageThread(42)
        stack.openNotificationMessageThread(42)
        assertEquals(listOf(PostListKey, NotificationsKey, MessageThreadKey(42, "")), stack)
        stack.removeAt(stack.lastIndex)
        assertEquals(NotificationsKey, stack.last())
        stack.removeAt(stack.lastIndex)
        assertEquals(PostListKey, stack.single())
    }

    @Test
    fun `internal notification and conversation links return to their actual source`() {
        val source = PostDetailKey(12, floor = "8")
        val stack = mutableListOf<NavKey>(PostListKey, source)
        stack.openNotifications()
        stack.openMessageThread(99)
        assertEquals(MessageThreadKey(99, ""), stack.removeAt(stack.lastIndex))
        assertEquals(NotificationsKey, stack.removeAt(stack.lastIndex))
        assertSame(source, stack.last())
    }

    @Test
    fun `notification post preserves its target floor and returns through the notification page`() {
        val stack = mutableListOf<NavKey>(PostListKey)
        stack.openNotifications()
        stack.add(PostDetailKey(101, floor = "27"))
        assertEquals(PostDetailKey(101, floor = "27"), stack.removeAt(stack.lastIndex))
        assertEquals(NotificationsKey, stack.last())
    }

    @Test
    fun `new external conversation replaces the page above notifications not the home entry`() {
        val stack = mutableListOf<NavKey>(PostListKey, SearchKey("saved"))
        stack.openNotificationMessageThread(42)
        stack.openNotificationMessageThread(43)
        assertEquals(listOf(PostListKey, SearchKey("saved"), NotificationsKey, MessageThreadKey(43, "")), stack)
    }

    @Test
    fun `bell badge hides zero and reflects new unread counts using the existing cap`() {
        assertNull(notificationBadgeText(0))
        assertNull(notificationBadgeText(-1))
        assertEquals("3", notificationBadgeText(3))
        assertEquals("99", notificationBadgeText(120))
        assertNull(notificationBadgeText(0))
    }
}
