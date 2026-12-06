package io.github.nodyssey.core.net

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.html.Fixtures
import io.github.plaza.core.net.ChallengeDetector
import io.github.plaza.core.net.SiteError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AccessDeniedRegressionTest {
    private val markers = NodeSeekSite.CONFIG.markers
    private val detector = ChallengeDetector(markers)
    private val url = "https://www.nodeseek.com/categories/life"

    private fun detect(html: String, status: Int = 200) =
        detector.detect(html, status, emptyMap(), url)

    @Test
    fun `ordinary list title is not a level or login wall`() {
        assertNull(detect(Fixtures.load("list-quoted-permission.html")))
    }

    @Test
    fun `quoted refusals in user content do not block pages`() {
        val phrases = listOf(
            "查看本帖需要Lv1，您的权限不足😑，请赚取🍗升级您的用户等级",
            "权限不足",
            "需要注册用户才能查看",
            "本帖已经被用户设为私有，您没有阅读权限",
            "Wrong category",
        )
        val classes = listOf("post-list", "post-list-item", "post-title", "post-content", "comments")
        for (phrase in phrases) {
            for (className in classes) {
                val region = "<div class=\"$className\">$phrase</div>"
                assertNull(detect("<div id=\"nsk-body\">$region</div>"), region)
            }
            val hidden = listOf(
                "<script>const message = '$phrase';</script>",
                "<style>/* $phrase */</style>",
                "<template>$phrase</template>",
                "<noscript>$phrase</noscript>",
                "<!-- $phrase -->",
            )
            for (region in hidden) {
                assertNull(detect("<div id=\"nsk-body\">$region</div>"), region)
            }
        }
    }

    @Test
    fun `real refusals still beat the shared usable frame`() {
        assertEquals(
            SiteError.LevelRequired(5),
            detect(Fixtures.load("post-level-required.html")),
        )
        assertEquals(
            SiteError.PrivatePost,
            detect(Fixtures.load("post-private.html"), 404),
        )
        assertEquals(
            SiteError.LoginRequired,
            detect(Fixtures.load("post-login-required.html")),
        )
        assertEquals(
            SiteError.LoginRequired,
            detect("<div id=\"nsk-body\">权限不足</div>"),
        )
        assertEquals(
            SiteError.LevelRequired(5),
            detect("<div id=\"nsk-body\">查看本帖需要<b>Lv5</b></div>"),
        )
        assertEquals(
            SiteError.LevelRequired(5),
            detect("<div id=\"nsk-body\"><div class=\"nsk-post\">查看本帖需要Lv5</div></div>"),
        )
        assertEquals(
            SiteError.LoginRequired,
            detect("""{"success":false,"message":"Wrong category"}""", 400),
        )
    }

    @Test
    fun `challenge throttle and HTTP checks retain original response handling`() {
        assertEquals(
            SiteError.Cloudflare(url),
            detect(Fixtures.load("cloudflare-challenge.html"), 403),
        )
        assertEquals(
            SiteError.Cloudflare(url),
            detector.detect("", 200, mapOf("CF-Mitigated" to "challenge"), url),
        )
        assertEquals(SiteError.RateLimited, detect("", 429))
        assertEquals(
            SiteError.RateLimited,
            detect("""{"message":"每隔2秒可以操作一次"}"""),
        )
        assertEquals(
            SiteError.Http(503),
            detect("<script src='/cdn-cgi/challenge-platform/scripts/jsd/main.js'></script>", 503),
        )
    }

    @Test
    fun `sites without an access scope retain legacy behavior`() {
        val legacy = ChallengeDetector(markers.copy(accessDeniedSelector = null))
        assertEquals(
            SiteError.LevelRequired(1),
            legacy.detect(
                Fixtures.load("list-quoted-permission.html"),
                200,
                emptyMap(),
                url,
            ),
        )
    }
}
