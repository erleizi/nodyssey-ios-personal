package io.github.nodyssey.ui.postdetail

import androidx.compose.runtime.saveable.listSaver

/** Save primitives only so a filter toggle can restore the same floor after state restoration. */
internal val ThreadReadingAnchorSaver =
    listSaver<ThreadReadingAnchor?, Any>(
        save = { anchor ->
            if (anchor == null) {
                emptyList()
            } else {
                listOf(anchor.commentId != null, anchor.commentId ?: 0L, anchor.floor.orEmpty(), anchor.sourceIndex, anchor.listIndex, anchor.offset)
            }
        },
        restore = { fields ->
            if (fields.isEmpty()) {
                null
            } else {
                ThreadReadingAnchor(
                    commentId = (fields[1] as Long).takeIf { fields[0] as Boolean },
                    floor = (fields[2] as String).ifEmpty { null },
                    sourceIndex = fields[3] as Int,
                    listIndex = fields[4] as Int,
                    offset = fields[5] as Int,
                )
            }
        },
    )
