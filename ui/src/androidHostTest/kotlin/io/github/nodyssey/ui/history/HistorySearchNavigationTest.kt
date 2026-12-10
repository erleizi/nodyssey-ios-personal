package io.github.nodyssey.ui.history

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import io.github.nodyssey.data.ReadHistoryEntry
import io.github.plaza.designsys.theme.LocalIosReadingCards
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h900dp", sdk = [27])
class HistorySearchNavigationTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `search author and board locally then return to the selected filtered row without losing the original list`() {
        val now = 1_800_000_000_000L
        val rows = (1L..86L).map { id ->
            ReadHistoryEntry(id, "offer $id", "Seller", 7L, if (id % 2 == 0L) "交易" else "日常", 1, now)
        }
        var here by mutableStateOf(true)
        var opened: Long? = null
        var mutations = 0
        rule.setContent {
            val holder = rememberSaveableStateHolder()
            PlazaTheme {
                CompositionLocalProvider(LocalIosReadingCards provides true) {
                    if (here) {
                        holder.SaveableStateProvider("history") {
                            ReadHistoryScreen(
                                ReadHistoryUiState(entries = rows, isLoading = false),
                                onBack = {},
                                onPostClick = {
                                    opened = it
                                    here = false
                                },
                                onRemove = { mutations++ },
                                onRestore = { mutations++ },
                                onClearAll = { mutations++ },
                                onLimitChange = {},
                                nowMillis = now,
                            )
                        }
                    }
                }
            }
        }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey(8L)
        rule.onNodeWithContentDescription("搜索浏览历史").performClick()
        val field = rule.onNode(hasSetTextAction())
        field.performTextReplacement("nothing-matches")
        rule.onNodeWithText("没有匹配的浏览记录").assertIsDisplayed()
        rule.onNodeWithContentDescription("清空关键词").performClick()
        field.performTextReplacement("seller 交易")
        field.performImeAction()
        rule.onNode(hasScrollToIndexAction()).performScrollToKey(38L)
        rule.onNodeWithText("offer 41").assertDoesNotExist()
        rule.onNodeWithText("offer 42").assertIsDisplayed().performClick()
        rule.onNodeWithText("offer 42").assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(42L, opened)
            here = true
        }
        rule.onNode(hasSetTextAction()).assertTextContains("seller 交易")
        rule.onNodeWithText("offer 42").assertIsDisplayed()
        rule.onNodeWithText("offer 2").assertIsNotDisplayed()
        rule.onNodeWithContentDescription("退出历史搜索").performClick()
        rule.onNodeWithText("offer 10").assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, mutations) }
    }
}
