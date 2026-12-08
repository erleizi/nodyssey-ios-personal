package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import io.github.nodyssey.model.PostContent
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.richtext.DismissTextSelectionOnTap
import io.github.plaza.designsys.theme.LocalIosReadingCards
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp", sdk = [27])
class OpeningPostSelectionTest {
    @get:Rule
    val compose = createComposeRule()

    private val imports = mutableListOf<String>()
    private val toolbar = RecordingToolbar()
    private val session = object : TextContextMenuSession {
        override fun close() = Unit
    }
    private val body = PostContent(
        commentId = 1,
        floor = "#0",
        authorName = "op",
        authorUid = 1,
        avatarUrl = null,
        isOriginalPoster = true,
        badges = emptyList(),
        createdAtText = null,
        createdAtTitle = null,
        categoryTitle = null,
        nodes = listOf(paragraph(BODY)),
        signatureNodes = listOf(paragraph(SIGNATURE)),
    )
    private var screen by mutableStateOf(PostDetailUiState(postId = 7, title = "offer", body = body))

    private fun show(ios: Boolean = false) {
        compose.setContent {
            PlazaTheme {
                CompositionLocalProvider(
                    LocalIosReadingCards provides ios,
                    LocalTextContextMenuToolbarProvider provides toolbar,
                    LocalTextContextMenuDropdownProvider provides toolbar,
                ) {
                    DismissTextSelectionOnTap {
                        PostDetailScreen(
                            state = screen,
                            postUrl = "https://example.invalid/post-7-1",
                            onBack = {},
                            onOpenBrowser = {},
                            onImageClick = {},
                            onRetry = {},
                            onLoadMore = {},
                            onVerify = {},
                            onVpsSelection = imports::add,
                        )
                    }
                }
            }
        }
    }

    private fun openPicker() {
        compose.onNodeWithText("选文带入").assertDoesNotExist()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("选取原文带入").performScrollTo().performClick()
    }

    private fun SemanticsNodeInteraction.selectWord(text: String, word: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val position = layouts.first().getBoundingBox(text.indexOf(word) + 1).center
        performTouchInput { longClick(position) }
        compose.waitForIdle()
    }

    @Test
    fun `the tools picker starts empty and sends only the word touched in the real long post`() {
        screen = screen.copy(body = body.copy(nodes = listOf(paragraph(BODY)) + List(35) { paragraph("block $it") }))
        show()
        openPicker()
        val submit = compose.onNodeWithText(IMPORT)
        submit.assertIsNotEnabled()
        val passage = compose.onNode(hasText(BODY) and hasAnyAncestor(isDialog()), useUnmergedTree = true)
        passage.selectWord(BODY, "renewal")
        submit.assertIsEnabled()
        compose.runOnIdle { assertTrue(imports.isEmpty()) }
        // This is a physical tap, not a call to the handler with fabricated selected text.
        submit.performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf("renewal"), imports) }
        submit.assertDoesNotExist()
    }

    @Test
    fun `tapping the iOS inline picker imports only the selected word after an explicit submit`() {
        show(ios = true)
        compose.onNodeWithText("选文带入").performTouchInput { click() }
        val submit = compose.onNodeWithText(IMPORT)
        submit.assertIsNotEnabled()
        compose.onNode(hasText(BODY) and hasAnyAncestor(isDialog()), useUnmergedTree = true).selectWord(BODY, "renewal")
        submit.assertIsEnabled()
        compose.runOnIdle { assertTrue(imports.isEmpty()) }
        submit.performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf("renewal"), imports) }
        submit.assertDoesNotExist()
    }

    @Test
    fun `the complete selection spans lazy groups without merging their last and first lines`() {
        val lines = List(35) { "paragraph $it with renewal" }
        screen = screen.copy(body = body.copy(nodes = lines.map(::paragraph)))
        show()
        compose.onNodeWithText("完整选择（跨段复制）").performClick()
        compose.onNode(hasText(lines.first()) and hasAnyAncestor(isDialog()), useUnmergedTree = true)
            .selectWord(lines.first(), "renewal")
        compose.runOnIdle {
            val items = toolbar.items()
            assertTrue(items.none { it.label == IMPORT }) // one explicit import button in this view
            items.single { it.key == TextContextMenuKeys.SelectAllKey }.onClick(session)
            assertTrue(imports.isEmpty())
        }
        compose.onNodeWithText(IMPORT).performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(lines.joinToString("\n")), imports) }
    }

    @Test
    fun `closing a picker with an active selection sends nothing and reopening starts fresh`() {
        show()
        openPicker()
        compose.onNode(hasText(BODY) and hasAnyAncestor(isDialog()), useUnmergedTree = true).selectWord(BODY, "renewal")
        compose.onNodeWithText(IMPORT).assertIsEnabled()
        compose.onNodeWithText("关闭").performClick()
        openPicker()
        compose.onNodeWithText(IMPORT).assertIsNotEnabled()
        compose.runOnIdle { assertTrue(imports.isEmpty()) }
    }

    @Test
    fun `the native item operates on the body selection but never appears for its signature or a reply`() {
        val reply = "answer with different amounts"
        screen = screen.copy(comments = listOf(body.copy(floor = "#1", commentId = 2, nodes = listOf(paragraph(reply)), signatureNodes = emptyList())), commentPages = listOf(1))
        show()
        compose.onNodeWithText(BODY, useUnmergedTree = true).selectWord(BODY, "renewal")
        compose.runOnIdle {
            val items = toolbar.items()
            assertTrue(items.any { it.key == TextContextMenuKeys.CopyKey })
            val menuItem = items.single { it.label == IMPORT }
            menuItem.onClick(session)
            // A closing platform menu can still hold its old component; it must not import again.
            menuItem.onClick(session)
            assertEquals(listOf("renewal"), imports)
        }
        for (text in listOf(SIGNATURE, reply)) {
            val node = compose.onNodeWithText(text, useUnmergedTree = true)
            node.performScrollTo().selectWord(text, "different")
            compose.runOnIdle {
                assertTrue(toolbar.items().any { it.key == TextContextMenuKeys.CopyKey })
                assertTrue(toolbar.items().none { it.label == IMPORT })
            }
        }
    }

    @Test
    fun `a hidden or absent opening post cannot be imported through the tools menu`() {
        screen = screen.copy(body = body.copy(isBlocked = true))
        show()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("选取原文带入").assertDoesNotExist()
        compose.onNodeWithText("刷新").performClick()
        compose.onNodeWithText("显示").performClick()
        openPicker()
        compose.onNodeWithText(IMPORT).assertIsNotEnabled()
        compose.onNodeWithText("关闭").performClick()
        compose.runOnIdle { screen = screen.copy(body = null, comments = listOf(body.copy(floor = "#1")), commentPages = listOf(1)) }
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("选取原文带入").assertDoesNotExist()
        compose.runOnIdle { assertTrue(imports.isEmpty()) }
    }

    private class RecordingToolbar : TextContextMenuProvider {
        private var data: TextContextMenuDataProvider? = null

        fun items(): List<TextContextMenuItem> = checkNotNull(data).data().components.filterIsInstance<TextContextMenuItem>()

        override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
            data = dataProvider
            awaitCancellation()
        }
    }

    private companion object {
        const val BODY = "ignore renewal only"
        const val SIGNATURE = "signature with different values"
        const val IMPORT = "带入 VPS 计算器"

        fun paragraph(text: String) = RichNode.Paragraph(listOf(InlineNode.Text(text)))
    }
}
