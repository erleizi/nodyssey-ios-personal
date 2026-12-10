package io.github.nodyssey.data

import io.github.nodyssey.core.net.JsonSource
import io.github.nodyssey.data.local.ProfileDao
import io.github.nodyssey.data.local.SelfProfileEntity
import io.github.nodyssey.data.score.NsField
import io.github.nodyssey.data.score.NsProblem
import io.github.nodyssey.data.score.NsReferenceScore
import io.github.nodyssey.data.score.NsScoreModel
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.HtmlSource
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** Synthetic endpoint only: requesting self/bootstrap/Room, or following a third-party URL, fails the test. */
class NsPublicProfileReadTest {
    private fun repository(reply: suspend () -> String) = NetworkProfileRepository(
        htmlSource = object : HtmlSource {
            override suspend fun getHtml(path: String): String = error("No HTML for public scores")
            override suspend fun resolveRedirect(path: String): String? = error("No redirects")
        },
        jsonSource = object : JsonSource {
            override suspend fun getJson(path: String, referer: String): String {
                assertEquals("/api/account/getInfo/17?readme=1", path)
                assertEquals("https://www.nodeseek.com/space/17", referer)
                return reply()
            }
        },
        profileDao = object : ProfileDao {
            override fun observe(sessionFingerprint: Int): Flow<SelfProfileEntity?> = error("No private DB")
            override suspend fun find(sessionFingerprint: Int): SelfProfileEntity? = error("No private DB")
            override suspend fun upsert(profile: SelfProfileEntity): Unit = error("No private DB")
            override suspend fun deleteAll(): Unit = error("No private DB")
        },
        currentSessionFingerprint = { 1 },
        isSignedIn = { false },
        clock = AppClock { 0 },
    )

    @Test
    fun `actual public keys in detail feed the model and ignore unrelated counters`() = runTest {
        val repo = repository { """{"success":true,"detail":{"member_id":"17","member_name":"Synthetic","days":360,"rank":4,"coin":"3000","stardust":20,"nPost":418,"nComment":1600,"fans":999,"streak":0}}""" }
        val result = assertIs<NsReferenceScore.Calculated>(repo.publicProfiles(AppClock { 0 }).load(17, 3, { 3 }).reference)
        assertEquals(listOf(84, 10, 78), listOf(result.c, result.r.toInt(), result.s))
    }

    @Test
    fun `display aliases and streak never complete missing score inputs and malformed data stays invalid`() = runTest {
        val repo = repository { """{"data":{"uid":17,"name":"Synthetic","streak":610,"level":4,"chicken":12,"fans":9,"post_count":40,"nComment":[],"stardust":" "}}""" }
        val read = repo.profile(17)
        assertEquals(4, read.rank)
        assertEquals(40, read.topicCount)
        val result = assertIs<NsReferenceScore.Unavailable>(NsScoreModel.evaluate(read.nsInput, 0))
        assertEquals(NsField.entries.toSet(), result.readings.problems.keys)
        assertEquals(NsProblem.INVALID, result.readings.problems[NsField.COMMENTS])
        assertEquals(5, result.readings.problems.values.count { it == NsProblem.MISSING })
    }

    @Test
    fun `public records retain decimals and signed counts outside legacy display Int range`() = runTest {
        val repo = repository { """{"detail":{"uid":17,"name":"Synthetic","days":"2.25","created_at":9999999999,"rank":0,"coin":-3000000000,"stardust":0,"nPost":4e0,"nComment":0}}""" }
        val result = assertIs<NsReferenceScore.Calculated>(NsScoreModel.evaluate(repo.profile(17).nsInput, 0))
        assertEquals(2.25, result.readings.values[NsField.DAYS])
        assertEquals(-3_000_000_000.0, result.readings.values[NsField.LEGS])
        assertEquals(4.0, result.readings.values[NsField.POSTS])
        assertEquals(true, result.readings.invalidCreatedAt)
    }

    @Test
    fun `public response must identify the requested uid and cannot substitute viewer or bootstrap`() = runTest {
        for (bad in listOf("""{"data":{"uid":18,"name":"Other"}}""", """{"detail":{"name":"No id"}}""", """{"detail":{"uid":17,"member_id":18,"name":"Conflicting"}}""", """{"viewer":{"uid":17,"name":"Unrelated"}}""", """{"detail":{"uid":"who","name":"Invalid"}}""")) {
            assertEquals(SiteError.Unparsable, assertFailsWith<SiteException> { repository { bad }.profile(17) }.error)
        }
    }

    @Test
    fun `refusal envelope wins over embedded profile and transport errors are not successful empty records`() = runTest {
        val denied = assertFailsWith<SiteException> { repository { """{"success":false,"message":"denied","detail":{"uid":17,"name":"Secret"}}""" }.profile(17) }
        assertEquals("denied", denied.detail)
        assertEquals(SiteError.Network, assertFailsWith<SiteException> { repository { throw SiteException(SiteError.Network) }.profile(17) }.error)
        assertEquals(SiteError.Unparsable, assertFailsWith<SiteException> { repository { "not JSON" }.profile(17) }.error)
    }
}
