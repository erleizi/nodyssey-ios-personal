package io.github.nodyssey.ui.messages

import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MessageDeliveryTest {
    private val attempt = MessageBubble("pending-1", true, "> quote\n\nsame", true, 42, null, SendStatus.SENDING)

    @Test
    fun `a transport detail or an unusable response is not a server rejection`() {
        val failures = listOf(
            SiteException(SiteError.Network, detail = "The request timed out."),
            SiteException(SiteError.Network, cause = Exception("connection reset")),
            SiteException(SiteError.Http(408)),
            SiteException(SiteError.Http(504)),
            SiteException(SiteError.Unparsable, detail = "unexpected HTML"),
            IllegalArgumentException("invalid reply"),
        )
        for (failure in failures) {
            val pending = attempt.afterSendFailure(failure)
            assertEquals(failure.toString(), attempt.copy(status = SendStatus.UNCONFIRMED), pending)
            assertFalse(pending.canTake(PendingMessageAction.RESEND))
        }
    }

    @Test
    fun `an explicit refusal is a known failure even when its reason was omitted`() {
        val blocked = attempt.afterSendFailure(SiteException(SiteError.Unknown, detail = "recipient blocked you"))
        assertEquals(SendStatus.FAILED, blocked.status)
        assertEquals("recipient blocked you", blocked.failureReason)
        for (error in listOf(SiteError.Unknown, SiteError.LoginRequired, SiteError.Http(422), SiteError.Http(429))) {
            val rejected = attempt.afterSendFailure(SiteException(error))
            assertEquals(SendStatus.FAILED, rejected.status)
            assertNull(rejected.failureReason)
        }
    }

    @Test
    fun `a failed check keeps history and does not unlock resend`() {
        val old = attempt.copy(id = "server-1", status = SendStatus.SENT)
        val checking = attempt.copy(status = SendStatus.CHECKING)
        val retained = listOf(old, checking).afterThreadRead(null)
        assertEquals(listOf(old, checking.copy(status = SendStatus.CHECK_FAILED)), retained)
        assertFalse(retained.last().canTake(PendingMessageAction.RESEND))
    }

    @Test
    fun `checks can only read and a successful check buys one explicit resend`() {
        var local = attempt.afterSendFailure(SiteException(SiteError.Network))
        val resends = mutableListOf<MessageBubble>()
        var reads = 0
        fun act(action: PendingMessageAction) = local.handlePendingAction(
            action,
            check = {
                local = it
                reads++
            },
            resend = {
                local = it
                resends += it
            },
            clear = { error("no local clear was requested") },
        )

        act(PendingMessageAction.RESEND)
        act(PendingMessageAction.CHECK)
        act(PendingMessageAction.CHECK)
        local = listOf(local).afterThreadRead(null).single()
        act(PendingMessageAction.RESEND)
        assertEquals(1, reads)
        assertEquals(emptyList<MessageBubble>(), resends)

        act(PendingMessageAction.CHECK)
        local = listOf(local).afterThreadRead(emptyList()).single()
        assertEquals(2, reads)
        assertEquals(emptyList<MessageBubble>(), resends)
        act(PendingMessageAction.RESEND)
        act(PendingMessageAction.RESEND)
        assertEquals(listOf(attempt), resends)
        local = local.afterSendFailure(SiteException(SiteError.Http(504)))
        act(PendingMessageAction.RESEND)
        assertEquals(1, resends.size)
    }

    @Test
    fun `same sender text and timestamp never correlate a history row to a local write`() {
        val history = listOf(attempt.copy(id = "91", status = SendStatus.SENT), attempt.copy(id = "92", status = SendStatus.SENT))
        val checking = attempt.copy(status = SendStatus.CHECKING)
        val other = attempt.copy(id = "pending-2", status = SendStatus.UNCONFIRMED)
        val before = listOf(history.first(), checking, other)
        val refreshed = before.afterThreadRead(history)
        assertEquals(history + listOf(checking.copy(status = SendStatus.CHECKED), other), refreshed)
        assertFalse(refreshed.last().canTake(PendingMessageAction.RESEND))
    }
}
