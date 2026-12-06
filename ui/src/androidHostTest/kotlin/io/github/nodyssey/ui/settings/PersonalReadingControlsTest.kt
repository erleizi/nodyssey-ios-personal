package io.github.nodyssey.ui.settings

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import io.github.plaza.designsys.theme.PlazaTheme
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
@Config(qualifiers = "w360dp-h800dp")
class PersonalReadingControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `line height commits once on release without changing font size`() {
        val lineHeightWrites = mutableListOf<Float>()
        var fontSizeWrites = 0
        showSettings(
            onBodyLineHeightChange = { lineHeightWrites += it },
            onFontScaleChange = { fontSizeWrites++ },
        )
        val slider = composeRule.onNodeWithTag(BODY_LINE_HEIGHT_SLIDER_TAG).performScrollTo()
        slider.performTouchInput {
            down(center)
            moveTo(centerRight, delayMillis = 100)
        }
        composeRule.runOnIdle {
            assertTrue(lineHeightWrites.isEmpty())
            assertEquals(0, fontSizeWrites)
        }
        slider.performTouchInput { up() }
        composeRule.runOnIdle {
            assertEquals(1, lineHeightWrites.size)
            assertTrue(lineHeightWrites.single() > 1f)
            assertEquals(0, fontSizeWrites)
        }
    }

    private fun showSettings(
        onBodyLineHeightChange: (Float) -> Unit = {},
        onFontScaleChange: (Float) -> Unit = {},
    ) {
        composeRule.setContent {
            PlazaTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    appLinkHandlingEnabled = null,
                    onOpenAppLinkSettings = {},
                    onBack = {},
                    onOpenTheme = {},
                    onThemeModeChange = {},
                    onOneHandModeChange = {},
                    onFontScaleChange = onFontScaleChange,
                    onStickerUniformSizeChange = {},
                    onStickerSizeChange = {},
                    onImagesOnWifiOnlyChange = {},
                    onReportFormatChange = {},
                    onHomePageBarChange = {},
                    onUpdateCheckOnLaunchChange = {},
                    onUpdateDevChannelChange = {},
                    onClearCache = {},
                    onBodyLineHeightChange = onBodyLineHeightChange,
                )
            }
        }
    }
}
