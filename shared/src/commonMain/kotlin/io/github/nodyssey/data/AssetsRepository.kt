package io.github.nodyssey.data

import io.github.nodyssey.core.LevelSpan
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.JsonSource
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.data.attendance.AttendanceOutcome
import io.github.nodyssey.data.attendance.AttendanceOwner
import io.github.nodyssey.data.attendance.AttendanceRepository
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * A daily allowance, as `/progress` shows it: how much of today's cap has been earned.
 *
 * Both halves stay nullable now that the numbers are real, because a lookup that fails still has to
 * be distinguishable from a quota that is genuinely zero — an allowance spent down to `0 / 0` is a
 * fact, and showing it as "unknown" would be as wrong as the reverse.
 */
data class DailyQuota(
    val used: Int?,
    val total: Int?,
) {
    val isKnown: Boolean get() = used != null && total != null
}

/**
 * Everything the 账户与成长 screen needs.
 *
 * Levelling is chicken-based, and the thresholds are a published formula rather than the single
 * 400 they were once taken for — see [NodeSeekSite.levelChickenSpan]. The bar runs across
 * [levelSpan], null only when the account's level is unknown.
 */
data class GrowthSnapshot(
    val uid: Long,
    val level: Int?,
    val chickenCount: Int?,
    val starCount: Int?,
    /** The current level's span — the bar's zero is its floor, not the account's. */
    val levelSpan: LevelSpan?,
    val postQuota: DailyQuota,
    val commentQuota: DailyQuota,
    val attendanceQuota: DailyQuota,
    val feedingQuota: DailyQuota,
)

/**
 * The site's two sign-in modes, spelled as the wire parameter.
 *
 * `random=true` gambles for a random count (the board shows up to +15); `random=false` takes a flat
 * five. The choice is the user's every day — hardcoding one mode was a bug, not a simplification.
 */
enum class AttendanceMode(val wireValue: String) {
    RANDOM("true"),
    FIXED_FIVE("false"),
}

/** One row of today's sign-in board: who signed, what they rolled. */
data class AttendanceBoardEntry(
    val uid: Long?,
    val name: String,
    val gain: Int?,
    val timeText: String?,
)

interface AssetsRepository {
    suspend fun growth(): GrowthSnapshot

    /** Today's sign-in board, ranked by gain. */
    suspend fun attendanceBoard(page: Int = 1): List<AttendanceBoardEntry>
}

class NetworkAssetsRepository(
    private val profileRepository: ProfileRepository,
    private val attendance: AttendanceRepository,
    private val jsonSource: JsonSource,
    private val dispatchers: AppDispatchers,
) : AssetsRepository {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The account, plus today's four allowances.
     *
     * The three that `/api/progress/today` carries are fetched together with the profile, and their
     * failure is swallowed on purpose: an allowance we could not read is worth strictly less than the
     * balance and level next to it, so it degrades to "unknown" instead of failing the whole screen.
     */
    override suspend fun growth(): GrowthSnapshot = coroutineScope {
        val progressAsync = async { runCatchingExceptCancellation { progressToday() }.getOrNull() }
        val generation = attendance.activeGeneration()
        val profile = profileRepository.profile()
        val progress = progressAsync.await()
        GrowthSnapshot(
            uid = profile.uid,
            level = profile.rank,
            chickenCount = profile.chickenCount,
            starCount = profile.starCount,
            levelSpan = profile.rank?.let(NodeSeekSite::levelChickenSpan),
            // Posts are counted in posts on the wire and in chicken legs on screen; comments are
            // already chicken legs. See [NodeSeekSite.PROGRESS_TODAY_API_PATH].
            postQuota =
            DailyQuota(
                used = progress?.postCount?.let { it * CHICKEN_PER_POST },
                total = progress?.postCap?.let { it * CHICKEN_PER_POST } ?: POST_QUOTA_TOTAL,
            ),
            commentQuota =
            DailyQuota(
                used = progress?.commentCount,
                total = progress?.commentCap ?: COMMENT_QUOTA_TOTAL,
            ),
            attendanceQuota = runCatchingExceptCancellation {
                generation?.let { attendance.check(AttendanceOwner(profile.uid, it)) }?.let { status ->
                    when (status.answer.outcome) {
                        AttendanceOutcome.SIGNED -> DailyQuota(status.answer.gain, status.answer.gain)
                        AttendanceOutcome.UNSIGNED -> DailyQuota(0, ATTENDANCE_QUOTA_NOMINAL)
                        else -> null
                    }
                }
            }.getOrNull() ?: DailyQuota(null, null),
            feedingQuota = DailyQuota(used = progress?.freeLikeUsed, total = progress?.freeLikeCap),
        )
    }

    /** The three allowances the site publishes as one payload; see [NodeSeekSite.PROGRESS_TODAY_API_PATH]. */
    private suspend fun progressToday(): ProgressToday {
        val body =
            jsonSource.getJson(
                path = NodeSeekSite.PROGRESS_TODAY_API_PATH,
                referer = NodeSeekSite.BASE_URL + "/progress",
            )
        return withContext(dispatchers.default) {
            val root =
                runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                    ?: throw SiteException(SiteError.Unparsable)
            if (root.bool("success") == false) throw SiteException(SiteError.Unparsable)
            ProgressToday(
                postCount = root.int("postBonusCount"),
                postCap = root.int("maxPostBonusCount"),
                commentCount = root.int("commentBonusCount"),
                commentCap = root.int("maxCommentBonusCount"),
                freeLikeUsed = root.int("freeLikeUsed"),
                freeLikeCap = root.int("maxFreeLike"),
            )
        }
    }

    override suspend fun attendanceBoard(page: Int): List<AttendanceBoardEntry> {
        val body =
            jsonSource.getJson(
                path = NodeSeekJsonClient.attendanceBoardPath(page),
                referer = NodeSeekSite.BASE_URL + "/board",
            )
        return withContext(dispatchers.default) {
            val root =
                runCatching { json.parseToJsonElement(body) }
                    .getOrElse { throw SiteException(SiteError.Unparsable, it) }
            val rows =
                root.findObjectArray("list", "board", "data")
                    ?: throw SiteException(SiteError.Unparsable)
            rows.mapNotNull { row ->
                val name = row.text("member_name", "username", "name") ?: return@mapNotNull null
                AttendanceBoardEntry(
                    uid = row.long("member_id", "uid"),
                    name = name,
                    gain = row.int("gain", "amount"),
                    timeText = row.text("created_at_str", "created_at", "createdAt"),
                )
            }
        }
    }

    /** `/api/progress/today` verbatim, before the post pair is converted to chicken legs. */
    private data class ProgressToday(
        val postCount: Int?,
        val postCap: Int?,
        val commentCount: Int?,
        val commentCap: Int?,
        val freeLikeUsed: Int?,
        val freeLikeCap: Int?,
    )

    private companion object {
        const val CHICKEN_PER_POST = 5

        /** Only the fallback for a lookup that failed; the live caps come from the payload. */
        const val POST_QUOTA_TOTAL = 20
        const val COMMENT_QUOTA_TOTAL = 20

        /** What the site's own bar shows for an unsigned day — a placeholder, not a real cap. */
        const val ATTENDANCE_QUOTA_NOMINAL = 20
    }
}
