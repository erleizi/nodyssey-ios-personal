// SPDX-License-Identifier: GPL-3.0-only
// Native adaptation of NodeSeek Pro Max 2.6.18 by 用蚊香买榄菊 (GPL-3.0).
// https://greasyfork.org/scripts/605053-nodeseek-pro-max/code — SAFETY_RULES / calculateSafety V3.2.
package io.github.nodyssey.data.score

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.time.Instant

/** The wire types matter: e.g. JSON 2e0 is a number, but the model rejects the string "2e0". */
sealed interface NsScalar {
    data class Numeric(val value: Double) : NsScalar

    data class Text(val value: String) : NsScalar

    data object Invalid : NsScalar
}

enum class NsField(val apiKey: String) {
    DAYS("days"),
    LEVEL("rank"),
    LEGS("coin"),
    STARS("stardust"),
    POSTS("nPost"),
    COMMENTS("nComment"),
}

data class NsScoreInput(
    val createdAt: NsScalar? = null,
    val fields: Map<NsField, NsScalar?> = emptyMap(),
)

enum class NsProblem { MISSING, INVALID }

enum class NsAgeSource { CREATED_AT, DAYS }

data class NsReadings(
    val values: Map<NsField, Double>,
    val problems: Map<NsField, NsProblem>,
    val ageSource: NsAgeSource?,
    val invalidCreatedAt: Boolean,
)

enum class NsBand(val minimum: Int) {
    VERY_HIGH(0),
    HIGH(15),
    MODERATE(30),
    MILD(45),
    LOW(60),
    VERY_LOW(75),
    NEAR_ZERO(90),
    ;

    companion object {
        fun at(score: Int): NsBand = entries.last { score >= it.minimum }
    }
}

data class NsStability(val age: Int, val level: Int, val stars: Int, val history: Int, val tenure: Int) {
    val total: Int get() = (50 + age + level + stars + history + tenure).coerceAtMost(100)
}

data class NsDailyRate(val field: NsField, val value: Double, val lower: Double, val upper: Double) {
    val points: Long
        get() {
            val deviation = when {
                value < lower -> (lower - value) / lower
                value > upper -> (value - upper) / upper
                else -> return 0L
            }
            // Match JS Math.ceil, including its small guard against IEEE-754 noise on exact steps.
            return ceil(deviation / 0.1 - 1e-10).toLong()
        }
}

sealed interface NsReferenceScore {
    val readings: NsReadings

    data class Unavailable(override val readings: NsReadings) : NsReferenceScore

    data class Calculated(
        override val readings: NsReadings,
        val stability: NsStability,
        val rates: List<NsDailyRate>,
        val k: Double,
        val combo: Int,
        val newCombo: Int,
    ) : NsReferenceScore {
        val c = stability.total
        val r = (rates.sumOf { it.points.toDouble() } * (2 - k) + combo + newCombo).coerceAtMost(100.0)
        val rawS = (c - 0.6 * r).coerceIn(0.0, 100.0)
        val s = rawS.roundToInt() // tie towards +infinity, unlike kotlin.math.round
        val band = NsBand.at(s)
    }
}

object NsScoreModel {
    const val VERSION = "V3.2"

    private const val MAX_SAFE = 9_007_199_254_740_991.0
    private val isoYear = Regex("(?:[0-9]{4}|[+-][0-9]{6})")
    private val isoYearMonth = Regex("(?:[0-9]{4}|[+-][0-9]{6})-[0-9]{2}")
    private val decimal = Regex("-?[0-9]+(?:\\.[0-9]+)?")

    // (median posts, comments, coin; mean posts, comments, coin), in site rank order, including Lv.0.
    private val baselines = listOf(
        doubleArrayOf(.4000, 6.0000, 17.0000, .8395301469, 9.3863696828, 20.1424369873),
        doubleArrayOf(.4118, 3.9000, 10.2581, 1.2660426774, 10.3074822990, 18.9486053904),
        doubleArrayOf(.5333, 6.3333, 12.1579, .6196418343, 7.7457283631, 12.8965269082),
        doubleArrayOf(.4600, 6.4122, 11.4302, .7591138156, 9.2515265812, 13.9470399279),
        doubleArrayOf(.2650, 3.5138, 7.8281, .4005091274, 6.3513767634, 10.5683953628),
        doubleArrayOf(.2643, 4.4558, 8.3242, .5270192798, 7.2470536676, 10.9725708188),
        doubleArrayOf(.3592, 4.8608, 9.2034, .5971724612, 7.9001243546, 11.9667721604),
    )
    private val levelPoints = listOf(0, 1, 2, 4, 6, 8, 10)
    private val ageLimits = listOf(10, 45, 135, 270, 405, 495, 547)
    private val agePoints = listOf(0, 3, 5, 7, 9, 11, 13, 15)
    private val starLimits = listOf(0, 4, 14, 29, 99)
    private val postMarks = listOf(1, 5, 20, 100)
    private val commentMarks = listOf(5, 20, 50, 100, 300, 1000, 3000, 6000)
    private val dailyFields = listOf(NsField.POSTS, NsField.COMMENTS, NsField.LEGS)

