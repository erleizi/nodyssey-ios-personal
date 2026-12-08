package io.github.nodyssey.ui.messages

import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException

enum class SendStatus {
    SENT,
    SENDING,
    FAILED,
    UNCONFIRMED,
    CHECKING,
    CHECK_FAILED,
    CHECKED,
}

/** Checking means reading the conversation, not polling or repeating the write. */
enum class PendingMessageAction { CHECK, RESEND, CLEAR }

data class MessageBubble(
    val id: String,
    val isMine: Boolean,
    val content: String,
    /** The site records this per message, so an old plain message stays plain. */
    val isMarkdown: Boolean,
    val sentAtMillis: Long?,
    val sentAtText: String?,
    val status: SendStatus,
    /** The server's own words for a rejection, when it gave any. */
    val failureReason: String? = null,
)

internal fun MessageBubble.afterSendFailure(failure: Throwable): MessageBubble {
    val response = failure as? SiteException
    val rejected = when (val error = response?.error) {
        // MessageRepository.send throws this typed error on an explicit success:false, even
        // when the server omitted its reason. Do not map arbitrary throwables to Unknown here.
        SiteError.Unknown, SiteError.LoginRequired, SiteError.SessionUnrecognised,
        SiteError.RateLimited, SiteError.NotWired, is SiteError.Cloudflare,
        -> true

        is SiteError.Http -> error.statusCode in setOf(400, 401, 403, 404, 405, 413, 415, 422, 429)

        // Network (including iOS errors with a localized detail), an unreadable ack and a
        // gateway timeout cannot tell us whether the origin already accepted the write.
        else -> false
    }
    return copy(
        status = if (rejected) SendStatus.FAILED else SendStatus.UNCONFIRMED,
        failureReason = response?.detail?.takeIf { rejected },
    )
}

internal fun MessageBubble.canTake(action: PendingMessageAction): Boolean = isMine && when (action) {
    PendingMessageAction.CHECK -> status == SendStatus.UNCONFIRMED || status == SendStatus.CHECK_FAILED
    PendingMessageAction.RESEND, PendingMessageAction.CLEAR -> status == SendStatus.CHECKED
}

/** Hand the caller the state to publish before starting the effect, so even a second tap cannot reuse it. */
internal inline fun MessageBubble.handlePendingAction(
    action: PendingMessageAction,
    check: (MessageBubble) -> Unit,
    resend: (MessageBubble) -> Unit,
    clear: () -> Unit,
) {
    if (!canTake(action)) return
    when (action) {
        PendingMessageAction.CHECK -> check(copy(status = SendStatus.CHECKING))
        PendingMessageAction.RESEND -> resend(copy(status = SendStatus.SENDING, failureReason = null))
        PendingMessageAction.CLEAR -> clear()
    }
}

/** Null is a failed read, not an empty conversation. Only bubbles explicitly being checked advance. */
internal fun List<MessageBubble>.afterThreadRead(history: List<MessageBubble>?): List<MessageBubble> {
    val retained = if (history == null) this else filterNot { it.status == SendStatus.SENT }
    // There is no client nonce in the history. Even two outgoing rows with identical text
    // and timestamps are not proof about a particular local attempt. Let the reader decide.
    return history.orEmpty() + retained.map {
        if (it.status == SendStatus.CHECKING) {
            it.copy(status = if (history == null) SendStatus.CHECK_FAILED else SendStatus.CHECKED)
        } else {
            it
        }
    }
}
