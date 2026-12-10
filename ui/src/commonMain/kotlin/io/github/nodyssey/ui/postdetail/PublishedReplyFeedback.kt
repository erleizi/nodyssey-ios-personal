package io.github.nodyssey.ui.postdetail

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.thread_reply_receipt
import io.github.nodyssey.ui.resources.thread_reply_receipt_view
import org.jetbrains.compose.resources.stringResource

/** Identity, rather than data-class equality: two successful replies with no returned floor are two receipts. */
class PublishedReplyReceipt internal constructor(val floor: Int?, internal val generation: Int)

@Composable
internal fun PublishedReplyFeedback(
    receipt: PublishedReplyReceipt?,
    host: SnackbarHostState,
    onFinished: (PublishedReplyReceipt, Boolean) -> Unit,
) {
    val message = stringResource(Res.string.thread_reply_receipt)
    val view = stringResource(Res.string.thread_reply_receipt_view)
    val finish by rememberUpdatedState(onFinished)
    LaunchedEffect(receipt, host) {
        if (receipt == null) return@LaunchedEffect
        val result = host.showSnackbar(
            message = message,
            actionLabel = if (receipt.floor != null) view else null,
            duration = if (receipt.floor != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        finish(receipt, result == SnackbarResult.ActionPerformed)
    }
}
