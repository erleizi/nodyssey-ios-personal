package io.github.nodyssey.ui.login

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What h1's form must not do: offer a 登录 that cannot work. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class SignInScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent(state: SignInUiState, onRetryVerification: () -> Unit = {}) {
        composeRule.setContent {
            PlazaTheme {
                SignInScreen(
                    state = state,
                    accountState = rememberTextFieldState(state.account),
                    passwordState = rememberTextFieldState("x".repeat(state.passwordLength)),
                    snackbarHostState = remember { SnackbarHostState() },
                    onClose = {},
                    onSubmit = {},
                    onOpenSiteSignInPage = {},
                    onUseWebSignIn = {},
                    onOneTapSignIn = {},
                    onRetryVerification = onRetryVerification,
                )
            }
        }
    }

    @Test
    fun `a filled form still waiting on the widget cannot be submitted`() {
        setContent(SignInUiState(account = "nssk", passwordLength = 8))

        composeRule.onNodeWithText("登录", substring = false).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `a failed widget exposes retry without enabling an unverified login`() {
        var retries = 0
        setContent(
            SignInUiState(account = "nssk", passwordLength = 8, verification = VerificationState.NotWired),
            onRetryVerification = { retries++ },
        )
        composeRule.onNodeWithText("重试", substring = false).performScrollTo().performClick()
        composeRule.runOnIdle { org.junit.Assert.assertEquals(1, retries) }
        composeRule.onNodeWithText("登录", substring = false).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("改用网页登录", substring = false).performScrollTo().assertExists()
    }

    @Test
    fun `a token in hand arms the button`() {
        setContent(
            SignInUiState(
                account = "nssk",
                passwordLength = 8,
                verification = VerificationState.Passed("token"),
            ),
        )

        composeRule.onNodeWithText("登录", substring = false).performScrollTo().assertIsEnabled()
    }
}
