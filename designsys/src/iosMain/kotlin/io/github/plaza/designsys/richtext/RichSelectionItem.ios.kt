package io.github.plaza.designsys.richtext

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession

@OptIn(ExperimentalFoundationApi::class)
internal actual fun TextContextMenuBuilderScope.richSelectionItem(label: String, onClick: TextContextMenuSession.() -> Unit) {
    item(key = RichSelectionAction::class, label = label, onClick = onClick)
}
