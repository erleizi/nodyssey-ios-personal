package io.github.plaza.designsys.richtext

/** An explicit operation on this one rich body, never on the clipboard or on a whole document. */
class RichSelectionAction(
    val label: String,
    val maxLength: Int,
    private val onSelected: (String) -> Unit,
) {
    /** Count the same paragraph separators as Foundation's copy operation, before joining anything. */
    fun exceedsLimit(parts: List<CharSequence>): Boolean {
        val separators = (parts.size - 1).coerceAtLeast(0)
        if (separators > maxLength) return true
        var remaining = maxLength - separators
        for (part in parts) {
            if (part.length > remaining) return true
            remaining -= part.length
        }
        return false
    }

    fun accepts(parts: List<CharSequence>): Boolean = !exceedsLimit(parts) && parts.any { it.isNotBlank() }

    /** Revalidate at click time: the platform can still be displaying a menu whose selection was cleared. */
    fun submit(parts: List<CharSequence>, close: () -> Unit) {
        if (!accepts(parts)) return
        val text = parts.joinToString("\n")
        close()
        onSelected(text)
    }
}
