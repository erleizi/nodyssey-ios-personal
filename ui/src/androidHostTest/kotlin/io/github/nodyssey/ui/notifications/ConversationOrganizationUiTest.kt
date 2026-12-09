package io.github.nodyssey.ui.notifications

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.MessageConversation
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.data.PinnedConversation
import io.github.nodyssey.data.contentPreview
import io.github.plaza.designsys.theme.LocalIosReadingCards
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w420dp-h900dp")
class ConversationOrganizationUiTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun `typing an existing note filters without opening or marking a conversation read`() {
        var state by mutableStateOf(
            NotificationsUiState(
                isSignedIn = true,
                selectedTab = NotificationTab.MESSAGES,
                conversations = listOf(row(7, "ALICE", 2), row(42, "BOB", 3)),
                userNotes = mapOf(42L to "交易 [VIP] 👩🏽‍💻"),
            ),
        )
        var opened = 0
        composeRule.setContent {
            PlazaTheme {
                ConversationList(
                    state = state,
                    onConversationClick = { opened++ },
                    onNewConversation = {}, onQueryChange = {}, onSearch = {}, onDismiss = {},
                    onRecipientClick = {}, onSignIn = {}, onVerify = {}, bottomInset = 0.dp,
                    onFilterChange = { state = state.copy(conversationFilter = it) },
                )
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("[vip]")
        composeRule.onNodeWithText("ALICE").assertDoesNotExist()
        composeRule.onNodeWithText("BOB").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("no match")
        composeRule.runOnIdle {
            assertFalse(state.isEmptyOf(NotificationTab.MESSAGES))
            assertEquals(5, state.conversations.sumOf { it.unreadCount })
            assertEquals(0, opened)
        }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("")
        composeRule.onNodeWithText("ALICE").assertIsDisplayed()
        composeRule.onNodeWithText("BOB").assertIsDisplayed()
    }

    @Test
    fun `manual pin menu changes organization without opening or sending a message`() {
        exercisePinMenu(iosCards = false)
    }

    @Test
    fun `touching the iOS conversation overflow never opens the conversation but touching its row does`() {
        exercisePinMenu(iosCards = true)
    }

    @Test
    fun `no match still opens and closes the new message picker without losing the note filter or reading a chat`() {
        var state by mutableStateOf(
            NotificationsUiState(
                isSignedIn = true,
                selectedTab = NotificationTab.MESSAGES,
                conversations = listOf(row(7, "ALICE", 2)),
                userNotes = mapOf(7L to "old contact"),
            ),
        )
        var opened = 0
        composeRule.setContent {
            PlazaTheme {
                CompositionLocalProvider(LocalIosReadingCards provides true) {
                    ConversationList(
                        state = state,
                        onConversationClick = { opened++ },
                        onNewConversation = { state = state.copy(newConversation = NewConversationState(isVisible = true)) },
                        onQueryChange = {}, onSearch = {},
                        onDismiss = { state = state.copy(newConversation = NewConversationState()) },
                        onRecipientClick = {}, onSignIn = {}, onVerify = {}, bottomInset = 0.dp,
                        onFilterChange = { state = state.copy(conversationFilter = it) },
                    )
                }
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("nobody")
        composeRule.onNodeWithText("ALICE").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("新建私信").performClick()
        composeRule.onNodeWithText("搜索用户名").assertIsDisplayed()
        composeRule.onNodeWithText("关闭").performClick()
        composeRule.onNodeWithText("搜索用户名").assertDoesNotExist()
        composeRule.onNodeWithText("ALICE").assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("old contact")
        composeRule.onNodeWithText("ALICE").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(0, opened)
            assertEquals(2, state.conversations.single().unreadCount)
        }
    }

    private fun exercisePinMenu(iosCards: Boolean) {
        var state by mutableStateOf(
            NotificationsUiState(
                isSignedIn = true,
                conversations = listOf(row(7, "ALICE", 2)),
            ),
        )
        var opened = 0
        composeRule.setContent {
            PlazaTheme {
                CompositionLocalProvider(LocalIosReadingCards provides iosCards) {
                    ConversationList(
                        state = state,
                        onConversationClick = { opened++ },
                        onNewConversation = {}, onQueryChange = {}, onSearch = {}, onDismiss = {},
                        onRecipientClick = {}, onSignIn = {}, onVerify = {}, bottomInset = 0.dp,
                        onTogglePin = { contact ->
                            state = state.copy(
                                pinnedConversations = if (state.pinnedConversations.isEmpty()) {
                                    listOf(PinnedConversation(contact.uid, contact.userName))
                                } else {
                                    emptyList()
                                },
                            )
                        },
                    )
                }
            }
        }
        composeRule.onNodeWithContentDescription("会话操作").performTouchInput { click() }
        composeRule.onNodeWithText("在本机置顶").performClick()
        composeRule.runOnIdle { assertEquals(listOf(7L), state.pinnedConversations.map { it.uid }) }
        composeRule.onNodeWithContentDescription("会话操作").performTouchInput { click() }
        composeRule.onNodeWithText("取消本机置顶").performClick()
        composeRule.runOnIdle {
            assertEquals(emptyList<PinnedConversation>(), state.pinnedConversations)
            assertEquals(0, opened)
            assertEquals(2, state.conversations.single().unreadCount)
        }
        if (iosCards) {
            composeRule.onNodeWithText("ALICE").performTouchInput { click() }
            composeRule.runOnIdle { assertEquals(1, opened) }
        }
    }

    private fun row(uid: Long, name: String, unread: Int) = MessageConversation(
        uid, name, null, contentPreview("message"), false, null, null, unread, false,
    )
}
