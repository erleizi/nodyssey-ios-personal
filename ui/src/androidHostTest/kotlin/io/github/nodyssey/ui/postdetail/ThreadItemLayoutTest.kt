package io.github.nodyssey.ui.postdetail

import org.junit.Assert.assertEquals
import org.junit.Test

class ThreadItemLayoutTest {
    @Test
    fun `bodyless thread still has its permanent opening header and comments header`() {
        val layout = ThreadItemLayout()
        assertEquals(2, layout.commentStartIndex)
        assertEquals(2, layout.listIndex(0))
        assertEquals(0, layout.commentIndex(2))
    }

    @Test
    fun `groups and footer are included in every comment anchor`() {
        val layout = ThreadItemLayout(bodyGroupCount = 13)
        assertEquals(16, layout.commentStartIndex)
        assertEquals(22, layout.listIndex(6))
        assertEquals(6, layout.commentIndex(22))
        assertEquals(25, layout.lastItemIndex(10))
    }

    @Test
    fun `header and main body groups never masquerade as comments`() {
        val layout = ThreadItemLayout(bodyGroupCount = 5)
        (0 until layout.commentStartIndex).forEach { index ->
            assertEquals(true, layout.commentIndex(index) < 0)
        }
    }

    @Test
    fun `adding body groups shifts comment anchors but not their logical positions`() {
        val short = ThreadItemLayout()
        val long = ThreadItemLayout(8)
        (0..99).forEach { floor ->
            assertEquals(floor, long.commentIndex(long.listIndex(floor)))
            assertEquals(short.listIndex(floor) + 9, long.listIndex(floor))
        }
    }
}
