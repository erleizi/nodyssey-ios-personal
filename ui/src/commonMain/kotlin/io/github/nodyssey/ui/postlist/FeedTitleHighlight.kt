package io.github.nodyssey.ui.postlist

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.nodyssey.model.TitleHighlights

/** A paired container/on-container palette stays readable for read rows and in either theme. */
@Composable
internal fun highlightedFeedTitle(title: String, keywords: List<String>): AnnotatedString {
    val ranges = remember(title, keywords) { TitleHighlights.ranges(title, keywords) }
    val colors = MaterialTheme.colorScheme
    return remember(title, ranges, colors.tertiaryContainer, colors.onTertiaryContainer) {
        buildAnnotatedString {
            append(title)
            ranges.forEach { range ->
                addStyle(
                    SpanStyle(background = colors.tertiaryContainer, color = colors.onTertiaryContainer),
                    range.start,
                    range.endExclusive,
                )
            }
        }
    }
}
