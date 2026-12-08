package io.github.nodyssey.ui.common

import io.github.plaza.core.net.SiteError
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateReadBoundaryTest {
    @Test
    fun explicitRefusalsCannotBeMistakenForRecoverableOfflineHistory() {
        val denied = listOf(SiteError.LoginRequired, SiteError.SessionUnrecognised, SiteError.PrivatePost, SiteError.LevelRequired(3), SiteError.Cloudflare("https://example.invalid"), SiteError.Http(401), SiteError.Http(403), SiteError.Http(404), SiteError.Http(410))
        denied.forEach { assertTrue(it.withholdsPrivateHistory()) }
        listOf(null, SiteError.Network, SiteError.Http(503), SiteError.RateLimited).forEach { assertFalse(it.withholdsPrivateHistory()) }
    }
}
