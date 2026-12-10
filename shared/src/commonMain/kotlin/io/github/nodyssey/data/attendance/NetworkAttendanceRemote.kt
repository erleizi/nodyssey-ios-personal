package io.github.nodyssey.data.attendance

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.JsonPostResponse
import io.github.nodyssey.core.net.JsonSource
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.int
import io.github.nodyssey.data.long
import io.github.nodyssey.data.text
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.TimeFormat
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Instant

/** Uses the same first-party JsonSource (cookie jar, challenge handling and headers) as manual writes. */
internal class NetworkAttendanceRemote(
    private val source: JsonSource,
    private val dispatchers: AppDispatchers,
) : AttendanceRemote {
    override suspend fun read(owner: AttendanceOwner, date: LocalDate, current: () -> Boolean): AttendanceAnswer = withContext(dispatchers.io) {
        if (!current()) return@withContext unknown
        val board = source.getJson(NodeSeekJsonClient.attendanceBoardPath(1), NodeSeekSite.BASE_URL + "/board").objectOrNull()
            ?: return@withContext unknown
        board.refusal()?.let { return@withContext it }
        if ("success" in board && board.success() != true) return@withContext unknown
        if (board.text("message", "msg") != null && board.success() != true) return@withContext unknown
        val list = board["list"] as? JsonArray ?: return@withContext unknown
        when (val record = board["record"]) {
            is JsonObject -> {
                if (record.long("member_id", "uid") != owner.uid) return@withContext unknown
                if ("created_at" in record && record.text("created_at").siteDate() != date) return@withContext unknown
                return@withContext AttendanceAnswer(AttendanceOutcome.SIGNED, record.int("gain", "amount")?.takeIf { it >= 0 })
            }

            JsonNull -> Unit

            // This exact board shape, not a missing field, is the site's unsigned answer.
            else -> return@withContext unknown
        }
        for (element in list) {
            val row = element as? JsonObject ?: return@withContext unknown
            val uid = row.long("member_id", "uid") ?: return@withContext unknown
            if (uid == owner.uid) {
                if ("created_at" in row && row.text("created_at").siteDate() != date) return@withContext unknown
                return@withContext AttendanceAnswer(AttendanceOutcome.SIGNED, row.int("gain", "amount")?.takeIf { it >= 0 })
            }
        }
        // A silent board can disagree with a positive ledger receipt. Do not borrow the display
        // parser's mapNotNull here: dropping an unreadable row could authorize a write.
        for (page in 1..MAX_PAGES) {
            if (!current()) return@withContext unknown
            val root = source.getJson(NodeSeekJsonClient.creditLedgerPath(page), NodeSeekSite.BASE_URL + NodeSeekSite.CREDIT_PATH).objectOrNull()
                ?: return@withContext unknown
            root.refusal()?.let { return@withContext it }
            if (root.success() != true) return@withContext unknown
            val rows = root["data"] as? JsonArray ?: return@withContext unknown
            var reachedYesterday = false
            for (element in rows) {
                val row = element as? JsonArray ?: return@withContext unknown
                val day = (row.getOrNull(3) as? JsonPrimitive)?.contentOrNull.siteDate() ?: return@withContext unknown
                val reason = (row.getOrNull(2) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@withContext unknown
                val gain = (row.getOrNull(0) as? JsonPrimitive)?.contentOrNull?.removePrefix("+")?.toIntOrNull() ?: return@withContext unknown
                if (day > date) return@withContext unknown
                if (day < date) reachedYesterday = true
                if (day == date && "签到" in reason) {
                    val documentedGain = ledgerIncome.matchEntire(reason.trim())?.groupValues?.get(1)?.toIntOrNull()
                    return@withContext if (documentedGain == gain) AttendanceAnswer(AttendanceOutcome.SIGNED, gain) else unknown
                }
            }
            val total = root.int("total")
            if ("total" in root && (total == null || total < 0)) return@withContext unknown
            if (reachedYesterday || (total == null && rows.size < NodeSeekJsonClient.CREDIT_PAGE_SIZE) ||
                (total != null && (page - 1) * NodeSeekJsonClient.CREDIT_PAGE_SIZE + rows.size >= total)
            ) {
                return@withContext unsigned
            }
            if (rows.size != NodeSeekJsonClient.CREDIT_PAGE_SIZE) return@withContext unknown
        }
        unknown // A capped scan proves nothing about rows it never reached.
    }

    override suspend fun submit(mode: AttendanceMode, current: () -> Boolean): AttendanceAnswer = withContext(dispatchers.io) {
        // Check on the transport's dispatcher, not only before the dispatch from the UI thread.
        if (!current()) return@withContext unknown
        receipt(source.postJson(NodeSeekJsonClient.attendancePath(mode.wireValue), NodeSeekSite.BASE_URL + "/"))
    }

    private companion object {
        const val MAX_PAGES = 10
    }
}

private fun String.objectOrNull(): JsonObject? = runCatching { Json.parseToJsonElement(this) as? JsonObject }.getOrNull()
private fun JsonObject.success(): Boolean? = (this["success"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
private val siteZone = TimeZone.of("Asia/Shanghai")
private fun String?.siteDate(): LocalDate? = TimeFormat.parseTimestamp(this, siteZone)?.let { Instant.fromEpochMilliseconds(it).attendanceDate() }

private fun JsonObject.wall(): AttendanceAnswer? {
    val message = text("message", "msg", "info", "error").orEmpty()
    if (listOf("captcha", "turnstile", "验证码", "驗證碼", "人机验证", "人機驗證", "机器人", "機器人", "需要验证", "請先驗證", "verification required").any { message.contains(it, ignoreCase = true) } ||
        listOf("captchaRequired", "needCaptcha", "requireCaptcha").any { (this[it] as? JsonPrimitive)?.booleanOrNull == true }
    ) {
        return verification
    }
    if (listOf("未登录", "请先登录", "未登入", "請先登入", "not logged in", "login required").any { message.contains(it, ignoreCase = true) }) return loginRequired
    return null
}

private fun JsonObject.refusal(): AttendanceAnswer? = wall() ?: when {
    success() == false || this["error"]?.let { it != JsonNull && it != JsonPrimitive(false) } == true -> refused
    else -> null
}

private val ledgerIncome = Regex("""签到收益\s*(\d+)\s*个?鸡腿[。！!]?""")
private val duplicate = Regex("(?:今天|今日)已(?:完成签到|签到)(?:[，,]请勿重复(?:操作|签到))?[。！!]?")

internal fun receipt(response: JsonPostResponse): AttendanceAnswer {
    val root = response.body.objectOrNull()
    root?.wall()?.let { return it }
    if (response.code == 401 || response.code == 403) return loginRequired
    if (root == null) return unknown
    val success = root.success()
    // NodeSeek's documented repeat is HTTP 500 + success:false + this specific sentence.
    // Neither an arbitrary message nor "已签到" buried in a refusal is a receipt.
    if ((response.isSuccessful || response.code == 500) && success == false && duplicate.matches(root.text("message").orEmpty().trim())) {
        return signedWithoutGain
    }
    root.refusal()?.let { return it }
    if (!response.isSuccessful || success != true) return unknown
    return AttendanceAnswer(AttendanceOutcome.SIGNED, root.int("gain", "amount")?.takeIf { it >= 0 })
}
