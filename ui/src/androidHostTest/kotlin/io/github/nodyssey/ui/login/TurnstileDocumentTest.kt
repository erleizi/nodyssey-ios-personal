package io.github.nodyssey.ui.login

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnstileDocumentTest {
    @Test
    fun `the loader can report an error and a bounded load timeout`() {
        val document = turnstileDocument("synthetic-sitekey", darkTheme = false)
        assertTrue(document.contains("onerror=\"nsTurnstileError('loader-error')\""))
        assertTrue(document.contains("nsTurnstileError('loader-timeout')"))
        assertTrue(document.contains("clearTimeout(nsTurnstileLoadTimer)"))
        assertTrue(document.indexOf("<div id=\"w\">") < document.indexOf("<script src="))
        assertTrue(document.contains(TURNSTILE_SCRIPT))
    }

    @Test
    fun `only a nonblank token message can pass verification`() {
        val tokens = mutableListOf<String>()
        var expired = 0
        var unavailable = 0
        fun receive(kind: String, value: String = "") =
            dispatchTurnstileMessage(kind, value, tokens::add, { expired++ }, { unavailable++ })

        receive("error", "loader-timeout")
        receive("token", " ")
        receive("unknown", "synthetic-token")
        assertTrue(tokens.isEmpty())
        assertEquals(3, unavailable)

        receive("expired")
        assertEquals(1, expired)
        assertTrue(tokens.isEmpty())

        receive("token", "synthetic-token")
        assertEquals(listOf("synthetic-token"), tokens)
    }
}
