package io.github.nodyssey.data.attendance

import io.github.nodyssey.core.net.JsonPostResponse
import io.github.nodyssey.core.net.JsonSource
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.data.AttendanceMode
import io.github.plaza.core.AppDispatchers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class AttendanceProtocolTest {
    @Test
    fun `positive receipt needs a real boolean on a successful HTTP response and never invents a reward`() {
        assertEquals(AttendanceAnswer(AttendanceOutcome.SIGNED, 5), parse(200, """{"success":true,"message":"签到收益5个鸡腿","gain":5,"current":344}"""))
        assertEquals(signedWithoutGain, parse(200, """{"success":true,"current":4071,"coin":7}"""))
        assertEquals(signedWithoutGain, parse(500, """{"success":false,"message":"今天已完成签到，请勿重复操作"}"""))
        assertEquals(unknown, parse(500, """{"success":true,"gain":5}"""))
        for (body in listOf("not JSON", "{}", """{"message":"今天已完成签到"}""", """{"success":"true"}""", """{"success":1}""")) {
            assertEquals(body, unknown, parse(200, body))
        }
    }

    @Test
    fun `a refusal quoting signed text is not success and a wall wins over all apparent rewards`() {
        assertEquals(refused, parse(500, """{"success":false,"message":"今天已完成签到的判断失败，请稍后重试"}"""))
        assertEquals(refused, parse(200, """{"success":false,"message":"暂不能领取","gain":5}"""))
        assertEquals(refused, parse(200, """{"success":false}"""))
        assertEquals(verification, parse(403, """{"success":false,"message":"请先完成人机验证"}"""))
        assertEquals(verification, parse(200, """{"success":true,"captchaRequired":true,"gain":5}"""))
        assertEquals(loginRequired, parse(401, """{"success":true,"gain":5}"""))
        assertEquals(loginRequired, parse(403, """{"success":false,"message":"今天已完成签到"}"""))
    }

    @Test
    fun `only a well formed board with explicit null and a readable own ledger can authorize a write`() = runTest {
        val api = Api()
        val remote = remote(api)
        for (body in listOf("", "[]", "{}", """{"record":null}""", """{"list":[]}""", """{"list":[],"record":false}""", """{"list":[],"record":{}}""", """{"list":[null],"record":null}""", """{"list":[],"record":null,"message":"access denied"}""", """{"list":[],"record":null,"success":"true"}""", """{"list":[],"record":{"member_id":22,"gain":5}}""", """{"list":[],"record":{"member_id":11,"created_at":"2025-07-28T15:59:59Z"}}""")) {
            api.board = body
            assertEquals(body, unknown, remote.read(owner, today) { true })
        }
        assertEquals(0, api.ledgerReads)
        api.board = """{"list":[],"record":null,"success":false,"message":"验证码"}"""
        assertEquals(verification, remote.read(owner, today) { true })
        api.board = CLEAR_BOARD
        for (body in listOf("{}", """{"data":[]}""", """{"success":true}""", """{"success":true,"data":[null]}""", """{"success":true,"data":[[5,10,"签到收益5个鸡腿","?"]]}""", """{"success":true,"total":100,"data":[]}""")) {
            api.ledger = body
            assertEquals(body, unknown, remote.read(owner, today) { true })
        }
        api.ledger = """{"success":false,"data":[]}"""
        assertEquals(refused, remote.read(owner, today) { true })
        api.ledger = """{"success":true,"data":[[1,7,"回帖奖励","2025-07-28T16:00:00Z"],[5,6,"签到收益5个鸡腿","2025-07-28T15:59:59Z"]]}"""
        assertEquals(unsigned, remote.read(owner, today) { true })
    }

    @Test
    fun `own record or receipt anywhere in todays ledger reports signed irrespective of public board rank`() = runTest {
        val api = Api()
        val remote = remote(api)
        api.board = """{"list":[],"record":{"member_id":11,"created_at":"2025-07-29 00:00:01"}}"""
        assertEquals(signedWithoutGain, remote.read(owner, today) { true })
        assertEquals(0, api.ledgerReads)
        api.board = """{"list":[{"member_id":11,"gain":8}],"record":null}"""
        assertEquals(AttendanceAnswer(AttendanceOutcome.SIGNED, 8), remote.read(owner, today) { true })
        assertEquals(0, api.ledgerReads)
        api.board = CLEAR_BOARD
        api.ledger = """{"success":true,"data":[["+7",9,"签到收益7个鸡腿","2025-07-28T16:00:00Z"]]}"""
        assertEquals(AttendanceAnswer(AttendanceOutcome.SIGNED, 7), remote.read(owner, today) { true })
        remote.submit(AttendanceMode.RANDOM) { true }
        remote.submit(AttendanceMode.FIXED_FIVE) { true }
        remote.submit(AttendanceMode.RANDOM) { false }
        assertEquals(listOf(NodeSeekJsonClient.attendancePath("true"), NodeSeekJsonClient.attendancePath("false")), api.posts)
    }

    private fun parse(code: Int, body: String) = receipt(JsonPostResponse(code, body))
    private fun remote(api: Api) = NetworkAttendanceRemote(api, AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined))
    private val owner = AttendanceOwner(11, 1)
    private val today = LocalDate(2025, 7, 29)

    private class Api : JsonSource {
        var board = CLEAR_BOARD
        var ledger = """{"success":true,"data":[]}"""
        var ledgerReads = 0
        val posts = mutableListOf<String>()
        override suspend fun getJson(path: String, referer: String): String = when (path) {
            NodeSeekJsonClient.attendanceBoardPath(1) -> board
            NodeSeekJsonClient.creditLedgerPath(1) -> ledger.also { ledgerReads++ }
            else -> error("Unexpected path: $path")
        }
        override suspend fun postJson(path: String, referer: String): JsonPostResponse {
            posts += path
            return JsonPostResponse(200, """{"success":true}""")
        }
    }

    private companion object {
        const val CLEAR_BOARD = """{"list":[],"record":null}"""
    }
}
