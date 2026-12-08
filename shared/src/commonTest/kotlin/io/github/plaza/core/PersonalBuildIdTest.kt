package io.github.plaza.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PersonalBuildIdTest {
    private val sha = "301b535be98d670994216fc8986d32ea8a1ba2d7"

    @Test
    fun previewNumberAndCommitAreShownTogetherWithoutChangingTheMarketingVersion() {
        val app = AppVersion("1.2.22", 51, "Nodyssey", PersonalBuildId.fromBundle("32", sha))
        assertEquals("32", app.personalBuild?.run)
        assertEquals("301b535", app.personalBuild?.revision)
        assertEquals("1.2.22", app.name)
        assertEquals(51L, app.code)
        assertNull(AppVersion("1.2.22", 51).personalBuild)
    }

    @Test
    fun missingOrUnexpandedMetadataNeverMislabelsAnOrdinaryInstall() {
        listOf(null, "", "0", "-1", "01", "32x", "\$(NODYSSEY_PERSONAL_RUN)", "3".repeat(11)).forEach { assertNull(PersonalBuildId.fromBundle(it, sha)) }
        listOf(null, "", sha.take(7), sha.replace('a', 'z'), "\$(NODYSSEY_PERSONAL_SHA)").forEach { assertNull(PersonalBuildId.fromBundle("32", it)) }
    }
}