    fun evaluate(input: NsScoreInput, nowMillis: Long): NsReferenceScore {
        val values = mutableMapOf<NsField, Double>()
        val problems = mutableMapOf<NsField, NsProblem>()
        for (field in NsField.entries) {
            val raw = input.fields[field]
            val n = when (raw) {
                is NsScalar.Numeric -> raw.value
                is NsScalar.Text -> raw.value.trim().takeIf(decimal::matches)?.toDoubleOrNull()
                else -> null
            }
            val min = if (field == NsField.LEGS) -MAX_SAFE else 0.0
            val max = if (field == NsField.LEVEL) 6.0 else MAX_SAFE
            if (n != null && n in min..max && (field == NsField.DAYS || floor(n) == n)) {
                values[field] = n
            } else {
                problems[field] = if (raw.isMissing()) NsProblem.MISSING else NsProblem.INVALID
            }
        }
        val joined = elapsedDays(input.createdAt, nowMillis)
        if (joined != null) {
            values[NsField.DAYS] = joined
            problems.remove(NsField.DAYS)
        }
        val source = when {
            joined != null -> NsAgeSource.CREATED_AT
            NsField.DAYS in values -> NsAgeSource.DAYS
            else -> null
        }
        val readings = NsReadings(values, problems, source, joined == null && !input.createdAt.isMissing())
        if (problems.isNotEmpty()) return NsReferenceScore.Unavailable(readings)
        return calculate(readings)
    }

    private fun NsScalar?.isMissing(): Boolean = this == null || (this is NsScalar.Text && value.isBlank())

    private fun elapsedDays(raw: NsScalar?, nowMillis: Long): Double? {
        if (raw is NsScalar.Numeric) {
            // The upstream magnitude test applies only to a JSON number, never to a date string.
            val timestamp = raw.value
            val ms = if (abs(timestamp) < 1e11) timestamp * 1000 else timestamp
            if (!ms.isFinite() || ms > nowMillis.toDouble()) return null
            return floor((nowMillis.toDouble() - ms) / 86_400_000.0)
        }
        val text = (raw as? NsScalar.Text)?.value?.trim() ?: return null
        // Support the unambiguous ECMAScript ISO date formats, not browser-specific guesses such as
        // "12/1/22". A year or year-month means its first day at midnight UTC. In particular a
        // textual Unix timestamp is NOT a time in seconds, so it cannot override valid site days.
        val instant = try {
            when {
                'T' !in text -> {
                    val fullDate = when {
                        isoYear.matches(text) -> "$text-01-01"
                        isoYearMonth.matches(text) -> "$text-01"
                        else -> text
                    }
                    LocalDate.parse(fullDate).atStartOfDayIn(TimeZone.UTC)
                }

                text.endsWith('Z', ignoreCase = true) || '+' in text.substringAfter('T') || '-' in text.substringAfter('T') ->
                    Instant.parse(text)

                else -> LocalDateTime.parse(text).toInstant(TimeZone.currentSystemDefault())
            }
        } catch (_: IllegalArgumentException) {
            return null
        }
        val now = Instant.fromEpochMilliseconds(nowMillis)
        return if (instant > now) null else (now - instant).inWholeDays.toDouble()
    }

    private fun calculate(readings: NsReadings): NsReferenceScore.Calculated {
        val v = readings.values
        val days = v.getValue(NsField.DAYS)
        val level = v.getValue(NsField.LEVEL).toInt()
        val stars = v.getValue(NsField.STARS)
        val posts = v.getValue(NsField.POSTS)
        val comments = v.getValue(NsField.COMMENTS)
        val stability = NsStability(
            age = agePoints[ageLimits.count { days > it }],
            level = levelPoints[level],
            stars = starLimits.count { stars > it },
            history = postMarks.count { posts >= it } + commentMarks.count { comments >= it },
            tenure = when {
                days >= 365 && comments >= 1000 -> 8
                days >= 180 && comments >= 300 -> 6
                days >= 90 && comments >= 100 -> 4
                days >= 30 && comments >= 20 -> 2
                else -> 0
            },
        )
        val reference = baselines[level]
        val rates = dailyFields.mapIndexed { index, field ->
            NsDailyRate(field, v.getValue(field) / maxOf(days, 1.0), reference[index] * .5, reference[index + 3] * 1.5)
        }
        val k = when {
            days <= 7 -> .5
            days <= 30 -> .7
            days <= 90 -> .85
            else -> 1.0
        }
        val p = rates[0].value
        val c = rates[1].value
        val combo = when {
            p > 4 && c > 30 -> 20
            p > 3 && c > 20 -> 10
            p > 2 && c > 10 -> 5
            else -> 0
        }
        return NsReferenceScore.Calculated(readings, stability, rates, k, combo, if (days <= 7 && combo > 0) 10 else 0)
    }
}
