package io.github.nodyssey.ui.profile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
@Config(qualifiers = "w360dp-h800dp")
class PersonalProfileMenuTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `common actions stay visible while every optional action remains reachable`() {
        val visited = mutableListOf<String>()
        val optional = listOf("推荐阅读", "幸运抽奖", "管理记录", "合作商家", "友站", "邀请码", "关于社区", "主题外观")
        showProfile(
            ProfileDestinations(
                collections = { visited += "收藏" },
                commentBookmarks = { visited += "评论收藏" },
                history = { visited += "浏览历史" },
                blockList = { visited += "屏蔽" },
                accountSettings = { visited += "账号设置" },
                award = { visited += "推荐阅读" },
                lucky = { visited += "幸运抽奖" },
                ruling = { visited += "管理记录" },
                providers = { visited += "合作商家" },
                friends = { visited += "友站" },
                invite = { visited += "邀请码" },
                aboutCommunity = { visited += "关于社区" },
                themeSettings = { visited += "主题外观" },
            ),
        )
        val common = listOf("收藏", "评论收藏", "浏览历史", "屏蔽", "账号设置")
        common.forEach { composeRule.onNodeWithText(it).performScrollTo().performClick() }
        composeRule.onNodeWithText("更多功能").performScrollTo()
        optional.forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }
        composeRule.onNodeWithText("更多功能").performClick()
        optional.forEach { composeRule.onNodeWithText(it).performScrollTo().performClick() }
        assertEquals(common + optional, visited)
        composeRule.onNodeWithText("更多功能").performScrollTo().performClick()
        optional.forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }
        composeRule.onNodeWithText("屏蔽").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `expanded optional tools survive saved state restoration`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Content(ProfileDestinations()) }
        composeRule.onNodeWithText("更多功能").performScrollTo().performClick()
        composeRule.onNodeWithText("主题外观").performScrollTo().assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("主题外观").performScrollTo().assertIsDisplayed()
    }

    private fun showProfile(destinations: ProfileDestinations) {
        composeRule.setContent { Content(destinations) }
    }

    @androidx.compose.runtime.Composable
    private fun Content(destinations: ProfileDestinations) {
        PlazaTheme {
            ProfileScreen(
                state = ProfileUiState(isSignedIn = true, displayName = "reader"),
                destinations = destinations,
                onSignIn = {},
                onRetry = {},
                onOpenWebsite = {},
                onVerify = {},
                onAttendance = {},
                onAttendanceBoard = {},
            )
        }
    }
}
