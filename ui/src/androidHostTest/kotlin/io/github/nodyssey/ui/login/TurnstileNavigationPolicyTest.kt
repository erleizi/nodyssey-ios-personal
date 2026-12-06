package io.github.nodyssey.ui.login

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnstileNavigationPolicyTest {
    @Test
    fun `only the supplied main document is allowed`() {
        val policy = TurnstileNavigationPolicy()
        assertTrue(policy.allows(true, "https", "www.nodeseek.com", "https://www.nodeseek.com/"))
        assertFalse(policy.allows(true, "https", "www.nodeseek.com", "https://www.nodeseek.com/"))
        assertFalse(policy.allows(true, "https", "challenges.cloudflare.com", "https://challenges.cloudflare.com/"))
    }

    @Test
    fun `child frames neither consume nor depend on the main document allowance`() {
        val policy = TurnstileNavigationPolicy()
        assertTrue(policy.allows(false, "https", "challenges.cloudflare.com", "https://challenges.cloudflare.com/a"))
        assertTrue(policy.allows(true, "https", "www.nodeseek.com", "https://www.nodeseek.com/"))
        assertTrue(policy.allows(false, "https", "challenges.cloudflare.com", "https://challenges.cloudflare.com/b"))
        assertTrue(policy.allows(false, "https", "challenges.cloudflare.com", "https://challenges.cloudflare.com/c"))
        assertFalse(policy.allows(true, "https", "www.nodeseek.com", "https://www.nodeseek.com/"))
    }

    @Test
    fun `blank and srcdoc child frames are supported`() {
        val policy = TurnstileNavigationPolicy()
        assertTrue(policy.allows(false, "about", null, "about:blank"))
        assertTrue(policy.allows(false, "about", null, "about:srcdoc"))
        assertFalse(policy.allows(false, "about", null, "about:config"))
    }

    @Test
    fun `unrelated and lookalike child frame hosts stay blocked`() {
        val policy = TurnstileNavigationPolicy()
        for (host in listOf("example.com", "www.nodeseek.com", "challenges.cloudflare.com.example.com")) {
            assertFalse(policy.allows(false, "https", host, "https://$host/"))
        }
        assertFalse(policy.allows(false, "http", "challenges.cloudflare.com", "http://challenges.cloudflare.com/"))
        assertFalse(policy.allows(false, "file", null, "file:///tmp/page.html"))
        assertFalse(policy.allows(false, "javascript", null, "javascript:void(0)"))
        assertFalse(policy.allows(false, null, null, null))
    }

    @Test
    fun `new windows are not mistaken for the first main frame`() {
        val policy = TurnstileNavigationPolicy()
        assertFalse(policy.allows(null, "https", "challenges.cloudflare.com", "https://challenges.cloudflare.com/"))
        assertTrue(policy.allows(true, "https", "www.nodeseek.com", "https://www.nodeseek.com/"))
    }

    @Test
    fun `URL scheme and hostname comparison are case insensitive`() {
        val policy = TurnstileNavigationPolicy()
        assertTrue(policy.allows(false, "HTTPS", "CHALLENGES.CLOUDFLARE.COM", "https://challenges.cloudflare.com/"))
        assertTrue(policy.allows(false, "ABOUT", null, "ABOUT:BLANK"))
    }
}
