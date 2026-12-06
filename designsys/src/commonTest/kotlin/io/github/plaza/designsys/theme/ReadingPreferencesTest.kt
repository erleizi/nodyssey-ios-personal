package io.github.plaza.designsys.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReadingPreferencesTest {
    private val body = TextStyle(
        fontSize = 20.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.2.sp,
        fontWeight = FontWeight.Medium,
    )

    @Test
    fun `line height changes only leading and respects the callers font size`() {
        val adjusted = ReadingPreferences(bodyLineHeight = 1.25f).proseStyle(body)
        assertEquals(body.fontSize, adjusted.fontSize)
        assertEquals(body.letterSpacing, adjusted.letterSpacing)
        assertEquals(body.fontWeight, adjusted.fontWeight)
        assertEquals(body.lineHeight * 1.25f, adjusted.lineHeight)
        // An inherited line height must stay inherited, rather than becoming an invented sp size.
        val inherited = body.copy(lineHeight = TextUnit.Unspecified)
        assertEquals(inherited, ReadingPreferences(bodyLineHeight = 1.25f).proseStyle(inherited))
    }

    @Test
    fun `density does not apply a second font or line scale`() {
        val compact = ReadingPreferences(ReadingDensity.COMPACT, bodyLineHeight = 1.1f)
        val relaxed = ReadingPreferences(ReadingDensity.RELAXED, bodyLineHeight = 1.1f)
        assertEquals(compact.proseStyle(body), relaxed.proseStyle(body))
    }

    @Test
    fun `untrusted hosts cannot pass non-finite or out-of-range leading into layout`() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach {
            assertEquals(body, ReadingPreferences(bodyLineHeight = it).proseStyle(body))
        }
        assertEquals(
            ReadingPreferences(bodyLineHeight = 0.85f).proseStyle(body),
            ReadingPreferences(bodyLineHeight = -5f).proseStyle(body),
        )
        assertEquals(
            ReadingPreferences(bodyLineHeight = 1.3f).proseStyle(body),
            ReadingPreferences(bodyLineHeight = 8f).proseStyle(body),
        )
    }

    @Test
    fun `no source of reduced motion can be switched off by another source`() {
        listOf(false, true).forEach { system ->
            listOf(false, true).forEach { app ->
                listOf(false, true).forEach { eink ->
                    val reduced = resolveReducedMotion(system = system, app = app, eink = eink)
                    if (system || app || eink) assertTrue(reduced) else assertFalse(reduced)
                }
            }
        }
    }
}
